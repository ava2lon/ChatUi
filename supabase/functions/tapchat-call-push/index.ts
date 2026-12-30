import { createClient } from "@supabase/supabase-js";

const url = Deno.env.get("SUPABASE_URL") ?? "";
const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
const firebaseProjectId = Deno.env.get("FIREBASE_PROJECT_ID") ?? "";
const firebaseClientEmail = Deno.env.get("FIREBASE_CLIENT_EMAIL") ?? "";
const firebasePrivateKey = (Deno.env.get("FIREBASE_PRIVATE_KEY") ?? "").replace(/\\n/g, "\n");
const encoder = new TextEncoder();

function respond(status: number, body: Record<string, unknown>) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" },
  });
}

function base64url(bytes: Uint8Array): string {
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}

function constantTimeEqual(a: string, b: string): boolean {
  if (!a || a.length !== b.length) return false;
  let difference = 0;
  for (let index = 0; index < a.length; index++) difference |= a.charCodeAt(index) ^ b.charCodeAt(index);
  return difference === 0;
}

async function googleAccessToken(): Promise<string> {
  const now = Math.floor(Date.now() / 1000);
  const header = base64url(encoder.encode(JSON.stringify({ alg: "RS256", typ: "JWT" })));
  const claims = base64url(encoder.encode(JSON.stringify({
    iss: firebaseClientEmail,
    scope: "https://www.googleapis.com/auth/firebase.messaging",
    aud: "https://oauth2.googleapis.com/token",
    iat: now,
    exp: now + 3600,
  })));
  const unsigned = `${header}.${claims}`;
  const pem = firebasePrivateKey.replace(/-----BEGIN PRIVATE KEY-----/g, "").replace(/-----END PRIVATE KEY-----/g, "").replace(/\s/g, "");
  const key = await crypto.subtle.importKey(
    "pkcs8",
    Uint8Array.from(atob(pem), (character) => character.charCodeAt(0)),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const signature = new Uint8Array(await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key, encoder.encode(unsigned)));
  const response = await fetch("https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion: `${unsigned}.${base64url(signature)}`,
    }),
  });
  const result = await response.json();
  if (!response.ok || typeof result.access_token !== "string") throw new Error("fcm_auth_failed");
  return result.access_token;
}

Deno.serve(async (request) => {
  if (request.method !== "POST") return respond(405, { error: "method_not_allowed" });
  if (!url || !serviceRoleKey) return respond(503, { error: "push_unavailable" });
  if (!constantTimeEqual(request.headers.get("x-internal-service-key") ?? "", serviceRoleKey)) {
    return respond(401, { error: "unauthorized" });
  }
  if (!firebaseProjectId || !firebaseClientEmail || !firebasePrivateKey) {
    return respond(503, { error: "fcm_not_configured" });
  }

  let body: Record<string, unknown>;
  try {
    const parsed: unknown = await request.json();
    if (typeof parsed !== "object" || parsed === null || Array.isArray(parsed)) throw new Error();
    body = parsed as Record<string, unknown>;
  } catch {
    return respond(400, { error: "invalid_request" });
  }

  const callId = body.call_id;
  const callerId = body.caller_id;
  const callType = body.call_type;
  const notificationType = body.notification_type ?? "incoming_call";
  const expiresAt = body.expires_at;
  const recipientIds = body.recipient_user_ids;
  if (typeof callId !== "string" || typeof callerId !== "string" ||
      !["voice", "video"].includes(String(callType)) ||
      !["incoming_call", "missed_call"].includes(String(notificationType)) ||
      typeof expiresAt !== "string" || !Array.isArray(recipientIds) ||
      recipientIds.length < 1 || recipientIds.length > 15 ||
      recipientIds.some((id) => typeof id !== "string")) {
    return respond(400, { error: "invalid_call_notification" });
  }

  const admin = createClient(url, serviceRoleKey, {
    auth: { persistSession: false, autoRefreshToken: false, detectSessionInUrl: false },
  });
  const { data: call } = await admin.from("calls")
    .select("id,initiated_by,conversation_id,call_type,status,invitation_expires_at")
    .eq("id", callId)
    .eq("initiated_by", callerId)
    .eq("call_type", callType)
    .eq("status", notificationType === "missed_call" ? "missed" : "ringing")
    .maybeSingle();
  if (!call || (notificationType === "incoming_call" && Date.parse(call.invitation_expires_at) <= Date.now())) {
    return respond(409, { error: "call_notification_expired" });
  }

  const { data: participants, error: participantError } = await admin.from("call_participants")
    .select("user_id")
    .eq("call_id", callId)
    .eq("participant_status", notificationType === "missed_call" ? "missed" : "ringing")
    .in("user_id", recipientIds);
  if (participantError || !participants?.length) return respond(403, { error: "no_active_invitees" });

  const userIds = [...new Set(participants.map((participant) => participant.user_id))];
  const { data: devices, error: tokenError } = await admin.from("device_push_tokens")
    .select("id,user_id,fcm_token")
    .in("user_id", userIds);
  if (tokenError) return respond(500, { error: "push_tokens_unavailable" });
  if (!devices?.length) return respond(200, { sent: 0, reason: "no_registered_devices" });

  try {
    const accessToken = await googleAccessToken();
    let sent = 0;
    let failed = 0;
    let removed = 0;
    for (const device of devices) {
      const response = await fetch(
        `https://fcm.googleapis.com/v1/projects/${encodeURIComponent(firebaseProjectId)}/messages:send`,
        {
          method: "POST",
          headers: { authorization: `Bearer ${accessToken}`, "content-type": "application/json" },
          body: JSON.stringify({
            message: {
              token: device.fcm_token,
              data: notificationType === "missed_call" ? {
                type: "tapchat_missed_call",
                call_id: callId,
                caller_id: callerId,
                conversation_id: call.conversation_id,
                call_type: callType,
              } : {
                type: "tapchat_call_invite",
                call_id: callId,
                caller_id: callerId,
                conversation_id: call.conversation_id,
                call_type: callType,
                expires_at: expiresAt,
              },
              android: {
                priority: notificationType === "missed_call" ? "normal" : "high",
                ttl: `${Math.max(1, Math.floor((Date.parse(expiresAt) - Date.now()) / 1000))}s`,
                collapse_key: `tapchat-call-${callId}`,
              },
            },
          }),
        },
      );
      if (response.ok) { sent++; continue; }
      failed++;
      const error = await response.json().catch(() => ({}));
      const details = error?.error?.details ?? [];
      const unregistered = error?.error?.status === "NOT_FOUND" ||
        details.some((detail: Record<string, unknown>) => detail?.errorCode === "UNREGISTERED");
      if (unregistered) {
        const deletion = await admin.from("device_push_tokens").delete().eq("id", device.id);
        if (!deletion.error) removed++;
      }
    }
    if (failed > 0) return respond(503, { sent, failed, removed_invalid_tokens: removed, error: "partial_push_delivery" });
    return respond(200, { sent, failed, removed_invalid_tokens: removed });
  } catch {
    console.error("tapchat-call-push delivery failed", { call_id: callId });
    return respond(503, { error: "push_delivery_failed" });
  }
});
