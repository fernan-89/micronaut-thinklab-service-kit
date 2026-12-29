# ADR-012: One way to reach MongoDB with the driver

## Status
Accepted (0.8.0). Complements [ADR-005](005-create-declared-mongodb-indexes.md), which is about `@MappedEntity`.

## Context
Most services read MongoDB with the driver itself, not with Micronaut Data. Each one repeated the same lines: the name of
the database taken from `mongodb.uri` with a default of its own, the codec registry for plain classes (48 copies), a
startup listener that creates its indexes (30 classes), and the test of a duplicate key.

## Decision
1. `ServiceDatabase` gives the collections, with the codecs, of the database `mongodb.uri` names. An address without a
   database stops the service: a default would hide the mistake and write somewhere else.
2. `DeclaredIndexes` is a bean a service declares per collection, with the driver's own `IndexModel`, so partial, text and
   expiring indexes need nothing from the kit. `DeclaredIndexInitializer` creates them all, with the behaviour of
   `MongoIndexInitializer`: log and go on, and stop trying when the server does not answer.
3. `MongoFailures.isDuplicateKey` reads the code of the error and not its class, so it also recognises the one of a
   `findOneAndUpdate`. The version with a name tells two unique indexes apart.

## Consequences
- An adapter injects `ServiceDatabase` in place of `MongoClient` and the address, and loses about fifteen lines.
- The indexes keep their names and keys when a service moves to it, so MongoDB does nothing.
- An index whose options change under the same name is still refused by MongoDB and logged: dropping the old one stays a
  decision of a person.
