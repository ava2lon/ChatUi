import { createClient } from "npm:@supabase/supabase-js@2";

const url = Deno.env.get("SUPABASE_URL") ?? "";
const anonKey = Deno.env.get("SUPABASE_ANON_KEY") ?? "";
const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";

function respond(status: number, body: Record<string, unknown>): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "no-store",
    },
  });
}

Deno.serve(async (request: Request) => {
  if (request.method !== "POST") return respond(405, { error: "method_not_allowed" });
  if (Number(request.headers.get("content-length") ?? "0") > 1024) {
    return respond(413, { error: "request_too_large" });
  }
  if (!url || !anonKey || !serviceRoleKey) {
    return respond(503, { error: "phone_discovery_unavailable" });
  }

  const authorization = request.headers.get("authorization");
  if (!authorization?.startsWith("Bearer ")) return respond(401, { error: "unauthorized" });

  let body: unknown;
  try {
    body = await request.json();
  } catch {
    return respond(400, { error: "invalid_request" });
  }

  const phoneNumber =
    typeof body === "object" && body !== null && "phoneNumber" in body
      ? (body as { phoneNumber?: unknown }).phoneNumber
      : null;
  if (typeof phoneNumber !== "string" || !/^\+[1-9][0-9]{7,14}$/.test(phoneNumber)) {
    return respond(400, { error: "phone_number_must_be_e164" });
  }

  const userClient = createClient(url, anonKey, {
    global: { headers: { Authorization: authorization } },
    auth: { persistSession: false, autoRefreshToken: false, detectSessionInUrl: false },
  });
  const { data: userData, error: userError } = await userClient.auth.getUser();
  if (userError || !userData.user) return respond(401, { error: "unauthorized" });

  const trustedClient = createClient(url, serviceRoleKey, {
    auth: { persistSession: false, autoRefreshToken: false, detectSessionInUrl: false },
  });
  const { data, error } = await trustedClient.rpc("lookup_phone_discovery", {
    p_requester_id: userData.user.id,
    p_phone_e164: phoneNumber,
  });

  if (error) {
    // Never log phone numbers, bearer tokens or service-role credentials.
    console.error("tapchat-phone-discovery failed", { code: error.code });
    return respond(500, { error: "phone_discovery_failed" });
  }
  return respond(200, { profiles: data ?? [] });
});
