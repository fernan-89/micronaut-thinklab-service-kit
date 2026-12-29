# ADR-013: One start, one set of defaults, one log

## Status
Accepted (0.8.0).

## Context
Every service carried the same `main` (35 of 36 identical), about thirty settings with the same value in all of them, and
the same `logback.xml` but for a name. The copies hid mistakes: every service answered any origin (CORS on, with no rule),
34 had time limits for the hash client under a name nothing reads, all wrote the configuration of an audit file no code
ever used, and in one of them that configuration had an element that does not exist.

## Decision
1. `ServiceLauncher.run(Application.class, args)` is the whole `main`.
2. `thinklab/service-defaults.properties` has the settings every service shares, as a source Micronaut reads before
   `application.yml`: anything the service, an environment variable or a test says wins.
3. Only how a service **runs** is a default. What it trusts, what it calls and who may reach it stays written in the
   service, where a review sees it: security, events, the addresses of the database and of the other services.
4. CORS is not among them, so it is off: the browser only talks to the gateway and to the web application.
5. `thinklab/logback-base.xml` is included by the service. It has the console only.
6. The provider of Bouncy Castle is not registered here. One service uses it, and registers it itself.

## Consequences
- The settings of MongoDB are among the defaults, and with any of them Micronaut offers a client. So the beans of the kit
  that need the database now ask for `mongodb.uri` too, not only for a client.
- An `application.yml` goes from about 200 lines to its own name, port, addresses and security.
- Changing a default is a release of the kit, and reaches a service only when it takes that version.
- A service that keeps its old file works as before: its own values win.
