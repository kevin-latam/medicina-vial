// Server-authoritative payment confirmation Edge Function.
// Fails closed in production unless invoked with either:
//   1) A valid HMAC-SHA256 `x-webhook-signature` header matching PAYMENT_WEBHOOK_SECRET, or
//   2) Explicit non-production opt-in env var ALLOW_SIMULATED_PAYMENTS="true".

import { createClient } from "https://esm.sh/@supabase/supabase-js@2.49.1";

const ALLOWED_ORIGINS = new Set([
  "https://medicina.lat",
  "https://www.medicina.lat",
  "http://localhost:8080",
  "http://127.0.0.1:8080",
]);

const PICKUP_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
const PICKUP_LENGTH = 6;
const MIN_SECRET_LENGTH = 32;
const SIMULATED_DELAY_MS = 5000;
const DEFAULT_TTL_DAYS = 30;
const PHYSICAL_PICKUP_DAYS = 20;
const MS_PER_DAY = 24 * 60 * 60 * 1000;
const MAX_CITY_LENGTH = 120;
const MIN_ADDRESS_LENGTH = 5;
const MAX_ADDRESS_LENGTH = 400;
const MIN_WHATSAPP_LENGTH = 7;
const MAX_WHATSAPP_LENGTH = 30;
const DEFAULT_FROM_EMAIL = "Medicina Vial <no-reply@mail.medicina.lat>";
const DEFAULT_REPLY_TO = "soporte@medicina.lat";

function corsHeadersFor(origin: string | null): Record<string, string> {
  const allowedOrigin = origin && ALLOWED_ORIGINS.has(origin) ? origin : "https://medicina.lat";
  return {
    "Access-Control-Allow-Origin": allowedOrigin,
    "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type, idempotency-key",
    "Access-Control-Allow-Methods": "POST, OPTIONS",
    "Vary": "Origin",
  };
}

function jsonResponse(body: unknown, status: number, origin: string | null): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...corsHeadersFor(origin), "Content-Type": "application/json" },
  });
}

function generatePickupCode(): string {
  const bytes = new Uint8Array(PICKUP_LENGTH);
  crypto.getRandomValues(bytes);
  return Array.from(bytes, (b) => PICKUP_ALPHABET[b % PICKUP_ALPHABET.length]).join("");
}

async function hmacSha256Hex(secret: string, message: string): Promise<string> {
  const enc = new TextEncoder();
  const key = await crypto.subtle.importKey(
    "raw",
    enc.encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const sig = await crypto.subtle.sign("HMAC", key, enc.encode(message));
  return Array.from(new Uint8Array(sig))
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
}

function constantTimeEqualHex(a: string, b: string): boolean {
  if (a.length !== b.length || a.length === 0) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i += 1) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

async function isAuthorizedPaymentExecution(
  req: Request,
  rawBody: string,
): Promise<{ authorized: boolean; mode: "webhook" | "simulated" | "denied" }> {
  const webhookSecret = Deno.env.get("PAYMENT_WEBHOOK_SECRET") ?? "";
  const providedSig = (req.headers.get("x-webhook-signature") ?? "").trim().toLowerCase();
  if (webhookSecret.length >= MIN_SECRET_LENGTH && providedSig.length > 0) {
    const expectedSig = await hmacSha256Hex(webhookSecret, rawBody);
    if (constantTimeEqualHex(providedSig, expectedSig)) {
      return { authorized: true, mode: "webhook" };
    }
    return { authorized: false, mode: "denied" };
  }
  if (Deno.env.get("ALLOW_SIMULATED_PAYMENTS") === "true") {
    return { authorized: true, mode: "simulated" };
  }
  return { authorized: false, mode: "denied" };
}

Deno.serve(async (req: Request) => {
  const origin = req.headers.get("origin");
  if (req.method === "OPTIONS") {
    return new Response("ok", { headers: corsHeadersFor(origin) });
  }
  if (req.method !== "POST") {
    return jsonResponse({ error: "Method not allowed" }, 405, origin);
  }

  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  const pickupSecret = Deno.env.get("PICKUP_HMAC_SECRET") ?? "";
  const passSecret = Deno.env.get("PASS_SIGNING_SECRET") ?? "";

  if (!supabaseUrl || !serviceRoleKey) {
    return jsonResponse({ error: "Server configuration incomplete" }, 500, origin);
  }

  // Enforce cryptographic key separation: never reuse SUPABASE_SERVICE_ROLE_KEY for HMAC tags.
  if (
    pickupSecret.length < MIN_SECRET_LENGTH ||
    passSecret.length < MIN_SECRET_LENGTH ||
    pickupSecret === serviceRoleKey ||
    passSecret === serviceRoleKey ||
    pickupSecret === passSecret
  ) {
    console.error("Missing or invalid PICKUP_HMAC_SECRET / PASS_SIGNING_SECRET");
    return jsonResponse({ error: "Server signing configuration incomplete" }, 500, origin);
  }

  const rawBody = await req.text();
  let payload: {
    action?: string;
    cert_id?: string;
    payment_intent_id?: string;
    payment_reference?: string;
    city?: string;
    address?: string;
    whatsapp_number?: string;
  };
  try {
    payload = JSON.parse(rawBody);
  } catch {
    return jsonResponse({ error: "Invalid JSON body" }, 400, origin);
  }

  const paymentAuth = await isAuthorizedPaymentExecution(req, rawBody);

  const authHeader = req.headers.get("authorization") ?? "";
  const token = authHeader.replace(/^Bearer\s+/i, "").trim();
  if (!token) {
    return jsonResponse({ error: "Missing bearer token" }, 401, origin);
  }

  const admin = createClient(supabaseUrl, serviceRoleKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });

  const { data: userData, error: userError } = await admin.auth.getUser(token);
  if (userError || !userData?.user) {
    return jsonResponse({ error: "Invalid or expired session" }, 401, origin);
  }
  const userId = userData.user.id;

  if (!paymentAuth.authorized) {
    return jsonResponse(
      { error: "Payment processor verification required; simulated payments are disabled" },
      501,
      origin,
    );
  }

  if (payload.action === "home_exam_delivery") {
    return await handleHomeExamDelivery({
      admin,
      userId,
      buyerEmail: userData.user.email ?? null,
      certId: payload.cert_id?.trim() ?? "",
      city: payload.city?.trim() || "Distrito Capital",
      address: payload.address?.trim() ?? "",
      whatsappNumber: payload.whatsapp_number?.trim() ?? "",
      paymentReference: payload.payment_reference?.trim() ?? "",
      isSimulated: paymentAuth.mode === "simulated",
      origin,
    });
  }

  const certId = payload.cert_id?.trim();
  const paymentIntentId = payload.payment_intent_id?.trim();
  if (!certId || !paymentIntentId) {
    return jsonResponse({ error: "cert_id and payment_intent_id are required" }, 400, origin);
  }

  // Verify ownership and include pickup_code + certificate_grade for accurate idempotent responses.
  const { data: certRow, error: fetchError } = await admin
    .from("certificates")
    .select(
      "cert_id, status, buyer_user_id, payment_intent_id, lock_expires_at, holder_full_name, holder_cedula, certificate_grade, issued_at, entitlement_expires_at, physical_claimed_at, office_address, pickup_instructions, pickup_code, pass_token",
    )
    .eq("cert_id", certId)
    .eq("buyer_user_id", userId)
    .eq("payment_intent_id", paymentIntentId)
    .maybeSingle();

  if (fetchError || !certRow) {
    return jsonResponse({ error: "Reservation not found for user" }, 404, origin);
  }

  // Idempotent return if already confirmed.
  if (certRow.status === "ACTIVE_TEMP" || certRow.status === "PHYSICAL_CLAIMED") {
    return jsonResponse(toScopedDto(certRow, null), 200, origin);
  }

  if (certRow.status !== "RESERVED") {
    return jsonResponse({ error: "Reservation is no longer active" }, 409, origin);
  }

  if (certRow.lock_expires_at && Date.parse(certRow.lock_expires_at) <= Date.now()) {
    return jsonResponse({ error: "Reservation lock has expired" }, 409, origin);
  }

  if (paymentAuth.mode === "simulated") {
    await new Promise((resolve) => setTimeout(resolve, SIMULATED_DELAY_MS));
  }

  const pickupCode = generatePickupCode();
  const pickupHash = await hmacSha256Hex(pickupSecret, pickupCode);
  const expiresAtEpochMs = Date.now() + DEFAULT_TTL_DAYS * MS_PER_DAY;
  const passPayload = `${certId}:${expiresAtEpochMs}`;
  const passSig = (await hmacSha256Hex(passSecret, passPayload)).slice(0, 32);
  const passToken = `v1.${passPayload}.${passSig}`;

  const { data: confirmed, error: confirmError } = await admin.rpc("confirm_certificate", {
    p_cert_id: certId,
    p_payment_intent_id: paymentIntentId,
    p_pickup_hash: pickupHash,
    p_pass_token: passToken,
    p_ttl_days: DEFAULT_TTL_DAYS,
    p_pickup_code: pickupCode,
  });

  if (confirmError || !confirmed) {
    return jsonResponse(
      { error: "Could not confirm certificate payment" },
      409,
      origin,
    );
  }

  const { data: updatedRow, error: reloadError } = await admin
    .from("certificates")
    .select(
      "cert_id, status, holder_full_name, holder_cedula, certificate_grade, issued_at, entitlement_expires_at, physical_claimed_at, office_address, pickup_instructions, pickup_code, pass_token",
    )
    .eq("cert_id", certId)
    .single();

  if (reloadError || !updatedRow) {
    return jsonResponse({ error: "Confirmed but failed to load scoped certificate" }, 500, origin);
  }

  // Send Spanish transactional email #1 via Resend (best-effort; never blocks issuance).
  const buyerEmail = userData.user.email;
  const basePrice = await loadServicePrice(admin, "base", 1200, 20);
  if (buyerEmail) {
    await sendCertificateEmail({
      toEmail: buyerEmail,
      holderFullName: updatedRow.holder_full_name ?? "",
      holderCedula: updatedRow.holder_cedula ?? "",
      pickupCode,
      passToken,
      amountVes: basePrice.amountVes,
      expiresAtIso: updatedRow.entitlement_expires_at,
      officeAddress: updatedRow.office_address,
    });
  }

  // Return scoped DTO (omits serial_num and pickup_hash; pickup_code exposed only while ACTIVE_TEMP).
  return jsonResponse(toScopedDto(updatedRow, pickupCode), 200, origin);
});

async function handleHomeExamDelivery(params: {
  admin: ReturnType<typeof createClient>;
  userId: string;
  buyerEmail: string | null;
  certId: string;
  city: string;
  address: string;
  whatsappNumber: string;
  paymentReference: string;
  isSimulated: boolean;
  origin: string | null;
}): Promise<Response> {
  if (!params.certId || !params.address || !params.whatsappNumber) {
    return jsonResponse({ error: "cert_id, address, and whatsapp_number are required" }, 400, params.origin);
  }
  if (
    params.city.length > MAX_CITY_LENGTH ||
    params.address.length < MIN_ADDRESS_LENGTH ||
    params.address.length > MAX_ADDRESS_LENGTH ||
    params.whatsappNumber.length < MIN_WHATSAPP_LENGTH ||
    params.whatsappNumber.length > MAX_WHATSAPP_LENGTH
  ) {
    return jsonResponse({ error: "Delivery contact fields are outside allowed lengths" }, 400, params.origin);
  }

  const { data: certRow, error: certErr } = await params.admin
    .from("certificates")
    .select("cert_id, status, holder_full_name, holder_cedula")
    .eq("cert_id", params.certId)
    .eq("buyer_user_id", params.userId)
    .in("status", ["ACTIVE_TEMP", "PHYSICAL_CLAIMED"])
    .maybeSingle();

  if (certErr || !certRow) {
    return jsonResponse({ error: "Active certificate not found for user" }, 404, params.origin);
  }

  // Prevent overwriting dispatched/completed deliveries or re-sending duplicate confirmation emails.
  const { data: existingDelivery } = await params.admin
    .from("home_exam_deliveries")
    .select("delivery_id, cert_id, holder_full_name, holder_cedula, city, address, whatsapp_number, fee_usd, fee_ves, paid, status")
    .eq("cert_id", params.certId)
    .eq("buyer_user_id", params.userId)
    .maybeSingle();

  if (existingDelivery?.paid) {
    if (existingDelivery.status !== "SCHEDULED_PENDING") {
      return jsonResponse({ error: "Delivery is already in progress or completed" }, 409, params.origin);
    }
    return jsonResponse(toDeliveryDto(existingDelivery), 200, params.origin);
  }

  const payRef = params.isSimulated
    ? `sim_dom_${crypto.randomUUID().replaceAll("-", "")}`
    : params.paymentReference;
  if (!payRef) {
    return jsonResponse({ error: "Verified payment_reference is required" }, 400, params.origin);
  }

  const deliveryPrice = await loadServicePrice(params.admin, "delivery", 900, 15);

  const { data: saved, error: saveErr } = await params.admin.rpc("request_home_exam_delivery", {
    p_cert_id: params.certId,
    p_city: params.city,
    p_address: params.address,
    p_whatsapp: params.whatsappNumber,
    p_payment_reference: payRef,
  });

  if (saveErr || !saved) {
    console.error("Failed to record home exam delivery:", saveErr);
    return jsonResponse({ error: "Failed to save home exam delivery" }, 500, params.origin);
  }

  if (params.buyerEmail) {
    await sendDeliveryEmail({
      toEmail: params.buyerEmail,
      holderFullName: saved.holder_full_name ?? "",
      holderCedula: saved.holder_cedula ?? "",
      city: saved.city,
      address: saved.address,
      whatsappNumber: saved.whatsapp_number,
      amountVes: Number(saved.fee_ves ?? deliveryPrice.amountVes),
    });
  }

  return jsonResponse(toDeliveryDto(saved, deliveryPrice.amountVes), 200, params.origin);
}

function toDeliveryDto(
  row: {
    delivery_id: string;
    cert_id: string;
    holder_full_name?: string | null;
    holder_cedula?: string | null;
    city: string;
    address: string;
    whatsapp_number: string;
    fee_usd: number;
    fee_ves?: number | string | null;
    paid: boolean;
    status: string;
  },
  fallbackVes = 900,
) {
  return {
    delivery_id: row.delivery_id,
    cert_id: row.cert_id,
    holder_full_name: row.holder_full_name ?? "",
    holder_cedula: row.holder_cedula ?? "",
    city: row.city,
    address: row.address,
    whatsapp_number: row.whatsapp_number,
    fee_usd: Number(row.fee_usd),
    fee_ves: Number(row.fee_ves ?? fallbackVes),
    paid: Boolean(row.paid),
    status: row.status,
  };
}

async function loadServicePrice(
  admin: ReturnType<typeof createClient>,
  code: "base" | "delivery",
  fallbackVes: number,
  fallbackUsd: number,
): Promise<{ amountVes: number; amountUsd: number }> {
  const { data } = await admin
    .from("service_pricing")
    .select("amount_ves, amount_usd")
    .eq("code", code)
    .maybeSingle();
  const parsedVes = Number(data?.amount_ves);
  const parsedUsd = Number(data?.amount_usd);
  return {
    amountVes: Number.isFinite(parsedVes) && parsedVes > 0 ? parsedVes : fallbackVes,
    amountUsd: Number.isFinite(parsedUsd) && parsedUsd > 0 ? parsedUsd : fallbackUsd,
  };
}

function formatVes(amount: number): string {
  const fixed = amount.toFixed(2);
  const [whole, decimals] = fixed.split(".");
  const grouped = whole.replace(/\B(?=(\d{3})+(?!\d))/g, ".");
  return `Bs. ${grouped},${decimals}`;
}

async function sendCertificateEmail(params: {
  toEmail: string;
  holderFullName: string;
  holderCedula: string;
  pickupCode: string;
  passToken: string;
  amountVes: number;
  expiresAtIso: string | null;
  officeAddress: string;
}) {
  const resendApiKey = Deno.env.get("RESEND_API_KEY");
  if (!resendApiKey) {
    console.warn("RESEND_API_KEY not configured; skipping email dispatch");
    return;
  }

  const from = Deno.env.get("RESEND_FROM") ?? DEFAULT_FROM_EMAIL;
  const verifyUrl = `https://medicina.lat/#verify?t=${encodeURIComponent(params.passToken)}`;
  const validUntil = formatDateEs(params.expiresAtIso);
  const formattedAmount = formatVes(params.amountVes);
  const holderBlock = [
    params.holderFullName ? `<strong>Titular:</strong> ${escapeHtml(params.holderFullName)}` : "",
    params.holderCedula ? `<strong>Cédula:</strong> ${escapeHtml(params.holderCedula)}` : "",
    `<strong>Monto pagado:</strong> ${escapeHtml(formattedAmount)}`,
  ].filter(Boolean).join("<br/>");

  const html = `
    <div style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; background:#38A2D1; padding:24px;">
      <div style="max-width:540px; margin:0 auto; background:#F2ECCE; color:#121417; border:2px solid #121417; border-radius:16px; padding:24px;">
        <h2 style="margin:0 0 8px 0; font-size:20px;">¡Pago confirmado (${escapeHtml(formattedAmount)})! Certificado Temporal activo</h2>
        <p style="margin:0 0 16px 0; line-height:1.5;">
          Hemos recibido tu pago correctamente. Ya cuentas con tu <strong>Certificado Médico Vial Temporal</strong>
          válido por <strong>${DEFAULT_TTL_DAYS} días</strong> (hasta el <strong>${validUntil}</strong>) para circular
          sin inconvenientes mientras retiras tu certificado físico original.
        </p>
        <p style="background:#E5F4FB; border:1px solid #121417; border-radius:10px; padding:12px; margin:0 0 16px 0;">${holderBlock}</p>
        <div style="background:#E5F4FB; border:2px solid #121417; border-radius:12px; padding:16px; text-align:center; margin:0 0 16px 0;">
          <div style="font-size:12px; font-weight:700; letter-spacing:1px; color:#5A5850;">CÓDIGO DE RETIRO EN OFICINA</div>
          <div style="font-size:28px; font-weight:800; letter-spacing:6px; font-family:monospace; margin:8px 0;">${escapeHtml(params.pickupCode)}</div>
          <p style="margin:8px 0 0 0; font-size:13px; color:#121417;">
            Tienes <strong>${PHYSICAL_PICKUP_DAYS} días</strong> para retirar tu certificado físico asignado presentando este código y tu cédula en:<br/>
            <strong>${escapeHtml(params.officeAddress)}</strong>
          </p>
        </div>
        <p style="margin:0 0 16px 0; text-align:center;">
          <a href="${verifyUrl}" style="display:inline-block; background:#121417; color:#F2ECCE; text-decoration:none; font-weight:700; padding:12px 20px; border-radius:10px;">
            Ver / Verificar Certificado Digital
          </a>
        </p>
        <p style="margin:0; font-size:11px; color:#5A5850; text-align:center;">
          © 2026 CONTIGO INGENIERÍA DIGITAL 0110 C.A. · Todos los derechos reservados
        </p>
      </div>
    </div>
  `.trim();

  await dispatchResendEmail({
    apiKey: resendApiKey,
    from,
    toEmail: params.toEmail,
    subject: `Certificado Médico Vial Temporal activo · Código ${params.pickupCode}`,
    html,
  });
}

async function sendDeliveryEmail(params: {
  toEmail: string;
  holderFullName: string;
  holderCedula: string;
  city: string;
  address: string;
  whatsappNumber: string;
  amountVes: number;
}) {
  const resendApiKey = Deno.env.get("RESEND_API_KEY");
  if (!resendApiKey) {
    console.warn("RESEND_API_KEY not configured; skipping delivery email");
    return;
  }

  const from = Deno.env.get("RESEND_FROM") ?? DEFAULT_FROM_EMAIL;
  const formattedAmount = formatVes(params.amountVes);
  const html = `
    <div style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; background:#38A2D1; padding:24px;">
      <div style="max-width:540px; margin:0 auto; background:#F2ECCE; color:#121417; border:2px solid #121417; border-radius:16px; padding:24px;">
        <h2 style="margin:0 0 8px 0; font-size:20px;">¡Examen a domicilio confirmado (${escapeHtml(formattedAmount)})!</h2>
        <p style="margin:0 0 16px 0; line-height:1.5;">
          Hemos confirmado tu solicitud y pago del servicio de <strong>Examen Médico Vial a Domicilio</strong>.
          Nuestro equipo se comunicará contigo por WhatsApp para coordinar la visita y entrega de tu certificado físico.
        </p>
        <div style="background:#F7D969; border:2px solid #121417; border-radius:12px; padding:14px; margin:0 0 16px 0;">
          <strong>Titular:</strong> ${escapeHtml(params.holderFullName)}<br/>
          <strong>Cédula:</strong> ${escapeHtml(params.holderCedula)}<br/>
          <strong>Ciudad:</strong> ${escapeHtml(params.city)}<br/>
          <strong>Dirección:</strong> ${escapeHtml(params.address)}<br/>
          <strong>WhatsApp:</strong> ${escapeHtml(params.whatsappNumber)}<br/>
          <strong>Monto pagado:</strong> ${escapeHtml(formattedAmount)}
        </div>
        <p style="margin:0; font-size:11px; color:#5A5850; text-align:center;">
          © 2026 CONTIGO INGENIERÍA DIGITAL 0110 C.A. · Todos los derechos reservados
        </p>
      </div>
    </div>
  `.trim();

  await dispatchResendEmail({
    apiKey: resendApiKey,
    from,
    toEmail: params.toEmail,
    subject: `Examen Médico a Domicilio confirmado · ${formattedAmount}`,
    html,
  });
}

async function dispatchResendEmail(params: {
  apiKey: string;
  from: string;
  toEmail: string;
  subject: string;
  html: string;
}) {
  try {
    const resp = await fetch("https://api.resend.com/emails", {
      method: "POST",
      headers: {
        "Authorization": `Bearer ${params.apiKey}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        from: params.from,
        to: [params.toEmail],
        reply_to: DEFAULT_REPLY_TO,
        subject: params.subject,
        html: params.html,
      }),
    });
    if (!resp.ok) {
      console.error("Resend email failed:", resp.status, await resp.text());
    }
  } catch (err) {
    console.error("Resend email exception:", err);
  }
}

function formatDateEs(iso: string | null): string {
  if (!iso) return "";
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return iso;
  const dd = String(d.getUTCDate()).padStart(2, "0");
  const mm = String(d.getUTCMonth() + 1).padStart(2, "0");
  const yyyy = String(d.getUTCFullYear());
  return `${dd}/${mm}/${yyyy}`;
}

function escapeHtml(raw: string): string {
  return raw
    .replaceAll("&", "&amp;")
    .replaceAll("<", "&lt;")
    .replaceAll(">", "&gt;")
    .replaceAll("\"", "&quot;")
    .replaceAll("'", "&#39;");
}

function toScopedDto(
  row: {
    cert_id: string;
    status: string;
    holder_full_name?: string | null;
    holder_cedula?: string | null;
    certificate_grade?: number | null;
    issued_at: string | null;
    entitlement_expires_at: string | null;
    physical_claimed_at: string | null;
    office_address: string;
    pickup_instructions: string;
    pickup_code?: string | null;
    pass_token: string | null;
  },
  pickupCode: string | null,
) {
  return {
    cert_id: row.cert_id,
    status: row.status,
    holder_full_name: row.holder_full_name ?? "",
    holder_cedula: row.holder_cedula ?? "",
    certificate_grade: row.certificate_grade ?? 3,
    issued_at_epoch_ms: row.issued_at ? Date.parse(row.issued_at) : null,
    entitlement_expires_at_epoch_ms: row.entitlement_expires_at
      ? Date.parse(row.entitlement_expires_at)
      : null,
    physical_claimed_at_epoch_ms: row.physical_claimed_at
      ? Date.parse(row.physical_claimed_at)
      : null,
    office_address: row.office_address,
    pickup_instructions: row.pickup_instructions,
    pickup_code: row.status === "ACTIVE_TEMP" ? (pickupCode ?? row.pickup_code ?? null) : null,
    pass_token: row.pass_token,
  };
}
