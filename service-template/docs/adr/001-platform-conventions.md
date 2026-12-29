# ADR 001: The conventions of the platform

## Status
Accepted

## Context
This service was generated from the template of the service kit. It follows what the other services of the platform follow.

## Decision
1. **Hexagonal, reactive.** `domain` is plain Java and holds the rules; `application` has the use cases; `infrastructure` has the web and the
   MongoDB adapters. The dependencies point inwards.
2. **Identity.** Every id is a UUID from the Hash Token Registry.
3. **Routes in the style of BIAN.** `/it-lab-sample-registry/v1/...` ends in `initiate`, `retrieve`, `update`, `control/{action}` or
   `audit-log/retrieve`. There is no `DELETE`: what ends does it by a `control`.
4. **One organisation at a time.** `X-Tenant-Id` scopes every read and write; what is of another organisation is a 404.
5. **A state conflict is a 409**, a badly written request a 400, always as an RFC 7807 document with an `error_code`.
6. **Guarded writes.** A change applies only if the stored status is still the one it started from, and appends its audit entry in the same
   update. A unique index, and not a check before writing, refuses a repeated name.

## Consequences
- What is the same in every service is in the kit, and a correction there reaches this service with the version of the kit.
- The decisions of this service alone start at ADR 002.
