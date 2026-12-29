package com.thinklab.infrastructure.adapter.out.persistence;

import com.mongodb.MongoWriteException;
import com.mongodb.ServerAddress;
import com.mongodb.WriteError;
import com.mongodb.client.result.InsertOneResult;
import com.mongodb.client.result.UpdateResult;
import com.mongodb.reactivestreams.client.FindPublisher;
import com.mongodb.reactivestreams.client.MongoCollection;
import com.thinklab.domain.exception.DuplicateLabSampleException;
import com.thinklab.domain.exception.InvalidLabSampleStatusException;
import com.thinklab.domain.model.LabSample;
import com.thinklab.domain.model.LabSample.AuditEntry;
import com.thinklab.domain.model.LabSample.Status;
import com.thinklab.kit.data.ServiceDatabase;
import com.thinklab.kit.page.PageRequest;
import org.bson.BsonDocument;
import org.bson.BsonNull;
import org.bson.conversions.Bson;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.reactivestreams.Subscriber;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** What each failure becomes and which filters are sent. That MongoDB obeys them is proved in the integration suite. */
@SuppressWarnings("unchecked")
class LabSampleMongoRepositoryAdapterTest {

    private static final MongoWriteException REPEATED = failure(11000);
    private static final MongoWriteException OTHER = failure(2);

    private final MongoCollection<LabSampleDocument> collection = mock(MongoCollection.class);
    private final LabSample labSample = LabSample.createNew(UUID.randomUUID(), UUID.randomUUID(), "First", null, "op-1");
    private LabSampleMongoRepositoryAdapter adapter;

    private static MongoWriteException failure(int code) {
        return new MongoWriteException(new WriteError(code, "refused", new BsonDocument()), new ServerAddress(), List.of());
    }

    @BeforeEach
    void setUp() {
        ServiceDatabase database = mock(ServiceDatabase.class);
        when(database.collection("lab_samples", LabSampleDocument.class)).thenReturn(collection);
        adapter = new LabSampleMongoRepositoryAdapter(database);
    }

    private ArgumentCaptor<Bson> finds(LabSample found) {
        FindPublisher<LabSampleDocument> publisher = mock(FindPublisher.class, RETURNS_SELF);
        doAnswer(call -> {
            Mono.just(LabSampleDocument.of(found)).subscribe(call.<Subscriber<LabSampleDocument>>getArgument(0));
            return null;
        }).when(publisher).subscribe(any());
        ArgumentCaptor<Bson> filter = ArgumentCaptor.forClass(Bson.class);
        when(collection.find(filter.capture())).thenReturn(publisher);
        return filter;
    }

    @Test
    @DisplayName("what is stored comes back whole, with the first entry of the trail that has no status before it")
    void roundTrip() {
        labSample.deactivate("op-2");
        finds(labSample);

        LabSample found = adapter.findById(labSample.getId(), labSample.getOrganisationId()).block();

        assertEquals(LabSampleDocument.of(labSample), LabSampleDocument.of(found));
        assertEquals(labSample.getAuditTrail(), found.getAuditTrail());
    }

    @Test
    @DisplayName("what a list reads comes without the trail, and is still one of the domain")
    void withoutTrail() {
        LabSampleDocument read = new LabSampleDocument(labSample.getId(), labSample.getOrganisationId(), "First", null, "ACTIVE", labSample.getCreatedAt(), labSample.getUpdatedAt(), null);

        assertEquals(List.of(), read.toDomain().getAuditTrail());
    }

    @Test
    @DisplayName("every read names the organisation, and the status only when it was asked")
    void readsAreScoped() {
        ArgumentCaptor<Bson> filter = finds(labSample);

        adapter.findAll(labSample.getOrganisationId(), null, PageRequest.first()).block();
        assertTrue(filter.getValue().toString().contains("organisationId"));
        assertFalse(filter.getValue().toString().contains("status"));

        adapter.findAll(labSample.getOrganisationId(), Status.INACTIVE, PageRequest.first()).block();
        assertTrue(filter.getValue().toString().contains("organisationId"));
        assertTrue(filter.getValue().toString().contains("INACTIVE"));
    }

    @Test
    @DisplayName("a repeated name is said as such, and any other failure goes on as it is")
    void createFailures() {
        when(collection.insertOne(any())).thenReturn(Mono.just(InsertOneResult.acknowledged(BsonNull.VALUE)), Mono.error(REPEATED), Mono.error(OTHER));

        assertEquals(labSample, adapter.create(labSample).block());
        assertThrows(DuplicateLabSampleException.class, () -> adapter.create(labSample).block());
        assertThrows(MongoWriteException.class, () -> adapter.create(labSample).block());
    }

    @Test
    @DisplayName("a change applies only to the status it started from, and says so when it lost")
    void saveIsGuarded() {
        AuditEntry entry = labSample.deactivate("op-1");
        when(collection.updateOne(any(Bson.class), any(Bson.class)))
                .thenReturn(Mono.just(UpdateResult.acknowledged(1, 1L, null)), Mono.just(UpdateResult.acknowledged(0, 0L, null)), Mono.error(REPEATED));

        adapter.save(labSample, entry).block();
        ArgumentCaptor<Bson> filter = ArgumentCaptor.forClass(Bson.class);
        verify(collection).updateOne(filter.capture(), any(Bson.class));
        assertTrue(filter.getValue().toString().contains("ACTIVE"));
        assertFalse(filter.getValue().toString().contains("INACTIVE"));

        assertThrows(InvalidLabSampleStatusException.class, () -> adapter.save(labSample, entry).block());
        assertThrows(DuplicateLabSampleException.class, () -> adapter.save(labSample, entry).block());
    }

    @Test
    @DisplayName("a name is unique in the organisation, and the list has an index for its order")
    void indexes() {
        LabSampleIndexes indexes = new LabSampleIndexes();

        assertEquals("lab_samples", indexes.collection());
        assertEquals(List.of("organisationId_1_name_1", "organisationId_1_createdAt_-1__id_-1"), indexes.indexes().stream().map(index -> index.getOptions().getName()).toList());
        assertEquals(List.of(true, false), indexes.indexes().stream().map(index -> index.getOptions().isUnique()).toList());
    }
}
