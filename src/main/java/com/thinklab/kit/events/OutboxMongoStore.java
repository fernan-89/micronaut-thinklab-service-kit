package com.thinklab.kit.events;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Sorts;
import com.mongodb.client.model.Updates;
import com.mongodb.reactivestreams.client.ClientSession;
import com.mongodb.reactivestreams.client.MongoClient;
import com.mongodb.reactivestreams.client.MongoCollection;
import com.thinklab.kit.data.ServiceDatabase;
import io.micronaut.context.annotation.Property;
import io.micronaut.context.annotation.Requires;
import io.micronaut.core.annotation.Introspected;
import io.micronaut.core.annotation.Nullable;
import io.micronaut.data.connection.reactive.ReactorConnectionOperations;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.bson.conversions.Bson;
import org.bson.codecs.pojo.annotations.BsonId;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Generic, Mongo-backed {@link OutboxStore}. Every service that turns on {@code thinklab.events.enabled}
 * gets this bean for free instead of hand-writing its own Mongo adapter — the database name is derived
 * from the same {@code mongodb.uri} property the service already configures (same trick as
 * {@link com.thinklab.kit.health.MongoWarmupObserver}), so no service-specific wiring is needed.
 */
@Singleton
@Requires(property = "thinklab.events.enabled", value = "true")
@Requires(beans = MongoClient.class)
@Requires(property = "mongodb.uri")
public class OutboxMongoStore implements OutboxStore {

    private final MongoClient mongoClient;
    private final ServiceDatabase database;
    private final String collectionName;
    private final ReactorConnectionOperations<ClientSession> connectionOperations;

    @Inject
    public OutboxMongoStore(MongoClient mongoClient, @Property(name = "mongodb.uri") String mongoUri, EventsProperties properties,
                             @Nullable ReactorConnectionOperations<ClientSession> connectionOperations) {
        this.mongoClient = Objects.requireNonNull(mongoClient, "Infrastructure constraint violated: MongoClient cannot be null.");
        Objects.requireNonNull(properties, "Infrastructure constraint violated: EventsProperties cannot be null.");
        this.database = new ServiceDatabase(mongoClient, Objects.requireNonNull(mongoUri, "Infrastructure constraint violated: mongodb.uri cannot be null."));
        this.collectionName = properties.getOutboxCollection();
        this.connectionOperations = connectionOperations;
    }

    private MongoCollection<OutboxEventDocument> getCollection() {
        return collectionOf(mongoClient);
    }

    private MongoCollection<OutboxEventDocument> collectionOf(MongoClient client) {
        return database.collection(client, collectionName, OutboxEventDocument.class);
    }

    @Override
    public Mono<OutboxEvent> append(OutboxEvent event) {
        Objects.requireNonNull(event, "Infrastructure constraint violated: OutboxEvent cannot be null.");
        OutboxEventDocument document = OutboxEventDocument.fromDomain(event);
        return currentSession()
                .flatMap(session -> Mono.from(collectionOf(clientOf(session)).insertOne(session, document)))
                .switchIfEmpty(Mono.defer(() -> Mono.from(getCollection().insertOne(document))))
                .thenReturn(event);
    }

    /**
     * If the caller wrapped this append inside a Micronaut Data {@code @Transactional} boundary that
     * already opened a MongoDB session (kit ADR-003's 0.4.2 addendum: real multi-document transactions,
     * now that the platform runs MongoDB as a single-node replica set), joins that same session so the
     * append is part of the same atomic write instead of its own, independent one. No ambient session
     * (events published outside a transaction, or a service without Micronaut Data Mongo on its runtime
     * classpath at all — {@code connectionOperations} is then null) falls back to the original standalone
     * write, unchanged.
     */
    private Mono<ClientSession> currentSession() {
        if (connectionOperations == null) {
            return Mono.empty();
        }
        return Mono.deferContextual(context -> connectionOperations.findConnectionStatus(context)
                .map(status -> Mono.just(status.getConnection()))
                .orElseGet(Mono::empty));
    }

    /**
     * The driver only accepts a session on an operation of the {@link MongoClient} that started it. The
     * {@code MongoClient} bean is {@code @Refreshable} in micronaut-mongo-reactive, so the proxy injected
     * here and the one Micronaut Data opened the session with can front different client instances
     * (found by the Testcontainers integration test: "ClientSession from same MongoClient"). Writing
     * through the session's own originator always satisfies that rule.
     */
    private MongoClient clientOf(ClientSession session) {
        return session.getOriginator() instanceof MongoClient originator ? originator : mongoClient;
    }

    @Override
    public Flux<OutboxEvent> findUnpublished(int batchSize) {
        return Flux.from(getCollection()
                        .find(Filters.and(Filters.eq("publishedAt", null), Filters.eq("parkedAt", null)))
                        .sort(Sorts.ascending("occurredAt"))
                        .limit(batchSize))
                .map(OutboxEventDocument::toDomain);
    }

    @Override
    public Mono<Void> markPublished(UUID eventId) {
        Objects.requireNonNull(eventId, "Infrastructure constraint violated: eventId cannot be null.");
        return Mono.from(getCollection().updateOne(Filters.eq("_id", eventId), Updates.set("publishedAt", Instant.now())))
                .then();
    }

    @Override
    public Mono<Void> markRefused(UUID eventId, String reason, boolean park) {
        Objects.requireNonNull(eventId, "Infrastructure constraint violated: eventId cannot be null.");
        Bson refusal = Updates.combine(Updates.inc("attempts", 1), Updates.set("lastError", reason));
        return Mono.from(getCollection().updateOne(Filters.eq("_id", eventId),
                        park ? Updates.combine(refusal, Updates.set("parkedAt", Instant.now())) : refusal))
                .then();
    }

    // Must be public: the BSON PojoCodecProvider reflects into the getters, and a public method on a
    // package-private class is not reflectively accessible (found live: IllegalAccessException /
    // CodecConfigurationException on every outbox append, only surfaced once a real Mongo write ran).
    @Introspected
    public static final class OutboxEventDocument {

        @BsonId
        private UUID id;
        private String subject;
        private String payloadJson;
        private Instant occurredAt;
        private Instant publishedAt;
        private int attempts;
        private String lastError;
        private Instant parkedAt;

        static OutboxEventDocument fromDomain(OutboxEvent event) {
            OutboxEventDocument doc = new OutboxEventDocument();
            doc.setId(event.id());
            doc.setSubject(event.subject());
            doc.setPayloadJson(event.payloadJson());
            doc.setOccurredAt(event.occurredAt());
            doc.setPublishedAt(event.publishedAt());
            doc.setAttempts(event.attempts());
            return doc;
        }

        OutboxEvent toDomain() {
            return new OutboxEvent(getId(), getSubject(), getPayloadJson(), getOccurredAt(), getPublishedAt(), getAttempts());
        }

        public UUID getId() { return id; }
        public void setId(UUID id) { this.id = id; }
        public String getSubject() { return subject; }
        public void setSubject(String subject) { this.subject = subject; }
        public String getPayloadJson() { return payloadJson; }
        public void setPayloadJson(String payloadJson) { this.payloadJson = payloadJson; }
        public Instant getOccurredAt() { return occurredAt; }
        public void setOccurredAt(Instant occurredAt) { this.occurredAt = occurredAt; }
        public Instant getPublishedAt() { return publishedAt; }
        public void setPublishedAt(Instant publishedAt) { this.publishedAt = publishedAt; }
        public int getAttempts() { return attempts; }
        public void setAttempts(int attempts) { this.attempts = attempts; }
        public String getLastError() { return lastError; }
        public void setLastError(String lastError) { this.lastError = lastError; }
        public Instant getParkedAt() { return parkedAt; }
        public void setParkedAt(Instant parkedAt) { this.parkedAt = parkedAt; }
    }
}
