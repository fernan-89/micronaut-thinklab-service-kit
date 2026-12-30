# micronaut-it-lab-sample-registry-service

BIAN-aligned Service Domain **it-lab-sample-registry** (Control Record: `LabSample`), port `8999`.

_Say here what it is for, what it guarantees and what it does not._

## Routes

`X-Tenant-Id` is mandatory on every call and `X-Executor` on every change. With the security of the platform on, both come from the token.

| Behavior Qualifier | Route |
|---|---|
| initiate | `POST /it-lab-sample-registry/v1/initiate` `{"name":"First","description":"optional"}` |
| retrieve | `GET /it-lab-sample-registry/v1/{id}/retrieve` |
| retrieve (collection) | `GET /it-lab-sample-registry/v1/retrieve?status=&limit=&cursor=` (newest first, 100 at a time; the `Link` header has the next part, kit ADR-018) |
| update | `PUT /it-lab-sample-registry/v1/{id}/update` (the whole definition again, in any status) |
| control/deactivate | `PUT /it-lab-sample-registry/v1/{id}/control/deactivate` (ACTIVE to INACTIVE) |
| control/activate | `PUT /it-lab-sample-registry/v1/{id}/control/activate` (INACTIVE to ACTIVE) |
| audit-log/retrieve | `GET /it-lab-sample-registry/v1/{id}/audit-log/retrieve` |

## Errors

| Code | HTTP | Meaning |
|---|---|---|
| `ERR-LSM-00404` | 404 | Not found in the organisation |
| `ERR-LSM-00409` | 409 | A repeated name, a status that does not allow the change, or someone else changed it first |
| `ERR-VALIDATION-00400` | 400 | A badly written request |

## Build and test

It needs a JDK 25, and Docker for the integration suite. The kit comes from GitHub Packages: export `GITHUB_ACTOR` and `GITHUB_TOKEN` (a token
with `read:packages`), or publish the kit to the local Maven repository.

```
./gradlew check          # unit tests, 100% of lines and branches, and the integration suite
./gradlew installDist    # what the Dockerfile packages
```

The errors, the hash client, the security, the events, the start and the settings that every service has come from `micronaut-thinklab-service-kit`.
The decisions are in [docs/adr](docs/adr).

## License

Licensed under the [PolyForm Strict License 1.0.0](LICENSE): you may read and use this software for noncommercial purposes only. Modifying it, creating derivative works, redistributing it and any commercial use are not permitted without a separate written license. This software is not open source.
