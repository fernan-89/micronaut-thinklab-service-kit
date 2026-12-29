package com.thinklab.kit.events;

import com.mongodb.ConnectionString;
import com.mongodb.client.model.IndexModel;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;
import com.mongodb.reactivestreams.client.MongoClient;
import io.micronaut.context.annotation.Property;
import io.micronaut.context.annotation.Requires;
import io.micronaut.context.event.ApplicationEventListener;
import io.micronaut.context.event.StartupEvent;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * The two indexes of the outbox (kit ADR-009): the one the relay searches by at every tick, and the one MongoDB itself
 * uses to delete an event {@value #KEEP_PUBLISHED_DAYS} days after it was published. An event that was not published has
 * no date there, so it is never deleted. Fail-open, like {@link NatsStreamInitializer}.
 */
@Singleton
@Requires(property = "thinklab.events.enabled", value = "true")
@Requires(property = "thinklab.mongo.create-indexes", notEquals = "false")
@Requires(beans = MongoClient.class)
public class OutboxIndexInitializer implements ApplicationEventListener<StartupEvent> {

    private static final Logger log = LoggerFactory.getLogger(OutboxIndexInitializer.class);

    static final long KEEP_PUBLISHED_DAYS = 7;
    private static final Duration TIMEOUT = Duration.ofSeconds(35);

    private final MongoClient mongoClient;
    private final String database;
    private final String collection;

    public OutboxIndexInitializer(MongoClient mongoClient, @Property(name = "mongodb.uri") String mongoUri, EventsProperties properties) {
        this.mongoClient = mongoClient;
        this.database = new ConnectionString(mongoUri).getDatabase();
        this.collection = properties.getOutboxCollection();
    }

    @Override
    public void onApplicationEvent(StartupEvent event) {
        List<IndexModel> indexes = List.of(
                new IndexModel(Indexes.ascending("publishedAt", "parkedAt", "occurredAt"), new IndexOptions().name("outbox_pending")),
                new IndexModel(Indexes.ascending("publishedAt"),
                        new IndexOptions().name("outbox_published_expiry").expireAfter(KEEP_PUBLISHED_DAYS, TimeUnit.DAYS)));
        try {
            List<String> names = Flux.from(mongoClient.getDatabase(database).getCollection(collection).createIndexes(indexes))
                    .collectList().block(TIMEOUT);
            log.info("[EVENTS] Ensured the indexes {} on [{}.{}]", names, database, collection);
        } catch (RuntimeException e) {
            log.error("[EVENTS] Could not create the indexes of [{}.{}]; the relay works, slower, and published events stay. Reason: {}",
                    database, collection, e.getMessage());
        }
    }
}
