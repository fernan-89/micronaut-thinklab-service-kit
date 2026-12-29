package com.thinklab.kit.events;

import com.mongodb.ConnectionString;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReplaceOptions;
import com.mongodb.reactivestreams.client.MongoClient;
import io.micronaut.context.annotation.Property;
import io.micronaut.context.annotation.Requires;
import jakarta.inject.Singleton;
import org.bson.Document;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.Date;

/** Where a consumer sets aside a message it cannot process, whole and with the reason, in the service's own database. */
@Singleton
@Requires(property = "thinklab.events.enabled", value = "true")
@Requires(beans = MongoClient.class)
public class ParkedEventStore {

    static final String COLLECTION = "parked_events";

    private final MongoClient mongoClient;
    private final String database;

    public ParkedEventStore(MongoClient mongoClient, @Property(name = "mongodb.uri") String mongoUri) {
        this.mongoClient = mongoClient;
        this.database = new ConnectionString(mongoUri).getDatabase();
    }

    /** Parking the same message twice (a crash before the broker heard of it) leaves one document. */
    Mono<Void> park(String id, String consumer, String subject, String payloadJson, String reason) {
        Document parked = new Document("_id", id)
                .append("consumer", consumer)
                .append("subject", subject)
                .append("payloadJson", payloadJson)
                .append("lastError", reason)
                .append("parkedAt", Date.from(Instant.now()));
        return Mono.from(mongoClient.getDatabase(database).getCollection(COLLECTION)
                .replaceOne(Filters.eq("_id", id), parked, new ReplaceOptions().upsert(true))).then();
    }
}
