# STUN and TURN setup

## Production requirement
STUN discovers candidate addresses; it does not relay media. Direct peer connectivity is not guaranteed on carrier NAT, symmetric NAT, VPNs or restrictive firewalls. Production 1:1 calling requires TURN.

## Coturn
Deploy a dedicated Coturn service or managed TURN provider. Configure the TURN REST API shared-secret mechanism. The backend creates a short-lived username containing expiry and authenticated user ID, then derives the password with HMAC-SHA1 as required by Coturn's REST authentication scheme.

Edge Function secrets:
- `STUN_URLS`: comma-separated STUN URLs.
- `TURN_URLS`: comma-separated `turn:`/`turns:` URLs, including UDP/TCP/TLS endpoints.
- `TURN_SHARED_SECRET`: Coturn REST shared secret.

The current credential endpoint uses a 10-minute credential TTL. Keep the secret server-only. Expose UDP/TCP 3478 where supported and TURN/TLS on 5349 or 443 with a valid certificate. Restrict relay port ranges and monitor allocations, bandwidth, abuse and failure rates.

## Current state
No TURN provider, DNS, firewall or shared secret is configured. The endpoint returns an unavailable response when no STUN/TURN endpoint is configured. STUN-only connectivity is not a production acceptance substitute.
