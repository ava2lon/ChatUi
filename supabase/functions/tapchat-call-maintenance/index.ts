const url = Deno.env.get("SUPABASE_URL") ?? "";
const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";

function respond(status: number, body: Record<string, unknown>) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" },
  });
}

function serviceHeaders(extra: Record<string, string> = {}) {
  return {
    apikey: serviceRoleKey,
    authorization: `Bearer ${serviceRoleKey}`,
    "content-type": "application/json",
    ...extra,
  };
}

async function rpc<T>(name: string, args: Record<string, unknown>): Promise<T> {
  const response = await fetch(`${url}/rest/v1/rpc/${name}`, {
    method: "POST",
    headers: serviceHeaders(),
    body: JSON.stringify(args),
  });
  if (!response.ok) throw new Error(`rpc_${name}_http_${response.status}`);
  return await response.json() as T;
}

Deno.serve(async (request) => {
  if (request.method !== "POST") return respond(405, { error: "method_not_allowed" });
  if (!url || !serviceRoleKey) return respond(503, { error: "maintenance_unavailable" });

  try {
    const secret = request.headers.get("x-tapchat-call-maintenance-secret");
    if (!secret || secret.length < 32 || secret.length > 256) {
      return respond(401, { error: "unauthorized" });
    }

    const authorized = await rpc<boolean>("verify_call_maintenance_cron_secret", { p_secret: secret });
    if (authorized !== true) return respond(401, { error: "unauthorized" });

    const jobs = await rpc<Array<{
      id: string;
      call_id: string;
      user_id: string;
      notification_type: string;
    }>>("claim_call_notifications_service", { p_limit: 25 });

    let sent = 0;
    let retried = 0;
    for (const job of jobs ?? []) {
      try {
        const query = new URLSearchParams({
          select: "id,initiated_by,conversation_id,call_type,status,invitation_expires_at",
          id: `eq.${job.call_id}`,
          limit: "1",
        });
        const callResponse = await fetch(`${url}/rest/v1/calls?${query}`, {
          headers: serviceHeaders(),
        });
        if (!callResponse.ok) throw new Error(`call_lookup_http_${callResponse.status}`);
        const calls = await callResponse.json() as Array<{
          id: string;
          initiated_by: string;
          call_type: string;
          status: string;
          invitation_expires_at: string | null;
        }>;
        const call = calls[0];

        if (!call || (job.notification_type === "missed_call" && call.status !== "missed")) {
          await rpc("complete_call_notification_service", { p_id: job.id });
          continue;
        }

        const expiresAt = job.notification_type === "missed_call"
          ? new Date(Date.now() + 60 * 60 * 1000).toISOString()
          : call.invitation_expires_at;

        const pushResponse = await fetch(`${url}/functions/v1/tapchat-call-push`, {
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

        if (pushResponse.ok) {
          await rpc("complete_call_notification_service", { p_id: job.id });
          sent++;
        } else {
          await rpc("retry_call_notification_service", {
            p_id: job.id,
            p_error: `push_http_${pushResponse.status}`,
          });
          retried++;
        }
      } catch (error) {
        console.error("tapchat-call-maintenance delivery failed", {
          job_id: job.id,
          error: error instanceof Error ? error.message : "unknown_error",
        });
        try {
          await rpc("retry_call_notification_service", {
            p_id: job.id,
            p_error: "maintenance_delivery_error",
          });
        } catch {
          console.error("tapchat-call-maintenance retry persistence failed", { job_id: job.id });
        }
        retried++;
      }
    }

    return respond(200, { claimed: jobs?.length ?? 0, sent, retried });
  } catch (error) {
    console.error("tapchat-call-maintenance failed", {
      error: error instanceof Error ? error.message : "unknown_error",
    });
    return respond(500, { error: "maintenance_failed" });
  }
});
