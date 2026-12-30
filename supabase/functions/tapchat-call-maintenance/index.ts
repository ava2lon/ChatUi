import { createClient } from "@supabase/supabase-js";

const url = Deno.env.get("SUPABASE_URL") ?? "";
const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";

function respond(status: number, body: Record<string, unknown>) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" },
  });
}

Deno.serve(async (request) => {
  if (request.method !== "POST") return respond(405, { error: "method_not_allowed" });
  if (!url || !serviceRoleKey) return respond(503, { error: "maintenance_unavailable" });
  const secret = request.headers.get("x-tapchat-call-maintenance-secret");
  if (!secret || secret.length < 32 || secret.length > 256) return respond(401, { error: "unauthorized" });

  const admin = createClient(url, serviceRoleKey, {
    auth: { persistSession: false, autoRefreshToken: false, detectSessionInUrl: false },
  });
  const { data: authorized, error: authError } = await admin.rpc("verify_call_maintenance_cron_secret", {
    p_secret: secret,
  });
  if (authError || authorized !== true) return respond(401, { error: "unauthorized" });

  const { data: jobs, error: claimError } = await admin.rpc("claim_call_notifications_service", { p_limit: 25 });
  if (claimError) {
    console.error("tapchat-call-maintenance claim failed", { code: claimError.code });
    return respond(500, { error: "claim_failed" });
  }

  let sent = 0;
  let retried = 0;
  for (const job of jobs ?? []) {
    try {
      const { data: call } = await admin.from("calls")
        .select("id,initiated_by,conversation_id,call_type,status,invitation_expires_at")
        .eq("id", job.call_id)
        .maybeSingle();
      if (!call || (job.notification_type === "missed_call" && call.status !== "missed")) {
        await admin.rpc("complete_call_notification_service", { p_id: job.id });
        continue;
      }
      const expiresAt = job.notification_type === "missed_call"
        ? new Date(Date.now() + 60 * 60 * 1000).toISOString()
        : call.invitation_expires_at;
      const response = await fetch(`${url}/functions/v1/tapchat-call-push`, {
        method: "POST",
        headers: {
          "content-type": "application/json",
          "x-internal-service-key": serviceRoleKey,
        },
        body: JSON.stringify({
          notification_type: job.notification_type,
          call_id: call.id,
          caller_id: call.initiated_by,
          call_type: call.call_type,
          expires_at: expiresAt,
          recipient_user_ids: [job.user_id],
        }),
      });
      if (response.ok) {
        await admin.rpc("complete_call_notification_service", { p_id: job.id });
        sent++;
      } else {
        await admin.rpc("retry_call_notification_service", {
          p_id: job.id,
          p_error: `push_http_${response.status}`,
        });
        retried++;
      }
    } catch {
      await admin.rpc("retry_call_notification_service", {
        p_id: job.id,
        p_error: "maintenance_delivery_error",
      });
      retried++;
    }
  }
  return respond(200, { claimed: jobs?.length ?? 0, sent, retried });
});
