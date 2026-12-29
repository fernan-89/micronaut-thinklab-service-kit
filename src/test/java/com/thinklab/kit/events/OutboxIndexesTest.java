package com.thinklab.kit.events;

import com.mongodb.client.model.IndexModel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class OutboxIndexesTest {

    @Test
    @DisplayName("one index to search by, and one that expires what was published after 7 days")
    void indexes() {
        OutboxIndexes outbox = new OutboxIndexes(new EventsProperties());

        assertEquals("outbox_events", outbox.collection());
        IndexModel pending = outbox.indexes().get(0);
        assertEquals(List.of("publishedAt", "parkedAt", "occurredAt"), List.copyOf(pending.getKeys().toBsonDocument().keySet()));
        assertNull(pending.getOptions().getExpireAfter(TimeUnit.DAYS));
        IndexModel expiry = outbox.indexes().get(1);
        assertEquals(List.of("publishedAt"), List.copyOf(expiry.getKeys().toBsonDocument().keySet()));
        assertEquals(7, expiry.getOptions().getExpireAfter(TimeUnit.DAYS));
    }
}
