# micronaut-thinklab-service-kit

Shared runtime infrastructure for every ThinkLab Micronaut service. It removes the copy-and-paste
baseline that used to live in each repository (five identical copies of the health and telemetry
classes, with drift already observed) so it is written, tested and fixed **once**.

## What is inside

| Package | Class | Purpose |
|---|---|---|
| `com.thinklab.kit.telemetry` | `TraceIdFilter` | W3C `traceparent` extraction, PII-safe client IP, MDC population, async reverse DNS |
| `com.thinklab.kit.telemetry` | `ReactorMdcBridge` | Reactor hook that carries the MDC across thread hops (`register()` from `main`) |
| `com.thinklab.kit.health` | `ExternalEndpointsHealthIndicator` | Startup warm-up of the `warmup.endpoints.*` dependencies; a missing one shows as `DEGRADED`, never `DOWN` |
| `com.thinklab.kit.health` | `DiscreetHealthAggregator` | Keeps the reason of a failed check in the log: the health routes are public |
| `com.thinklab.kit.health` | `MongoWarmupObserver` | Startup SDAM warm-up with progressive back-off and fail-fast shutdown |
| `com.thinklab.kit.health` | `ApplicationShutdownObserver` | Structured teardown telemetry |
| `com.thinklab.kit.data` | `ServiceDatabase` / `MongoFailures` | The service's own database for adapters that use the driver; which failure is a duplicate key |
| `com.thinklab.kit.data` | `DeclaredIndexes` / `DeclaredIndexInitializer` | The indexes of a collection, declared as a bean and created at startup |
| `com.thinklab.kit.page` | `Page` / `PageRequest` / `PagePosition` | One part of a list, which part was asked for, and the cursor between two of them |
| `com.thinklab.kit.data` | `MongoPages` / `ListOrder` | Reads one part of a collection, in an order that has an index (see Lists) |
| `com.thinklab.kit.promises` | `Promise` / `PromiseResponse` / `PromiseSelection` | The answer of `promises/retrieve`, the same in every registry (platform ADR-001) |
| `com.thinklab.kit.startup` | `ServiceLauncher` / `ServiceDefaults` | The whole `main` of a service; the settings every service has in common |
| `thinklab/logback-base.xml` | (resource) | The log configuration a service includes |
| `com.thinklab.kit.test` | `Containers` / `ErrorContract` / `ServiceSettingsContract` | For the tests of a service, published apart (see Tests of a service) |
| `com.thinklab.kit.events` | `OutboxStore` / `OutboxMongoStore` | Transactional-outbox storage (generic, Mongo-backed) |
| `com.thinklab.kit.events` | `EventPublisher` / `NatsEventPublisher` | Publishes a relayed event to NATS JetStream |
| `com.thinklab.kit.events` | `OutboxRelay` / `NatsStreamInitializer` | Scheduled outbox-to-broker relay; idempotent stream bootstrap |
| `com.thinklab.kit.events` | `EventConsumers` / `EventHandler` | Durable subscription, with the platform's rule for a message that fails |
| `com.thinklab.kit.domain` | `BusinessException` / `DependencyUnavailableException` / `HashServicePort` | Plain Java base of every business error; the 503 for a dependency that is down; port to the Hash Token Registry |
| `com.thinklab.kit.web` | `GlobalExceptionHandler` / `ValidationExceptionHandler` / `MongoExceptionHandler` / `ProblemExtension` | RFC 7807 answer to every exception |
| `com.thinklab.kit.web` | `ProblemErrorResponseProcessor` | The same answer to the errors Micronaut finds before a use case (no such route, unreadable input) |
| `com.thinklab.kit.web` | `PageResponse` | The answer to a list: the array it always was, and the next part in the `Link` header |
| `com.thinklab.kit.client` | `DependencyFailures` | Tells a dependency that is down (503) from one that refused the call |
| `com.thinklab.kit.hash` | `HashServiceAdapter` | Sovereign ids and hashes from the Hash Token Registry |
| `com.thinklab.kit.time` | `ClockConfig` | The UTC `Clock` bean |

Beans are discovered automatically (`@Singleton` / `@Filter`); the warm-up health classes are disabled in the
`test` environment. `MongoWarmupObserver` needs `mongodb.uri` and a reactive `MongoClient` bean, so the
kit declares the Mongo driver `compileOnly` and each service supplies it.

## Using it

```groovy
repositories {
    mavenLocal()          // local development: ./gradlew publishToMavenLocal in this repo
    mavenCentral()
    maven {               // CI: GitHub Packages
        url = uri('https://maven.pkg.github.com/fernan-89/micronaut-thinklab-service-kit')
        credentials { username = System.getenv('GITHUB_ACTOR'); password = System.getenv('GITHUB_TOKEN') }
    }
}
dependencies { implementation 'com.thinklab:micronaut-thinklab-service-kit:0.10.0' }
```

and the whole `main` of the service: `ServiceLauncher.run(Application.class, args);`. The section Build of a service has the plugin
that brings this dependency and everything else a service needs.

## Build and test

```
./gradlew test                  # unit tests + coverage gate (100% line / 100% branch); no Docker needed
./gradlew integrationTest       # Testcontainers suite: real MongoDB replica set and NATS JetStream (Docker)
./gradlew check                 # both suites, as CI runs it
./gradlew publishToMavenLocal   # make the artifact available to the sibling services
```

The unit suite mocks the Mongo driver and the NATS client and alone carries the coverage gate. The
integration suite (`src/integrationTest`, [ADR-004](docs/adr/004-integration-tests-with-testcontainers.md))
runs the kit against real infrastructure: the BSON round trip, outbox query semantics, a Micronaut Data
transaction committing or rolling back an append, stream bootstrap, the scheduled relay publishing to
JetStream, and the declared MongoDB indexes being created.

## Releasing

Bump `version` in `build.gradle` in the PR. When it merges, CI publishes that version to GitHub Packages
and creates the `v<version>` tag and GitHub release. A merge that does not change the version publishes
nothing. Do not push `v*` tags by hand.

Once a version is released, `scripts/raise-kit.sh` raises the services to it: the version in `build.gradle` and in the CI, and nothing
else. Alone it only changes the files; with `--pull-requests` it opens one draft pull request in each service. It leaves alone a service
with changes that were not committed, and refuses a version that is not released. A version that asks for code to change still needs it
written by hand: the CI of each pull request says which ones.

```bash
scripts/raise-kit.sh --pull-requests                                  # every service next to the kit
scripts/raise-kit.sh --pull-requests micronaut-it-ipam-service        # one
```

## Build of a service (0.8.0)

The whole build of a service with a database ([ADR-015](docs/adr/015-one-build-and-one-ci-for-every-service.md)); one without uses
`com.thinklab.service`:

```groovy
// settings.gradle
pluginManagement {
    repositories {
        mavenLocal()
        gradlePluginPortal()
        maven {
            url = uri('https://maven.pkg.github.com/fernan-89/micronaut-thinklab-service-kit')
            credentials {
                username = System.getenv('GITHUB_ACTOR')
                password = System.getenv('GITHUB_TOKEN')
            }
        }
    }
}

// build.gradle
plugins {
    id 'com.thinklab.mongodb-service' version '0.10.0'
}

version = '0.1.0-SNAPSHOT'
```

Its CI calls `.github/workflows/service-ci.yml` of this repository at the same version.

## A new service

`scripts/new-service.sh` writes one that already works ([ADR-017](docs/adr/017-a-new-service-comes-from-a-template.md)): its Control
Record can be created, read, listed, updated, deactivated and activated, with its trail, its tests, its Postman suite and its smoke.
With `thinklab-platform`, the gateway and the authentication service cloned next to the kit, it connects the service to them too.

```bash
scripts/new-service.sh it-contract-registry Contract 8116
scripts/new-service.sh --help
```

It only writes files. Creating the repository on GitHub, committing and pushing stay with you, and it never touches a service that
exists. What is left to write is the domain: the fields, the rules, the indexes, the events, the ADR of the service and its screen.

## Lists (0.10.0)

A list of something that grows with use (incidents, assets, notifications) is read in parts
([ADR-018](docs/adr/018-a-list-is-read-in-parts.md)):

```java
static final ListOrder<IncidentDocument> NEWEST_FIRST =
        ListOrder.descending("createdAt", IncidentDocument::getCreatedAt, IncidentDocument::getId);

// the adapter: the last names are the fields the list does not show
MongoPages.read(collection, filter, NEWEST_FIRST, part, "auditTrail").map(page -> page.map(IncidentPersistenceMapper::toDomain));
// the indexes of the collection
NEWEST_FIRST.index("organisationId");
// the controller, with the query parameters limit and cursor
useCase.execute(organisationId, PageRequest.of(limit, cursor)).map(page -> PageResponse.of(request, page));
```

A caller reads the array and, while the `Link` header has a `rel="next"`, asks for that address.

In a service with Micronaut Data the order is `ListOrder.newestFirst("createdAt")`, and `MongoPages.readMapped(database.collection("users"),
filter, NEWEST_FIRST, part, repository::findByIdIn, UserEntity::id)` gives the page of entities.

## Tests of a service (0.8.0)

```groovy
testImplementation testFixtures("com.thinklab:micronaut-thinklab-service-kit:${kitVersion}")
```

- `Containers.mongoUri("x_it")` and `Containers.natsUrl()`: the real MongoDB and NATS, one of each per JVM.
- `ErrorContract.assertAnswered(exception, HttpStatus.CONFLICT, "ERR-AST-00409")`: what a caller receives for an exception.
- `class SettingsTest extends ServiceSettingsContract {}`: the mistakes in `application.yml` that only show with the whole platform.

None of it reaches the service itself ([ADR-014](docs/adr/014-a-test-kit-next-to-the-kit.md)).

## Security (0.3.0, `Role.REQUESTER` added in 0.5.1)

Set `thinklab.security.enabled=true` to turn on `SecurityFilter`: bearer JWT (**ES256**, pinned algorithm, key
looked up by `kid`) required outside `thinklab.security.public-paths`, role-based method authorisation
(`Role`), and `X-Tenant-Id` / `X-Executor` / `X-Role` derived from the token (a conflicting tenant header is
403; `SERVICE` tokens act for any tenant). `Role` is deliberately coarse (method-based only): `VIEWER` reads,
`OPERATOR`/`REQUESTER` read and write but never delete, `ADMIN`/`SERVICE` do everything. `REQUESTER` (Journey 6,
self-service ticket filing) is refused everywhere except on the routes the service lists (0.8.0,
[ADR-011](docs/adr/011-a-requester-only-reaches-what-a-service-lists.md)); seeing only one's own tickets is still each owning
service's job, comparing the token-derived `X-Executor` against the resource's own requester id.

```yaml
thinklab:
  security:
    requester-routes:
      - GET /it-knowledge-base/v1/*/retrieve
      - POST /it-service-request/v1/initiate
```

The trust model is asymmetric: only the token **issuer** (the authentication service) holds a private key and
uses `JwtSigner` to mint tokens; every other service only **verifies**, with `JwtVerifier` and `KeyProvider`
resolving public keys from a static `thinklab.security.public-key` or fetched lazily from
`thinklab.security.jwks-url`. `LocalKeyStore` is the issuer's own EC P-256 key
(`thinklab.security.private-key`, a JWK; an ephemeral key is generated when unset — development only).
`RevocationList` + `RevocationPoller` (`thinklab.security.revocation-url`) let a session be revoked before its
access token would otherwise expire. `ServiceTokenClientFilter` attaches a service-to-service token to every
call between services (0.8.0: it names the clients one by one, [ADR-010](docs/adr/010-a-service-token-on-every-internal-call.md)), obtained
through `ServiceTokenProvider`; the default `ClientCredentialsTokenProvider` calls the issuer's
`thinklab.security.token-url` (client id/secret), while the issuer itself replaces that bean with a local
signer (see the authentication service's `LocalServiceTokenProvider`). Errors: `ERR-AUTH-00401` /
`ERR-AUTH-00403`.

## Events (0.4.0, transactions in 0.4.2, fixed in 0.4.3)

Set `thinklab.events.enabled=true` to turn on the event backbone. A producer appends an `OutboxEvent` (via
`OutboxStore`, typically the kit's own `OutboxMongoStore`) after its own aggregate write. On a platform
running MongoDB as a replica set (true of the local stack since 2026-09-26), `OutboxMongoStore.append` will
join an ambient MongoDB session if the caller opened one with `@Transactional` — the aggregate write and
the outbox append then commit or roll back together, closing the "lost event" gap. This is opt-in per
producer: a use case that calls `outboxStore.append` outside any `@Transactional` boundary keeps the
original best-effort behavior (append fails, primary write still stands, failure logged and swallowed).
See ADR-003's 0.4.2 addendum for the mechanism and the self-invocation gotcha (the `@Transactional` method
must live on its own injected bean, not a private method called via `this::`).
`OutboxRelay` polls unpublished rows on `thinklab.events.relay-poll` (default `5s`) and
publishes each one through `EventPublisher` (`NatsEventPublisher` by default) to NATS JetStream, marking
it published on success and leaving it for the next tick on failure — delivery is at-least-once, so every
consumer must be idempotent. `NatsStreamInitializer` idempotently creates the stream
(`thinklab.events.stream-name`, default `THINKLAB_EVENTS`, subjects `thinklab.events.subject-prefix.>`)
on startup and is deliberately fail-open: an unreachable broker degrades the event backbone, it never
stops the service. Subscribing to JetStream is not a kit concern yet — with only one consumer
(`notification-dispatch-service`) it stays hand-written there until a second one justifies a shared
abstraction.

Requires the `io.nats:jnats` dependency at runtime (the kit only declares it `compileOnly`, same
philosophy as the Mongo driver) and `mongodb.uri` + a reactive `MongoClient` bean if using
`OutboxMongoStore`. A producer can always inject `OutboxStore` regardless of whether events are enabled:
`NoopOutboxStore` (`@Secondary`) is the fallback bean when `OutboxMongoStore` is not active, so turning
the event backbone on or off never changes a use case's constructor.

An event the broker refuses ten times (`thinklab.events.relay-max-attempts`) is set aside on its own document, with the reason; a message
a consumer cannot process ten times goes to `parked_events`. Both log `[EVENTS_PARKED]` and add to `thinklab_events_parked_total`; an outage
never counts. A published event is deleted after 7 days (0.8.0, [ADR-009](docs/adr/009-set-aside-the-events-that-keep-failing.md)).

```java
@Singleton
@Requires(property = "thinklab.events.enabled", value = "true")
class WorkOrderSubscription implements ApplicationEventListener<StartupEvent> {
    public void onApplicationEvent(StartupEvent event) {
        consumers.subscribe("it-asset-registry-worker", "it-hardware-maintenance.workorder.*", handler);
    }
}
```

## MongoDB indexes (0.5.0)

`MongoIndexInitializer` creates, on startup, the indexes each `@MappedEntity` declares with
`@Indexes`/`@Index`. Micronaut Data MongoDB never creates them itself
([ADR-005](docs/adr/005-create-declared-mongodb-indexes.md)). It is on by default wherever a `MongoClient`
and Micronaut Data are present and fails open. Set `thinklab.mongo.create-indexes: false` in unit-test
contexts that have no MongoDB.

## Error answers, hash client and clock (0.7.0)

A business error extends `com.thinklab.kit.domain.BusinessException` and carries a code in the form
`ERR-<DOMAIN>-00<HTTP status>`. `GlobalExceptionHandler` answers with the status the code ends in (409 when it does not
end in one), so there is no mapping to write ([ADR-006](docs/adr/006-shared-error-answers-hash-client-and-clock.md)).
To add a member to the problem document of some errors, declare a bean:

```java
@Singleton
public class ViolationsProblemExtension implements ProblemExtension {
    @Override
    public Map<String, Object> membersFor(BusinessException exception) {
        return exception instanceof SpecificationValidationException invalid ? Map.of("violations", invalid.getViolations()) : Map.of();
    }
}
```

Inject `HashServicePort` for sovereign ids and hashes. It needs `micronaut.http.services.hash-service.url`, and names the
caller after `micronaut.application.name`. The handlers and the `Clock` are `@Secondary`: a service's own bean of the same
kind wins, so the kit can be adopted before the service's copies are deleted. The error handlers need
`micronaut-validation` in the service.

A dependency that does not answer is a 503 with `Retry-After`, never a 500 (0.8.0,
[ADR-007](docs/adr/007-one-error-format-and-503-for-a-dependency-that-is-down.md)). The hash client and MongoDB already do it; an adapter
of the service does it with `.onErrorMap(failure -> DependencyFailures.translate("The asset registry", failure))`.

Every error answer carries the `trace_id` of the request. A 500 never says what failed: the log does, under that id. In a 400, only the messages of ThinkLab's own
`IllegalArgumentException`s are repeated to the caller.

## Versioning

Semantic versioning. A behaviour change in a shared class ships as a new version that each service adopts
deliberately; the services never share a mutable snapshot.

## License

Licensed under the [PolyForm Strict License 1.0.0](LICENSE): you may read and use this software for noncommercial purposes only. Modifying it, creating derivative works, redistributing it and any commercial use are not permitted without a separate written license. This software is not open source.
