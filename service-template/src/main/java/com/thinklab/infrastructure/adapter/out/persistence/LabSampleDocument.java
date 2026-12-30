package com.thinklab.infrastructure.adapter.out.persistence;

import com.thinklab.domain.model.LabSample;
import com.thinklab.domain.model.LabSample.AuditEntry;
import com.thinklab.domain.model.LabSample.Status;
import org.bson.codecs.pojo.annotations.BsonId;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** How MongoDB keeps it. A list reads it without the trail, which then is null here and empty in the domain. */
public record LabSampleDocument(@BsonId UUID id, UUID organisationId, String name, String description, String status, Instant createdAt, Instant updatedAt,
                                List<AuditEntryDocument> auditTrail) {

    static LabSampleDocument of(LabSample labSample) {
        return new LabSampleDocument(labSample.getId(), labSample.getOrganisationId(), labSample.getName(), labSample.getDescription(),
                labSample.getStatus().name(), labSample.getCreatedAt(), labSample.getUpdatedAt(),
                labSample.getAuditTrail().stream().map(AuditEntryDocument::of).toList());
    }

    LabSample toDomain() {
        return new LabSample(id, organisationId, name, description, Status.valueOf(status), createdAt, updatedAt,
                Objects.requireNonNullElse(auditTrail, List.<AuditEntryDocument>of()).stream().map(AuditEntryDocument::toDomain).toList());
    }

    public record AuditEntryDocument(Instant occurredAt, String action, String executor, String fromStatus, String toStatus) {

        static AuditEntryDocument of(AuditEntry entry) {
            return new AuditEntryDocument(entry.occurredAt(), entry.action(), entry.executor(),
                    entry.fromStatus() == null ? null : entry.fromStatus().name(), entry.toStatus().name());
        }

        AuditEntry toDomain() {
            return new AuditEntry(occurredAt, action, executor, fromStatus == null ? null : Status.valueOf(fromStatus), Status.valueOf(toStatus));
        }
    }
}
