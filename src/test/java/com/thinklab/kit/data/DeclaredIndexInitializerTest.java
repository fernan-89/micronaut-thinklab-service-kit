package com.thinklab.kit.data;

import com.mongodb.MongoTimeoutException;
import com.mongodb.client.model.IndexModel;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;
import com.mongodb.reactivestreams.client.MongoCollection;
import io.micronaut.context.event.StartupEvent;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class DeclaredIndexInitializerTest {

    private static final IndexModel BY_NAME = new IndexModel(Indexes.ascending("organisationId", "name"), new IndexOptions().unique(true).name("by_name"));
    private static final IndexModel BY_STATUS = new IndexModel(Indexes.ascending("status"), new IndexOptions().name("by_status"));

    private final MongoCollection<Document> collection = mock(MongoCollection.class);
    private DeclaredIndexInitializer initializer;

    @BeforeEach
    void setUp() {
        ServiceDatabase database = mock(ServiceDatabase.class);
        when(database.collection("vendors")).thenReturn(collection);
        initializer = new DeclaredIndexInitializer(database, List.of(new DeclaredIndexes() {
            @Override
            public String collection() {
                return "vendors";
            }

            @Override
            public List<IndexModel> indexes() {
                return List.of(BY_NAME, BY_STATUS);
            }
        }));
    }

    @Test
    @DisplayName("creates each index with its keys and its options, and one that cannot be created does not stop the next")
    void creates() {
        when(collection.createIndex(BY_NAME.getKeys(), BY_NAME.getOptions())).thenReturn(Mono.error(new IllegalStateException("conflict")));
        when(collection.createIndex(BY_STATUS.getKeys(), BY_STATUS.getOptions())).thenReturn(Mono.just("by_status"));

        initializer.onApplicationEvent(mock(StartupEvent.class));

        verify(collection).createIndex(BY_STATUS.getKeys(), BY_STATUS.getOptions());
    }

    @Test
    @DisplayName("a server that does not answer ends the attempt, instead of making the service wait once per index")
    void unreachable() {
        when(collection.createIndex(any(Bson.class), any(IndexOptions.class))).thenReturn(Mono.error(new MongoTimeoutException("no server")));

        initializer.onApplicationEvent(mock(StartupEvent.class));

        verify(collection, times(1)).createIndex(any(Bson.class), any(IndexOptions.class));
    }
}
