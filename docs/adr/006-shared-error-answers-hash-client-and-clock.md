# ADR-006: The error answers, the hash client and the clock come from the kit

## Status
Accepted (0.7.0). Replaces decision 4 of [ADR-001](001-shared-service-kit-library.md).

## Context
ADR-001 left `GlobalExceptionHandler` in each service because it maps codes that are specific to that service.
Item 1.2 of the platform's action plan asked to check that again. Comparing the 36 services with comments
and imports set aside:

| Class | Copies | What changes in the code that runs |
|---|---|---|
| `BusinessException` | 36 | nothing |
| `ValidationExceptionHandler` | 36 | nothing |
| `ClockConfig` | 13 | nothing |
| `HashServiceAdapter`, `HashServicePort` | 34 | the service's own name, which is `micronaut.application.name` without `thinklab-` |
| `GlobalExceptionHandler` | 36 | the code-to-status `switch`, and the differences below |

Every `case` of all 36 `switch` blocks maps a code to the status the code already ends in: `ERR-DRR-00404` to 404,
`ERR-GTW-00429` to 429. No service has a code that ends in another status than the one it answers. The mapping was never
specific to a service; it was a convention written down 36 times. The rest had drifted:

- 15 services answer 400 to a date that cannot be read; the other 21 answered 500, as if the service had failed.
- 3 services add a member to the problem document: `violations` (asset registry, discovery) and `conflicts`
  (operation window).
- 2 services word the validation message differently ("The request payload failed").

## Decision
1. **`com.thinklab.kit.domain`** holds `BusinessException` and `HashServicePort`. They are plain Java (and Reactor, which
   the services' ports already use), so a domain layer that depends on them stays free of the framework.
2. **`com.thinklab.kit.web.GlobalExceptionHandler`** takes the status from the last three digits of the code. A code
   that does not end in an HTTP error status answers 409, which is what every `switch` had as its default.
3. A service adds members to a problem by declaring a **`ProblemExtension`** bean in its web adapter. It cannot replace
   the members the platform defines.
4. **`com.thinklab.kit.hash.HashServiceAdapter`** identifies the caller from `micronaut.application.name`.
5. **`com.thinklab.kit.time.ClockConfig`** provides the UTC `Clock`.
6. The handlers and the clock are `@Secondary`. A service that still has its own copy keeps using it, so adopting 0.7.0
   and deleting the copies are two separate steps and services can move one at a time.
7. A date that cannot be read answers 400 everywhere.
8. **What failed inside stays inside.** A 500 says that the service failed and nothing else; the class and the message of
   the exception, which can hold an address or a query, go only to the log, under the trace id of the request. In a 400,
   the message of an `IllegalArgumentException` is repeated only when ThinkLab's own code (`com.thinklab.*`) threw it. The
   JDK's and the libraries' messages carry the refused value or details of their own, so they become "A value is not in
   the format it must have."
9. **Every error answer carries `trace_id`**, the same one its log lines have, in the kit's handlers and in the 401 and 403 of
   `SecurityFilter`. With the cause out of the answer, it is what leads from a caller's report to the log.
10. A `ProblemExtension` that fails loses its members; the answer to the business rule stands.
11. An answer with no body from the Hash Token Registry is a failure. Before, it ended the use case without an error and
    without creating anything.

## Consequences
- A new service writes its exceptions with their codes and nothing else; a correction to the error answers is made once.
- The convention is now a rule: a code that ends in the wrong three digits answers the wrong status. Each service keeps
  a small test of the status of each of its exceptions.
- For the 21 services in the first point above, an unreadable date changes from 500 to 400. For the two in the last
  point, the validation message loses the word "payload".
- `debug_info`, which put the class and message of an unexpected failure in the 500 answers of all 36 services, is gone.
  No screen, smoke script or Postman suite of the platform read it. Whoever needs the cause looks for the request in the
  log.
- An id that is not a UUID no longer comes back with the text that was sent.
