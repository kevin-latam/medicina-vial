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
const DEFAULT_TTL_MONTHS = 12;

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

  let payload: { cert_id?: string; payment_intent_id?: string };
  try {
    payload = await req.json();
  } catch {
    return jsonResponse({ error: "Invalid JSON body" }, 400, origin);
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
      "cert_id, status, buyer_user_id, payment_intent_id, issued_at, entitlement_expires_at, physical_claimed_at, office_address, pickup_instructions, pass_token",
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
  const expiresAtEpochMs = Date.now() + DEFAULT_TTL_MONTHS * 30 * 24 * 60 * 60 * 1000;
  const passPayload = `${certId}:${expiresAtEpochMs}`;
  const passSig = (await hmacSha256Hex(passSecret, passPayload)).slice(0, 32);
  const passToken = `v1.${passPayload}.${passSig}`;

  const { data: confirmed, error: confirmError } = await admin.rpc("confirm_certificate", {
    p_cert_id: certId,
    p_payment_intent_id: paymentIntentId,
    p_pickup_hash: pickupHash,
    p_pass_token: passToken,
    p_ttl_months: DEFAULT_TTL_MONTHS,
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
      "cert_id, status, issued_at, entitlement_expires_at, physical_claimed_at, office_address, pickup_instructions, pass_token",
    )
    .eq("cert_id", certId)
    .single();

  if (reloadError || !updatedRow) {
    return jsonResponse({ error: "Confirmed but failed to load scoped certificate" }, 500, origin);
  }

  // Return scoped DTO (no serial_num, no pickup_hash). pickup_code is shown once on issuance.
  return jsonResponse(toScopedDto(updatedRow, pickupCode), 200, origin);
});

function toScopedDto(
  row: {
    cert_id: string;
    status: string;
    issued_at: string | null;
    entitlement_expires_at: string | null;
    physical_claimed_at: string | null;
    office_address: string;
    pickup_instructions: string;
    pass_token: string | null;
  },
  pickupCode: string | null,
) {
  return {
    cert_id: row.cert_id,
    status: row.status,
    issued_at_epoch_ms: row.issued_at ? Date.parse(row.issued_at) : null,
    entitlement_expires_at_epoch_ms: row.entitlement_expires_at
      ? Date.parse(row.entitlement_expires_at)
      : null,
    physical_claimed_at_epoch_ms: row.physical_claimed_at
      ? Date.parse(row.physical_claimed_at)
      : null,
    office_address: row.office_address,
    pickup_instructions: row.pickup_instructions,
    pickup_code: row.status === "ACTIVE_TEMP" ? pickupCode : null,
    pass_token: row.pass_token,
  };
}