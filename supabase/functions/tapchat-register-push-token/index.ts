import { createClient } from "@supabase/supabase-js";

const url = Deno.env.get("SUPABASE_URL") ?? "";
const anonKey = Deno.env.get("SUPABASE_ANON_KEY") ?? "";
const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";

function respond(status: number, body: Record<string, unknown>) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", vary: "Authorization" },
  });
}

Deno.serve(async (request) => {
  if (request.method !== "POST") return respond(405, { error: "method_not_allowed" });
  if (!url || !anonKey || !serviceRoleKey) return respond(503, { error: "push_registration_unavailable" });
  const authorization = request.headers.get("authorization");
  if (!authorization?.startsWith("Bearer ")) return respond(401, { error: "unauthorized" });

  const userClient = createClient(url, anonKey, {
    global: { headers: { Authorization: authorization } },
    auth: { persistSession: false, autoRefreshToken: false, detectSessionInUrl: false },
  });
  const { data: userData, error: authError } = await userClient.auth.getUser();
  if (authError || !userData.user) return respond(401, { error: "unauthorized" });

  let body: Record<string, unknown>;
  try {
    const parsed: unknown = await request.json();
    if (typeof parsed !== "object" || parsed === null || Array.isArray(parsed)) throw new Error();
    body = parsed as Record<string, unknown>;
  } catch {
    return respond(400, { error: "invalid_request" });
  }
  const action = body.action;
  const deviceId = body.device_id;
  if (typeof deviceId !== "string" || !/^[0-9a-f-]{36}$/i.test(deviceId)) {
    return respond(400, { error: "invalid_device_id" });
  }

  const admin = createClient(url, serviceRoleKey, {
    auth: { persistSession: false, autoRefreshToken: false, detectSessionInUrl: false },
  });
  if (action === "register") {
    const token = body.fcm_token;
    if (typeof token !== "string" || token.length < 40 || token.length > 4096) {
      return respond(400, { error: "invalid_fcm_token" });
    }
    const { error: upsertError } = await admin.from("device_push_tokens").upsert({
      user_id: userData.user.id,
      device_id: deviceId,
      fcm_token: token,
      platform: "android",
      updated_at: new Date().toISOString(),
    }, { onConflict: "user_id,device_id" });
    if (upsertError) {
      console.error("tapchat-register-push-token upsert failed", { code: upsertError.code });
      return respond(500, { error: "push_token_registration_failed" });
    }
    const { error: staleDeleteError } = await admin.from("device_push_tokens")
      .delete()
      .eq("user_id", userData.user.id)
      .eq("device_id", deviceId)
      .neq("fcm_token", token);
    if (staleDeleteError) console.error("tapchat-register-push-token stale cleanup failed", { code: staleDeleteError.code });
    return respond(200, { registered: true });
  }

  if (action === "unregister") {
    const { error } = await admin.from("device_push_tokens")
      .delete()
      .eq("user_id", userData.user.id)
      .eq("device_id", deviceId);
    if (error) return respond(500, { error: "push_token_removal_failed" });
    return respond(200, { registered: false });
  }
  return respond(400, { error: "unsupported_action" });
});
