import { createClient, type SupabaseClient } from "@supabase/supabase-js";

const supabaseUrl = Deno.env.get("SUPABASE_URL") ?? "";
const anonKey = Deno.env.get("SUPABASE_ANON_KEY") ?? "";
const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
const MAX_BODY_BYTES = 8 * 1024;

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

async function readBody(request: Request): Promise<Record<string, unknown>> {
  const reader = request.body?.getReader();
  if (!reader) throw new Error("empty_body");
  const chunks: Uint8Array[] = [];
  let size = 0;
  while (true) {
    const { done, value } = await reader.read();
    if (done) break;
    size += value.byteLength;
    if (size > MAX_BODY_BYTES) {
      await reader.cancel();
      throw new RangeError("body_too_large");
    }
    chunks.push(value);
  }
  const bytes = new Uint8Array(size);
  let offset = 0;
  for (const chunk of chunks) {
    bytes.set(chunk, offset);
    offset += chunk.byteLength;
  }
  const parsed: unknown = JSON.parse(new TextDecoder().decode(bytes));
  if (typeof parsed !== "object" || parsed === null || Array.isArray(parsed)) {
    throw new Error("invalid_body");
  }
  return parsed as Record<string, unknown>;
}

function requiredString(value: unknown, name: string, max = 128): string {
  if (typeof value !== "string" || value.length === 0 || value.length > max) {
    throw new Error("invalid_" + name);
  }
  return value;
}

async function broadcast(
  admin: SupabaseClient,
  topic: string,
  event: string,
  payload: Record<string, unknown>,
): Promise<void> {
  const channel = admin.channel(topic, { config: { private: true } });
  try {
    const result = await channel.httpSend(event, payload);
    if (result !== "ok") throw new Error("realtime_delivery_failed");
  } finally {
    await admin.removeChannel(channel);
  }
}

Deno.serve(async (request: Request) => {
  if (request.method !== "POST") return respond(405, { error: "method_not_allowed" });
  if (!supabaseUrl || !anonKey || !serviceRoleKey) {
    return respond(503, { error: "calling_unavailable" });
  }
  const authHeader = request.headers.get("authorization");
  if (!authHeader?.startsWith("Bearer ")) return respond(401, { error: "unauthorized" });

  let body: Record<string, unknown>;
  try {
    body = await readBody(request);
  } catch (error) {
    return respond(error instanceof RangeError ? 413 : 400, {
      error: error instanceof RangeError ? "request_too_large" : "invalid_request",
    });
  }

  const userClient = createClient(supabaseUrl, anonKey, {
    global: { headers: { Authorization: authHeader } },
    auth: { persistSession: false, autoRefreshToken: false, detectSessionInUrl: false },
  });
  const { data: userResult, error: authError } = await userClient.auth.getUser();
  if (authError || !userResult.user) return respond(401, { error: "unauthorized" });

  const admin = createClient(supabaseUrl, serviceRoleKey, {
    auth: { persistSession: false, autoRefreshToken: false, detectSessionInUrl: false },
  });

  try {
    const action = requiredString(body.action, "action", 32);
    if (action === "start") {
      const conversationId = requiredString(body.conversation_id, "conversation_id", 36);
      const callType = requiredString(body.call_type, "call_type", 8);
      const idempotencyKey = requiredString(body.idempotency_key, "idempotency_key", 36);
      if (!/^[0-9a-f-]{36}$/i.test(conversationId) ||
          !/^[0-9a-f-]{36}$/i.test(idempotencyKey) ||
          !["voice", "video"].includes(callType)) {
        return respond(400, { error: "invalid_call_request" });
      }
      const invitees = body.invited_user_ids;
      if (invitees !== undefined && (!Array.isArray(invitees) ||
          invitees.length > 15 || invitees.some((id) => typeof id !== "string" || !/^[0-9a-f-]{36}$/i.test(id)))) {
        return respond(400, { error: "invalid_invitees" });
      }

      const { data: callId, error } = await userClient.rpc("create_call", {
        p_conversation_id: conversationId,
        p_call_type: callType,
        p_idempotency_key: idempotencyKey,
        p_invited_user_ids: Array.isArray(invitees) ? invitees : null,
      });
      if (error || !callId) {
        console.error("tapchat-call-control create failed", { code: error?.code });
        return respond(error?.code === "42501" ? 403 : 400, { error: "call_creation_failed" });
      }

      const [{ data: call }, { data: participants }] = await Promise.all([
        admin.from("calls").select("id,conversation_id,call_type,call_scope,initiated_by,status,invitation_expires_at").eq("id", callId).maybeSingle(),
        admin.from("call_participants").select("user_id,participant_status").eq("call_id", callId),
      ]);
      if (!call || !participants) return respond(500, { error: "call_state_unavailable" });

      const invitations = participants
        .filter((participant) => participant.user_id !== userResult.user.id &&
          ["invited", "ringing"].includes(participant.participant_status))
        .map((participant) => broadcast(admin, `user:${participant.user_id}:calls`, "call_invite", {
          call_id: call.id,
          caller_id: userResult.user.id,
          conversation_id: call.conversation_id,
          call_type: call.call_type,
          call_scope: call.call_scope,
          expires_at: call.invitation_expires_at,
        }));
      const deliveries = await Promise.allSettled(invitations);
      if (deliveries.some((delivery) => delivery.status === "rejected")) {
        console.error("tapchat-call-control invite broadcast failed", { call_id: call.id });
      }

      const recipientIds = participants
        .filter((participant) => participant.user_id !== userResult.user.id &&
          ["invited", "ringing"].includes(participant.participant_status))
        .map((participant) => participant.user_id);
      if (recipientIds.length > 0) {
        const pushResponse = await fetch(`${supabaseUrl}/functions/v1/tapchat-call-push`, {
          method: "POST",
          headers: {
            "content-type": "application/json",
            "x-internal-service-key": serviceRoleKey,
          },
          body: JSON.stringify({
            call_id: call.id,
            caller_id: userResult.user.id,
            call_type: call.call_type,
            expires_at: call.invitation_expires_at,
            recipient_user_ids: recipientIds,
          }),
        });
        if (!pushResponse.ok) {
          console.error("tapchat-call-control push dispatch unavailable", { call_id: call.id, status: pushResponse.status });
        }
      }
      return respond(200, { call_id: call.id, invitation_expires_at: call.invitation_expires_at });
    }

    const callId = requiredString(body.call_id, "call_id", 36);
    if (!/^[0-9a-f-]{36}$/i.test(callId)) return respond(400, { error: "invalid_call_id" });
    const eventKey = typeof body.event_key === "string" && /^[0-9a-f-]{36}$/i.test(body.event_key)
      ? body.event_key
      : crypto.randomUUID();

    if (["accept", "reject", "cancel", "end"].includes(action)) {
      const reason = typeof body.reason === "string" ? body.reason : null;
      const { error } = await userClient.rpc("transition_call", {
        p_call_id: callId,
        p_action: action,
        p_event_key: eventKey,
        p_reason: reason,
      });
      if (error) {
        console.error("tapchat-call-control transition failed", { code: error.code, action });
        return respond(error.code === "42501" ? 403 : 409, { error: "call_transition_rejected" });
      }
    } else if (action === "media_state") {
      if (typeof body.audio_enabled !== "boolean" || typeof body.video_enabled !== "boolean") {
        return respond(400, { error: "invalid_media_state" });
      }
      const { error } = await userClient.rpc("set_call_media_state", {
        p_call_id: callId,
        p_audio_enabled: body.audio_enabled,
        p_video_enabled: body.video_enabled,
        p_event_key: eventKey,
      });
      if (error) return respond(error.code === "42501" ? 403 : 409, { error: "media_state_rejected" });
    } else if (action === "connection_state") {
      const state = requiredString(body.connection_state, "connection_state", 16);
      if (!["connecting", "connected", "disconnected", "failed"].includes(state)) {
        return respond(400, { error: "invalid_connection_state" });
      }
      const { error } = await userClient.rpc("report_call_connection_state", {
        p_call_id: callId,
        p_connection_state: state,
        p_event_key: eventKey,
      });
      if (error) return respond(error.code === "42501" ? 403 : 409, { error: "connection_state_rejected" });
    } else {
      return respond(400, { error: "unsupported_action" });
    }

    const { data: call } = await admin.from("calls")
      .select("id,status,call_scope,ended_at,ended_reason")
      .eq("id", callId).maybeSingle();
    if (call) {
      await broadcast(admin, `call:${callId}`, "call_state", {
        call_id: call.id,
        status: call.status,
        ended_at: call.ended_at,
        ended_reason: call.ended_reason,
      });
    }
    return respond(200, { call_id: callId });
  } catch (error) {
    console.error("tapchat-call-control request failed", {
      reason: error instanceof Error ? error.message : "unknown",
    });
    return respond(400, { error: "invalid_request" });
  }
});
