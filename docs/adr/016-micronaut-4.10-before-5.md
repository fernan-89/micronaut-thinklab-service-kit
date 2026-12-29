# ADR-016: Micronaut 4.10 now, Micronaut 5 on its own

## Status
Accepted (0.9.0).

## Context
The kit and the services were built with Micronaut 4.4.2, of May 2024. Since then the line 4 published security fixes that
reach this platform: the HTTP client that forwards credentials when it follows a redirect to another host
([GHSA-q6gh-6v2r-hjv3](https://advisories.gitlab.com/maven/io.micronaut/micronaut-http-client/GHSA-q6gh-6v2r-hjv3/)), and those of
Netty and Jackson in [4.10.21](https://micronaut.io/2026/10/09/micronaut-framework-4-10-21/) and
[4.10.26](https://micronaut.io/2026/12/11/micronaut-framework-4-10-26/).

There are two lines to choose from. [4.10.28](https://micronaut.io/2026/12/21/micronaut-framework-4-10-28/) runs on Java 21.
[5.2.11](https://micronaut.io/2026/12/21/micronaut-framework-5-2-11/) gets the new features, and
[asks for Java 25](https://micronaut.io/2026/04/27/micronaut-framework-5-0-with-java-25-baseline/).

## Decision
1. Move to 4.10.28, with version 4.6.2 of the Gradle plugins of Micronaut. Java stays at 21.
2. Micronaut 5 is a change of its own, after this one: it brings Java 25 to the images, to the CI and to the computers where the
   services are built, and a new major version of the JSON Schema validator to the two services that use it.

## Consequences
- No code of the kit or of a service changed for 4.10.28: a service takes it with the version of the kit.
- Netty goes from 4.1 to 4.2, which has another default memory allocator. The memory of the containers is worth a look when the
  platform runs for days.
- The line 4 still gets security releases, but no longer new features, so staying on it is not for long.
