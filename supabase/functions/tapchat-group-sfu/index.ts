import { createClient } from "@supabase/supabase-js";

const supabaseUrl = Deno.env.get("SUPABASE_URL") ?? "";
const anonKey = Deno.env.get("SUPABASE_ANON_KEY") ?? "";
const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
const sfuAppId = Deno.env.get("METERED_SFU_APP_ID") ?? "";
const sfuSecret = Deno.env.get("METERED_SFU_SECRET") ?? "";
const sfuBaseUrl = (Deno.env.get("METERED_SFU_URL") ?? "https://global.sfu.metered.ca").replace(/\/$/, "");

type JsonObject = Record<string, unknown>;
type SessionDescription = { type: "offer" | "answer"; sdp: string };

function respond(status: number, body: JsonObject) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "no-store",
      vary: "Authorization",
    },
  });
}

function isUuid(value: unknown): value is string {
  return typeof value === "string" && /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(value);
}

function isSessionDescription(value: unknown): value is SessionDescription {
  if (!value || typeof value !== "object") return false;
  const candidate = value as Record<string, unknown>;
  return (candidate.type === "offer" || candidate.type === "answer")
    && typeof candidate.sdp === "string"
    && candidate.sdp.length > 0
    && candidate.sdp.length <= 100_000;
}

async function meteredRequest(path: string, method: string, body?: JsonObject): Promise<{ ok: boolean; status: number; data: unknown }> {
  const response = await fetch(`${sfuBaseUrl}/api/sfu/${encodeURIComponent(sfuAppId)}${path}`, {
    signal: AbortSignal.timeout(10_000),
    method,
    headers: {
      authorization: `Bearer ${sfuSecret}`,
      "content-type": "application/json",
      accept: "application/json",
    },
    ...(body ? { body: JSON.stringify(body) } : {}),
  });
  let data: unknown = null;
  try {
    data = await response.json();
  } catch {
    data = null;
  }
  return { ok: response.ok, status: response.status, data };
}

function validSfuConfig(): boolean {
  if (!sfuAppId || !sfuSecret) return false;
  try {
    const parsed = new URL(sfuBaseUrl);
    return parsed.protocol === "https:" && parsed.hostname === "global.sfu.metered.ca"
      && parsed.username === "" && parsed.password === "";
  } catch {
    return false;
  }
}

Deno.serve(async (request) => {
  if (request.method !== "POST") return respond(405, { error: "method_not_allowed" });
  if (!supabaseUrl || !anonKey || !serviceRoleKey || !validSfuConfig()) {
    return respond(503, { error: "group_sfu_not_configured" });
  }

  const authorization = request.headers.get("authorization");
  if (!authorization?.startsWith("Bearer ")) return respond(401, { error: "unauthorized" });

  const userClient = createClient(supabaseUrl, anonKey, {
    global: { headers: { Authorization: authorization } },
    auth: { persistSession: false, autoRefreshToken: false, detectSessionInUrl: false },
  });
  const { data: userData, error: authError } = await userClient.auth.getUser();
  if (authError || !userData.user) return respond(401, { error: "unauthorized" });

  const declaredLength = Number(request.headers.get("content-length") ?? "0");
  if (Number.isFinite(declaredLength) && declaredLength > 128_000) {
    return respond(413, { error: "request_too_large" });
  }
  let body: JsonObject;
  try {
    const rawBody = await request.text();
    if (rawBody.length > 128_000) return respond(413, { error: "request_too_large" });
    const parsed: unknown = JSON.parse(rawBody);
    if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) {
      return respond(400, { error: "invalid_request" });
    }
    body = parsed as JsonObject;
  } catch {
    return respond(400, { error: "invalid_request" });
  }

  if (!isUuid(body.call_id) || !isUuid(body.device_id) || typeof body.action !== "string") {
    return respond(400, { error: "invalid_call_or_device" });
  }

  const admin = createClient(supabaseUrl, serviceRoleKey, {
    auth: { persistSession: false, autoRefreshToken: false, detectSessionInUrl: false },
  });

  const { data: call } = await admin.from("calls")
    .select("id,call_scope,status")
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

  const ownSession = async () => {
    if (typeof body.session_id !== "string" || body.session_id.length < 8 || body.session_id.length > 256) {
      return { data: null, error: respond(400, { error: "invalid_session_id" }) };
    }
    const { data } = await admin.from("call_sfu_sessions")
      .select("id,call_id,user_id,device_id,provider_session_id,session_state")
      .eq("call_id", body.call_id as string)
      .eq("user_id", userData.user!.id)
      .eq("device_id", body.device_id as string)
      .eq("provider_session_id", body.session_id)
      .eq("session_state", "active")
      .maybeSingle();
    return data
      ? { data, error: null }
      : { data: null, error: respond(403, { error: "owned_active_sfu_session_required" }) };
  };

  if (body.action === "create_session") {
    if (!isSessionDescription(body.session_description) || body.session_description.type !== "offer") {
      return respond(400, { error: "valid_sdp_offer_required" });
    }

    const { data: existing } = await admin.from("call_sfu_sessions")
      .select("id")
      .eq("call_id", body.call_id)
      .eq("user_id", userData.user.id)
      .eq("device_id", body.device_id)
      .eq("session_state", "active")
      .maybeSingle();
    if (existing) return respond(409, { error: "active_device_session_already_exists" });

    const metadata = JSON.stringify({
      product: "tapchat",
      call_id: body.call_id,
      user_id: userData.user.id,
      device_id: body.device_id,
    });
    const created = await meteredRequest("/session/new", "POST", {
      sessionDescription: body.session_description,
      metadata,
    });
    if (!created.ok || !created.data || typeof created.data !== "object") {
      return respond(502, { error: "sfu_session_creation_failed" });
    }
    const provider = created.data as Record<string, unknown>;
    const description = provider.sessionDescription;
    if (typeof provider.sessionId !== "string" || provider.sessionId.length < 8
      || provider.sessionId.length > 256 || !isSessionDescription(description)
      || description.type !== "answer") {
      return respond(502, { error: "invalid_sfu_session_response" });
    }

    const { error: insertError } = await admin.from("call_sfu_sessions").insert({
      call_id: body.call_id,
      user_id: userData.user.id,
      device_id: body.device_id,
      provider_session_id: provider.sessionId,
      session_state: "active",
    });
    if (insertError) {
      // Do not expose provider details or database errors to the caller.
      return respond(409, { error: "sfu_session_mapping_conflict" });
    }
    return respond(200, {
      session_id: provider.sessionId,
      session_description: description,
    });
  }

  if (body.action === "list_tracks") {
    const { data: sessions, error: sessionsError } = await admin.from("call_sfu_sessions")
      .select("provider_session_id,user_id,device_id")
      .eq("call_id", body.call_id)
      .eq("session_state", "active")
      .limit(32);
    if (sessionsError) return respond(503, { error: "sfu_session_lookup_failed" });

    const tracks: JsonObject[] = [];
    for (const session of sessions ?? []) {
      const result = await meteredRequest(
        `/session/${encodeURIComponent(session.provider_session_id)}/tracks`,
        "GET",
      );
      if (!result.ok || !Array.isArray(result.data)) continue;
      for (const item of result.data) {
        if (!item || typeof item !== "object") continue;
        const track = item as Record<string, unknown>;
        if (typeof track.trackId === "string" && typeof track.trackKind === "string") {
          tracks.push({
            session_id: session.provider_session_id,
            track_id: track.trackId,
            track_kind: track.trackKind,
            mid: typeof track.mid === "string" ? track.mid : null,
            owner_user_id: session.user_id,
            owner_device_id: session.device_id,
          });
        }
      }
    }
    return respond(200, { tracks });
  }

  const own = await ownSession();
  if (own.error) return own.error;
  const sessionId = own.data!.provider_session_id as string;

  if (body.action === "publish_track") {
    if (!isSessionDescription(body.session_description) || body.session_description.type !== "offer"
      || !Array.isArray(body.tracks) || body.tracks.length < 1 || body.tracks.length > 4) {
      return respond(400, { error: "invalid_publish_request" });
    }
    const validTracks = body.tracks.every((track) => {
      if (!track || typeof track !== "object") return false;
      const item = track as Record<string, unknown>;
      return typeof item.trackId === "string" && item.trackId.length <= 128
        && typeof item.mid === "string" && item.mid.length <= 16
        && (item.customTrackName === undefined
          || (typeof item.customTrackName === "string" && item.customTrackName.length <= 64));
    });
    if (!validTracks) return respond(400, { error: "invalid_publish_tracks" });
    const result = await meteredRequest(
      `/session/${encodeURIComponent(sessionId)}/track/publish`,
      "POST",
      { tracks: body.tracks, sessionDescription: body.session_description },
    );
    if (!result.ok) return respond(502, { error: "sfu_publish_failed" });
    return respond(200, { result: result.data });
  }

  if (body.action === "subscribe_track") {
    if (!Array.isArray(body.tracks) || body.tracks.length < 1 || body.tracks.length > 32) {
      return respond(400, { error: "invalid_subscribe_request" });
    }
    const { data: sessions } = await admin.from("call_sfu_sessions")
      .select("provider_session_id")
      .eq("call_id", body.call_id)
      .eq("session_state", "active");
    const allowedSessionIds = new Set((sessions ?? []).map((item) => item.provider_session_id));
    for (const track of body.tracks) {
      if (!track || typeof track !== "object") return respond(400, { error: "invalid_subscribe_track" });
      const item = track as Record<string, unknown>;
      if (typeof item.remoteSessionId !== "string" || typeof item.remoteTrackId !== "string"
        || !allowedSessionIds.has(item.remoteSessionId)) {
        return respond(403, { error: "cross_call_track_subscription_denied" });
      }
      const trackList = await meteredRequest(
        `/session/${encodeURIComponent(item.remoteSessionId)}/tracks`,
        "GET",
      );
      if (!trackList.ok || !Array.isArray(trackList.data)
        || !trackList.data.some((remote) => !!remote && typeof remote === "object"
          && (remote as Record<string, unknown>).trackId === item.remoteTrackId)) {
        return respond(403, { error: "remote_track_not_authorized" });
      }
    }
    const result = await meteredRequest(
      `/session/${encodeURIComponent(sessionId)}/track/subscribe`,
      "POST",
      { tracks: body.tracks },
    );
    if (!result.ok) return respond(502, { error: "sfu_subscribe_failed" });
    return respond(200, { result: result.data });
  }

  if (body.action === "renegotiate") {
    if (!isSessionDescription(body.session_description)) {
      return respond(400, { error: "valid_session_description_required" });
    }
    const result = await meteredRequest(
      `/session/${encodeURIComponent(sessionId)}/renegotiate`,
      "PUT",
      { sessionDescription: body.session_description },
    );
    if (!result.ok) return respond(502, { error: "sfu_renegotiation_failed" });
    return respond(200, { result: result.data });
  }

  return respond(400, { error: "unsupported_action" });
});
