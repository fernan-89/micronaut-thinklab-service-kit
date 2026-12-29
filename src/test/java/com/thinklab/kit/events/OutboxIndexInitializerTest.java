package com.thinklab.kit.events;

import com.mongodb.client.model.IndexModel;
import com.mongodb.reactivestreams.client.MongoClient;
import com.mongodb.reactivestreams.client.MongoCollection;
import com.mongodb.reactivestreams.client.MongoDatabase;
import io.micronaut.context.event.StartupEvent;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class OutboxIndexInitializerTest {

    private final MongoCollection<Document> outbox = mock(MongoCollection.class);
    private OutboxIndexInitializer initializer;

    @BeforeEach
    void setUp() {
        MongoClient client = mock(MongoClient.class);
        MongoDatabase database = mock(MongoDatabase.class);
        when(client.getDatabase("events_db")).thenReturn(database);
        when(database.getCollection("outbox_events")).thenReturn(outbox);
        initializer = new OutboxIndexInitializer(client, "mongodb://localhost:27017/events_db", new EventsProperties());
    }

    @Test
    @DisplayName("one index to search by, and one that expires what was published after 7 days")
    void indexes() {
        ArgumentCaptor<List<IndexModel>> created = ArgumentCaptor.forClass(List.class);
        when(outbox.createIndexes(created.capture())).thenReturn(Flux.just("a", "b"));

        initializer.onApplicationEvent(mock(StartupEvent.class));

        IndexModel pending = created.getValue().get(0);
        assertEquals(List.of("publishedAt", "parkedAt", "occurredAt"), List.copyOf(pending.getKeys().toBsonDocument().keySet()));
        assertNull(pending.getOptions().getExpireAfter(TimeUnit.DAYS));
        IndexModel expiry = created.getValue().get(1);
        assertEquals(List.of("publishedAt"), List.copyOf(expiry.getKeys().toBsonDocument().keySet()));
        assertEquals(7, expiry.getOptions().getExpireAfter(TimeUnit.DAYS));
    }

    @Test
    @DisplayName("an index that cannot be created does not stop the service")
    void failOpen() {
        when(outbox.createIndexes(anyList())).thenReturn(Flux.error(new IllegalStateException("mongo down")));

        assertDoesNotThrow(() -> initializer.onApplicationEvent(mock(StartupEvent.class)));
    }
}
