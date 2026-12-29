import { createClient } from "npm:@supabase/supabase-js@2";

const url = Deno.env.get("SUPABASE_URL") ?? "";
const anonKey = Deno.env.get("SUPABASE_ANON_KEY") ?? "";
const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
const MAX_BODY_BYTES = 1024;

function respond(status: number, body: Record<string, unknown>): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "no-store",
      "vary": "Authorization",
    },
  });
}

async function readLimitedBody(request: Request): Promise<string> {
  const reader = request.body?.getReader();
  if (!reader) throw new Error("empty_body");
  const chunks: Uint8Array[] = [];
  let total = 0;
  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    total += value.byteLength;
    if (total > MAX_BODY_BYTES) {
      await reader.cancel();
      throw new RangeError("body_too_large");
    }
    chunks.push(value);
  }
  const merged = new Uint8Array(total);
  let offset = 0;
  for (const chunk of chunks) {
    merged.set(chunk, offset);
    offset += chunk.byteLength;
  }
  return new TextDecoder().decode(merged);
}

Deno.serve(async (request: Request) => {
  if (request.method !== "POST") return respond(405, { error: "method_not_allowed" });
  const declaredLength = Number(request.headers.get("content-length") ?? "0");
  if (Number.isFinite(declaredLength) && declaredLength > MAX_BODY_BYTES) {
    return respond(413, { error: "request_too_large" });
  }
  if (!url || !anonKey || !serviceRoleKey) {
    return respond(503, { error: "phone_discovery_unavailable" });
  }

  const authorization = request.headers.get("authorization");
  if (!authorization?.startsWith("Bearer ")) return respond(401, { error: "unauthorized" });

  let body: unknown;
  try {
    body = JSON.parse(await readLimitedBody(request));
  } catch (error) {
    if (error instanceof RangeError) return respond(413, { error: "request_too_large" });
    return respond(400, { error: "invalid_request" });
  }

  const phoneNumber =
    typeof body === "object" && body !== null && "phoneNumber" in body
      ? (body as { phoneNumber?: unknown }).phoneNumber
      : null;
  if (typeof phoneNumber !== "string" || !/^\\+[1-9][0-9]{7,14}$/.test(phoneNumber)) {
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
    if (error.code === "P0001") return respond(429, { error: "rate_limited" });
    if (error.code === "22023") return respond(400, { error: "phone_discovery_not_available" });
    if (error.code === "28000") return respond(401, { error: "unauthorized" });
    return respond(500, { error: "phone_discovery_failed" });
  }
  return respond(200, { profiles: data ?? [] });
});
