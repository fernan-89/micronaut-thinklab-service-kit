# ADR-008: Only its own database takes a service down

## Status
Accepted (0.8.0).

## Context
`ExternalEndpointsHealthIndicator` answered `DOWN` when any `warmup.endpoints.*` did, and `/health/readiness` became a 503.
Nearly every service lists the Hash Token Registry there, so when it stopped the whole platform left the load balancer
together, reads included, though they never needed it. A restart loop of one service became an outage of all of them.

The health routes are public, and their answer had the IP, the host name and the operating system of the container. When
MongoDB was down, Micronaut's own indicator added the address of the database.

## Decision
1. A dependency that does not answer makes the service `DEGRADED`: Micronaut places it between `UP` and `DOWN`, and
   answers it with a 200. The details still say which dependency, and how it failed.
2. What needs the dependency answers 503 by itself ([ADR-007](007-one-error-format-and-503-for-a-dependency-that-is-down.md)):
   creating something waits for the registry, reading goes on.
3. The service's own database still takes it down: without it no request works.
4. The address, the host name and the system leave the answer; the start-up log has them. `DiscreetHealthAggregator` does
   the same for the reason of any failed check, whichever indicator wrote it.

## Consequences
- Whoever watches the platform reads the word, not only the HTTP status: a 200 may be a `DEGRADED`.
- A container is healthy to Docker without its dependencies. The order of start-up still holds, because the compose
  file waits for the registry itself.
- The Postman suite of the Hash Token Registry checked `resolvedIpAddress`; it changes when that service adopts 0.8.0.
