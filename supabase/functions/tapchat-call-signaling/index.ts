import { createClient, type SupabaseClient } from "@supabase/supabase-js";

const url = Deno.env.get("SUPABASE_URL") ?? "";
const anonKey = Deno.env.get("SUPABASE_ANON_KEY") ?? "";
const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
const MAX_BODY_BYTES = 160 * 1024;
const MAX_SDP_CHARS = 128_000;
const MAX_CANDIDATE_CHARS = 4_096;

function respond(status: number, body: Record<string, unknown>) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", vary: "Authorization" },
  });
}

async function readBody(request: Request): Promise<Record<string, unknown>> {
  const reader = request.body?.getReader();
  if (!reader) throw new Error("empty_body");
  const chunks: Uint8Array[] = [];
  let size = 0;
  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    size += value.byteLength;
    if (size > MAX_BODY_BYTES) { await reader.cancel(); throw new RangeError("too_large"); }
    chunks.push(value);
  }
  const bytes = new Uint8Array(size);
  let offset = 0;
  for (const chunk of chunks) { bytes.set(chunk, offset); offset += chunk.byteLength; }
  const value: unknown = JSON.parse(new TextDecoder().decode(bytes));
  if (typeof value !== "object" || value === null || Array.isArray(value)) throw new Error("invalid_body");
  return value as Record<string, unknown>;
}

async function broadcast(admin: SupabaseClient<any, any, any, any, any>, topic: string, event: string, payload: Record<string, unknown>) {
  const channel = admin.channel(topic, { config: { private: true } });
  try {
    const result = await channel.httpSend(event, payload);
    if (!result.success) throw new Error("broadcast_failed");
  } finally {
    await admin.removeChannel(channel);
  }
}

Deno.serve(async (request) => {
  if (request.method !== "POST") return respond(405, { error: "method_not_allowed" });
  if (!url || !anonKey || !serviceRoleKey) return respond(503, { error: "signaling_unavailable" });
  const authorization = request.headers.get("authorization");
  if (!authorization?.startsWith("Bearer ")) return respond(401, { error: "unauthorized" });

  let body: Record<string, unknown>;
  try { body = await readBody(request); }
  catch (error) { return respond(error instanceof RangeError ? 413 : 400, { error: "invalid_request" }); }

  const userClient = createClient(url, anonKey, {
    global: { headers: { Authorization: authorization } },
    auth: { persistSession: false, autoRefreshToken: false, detectSessionInUrl: false },
  });
  const { data: userData, error: authError } = await userClient.auth.getUser();
  if (authError || !userData.user) return respond(401, { error: "unauthorized" });

  const callId = body.call_id;
  const eventId = body.event_id;
  const deviceId = body.device_id;
  const type = body.type;
  const protocolVersion = body.protocol_version;
  if (typeof callId !== "string" || !/^[0-9a-f-]{36}$/i.test(callId) ||
      typeof eventId !== "string" || !/^[0-9a-f-]{36}$/i.test(eventId) ||
      typeof deviceId !== "string" || !/^[0-9a-f-]{36}$/i.test(deviceId) ||
      typeof type !== "string" || !["sdp_offer", "sdp_answer", "ice_candidate", "ice_restart"].includes(type) ||
      protocolVersion !== 1) {
    return respond(400, { error: "invalid_signal_envelope" });
  }
  const sdp = body.sdp;
  const candidate = body.candidate;
  if (sdp !== undefined && (typeof sdp !== "string" || sdp.length > MAX_SDP_CHARS)) {
    return respond(413, { error: "invalid_sdp" });
  }
  if (candidate !== undefined && (typeof candidate !== "string" || candidate.length > MAX_CANDIDATE_CHARS)) {
    return respond(413, { error: "invalid_candidate" });
  }
  if (["sdp_offer", "sdp_answer", "ice_restart"].includes(type) && (typeof sdp !== "string" || !sdp.length)) {
    return respond(400, { error: "sdp_required" });
  }
  if (type === "ice_candidate" && (typeof candidate !== "string" || !candidate.length)) {
    return respond(400, { error: "candidate_required" });
  }
  if (body.protocol_version !== undefined && body.protocol_version !== 1) {
    return respond(400, { error: "unsupported_protocol_version" });
  }
  if (body.sdp_mid !== undefined && (typeof body.sdp_mid !== "string" || body.sdp_mid.length > 256)) {
    return respond(400, { error: "invalid_sdp_mid" });
  }
  if (body.sdp_mline_index !== undefined &&
      (!Number.isInteger(body.sdp_mline_index) || (body.sdp_mline_index as number) < 0 || (body.sdp_mline_index as number) > 64)) {
    return respond(400, { error: "invalid_sdp_mline_index" });
  }

  const admin = createClient(url, serviceRoleKey, {
    auth: { persistSession: false, autoRefreshToken: false, detectSessionInUrl: false },
  });
  const { data: sequence, error: authorizeError } = await admin.rpc("authorize_call_signal_service", {
    p_call_id: callId,
    p_event_id: eventId,
    p_user_id: userData.user.id,
    p_device_id: deviceId,
    p_event_type: type,
  });
  if (authorizeError || typeof sequence !== "number") {
    console.error("tapchat-call-signaling authorization rejected", { code: authorizeError?.code });
    return respond(authorizeError?.code === "42501" ? 403 : 409, { error: "signal_rejected" });
  }

  const payload: Record<string, unknown> = {
    call_id: callId,
    event_id: eventId,
    actor_id: userData.user.id,
    device_id: deviceId,
    sequence,
    protocol_version: 1,
    type,
  };
  for (const key of ["sdp", "candidate", "sdp_mid", "sdp_mline_index"]) {
    if (body[key] !== undefined) payload[key] = body[key];
  }

  try {
    await broadcast(admin, `call:${callId}`, "signal", payload);
  } catch {
    console.error("tapchat-call-signaling broadcast failed", { call_id: callId, event_id: eventId });
    return respond(503, { error: "signal_delivery_failed" });
  }
  return respond(200, { event_id: eventId, sequence });
});
