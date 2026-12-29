package com.thinklab.kit.data;

import com.mongodb.reactivestreams.client.MongoClient;
import com.mongodb.MongoException;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.IndexModel;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;
import com.thinklab.kit.test.Containers;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.test.support.TestPropertyProvider;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.bson.Document;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@link MongoIndexInitializer} in a real context: the declared indexes exist once the application has started. */
@MicronautTest(transactional = false)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class MongoIndexInitializerIT implements TestPropertyProvider {

    private static final String DATABASE = "kit_indexes_it";

    @Override
    public Map<String, String> getProperties() {
        return Map.of("mongodb.uri", Containers.mongoUri(DATABASE), "mongodb.uuid-representation", "STANDARD");
    }

    @Inject
    MongoClient mongoClient;

    @Test
    @DisplayName("the @Indexes of a @MappedEntity are created on startup, with their unique flag, name and stored field names")
    void declaredIndexesAreCreated() {
        List<Document> indexes = Flux.from(mongoClient.getDatabase(DATABASE).getCollection("indexed_widget").listIndexes())
                .collectList().block();

        assertTrue(indexes.stream().anyMatch(i -> i.get("key", Document.class).equals(new Document("tenantId", 1).append("status", 1))),
                () -> "indexes: " + indexes);
        Document code = indexes.stream().filter(i -> "uq_widget_code".equals(i.getString("name"))).findFirst().orElseThrow();
        assertEquals(new Document("code", 1), code.get("key", Document.class));
        assertTrue(code.getBoolean("unique"));
        assertTrue(indexes.stream().anyMatch(i -> i.get("key", Document.class).equals(new Document("ext_ref", 1))),
                () -> "indexes: " + indexes);
    }

    @Singleton
    static class WidgetIndexes implements DeclaredIndexes {
        @Override
        public String collection() {
            return "raw_widgets";
        }

        @Override
        public List<IndexModel> indexes() {
            return List.of(new IndexModel(Indexes.ascending("organisationId", "name"), new IndexOptions().unique(true).name("raw_widget_name")
                    .partialFilterExpression(Filters.eq("status", "ACTIVE"))));
        }
    }

    public static class RawWidget {
        private UUID id;
        private String name;
        private String status;

        public UUID getId() { return id; }
        public void setId(UUID id) { this.id = id; }
        public String getName() { return name; }
        public void setName(String name) { this.name = name; }
        public String getStatus() { return status; }
        public void setStatus(String status) { this.status = status; }
    }

    @Inject
    ServiceDatabase database;

    private Mono<?> insert(String name, String status) {
        RawWidget widget = new RawWidget();
        widget.setId(UUID.randomUUID());
        widget.setName(name);
        widget.setStatus(status);
        return Mono.from(database.collection("raw_widgets", RawWidget.class).insertOne(widget));
    }

    @Test
    @DisplayName("an index a service declares exists with its options, and the write it refuses is recognised by its name")
    void indexesOfTheDriver() {
        insert("printer", "ACTIVE").block();
        insert("printer", "RETIRED").block();

        MongoException refused = assertThrows(MongoException.class, () -> insert("printer", "ACTIVE").block());

        assertTrue(MongoFailures.isDuplicateKey(refused, "raw_widget_name"), refused::toString);
        assertEquals(2, Mono.from(database.collection("raw_widgets").countDocuments()).block());
    }
}
