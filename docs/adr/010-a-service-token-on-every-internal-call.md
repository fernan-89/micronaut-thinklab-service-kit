# ADR-010: A service token on every internal call

## Status
Accepted (0.8.0). Extends [ADR-002](002-asymmetric-tokens-refresh-and-revocation.md).

## Context
With security on, every service refuses a call without a valid token. The kit attached one only to the calls to the Hash
Token Registry: the other calls between services (alerting to incident, change to approval, discovery to asset registry…)
went out without a token and came back 401. Security is off in the local platform, so nothing showed it.

Forwarding the token of the person was the alternative. It does not work for the calls nobody is behind: alerting raises
an incident, and the ticketing synchronisation writes to three services, on a timer.

## Decision
1. The calling service presents its own `SERVICE` token on every internal call. The person, when there is one, still
   travels in `X-Executor`, and the tenant in `X-Tenant-Id`.
2. The authorisation of the person happens in the service that received them, before it calls another one.
3. The filter names the clients one by one. A filter on every client would hand the platform's token to a webhook or to a
   ticketing provider.
4. An authentication service that is down is a 503 to the caller; one that refuses the credentials is a 500, because the
   configuration of this service is what has to change.

## Consequences
- A service that calls another needs `thinklab.security.client-id`, `client-secret` and `token-url`, and the authentication
  service has to know its client id.
- A new client between services needs its name added here, or it goes out without a token and is refused.
- A service that calls another by address, without a named client, has to ask `ServiceTokenProvider` for the token itself.
