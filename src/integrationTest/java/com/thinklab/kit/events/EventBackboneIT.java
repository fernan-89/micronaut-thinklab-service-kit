package com.thinklab.kit.events;

import com.thinklab.kit.test.Containers;
import com.mongodb.client.model.Filters;
import com.mongodb.reactivestreams.client.MongoClient;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.test.support.TestPropertyProvider;
import io.nats.client.JetStreamManagement;
import io.nats.client.api.MessageInfo;
import io.nats.client.api.StreamInfo;
import jakarta.inject.Inject;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The whole event backbone wired by Micronaut, exactly as a producing service gets it with
 * {@code thinklab.events.enabled=true}: stream bootstrap, transactional append, and the scheduled relay
 * publishing to JetStream and marking the event as published.
 *
 * <p>{@code transactional = false}: the test itself must not run inside a rollback transaction, or the
 * commit/rollback behaviour under test would be masked.
 */
@MicronautTest(transactional = false)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class EventBackboneIT implements TestPropertyProvider {

    private static final String DATABASE = "kit_backbone_it";
    private static final String COLLECTION = "outbox_events";

    @Override
    public Map<String, String> getProperties() {
        return Map.of(
                "mongodb.uri", Containers.mongoUri(DATABASE),
                "mongodb.uuid-representation", "STANDARD",
                "thinklab.events.enabled", "true",
                "thinklab.events.nats-url", Containers.natsUrl(),
                "thinklab.events.outbox-collection", COLLECTION,
                "thinklab.events.relay-poll", "200ms",
                "thinklab.events.redelivery", "100ms");
    }

    @Inject
    EventsProperties properties;

    @Inject
    JetStreamManagement jetStreamManagement;

    @Inject
    EventPublisher publisher;

    @Inject
    TransactionalWriter writer;

    @Inject
    MongoClient mongoClient;

    @Inject
    EventConsumers consumers;

    private Document awaitDocument(String collection, Bson filter) throws InterruptedException {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(20));
        while (Instant.now().isBefore(deadline)) {
            Document found = Flux.from(mongoClient.getDatabase(DATABASE).getCollection(collection).find(filter)).blockFirst();
            if (found != null) {
                return found;
            }
            Thread.sleep(100);
        }
        throw new AssertionError("nothing in " + collection + " matches " + filter);
    }

    private boolean stored(UUID id) {
        Long count = Flux.from(mongoClient.getDatabase(DATABASE).getCollection(COLLECTION)
                .countDocuments(Filters.eq("_id", id))).blockFirst();
        return count != null && count > 0;
    }

    private Document storedDocument(UUID id) {
        return Flux.from(mongoClient.getDatabase(DATABASE).getCollection(COLLECTION)
                .find(Filters.eq("_id", id))).blockFirst();
    }

    @Test
    @DisplayName("the JetStream stream is created on startup and captures every platform subject")
    void streamIsBootstrapped() throws Exception {
        StreamInfo info = jetStreamManagement.getStreamInfo(properties.getStreamName());

        assertEquals(java.util.List.of(properties.getSubjectPrefix() + ".>"), info.getConfiguration().getSubjects());
    }

    @Test
    @DisplayName("an append inside a transaction that fails is rolled back with it")
    void rollbackDiscardsTheEvent() {
        OutboxEvent event = OutboxEvent.newEvent("thinklab.it.rolled-back", "{}");

        IllegalStateException failure = assertThrows(IllegalStateException.class, () -> writer.appendThenFail(event).block());

        // The append itself must have succeeded; only the boundary's own failure may surface here.
        assertEquals("primary write failed after the outbox append", failure.getMessage());
        assertFalse(stored(event.id()));
    }

    @Test
    @DisplayName("a committed event is relayed to JetStream and marked as published")
    void committedEventIsRelayed() throws Exception {
        String subject = "thinklab.it.relayed." + UUID.randomUUID();
        OutboxEvent event = OutboxEvent.newEvent(subject, "{\"hello\":\"world\"}");

        writer.appendAndCommit(event).block();
        assertTrue(stored(event.id()));

        Instant deadline = Instant.now().plus(Duration.ofSeconds(15));
        while (storedDocument(event.id()).get("publishedAt") == null && Instant.now().isBefore(deadline)) {
            Thread.sleep(100);
        }

        assertTrue(storedDocument(event.id()).get("publishedAt") != null, "relay did not mark the event as published");
        MessageInfo message = jetStreamManagement.getLastMessage(properties.getStreamName(), subject);
        assertEquals("{\"hello\":\"world\"}", new String(message.getData(), StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("an event relayed twice is stored in the stream once")
    void aRepeatedPublishIsDeduplicated() throws Exception {
        String subject = "thinklab.it.repeated." + UUID.randomUUID();
        OutboxEvent event = OutboxEvent.newEvent(subject, "{}");

        publisher.publish(event).block();
        long first = jetStreamManagement.getLastMessage(properties.getStreamName(), subject).getSeq();
        publisher.publish(event).block();

        assertEquals(first, jetStreamManagement.getLastMessage(properties.getStreamName(), subject).getSeq());
    }

    @Test
    @DisplayName("an event the broker refuses is set aside with the reason, and the ones after it still go")
    void refusedEventIsParked() throws Exception {
        OutboxEvent tooLarge = OutboxEvent.newEvent("thinklab.it.too-large", "x".repeat(1_100_000));
        OutboxEvent next = OutboxEvent.newEvent("thinklab.it.next." + UUID.randomUUID(), "{}");

        writer.appendAndCommit(tooLarge).block();
        writer.appendAndCommit(next).block();

        Document parked = awaitDocument(COLLECTION, Filters.and(Filters.eq("_id", tooLarge.id()), Filters.ne("parkedAt", null)));
        assertEquals(10, parked.getInteger("attempts"));
        assertFalse(parked.getString("lastError").isBlank());
        assertTrue(parked.get("publishedAt") == null, "a parked event was never published");
        awaitDocument(COLLECTION, Filters.and(Filters.eq("_id", next.id()), Filters.ne("publishedAt", null)));
    }

    @Test
    @DisplayName("the outbox has the index the relay searches by and the one that expires published events after 7 days")
    void outboxIndexes() {
        Map<String, Document> indexes = Flux.from(mongoClient.getDatabase(DATABASE).getCollection(COLLECTION).listIndexes())
                .collectMap(index -> index.getString("name")).block();

        assertEquals(new Document("publishedAt", 1).append("parkedAt", 1).append("occurredAt", 1), indexes.get("outbox_pending").get("key"));
        assertEquals(Duration.ofDays(7).toSeconds(), ((Number) indexes.get("outbox_published_expiry").get("expireAfterSeconds")).longValue());
    }

    @Test
    @DisplayName("a message a consumer cannot process is delivered ten times and set aside, and the next one is processed")
    void unprocessableMessageIsParked() throws Exception {
        String kind = "it.consumed-" + UUID.randomUUID();
        AtomicInteger deliveries = new AtomicInteger();
        AtomicBoolean nextProcessed = new AtomicBoolean();
        consumers.subscribe("it-worker-" + UUID.randomUUID(), kind + ".*", (subject, payload) -> Mono.defer(() -> {
            if (subject.endsWith("good")) {
                nextProcessed.set(true);
                return Mono.empty();
            }
            deliveries.incrementAndGet();
            return Mono.error(new IllegalStateException("a defect"));
        }));
        String bad = "thinklab." + kind + ".bad";

        publisher.publish(OutboxEvent.newEvent(bad, "{\"n\":1}")).block();
        publisher.publish(OutboxEvent.newEvent("thinklab." + kind + ".good", "{}")).block();

        Document parked = awaitDocument(ParkedEventStore.COLLECTION, Filters.eq("subject", bad));
        assertEquals("{\"n\":1}", parked.getString("payloadJson"));
        assertEquals("java.lang.IllegalStateException: a defect", parked.getString("lastError"));
        assertEquals(10, deliveries.get());
        assertTrue(nextProcessed.get());
        Thread.sleep(500);
        assertEquals(10, deliveries.get(), "a message set aside does not come back");
    }
}
