package com.thinklab.infrastructure.adapter.out.persistence;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;
import com.mongodb.reactivestreams.client.MongoCollection;
import com.thinklab.domain.exception.DuplicateLabSampleException;
import com.thinklab.domain.exception.InvalidLabSampleStatusException;
import com.thinklab.domain.model.LabSample;
import com.thinklab.domain.model.LabSample.AuditEntry;
import com.thinklab.domain.model.LabSample.Status;
import com.thinklab.domain.repository.LabSampleRepository;
import com.thinklab.infrastructure.adapter.out.persistence.LabSampleDocument.AuditEntryDocument;
import com.thinklab.kit.data.ListOrder;
import com.thinklab.kit.data.MongoFailures;
import com.thinklab.kit.data.MongoPages;
import com.thinklab.kit.data.ServiceDatabase;
import com.thinklab.kit.page.Page;
import com.thinklab.kit.page.PageRequest;
import jakarta.inject.Singleton;
import org.bson.conversions.Bson;
import reactor.core.publisher.Mono;

import java.util.UUID;

/** The persistence, with the driver of MongoDB. A change is one atomic update that also appends its audit entry. */
@Singleton
public class LabSampleMongoRepositoryAdapter implements LabSampleRepository {

    static final String COLLECTION = "lab_samples";
    static final ListOrder<LabSampleDocument> NEWEST_FIRST = ListOrder.descending("createdAt", LabSampleDocument::createdAt, LabSampleDocument::id);

    private final MongoCollection<LabSampleDocument> collection;

    public LabSampleMongoRepositoryAdapter(ServiceDatabase database) {
        this.collection = database.collection(COLLECTION, LabSampleDocument.class);
    }

    @Override
    public Mono<LabSample> create(LabSample labSample) {
        return Mono.from(collection.insertOne(LabSampleDocument.of(labSample)))
                .thenReturn(labSample)
                .onErrorMap(MongoFailures::isDuplicateKey, failure -> new DuplicateLabSampleException(labSample.getName()));
    }

    @Override
    public Mono<LabSample> findById(UUID id, UUID organisationId) {
        return Mono.from(collection.find(one(id, organisationId)).first()).map(LabSampleDocument::toDomain);
    }

    @Override
    public Mono<Page<LabSample>> findAll(UUID organisationId, Status status, PageRequest part) {
        Bson ofOrganisation = Filters.eq("organisationId", organisationId);
        Bson filter = status == null ? ofOrganisation : Filters.and(ofOrganisation, Filters.eq("status", status.name()));
        return MongoPages.read(collection, filter, NEWEST_FIRST, part, "auditTrail").map(page -> page.map(LabSampleDocument::toDomain));
    }

    @Override
    public Mono<Void> save(LabSample labSample, AuditEntry entry) {
        Bson unchanged = Filters.and(one(labSample.getId(), labSample.getOrganisationId()), Filters.eq("status", entry.fromStatus().name()));
        Bson change = Updates.combine(
                Updates.set("name", labSample.getName()),
                Updates.set("description", labSample.getDescription()),
                Updates.set("status", labSample.getStatus().name()),
                Updates.set("updatedAt", labSample.getUpdatedAt()),
                Updates.push("auditTrail", AuditEntryDocument.of(entry)));
        return Mono.from(collection.updateOne(unchanged, change))
                .onErrorMap(MongoFailures::isDuplicateKey, failure -> new DuplicateLabSampleException(labSample.getName()))
                .flatMap(result -> result.getMatchedCount() == 1 ? Mono.empty()
                        : Mono.error(new InvalidLabSampleStatusException("Someone else changed it first; read it again and retry.")));
    }

    private static Bson one(UUID id, UUID organisationId) {
        return Filters.and(Filters.eq("_id", id), Filters.eq("organisationId", organisationId));
    }
}
