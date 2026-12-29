# ADR-014: A test kit next to the kit

## Status
Accepted (0.8.0).

## Context
The tests of the services repeat their scaffolding: the class that starts MongoDB (33 copies), forty lines of mocks to see
what an exception is answered with (36), and the check of the address of a dependency (34). When the answer of an error or
the version of MongoDB changes, all of them change by hand.

## Decision
1. The scaffolding is published as the **test fixtures** of the kit: same repository, same version, an artifact of its own.
   A service takes it with `testImplementation testFixtures(...)`, and nothing of it is in what the service ships.
2. It has only what the services already repeat: the containers, the contract of an error, and the settings.
3. The kit's own tests use it, and it is tested: each check is seen failing on a wrong input.
4. The CI builds what will be published on every pull request, so a broken publication shows before the release.

## Consequences
- A service keeps the tests that are about it: which exception, which status, which code.
- The images of MongoDB and NATS have one version for every integration suite.
