# ADR-007: One error format, and a 503 for a dependency that is down

## Status
Accepted (0.8.0). Completes [ADR-006](006-shared-error-answers-hash-client-and-clock.md).

## Context
ADR-006 gave every exception a service lets out the platform's problem document. Two kinds of error still escaped it:

- **What Micronaut answers by itself.** A route that does not exist, a method or a media type the route does not take, a
  body that is not JSON, a missing header, an id that is not a UUID. They never reach `GlobalExceptionHandler`: they came
  out in Micronaut's own envelope, with no `error_code` and no `trace_id`, and the web app could only show "Bad Request".
  For a value that cannot be converted, that envelope also repeated what was sent.
- **A dependency that is down.** When the Hash Token Registry or MongoDB did not answer, the caller got a 500, as if the
  service had a defect. For the same situation other services answered 502 or 503, each with a code of its own.

## Decision
1. `ProblemErrorResponseProcessor` replaces the bean that writes Micronaut's envelope. Every built-in handler ends in it,
   so one class covers them all. The code is `ERR-VALIDATION-00400` for a 400 (the same as bean validation: to the caller
   it is the same kind of mistake), `ERR-INTERNAL-00500` for a 500 and `ERR-HTTP-00<status>` for the rest.
2. The detail says what is missing or cannot be read **by name**, and never repeats the value.
3. `DependencyUnavailableException` (`ERR-DEPENDENCY-00503`) is the one way to say that something this service needs does
   not answer. The answer is a 503 with `Retry-After: 5`. The cause goes only to the log, with the stack trace.
4. `DependencyFailures.translate` tells "down" from "refused": no connection, no answer in time, a 5xx and a 429 are the
   first; any other 4xx is an answer, and what it means is for the calling service to say.
5. The hash client uses it. A registry that refuses what the kit sent stays a 500: that is a defect of ours.
6. A MongoDB that times out or drops the connection is a dependency that is down. Any other `MongoException` stays a 500.
7. The 401 and 403 of `SecurityFilter` are written by the same `ProblemDocument`, so they gain `instance`.
8. `RequestTrace` decides the trace id of a request, once. Micronaut writes the answer to a route that does not exist
   before it runs the filters, so `TraceIdFilter` could not be the one to decide it.

## Consequences
- Every error answer of every service has the same eight members. The web app shows the detail with no change.
- The shape of the framework's errors changes for API callers (`message` and `_embedded.errors` are gone). No screen,
  smoke script or Postman suite of the platform read them.
- Creating something while the Hash Token Registry is down answers 503 instead of 500.
- A service that has a 502 or 503 of its own for a dependency can drop it when it adopts 0.8.0.
