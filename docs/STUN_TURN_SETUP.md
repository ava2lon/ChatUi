# STUN and TURN setup

## Production requirement
STUN discovers candidate addresses; it does not relay media. Direct peer connectivity is not guaranteed on carrier NAT, symmetric NAT, VPNs or restrictive firewalls. Production one-to-one calling requires TURN.

## Coturn target
Use a dedicated Coturn service near the Supabase project (currently eu-west-1). Configure the TURN REST API shared-secret mechanism. The backend creates a short-lived username containing expiry and authenticated user ID, then derives the password using the standard Coturn HMAC-SHA1 shared-secret scheme. Do not invent a custom credential format.

Required backend configuration (secret values are not committed):
- TURN_URLS: one or more turn:/turns: URIs, including UDP/TCP/TLS endpoints.
- TURN_SHARED_SECRET: Coturn REST shared secret.
- TURN_CREDENTIAL_TTL_SECONDS: bounded credential lifetime (default 900 seconds).

Expose UDP 3478 and TCP 3478 where supported; configure TURN/TLS on 5349 or 443 with a valid certificate. Restrict relay port ranges and monitor bandwidth, allocation failures and abuse. Return only short-lived credentials to authenticated call participants.

## Current state
No TURN provider, DNS, firewall or shared secret is configured. The Android client must report TURN unavailable rather than silently claiming production readiness. Public STUN-only connectivity is not an acceptance substitute.
