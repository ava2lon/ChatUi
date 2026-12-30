import { createClient } from "@supabase/supabase-js";

const supabaseUrl = Deno.env.get("SUPABASE_URL") ?? "";
const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
const BUCKET = "chat-attachments";
const BATCH_SIZE = 25;
const MAX_BATCHES_PER_INVOCATION = 4;

type CleanupJob = {
  cleanup_id: string;
  bucket_id: string;
  object_path: string;
  attempt_count: number;
};

function response(status: number, payload: Record<string, unknown>): Response {
  return new Response(JSON.stringify(payload), {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "no-store",
    },
  });
}

function constantTimeEqual(left: string, right: string): boolean {
  const a = new TextEncoder().encode(left);
  const b = new TextEncoder().encode(right);
  let difference = a.length ^ b.length;
  const length = Math.max(a.length, b.length);
  for (let i = 0; i < length; i++) {
    difference |= (a[i] ?? 0) ^ (b[i] ?? 0);
  }
  return difference === 0;
}

function validObjectPath(path: string): boolean {
  if (!path || path.startsWith("/") || path.includes("\\") || path.includes("\0")) return false;
  const segments = path.split("/");
  return segments.length === 4 && segments.every((part) =>
    part.length > 0 && part !== "." && part !== ".."
  );
}

Deno.serve(async (request: Request) => {
  if (request.method !== "POST") {
    return response(405, { error: "method_not_allowed" });
  }
  if (!serviceRoleKey || !supabaseUrl) {
    console.error("tapchat-media-cleanup configuration missing");
    return response(503, { error: "cleanup_unavailable" });
  }

  const suppliedSecret = request.headers.get("x-tapchat-cleanup-secret") ?? "";
  if (!suppliedSecret) {
    return response(401, { error: "unauthorized" });
  }

  const admin = createClient(supabaseUrl, serviceRoleKey, {
    auth: {
      persistSession: false,
      autoRefreshToken: false,
      detectSessionInUrl: false,
    },
  });
  const { data: authorized, error: authorizationError } = await admin.rpc(
    "verify_media_cleanup_cron_secret",
    { p_secret: suppliedSecret },
  );
  if (authorizationError) {
    console.error("tapchat-media-cleanup authorization check failed", {
      code: authorizationError.code,
    });
    return response(503, { error: "cleanup_authorization_unavailable" });
  }
  if (authorized !== true) {
    return response(401, { error: "unauthorized" });
  }

  const { data: expiredReservations, error: expiryError } = await admin.rpc(
    "expire_media_upload_reservations_service",
    { p_limit: 100 },
  );
  if (expiryError) {
    console.error("tapchat-media-cleanup reservation expiry failed", { code: expiryError.code });
    return response(500, { error: "reservation_expiry_failed" });
  }

  let processed = 0;
  let deleted = 0;
  let deferred = 0;
  let claimed = 0;

  for (let batch = 0; batch < MAX_BATCHES_PER_INVOCATION; batch++) {
    const { data, error } = await admin.rpc("claim_media_object_cleanup_service", {
      p_limit: BATCH_SIZE,
    });
    if (error) {
      console.error("tapchat-media-cleanup claim failed", { code: error.code });
      return response(500, { error: "claim_failed", processed, deleted, deferred });
    }

    const jobs = (data ?? []) as CleanupJob[];
    claimed += jobs.length;
    if (jobs.length === 0) break;

    for (const job of jobs) {
      processed++;
      let storageError: string | null = null;

      if (job.bucket_id !== BUCKET || !validObjectPath(job.object_path)) {
        storageError = "invalid_cleanup_target";
      } else {
        const { error: removeError } = await admin.storage
          .from(BUCKET)
          .remove([job.object_path]);
        if (removeError) storageError = removeError.message.slice(0, 400);
      }

      // The database independently checks storage.objects. This safely treats a
      // previously deleted object as complete without trusting client-side 404s.
      const { data: completed, error: completeError } = await admin.rpc(
        "complete_media_object_cleanup_service",
        { p_cleanup_id: job.cleanup_id },
      );

      if (!completeError && completed === true) {
        deleted++;
        continue;
      }

      const reason = completeError?.message?.slice(0, 400) ??
        storageError ?? "object_still_exists_or_lease_expired";
      const { error: retryError } = await admin.rpc(
        "retry_media_object_cleanup_service",
        {
          p_cleanup_id: job.cleanup_id,
          p_error: reason,
        },
      );
      deferred++;

      if (retryError) {
        // The 10-minute lease expires and makes the job claimable again.
        console.error("tapchat-media-cleanup retry scheduling failed", {
          cleanupId: job.cleanup_id,
          code: retryError.code,
        });
      }
    }

    if (jobs.length < BATCH_SIZE) break;
  }

  return response(200, {
    ok: true,
    expiredReservations: expiredReservations ?? 0,
    claimed,
    processed,
    deleted,
    deferred,
    batchLimitReached: claimed === BATCH_SIZE * MAX_BATCHES_PER_INVOCATION,
  });
});
