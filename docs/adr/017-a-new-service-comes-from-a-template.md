# ADR-017: a new service comes from a template

## Status
Accepted.

## Context
A new service was a copy of another one. The copy brought what the other service was, had to be cleaned by hand, and kept the way things
were done when that one was written. Then eight files of three other repositories had to be edited: the stack, its scripts, its e2e, the
gateway and the clients of the authentication service. What was forgotten showed only when the whole platform ran.

## Decision
1. `service-template/` is a service, with a sample Control Record (`LabSample`) and its whole life: create, read, list, update,
   deactivate, activate and the trail, with the tests at 100%, an integration test on a real MongoDB, a Postman suite and a smoke. It uses
   what the kit has today: declared indexes, shared database failures, one build and one CI.
2. The template is in this repository, not in one of its own. A change of the kit that breaks it is seen in the pull request of that change.
3. `scripts/new-service.sh` copies it with the names of the new service, at the version of the kit it runs from, and connects it to the
   platform. It is a shell script with nothing to install. What it changes is prepared aside and written only when all of it worked.
4. It only writes files, and refuses a service, a port or an error code that exists. It does not create the repository, commit or push.
5. The CI of the kit creates a service in every pull request, runs its tests with the kit of that change and builds its image.

## Consequences
- The Postman suite of the template has only what is its own (2026-12-30). The rules every service shares are checked by the common suite of the
  platform (thinklab-platform ADR-002), which finds a new service by its line in `scripts/stack/services.sh`.
- The template must compile only after its names are replaced, so an IDE opened on it shows errors. Change it, then run
  `scripts/new-service.sh` with `--no-platform --workspace` on an empty directory and work on the result.
- A service that exists does not follow the template: what changes in the template later reaches only the services created after it. What
  has to reach all of them belongs in the kit.
- The files that are the same in every repository (the Gradle wrapper, `.gitignore`, the licence) are not in the template: they are
  copied from the root of the kit.
- The security overlay of the platform and its editions list services one by one, and are left to a person: whether a new service is in
  them is a decision about that service.
