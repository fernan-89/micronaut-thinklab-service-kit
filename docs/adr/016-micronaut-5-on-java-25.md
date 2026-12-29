# ADR-016: Micronaut 5, on Java 25

## Status
Accepted (0.9.0).

## Context
The kit and the services were built with Micronaut 4.4.2, of May 2024. Since then Micronaut published security fixes that reach
this platform: the HTTP client that forwards credentials when it follows a redirect to another host
([GHSA-q6gh-6v2r-hjv3](https://advisories.gitlab.com/maven/io.micronaut/micronaut-http-client/GHSA-q6gh-6v2r-hjv3/)), and those of
Netty in [5.2.10](https://micronaut.io/2026/12/09/micronaut-framework-5-2-10/), among others.

There were two ways to get them. [4.10.28](https://micronaut.io/2026/12/21/micronaut-framework-4-10-28/) runs on Java 21 and needs
no code to change, and was rehearsed in every service (#18). [5.2.11](https://micronaut.io/2026/12/21/micronaut-framework-5-2-11/)
is the line that gets the new features, and [asks for Java 25](https://micronaut.io/2026/04/27/micronaut-framework-5-0-with-java-25-baseline/).

## Decision
1. Go straight to 5.2.11, with version 5.1.0 of the Gradle plugins of Micronaut, instead of upgrading twice.
2. Java 25 everywhere: the toolchain of the kit and of the services, the CI, and the image each service runs on.
3. JaCoCo goes to 0.8.14 and Lombok to 1.18.42, the ones that read and write Java 25.

## Consequences
- The computer that builds a service needs a JDK 25. The one that only runs the containers does not.
- Micronaut 5 uses Jackson 3 (`tools.jackson`). Code that uses the JSON tree of Jackson 2 changes its imports; code that only uses
  Micronaut Serde does not.
- The version of `com.networknt:json-schema-validator` that comes with it has another API: the two services that check a JSON
  Schema change one adapter each.
- Netty goes from 4.1 to 4.2, which has another default memory allocator. The memory of the containers is worth a look when the
  platform runs for days.
