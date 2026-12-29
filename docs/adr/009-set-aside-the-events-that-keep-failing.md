# ADR-009: Set aside the events that keep failing

## Status
Accepted (0.8.0). Replaces two statements of [ADR-003](003-event-backbone-outbox-and-jetstream.md): "there is no
dead-letter subject" and "a consumer's subscribe side stays local".

## Context
- `OutboxRelay` reads the 20 oldest events that were not published. An event the broker always refuses (too large, for
  example) stayed among them forever: twenty of those and nothing else leaves the service again. `relayMaxAttempts`
  existed and nothing read it.
- A published event was never deleted, and the search had no index, so each tick read a collection that only grew.
- A consumer gave up on a message after five deliveries, at once and one after the other: a database that restarted was
  enough to lose it, with a log line as the only trace. Two services had the same class for it, line by line.

## Decision
1. An event refused `thinklab.events.relay-max-attempts` times (10) is set aside: `parkedAt`, `attempts` and `lastError`
   on its own document of the outbox. The relay no longer finds it, and it is never deleted.
2. Only a refusal **of that event** counts: a 4xx answer of JetStream, or what its client does not send. A broker that is
   down, full or without a leader fails every event alike, so it counts for none.
3. `EventConsumers` is the subscribe side, now that two services have one. A message that fails comes back after
   `thinklab.events.redelivery` (10 s); at the tenth delivery it goes, whole and with the reason, to the collection
   `parked_events` of the consumer's own database. A database or a dependency that is down never sets one aside, however
   long it lasts: the limit of deliveries is applied by the kit, not by the broker, which could not tell the two apart.
4. Setting one aside logs one error line, `[EVENTS_PARKED]`, and adds to the counter `thinklab_events_parked_total`.
5. MongoDB deletes an event 7 days after it was published, the time the stream keeps it too. A second index serves the
   search of the relay. `OutboxIndexes` declares both ([ADR-012](012-one-way-to-reach-mongodb-with-the-driver.md)).

## Consequences
- One bad event no longer stops the ones after it. Order between events was never promised.
- The first start with 0.8.0 deletes, in the background, the events published more than 7 days before.
- Sending a parked event again, once its cause is fixed, is one update in the outbox:
  `db.outbox_events.updateOne({_id: <id>}, {$unset: {parkedAt: ""}, $set: {attempts: 0}})`. For a consumer, the message is
  in `parked_events`. There is no screen for it.
- `OutboxStore` has a new method, `markRefused`: a class of a service that implements the port has to add it.
