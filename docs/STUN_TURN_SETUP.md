# STUN and TURN setup

## Provider: Metered TURN

TapChat uses Metered TURN Server credentials created in **Dashboard → TURN Server → Credentials**.

Create a TURN credential in the Metered dashboard, then store its values as Supabase Edge Function secrets:

- `METERED_TURN_USERNAME`: the TURN credential username.
- `METERED_TURN_PASSWORD`: the TURN credential password.
- `METERED_TURN_HOST` (optional): Metered relay hostname. Defaults to `standard.relay.metered.ca` for compatibility with Metered free plans. Use `global.relay.metered.ca` only when the Metered subscription supports the global endpoint.

Do not use the Metered account login email/password here. Do not put either TURN value in Android resources, BuildConfig, source control, logs, or client-side configuration. The authenticated `tapchat-call-ice-servers` Edge Function returns the ICE server configuration only after verifying that the caller is an active participant in the requested call.

The function returns the Metered STUN endpoint and the selected TURN hostname on UDP/TCP/TLS ports. The default free-plan-compatible hostname is `standard.relay.metered.ca`; paid plans can set `METERED_TURN_HOST=global.relay.metered.ca` for automatic geo-routing. The endpoint set is:

- `stun:stun.relay.metered.ca:80`
- `turn:<selected-host>:80`
- `turn:<selected-host>:80?transport=tcp`
- `turn:<selected-host>:443`
- `turns:<selected-host>:443?transport=tcp`

The Metered TURN username/password are used as the TURN ICE server `username` and `credential` fields. The function sends `Cache-Control: no-store` and does not log or persist these values.

## Credential lifecycle

Metered credentials have an expiry configured in the Metered dashboard. Expiry is a hard cutoff and can interrupt active calls. Check the credential's expiry before production use. For recurring production use, Metered recommends creating credentials with a 48-hour lifetime and rotating every 24 hours, keeping the previous credential active through its natural expiry. Do not create a new credential per call; Metered credentials may take up to two minutes to propagate.

The current TapChat integration uses a manually provisioned credential and does **not** automate rotation or expose credential expiry metadata to Android. Before the configured credential expires, update the two Supabase secrets with a replacement credential. For zero-interruption rotation, implement a backend-managed overlap strategy before enabling automatic expiry.

## Production verification

A configured secret is not proof that TURN relay works. Validate on physical devices and restrictive networks:

1. Confirm the ICE endpoint returns an ICE server list to an authenticated active participant.
2. Confirm unauthenticated callers receive HTTP 401 and non-participants receive HTTP 403.
3. Confirm missing Metered secrets return HTTP 503 without leaking configuration.
4. Run a call with relay-only ICE policy and verify that a relay candidate is gathered and selected.
5. Test UDP and TCP/TLS fallback, mobile carrier NAT, Wi-Fi, VPN, and network handoff.
6. Monitor Metered usage and credential expiry.

Do not mark production calling as accepted until relay-only connectivity and actual audio/video are verified on physical devices.

## Legacy Coturn configuration

The previous Coturn REST shared-secret implementation has been replaced. `TURN_URLS`, `TURN_SHARED_SECRET`, and `STUN_URLS` are no longer read by this function.
