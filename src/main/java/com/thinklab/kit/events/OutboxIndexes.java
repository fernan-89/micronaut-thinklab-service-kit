package com.thinklab.kit.events;

import com.mongodb.client.model.IndexModel;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;
import com.thinklab.kit.data.DeclaredIndexes;
import io.micronaut.context.annotation.Requires;
import jakarta.inject.Singleton;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * The two indexes of the outbox (kit ADR-009): the one the relay searches by at every tick, and the one MongoDB itself
 * uses to delete an event {@value #KEEP_PUBLISHED_DAYS} days after it was published. An event that was not published has
 * no date there, so it is never deleted.
 */
@Singleton
@Requires(property = "thinklab.events.enabled", value = "true")
class OutboxIndexes implements DeclaredIndexes {

    static final long KEEP_PUBLISHED_DAYS = 7;

    private final String collection;

    OutboxIndexes(EventsProperties properties) {
        this.collection = properties.getOutboxCollection();
    }

    @Override
    public String collection() {
        return collection;
    }

    @Override
    public List<IndexModel> indexes() {
        return List.of(
                new IndexModel(Indexes.ascending("publishedAt", "parkedAt", "occurredAt"), new IndexOptions().name("outbox_pending")),
                new IndexModel(Indexes.ascending("publishedAt"),
                        new IndexOptions().name("outbox_published_expiry").expireAfter(KEEP_PUBLISHED_DAYS, TimeUnit.DAYS)));
    }
}
