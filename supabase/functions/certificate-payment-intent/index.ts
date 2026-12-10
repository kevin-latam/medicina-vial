// Server-authoritative payment intent Edge Function (scaffold 5s simulation).
// Production swap: replace the 5s delay with a verified Stripe/MercadoPago webhook
// calling public.confirm_certificate with SUPABASE_SERVICE_ROLE_KEY.

import { createClient } from "https://esm.sh/@supabase/supabase-js@2.49.1";

const ALLOWED_ORIGINS = new Set([
  "https://medicina.lat",
  "https://www.medicina.lat",
  "http://localhost:8080",
  "http://127.0.0.1:8080",
]);

const PICKUP_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
const PICKUP_LENGTH = 6;
const SIMULATED_DELAY_MS = 5000;
const DEFAULT_TTL_DAYS = 30;
const PHYSICAL_PICKUP_DAYS = 20;
const MS_PER_DAY = 24 * 60 * 60 * 1000;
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
  const pickupSecret = Deno.env.get("PICKUP_HMAC_SECRET") ?? serviceRoleKey ?? "";
  const passSecret = Deno.env.get("PASS_SIGNING_SECRET") ?? serviceRoleKey ?? "";

  if (!supabaseUrl || !serviceRoleKey) {
    return jsonResponse({ error: "Server configuration incomplete" }, 500, origin);
  }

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

  let payload: {
    action?: string;
    cert_id?: string;
    payment_intent_id?: string;
    city?: string;
    address?: string;
    whatsapp_number?: string;
  };
  try {
    payload = await req.json();
  } catch {
    return jsonResponse({ error: "Invalid JSON body" }, 400, origin);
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
      origin,
    });
  }

  const certId = payload.cert_id?.trim();
  const paymentIntentId = payload.payment_intent_id?.trim();
  if (!certId || !paymentIntentId) {
    return jsonResponse({ error: "cert_id and payment_intent_id are required" }, 400, origin);
  }

  // Verify ownership before waiting/confirming.
  const { data: certRow, error: fetchError } = await admin
    .from("certificates")
    .select(
      "cert_id, status, buyer_user_id, payment_intent_id, holder_full_name, holder_cedula, issued_at, entitlement_expires_at, physical_claimed_at, office_address, pickup_instructions, pass_token",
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

  // Scaffold 5-second server-authoritative payment intent simulation.
  await new Promise((resolve) => setTimeout(resolve, SIMULATED_DELAY_MS));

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
      { error: confirmError?.message ?? "Could not confirm certificate payment" },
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
  const baseVes = await loadPriceVes(admin, "base", 1200);
  if (buyerEmail) {
    await sendCertificateEmail({
      toEmail: buyerEmail,
      holderFullName: updatedRow.holder_full_name ?? "",
      holderCedula: updatedRow.holder_cedula ?? "",
      pickupCode,
      passToken,
      amountVes: baseVes,
      expiresAtIso: updatedRow.entitlement_expires_at,
      officeAddress: updatedRow.office_address,
    });
  }

  // Return scoped DTO (no serial_num, no pickup_hash). pickup_code is shown once on issuance.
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
  origin: string | null;
}): Promise<Response> {
  if (!params.certId || !params.address || !params.whatsappNumber) {
    return jsonResponse({ error: "cert_id, address, and whatsapp_number are required" }, 400, params.origin);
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

  const deliveryVes = await loadPriceVes(params.admin, "delivery", 900);
  const payRef = `dom_${crypto.randomUUID().replaceAll("-", "")}`;

  const { data: saved, error: saveErr } = await params.admin
    .from("home_exam_deliveries")
    .upsert(
      {
        cert_id: params.certId,
        buyer_user_id: params.userId,
        holder_full_name: certRow.holder_full_name ?? "",
        holder_cedula: certRow.holder_cedula ?? "",
        city: params.city,
        address: params.address,
        whatsapp_number: params.whatsappNumber,
        fee_usd: 15,
        fee_ves: deliveryVes,
        paid: true,
        payment_reference: payRef,
        status: "SCHEDULED_PENDING",
        updated_at: new Date().toISOString(),
      },
      { onConflict: "cert_id" },
    )
    .select("delivery_id, cert_id, holder_full_name, holder_cedula, city, address, whatsapp_number, fee_usd, fee_ves, paid, status")
    .single();

  if (saveErr || !saved) {
    return jsonResponse({ error: saveErr?.message ?? "Failed to save home exam delivery" }, 500, params.origin);
  }

  if (params.buyerEmail) {
    await sendDeliveryEmail({
      toEmail: params.buyerEmail,
      holderFullName: saved.holder_full_name ?? "",
      holderCedula: saved.holder_cedula ?? "",
      city: saved.city,
      address: saved.address,
      whatsappNumber: saved.whatsapp_number,
      amountVes: Number(saved.fee_ves ?? deliveryVes),
    });
  }

  return jsonResponse(
    {
      delivery_id: saved.delivery_id,
      cert_id: saved.cert_id,
      holder_full_name: saved.holder_full_name ?? "",
      holder_cedula: saved.holder_cedula ?? "",
      city: saved.city,
      address: saved.address,
      whatsapp_number: saved.whatsapp_number,
      fee_usd: saved.fee_usd,
      fee_ves: Number(saved.fee_ves ?? deliveryVes),
      paid: saved.paid,
      status: saved.status,
    },
    200,
    params.origin,
  );
}

async function loadPriceVes(
  admin: ReturnType<typeof createClient>,
  code: "base" | "delivery",
  fallback: number,
): Promise<number> {
  const { data } = await admin
    .from("service_pricing")
    .select("amount_ves")
    .eq("code", code)
    .maybeSingle();
  const parsed = Number(data?.amount_ves);
  return Number.isFinite(parsed) && parsed > 0 ? parsed : fallback;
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
    .replaceAll("\"", "&quot;");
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