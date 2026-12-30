import { createClient } from "@supabase/supabase-js";

const url = Deno.env.get("SUPABASE_URL") ?? "";
const anonKey = Deno.env.get("SUPABASE_ANON_KEY") ?? "";
const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
const turnSecret = Deno.env.get("TURN_SHARED_SECRET") ?? "";
const turnUrls = (Deno.env.get("TURN_URLS") ?? "").split(",").map((v) => v.trim()).filter(Boolean);
const stunUrls = (Deno.env.get("STUN_URLS") ?? "").split(",").map((v) => v.trim()).filter(Boolean);
const TURN_TTL_SECONDS = 10 * 60;

function respond(status: number, body: Record<string, unknown>) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", vary: "Authorization" },
  });
}

function base64(bytes: Uint8Array): string {
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary);
}

Deno.serve(async (request) => {
  if (request.method !== "POST") return respond(405, { error: "method_not_allowed" });
  if (!url || !anonKey || !serviceRoleKey) return respond(503, { error: "ice_configuration_unavailable" });
  const auth = request.headers.get("authorization");
  if (!auth?.startsWith("Bearer ")) return respond(401, { error: "unauthorized" });

  const userClient = createClient(url, anonKey, {
    global: { headers: { Authorization: auth } },
    auth: { persistSession: false, autoRefreshToken: false, detectSessionInUrl: false },
  });
  const { data: userData, error: authError } = await userClient.auth.getUser();
  if (authError || !userData.user) return respond(401, { error: "unauthorized" });

  let body: { call_id?: unknown };
  try { body = await request.json(); } catch { return respond(400, { error: "invalid_request" }); }
  if (typeof body.call_id !== "string" || !/^[0-9a-f-]{36}$/i.test(body.call_id)) {
    return respond(400, { error: "invalid_call_id" });
  }

  const admin = createClient(url, serviceRoleKey, {
    auth: { persistSession: false, autoRefreshToken: false, detectSessionInUrl: false },
  });
  const { data: participant } = await admin.from("call_participants")
    .select("call_id,user_id,participant_status,calls!inner(status)")
    .eq("call_id", body.call_id)
    .eq("user_id", userData.user.id)
    .in("participant_status", ["ringing", "accepted", "joined"])
    .in("calls.status", ["ringing", "connecting", "connected", "reconnecting"])
    .maybeSingle();
  if (!participant) return respond(403, { error: "active_call_participant_required" });

  if (!turnUrls.length || !turnSecret) {
    return respond(503, { error: "turn_service_not_configured" });
  }

  const iceServers: Record<string, unknown>[] = [];
  if (stunUrls.length) iceServers.push({ urls: stunUrls });
  if (turnUrls.length && turnSecret) {
    const expiresAt = Math.floor(Date.now() / 1000) + TURN_TTL_SECONDS;
    const username = `${expiresAt}:${userData.user.id}`;
    const key = await crypto.subtle.importKey(
      "raw", new TextEncoder().encode(turnSecret), { name: "HMAC", hash: "SHA-1" }, false, ["sign"],
    );
    const digest = new Uint8Array(await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(username)));
    iceServers.push({ urls: turnUrls, username, credential: base64(digest) });
  }
  if (!iceServers.length) return respond(503, { error: "no_ice_servers_configured" });
  return respond(200, { ice_servers: iceServers, expires_in_seconds: TURN_TTL_SECONDS });
});
