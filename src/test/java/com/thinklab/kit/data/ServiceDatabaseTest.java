package com.thinklab.kit.data;

import com.mongodb.MongoException;
import com.mongodb.MongoWriteException;
import com.mongodb.ServerAddress;
import com.mongodb.WriteError;
import com.mongodb.reactivestreams.client.MongoClient;
import com.mongodb.reactivestreams.client.MongoCollection;
import com.mongodb.reactivestreams.client.MongoDatabase;
import org.bson.BsonDocument;
import org.bson.Document;
import org.bson.codecs.configuration.CodecRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class ServiceDatabaseTest {

    public static class Vendor {
        private String name;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }
    }

    @Test
    @DisplayName("gives the collections of the database the address names, able to read a plain class")
    void collections() {
        MongoClient client = mock(MongoClient.class);
        MongoDatabase mongo = mock(MongoDatabase.class);
        MongoCollection<Document> raw = mock(MongoCollection.class);
        ArgumentCaptor<CodecRegistry> codecs = ArgumentCaptor.forClass(CodecRegistry.class);
        when(client.getDatabase("vendors_db")).thenReturn(mongo);
        when(mongo.getCollection("vendors", Document.class)).thenReturn(raw);
        when(raw.withCodecRegistry(codecs.capture())).thenReturn(raw);

        ServiceDatabase database = new ServiceDatabase(client, "mongodb://localhost:27017/vendors_db");

        assertEquals("vendors_db", database.name());
        assertSame(raw, database.collection("vendors"));
        assertNotNull(codecs.getValue().get(Vendor.class));
    }

    @Test
    @DisplayName("an address without a database stops the service: the driver would choose one by itself")
    void noDatabase() {
        assertThrows(IllegalStateException.class, () -> new ServiceDatabase(mock(MongoClient.class), "mongodb://localhost:27017"));
    }

    private static MongoWriteException write(int code, String message) {
        return new MongoWriteException(new WriteError(code, message, new BsonDocument()), new ServerAddress(), Set.of());
    }

    @Test
    @DisplayName("a unique index that refused the write is told apart, and by name")
    void duplicateKey() {
        MongoWriteException duplicate = write(11000, "E11000 duplicate key error collection: x.vendors index: by_name dup key");

        assertTrue(MongoFailures.isDuplicateKey(duplicate));
        assertTrue(MongoFailures.isDuplicateKey(new MongoException(11000, "from findOneAndUpdate")));
        assertFalse(MongoFailures.isDuplicateKey(write(121, "Document failed validation")));
        assertFalse(MongoFailures.isDuplicateKey(new IllegalStateException("E11000")));

        assertTrue(MongoFailures.isDuplicateKey(duplicate, "by_name"));
        assertFalse(MongoFailures.isDuplicateKey(duplicate, "by_tax_id"));
        assertFalse(MongoFailures.isDuplicateKey(write(121, "by_name"), "by_name"));
    }
}
