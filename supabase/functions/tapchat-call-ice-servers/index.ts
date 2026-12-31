import { createClient } from "@supabase/supabase-js";

const url = Deno.env.get("SUPABASE_URL") ?? "";
const anonKey = Deno.env.get("SUPABASE_ANON_KEY") ?? "";
const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
const meteredTurnUsername = Deno.env.get("METERED_TURN_USERNAME") ?? "";
const meteredTurnPassword = Deno.env.get("METERED_TURN_PASSWORD") ?? "";
// Metered documents standard.relay.metered.ca for free plans and global.relay.metered.ca for paid plans.
const meteredTurnHost = (Deno.env.get("METERED_TURN_HOST") ?? "standard.relay.metered.ca").trim();

const STUN_URL = "stun:stun.relay.metered.ca:80";
const TURN_URLS = [
  `turn:${meteredTurnHost}:80`,
  `turn:${meteredTurnHost}:80?transport=tcp`,
  `turn:${meteredTurnHost}:443`,
  `turns:${meteredTurnHost}:443?transport=tcp`,
];

function respond(status: number, body: Record<string, unknown>) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "no-store",
      vary: "Authorization",
    },
  });
}

Deno.serve(async (request) => {
  if (request.method !== "POST") return respond(405, { error: "method_not_allowed" });
  if (!url || !anonKey || !serviceRoleKey) {
    return respond(503, { error: "ice_configuration_unavailable" });
  }

  const auth = request.headers.get("authorization");
  if (!auth?.startsWith("Bearer ")) return respond(401, { error: "unauthorized" });

  const userClient = createClient(url, anonKey, {
    global: { headers: { Authorization: auth } },
    auth: { persistSession: false, autoRefreshToken: false, detectSessionInUrl: false },
  });
  const { data: userData, error: authError } = await userClient.auth.getUser();
  if (authError || !userData.user) return respond(401, { error: "unauthorized" });

  let body: { call_id?: unknown };
  try {
    body = await request.json();
  } catch {
    return respond(400, { error: "invalid_request" });
  }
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

  if (!meteredTurnUsername || !meteredTurnPassword) {
    return respond(503, { error: "turn_service_not_configured" });
  }
  if (!/^[a-z0-9.-]+$/i.test(meteredTurnHost) || meteredTurnHost.startsWith(".") || meteredTurnHost.endsWith(".")) {
    return respond(503, { error: "turn_service_configuration_invalid" });
  }

  // Metered issues credential-scoped username/password pairs from its TURN
  // dashboard. These are reused until their configured expiry; do not create
  // a new Metered credential during call setup.
  const iceServers = [
    { urls: STUN_URL },
    ...TURN_URLS.map((turnUrl) => ({
      urls: turnUrl,
      username: meteredTurnUsername,
      credential: meteredTurnPassword,
    })),
  ];

  return respond(200, { ice_servers: iceServers });
});
