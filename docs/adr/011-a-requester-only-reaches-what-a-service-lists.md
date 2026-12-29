# ADR-011: A requester only reaches what a service lists

## Status
Accepted (0.8.0).

## Context
`REQUESTER` is the role of someone who files a ticket and follows it. `Role` gave it the methods of an `OPERATOR`, and left
each service to refuse what is not theirs. A service that does not look at the role therefore treats a requester as an
operator, and every new service starts that way.

## Decision
1. A requester is refused (403, `ERR-AUTH-00403`) unless the service lists the route in
   `thinklab.security.requester-routes`, as a method and an Ant pattern of the path. The list is empty by default.
2. The rule is configuration, next to `public-paths`, and not an annotation on the routes: it can be read in one place,
   and the gateway, which has no controllers, can say it too (`* /**`, because each service decides).
3. A line that is not a method and a path stops the service at startup.
4. Public paths are not affected. Neither is the check each service makes on the resource itself: being allowed to read
   tickets is not being allowed to read someone else's.

## Consequences
- The safe answer is the one a service gives when nobody thought of it.
- A service the portal uses has to list its routes **in the same change** that adopts 0.8.0, or the portal stops working.
  The gateway does too.
