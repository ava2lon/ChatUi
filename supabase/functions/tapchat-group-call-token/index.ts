import { createClient } from "@supabase/supabase-js";
import { AccessToken } from "npm:livekit-server-sdk@2.13.3";

const url = Deno.env.get("SUPABASE_URL") ?? "";
const anonKey = Deno.env.get("SUPABASE_ANON_KEY") ?? "";
const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
const livekitUrl = Deno.env.get("LIVEKIT_URL") ?? "";
const livekitApiKey = Deno.env.get("LIVEKIT_API_KEY") ?? "";
const livekitApiSecret = Deno.env.get("LIVEKIT_API_SECRET") ?? "";

function respond(status: number, body: Record<string, unknown>) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", vary: "Authorization" },
  });
}

Deno.serve(async (request) => {
  if (request.method !== "POST") return respond(405, { error: "method_not_allowed" });
  if (!url || !anonKey || !serviceRoleKey) return respond(503, { error: "calling_unavailable" });
  if (!livekitUrl || !livekitApiKey || !livekitApiSecret) {
    return respond(503, { error: "group_call_infrastructure_not_configured" });
  }
  const authorization = request.headers.get("authorization");
  if (!authorization?.startsWith("Bearer ")) return respond(401, { error: "unauthorized" });
  const userClient = createClient(url, anonKey, {
    global: { headers: { Authorization: authorization } },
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
  const { data: call } = await admin.from("calls")
    .select("id,call_scope,status,invitation_expires_at")
    .eq("id", body.call_id)
    .eq("call_scope", "group")
    .in("status", ["ringing", "connecting", "connected", "reconnecting"])
    .maybeSingle();
  if (!call) return respond(404, { error: "active_group_call_not_found" });

  const { data: participant } = await admin.from("call_participants")
    .select("participant_status")
    .eq("call_id", body.call_id)
    .eq("user_id", userData.user.id)
    .in("participant_status", ["accepted", "joined"])
    .maybeSingle();
  if (!participant) return respond(403, { error: "accepted_group_participant_required" });

  const token = new AccessToken(livekitApiKey, livekitApiSecret, {
    identity: userData.user.id,
    ttl: "10m",
  });
  token.addGrant({ roomJoin: true, room: call.id, canPublish: true, canSubscribe: true });
  return respond(200, { url: livekitUrl, token: await token.toJwt(), expires_in_seconds: 600 });
});
