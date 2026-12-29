package com.thinklab.kit.events;

import com.mongodb.client.model.ReplaceOptions;
import com.mongodb.client.result.UpdateResult;
import com.mongodb.reactivestreams.client.MongoClient;
import com.mongodb.reactivestreams.client.MongoCollection;
import com.mongodb.reactivestreams.client.MongoDatabase;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class ParkedEventStoreTest {

    @Test
    @DisplayName("keeps the message whole, with who could not process it and why")
    void park() {
        MongoClient client = mock(MongoClient.class);
        MongoDatabase database = mock(MongoDatabase.class);
        MongoCollection<Document> collection = mock(MongoCollection.class);
        ArgumentCaptor<Document> parked = ArgumentCaptor.forClass(Document.class);
        ArgumentCaptor<ReplaceOptions> options = ArgumentCaptor.forClass(ReplaceOptions.class);
        when(client.getDatabase("events_db")).thenReturn(database);
        when(database.getCollection("parked_events")).thenReturn(collection);
        when(collection.replaceOne(any(Bson.class), parked.capture(), options.capture()))
                .thenReturn(Mono.just(UpdateResult.acknowledged(0, 0L, null)));

        StepVerifier.create(new ParkedEventStore(client, "mongodb://localhost:27017/events_db")
                .park("worker:42", "worker", "thinklab.x.y", "{}", "a defect")).verifyComplete();

        Document document = parked.getValue();
        assertEquals("worker:42", document.getString("_id"));
        assertEquals("worker", document.getString("consumer"));
        assertEquals("thinklab.x.y", document.getString("subject"));
        assertEquals("{}", document.getString("payloadJson"));
        assertEquals("a defect", document.getString("lastError"));
        assertNotNull(document.getDate("parkedAt"));
        assertTrue(options.getValue().isUpsert());
    }
}
