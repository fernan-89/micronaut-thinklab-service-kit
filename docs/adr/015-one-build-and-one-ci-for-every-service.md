# ADR-015: One build and one CI for every service

## Status
Accepted (0.8.0).

## Context
The `build.gradle` of a service has about 270 lines, and between two services only a name and one or two dependencies
change. The workflow of the CI is the same file in 35 of 36. Raising a version, or fixing a step, is 36 pull requests of
copied lines, and a service that is forgotten stays behind without anyone seeing it.

## Decision
1. Two Gradle plugins, published by this repository under the version of the kit: `com.thinklab.service`, and
   `com.thinklab.mongodb-service` on top of it, for a service with a database, with the integration suite.
2. The plugin brings the kit of its own version, for the service and for its tests, so a service names one version.
3. The CI of a service calls `service-ci.yml` of this repository at the tag of that same version. What a service builds
   with does not change until it asks for another version.
4. Bouncy Castle and the Logstash encoder are not part of it: one service uses the first, none uses the second (ADR-013).
5. The test of the plugins builds a small service for real, and sees the coverage gate stop another.

## Consequences
- The build of a service is its plugin, its version and what only it depends on.
- The `settings.gradle` of a service has to say where the plugin comes from (GitHub Packages, or the local repository after
  `./gradlew publishToMavenLocal` here).
- A service that needs something else in its build still writes it: a plugin gives defaults, it does not forbid.
