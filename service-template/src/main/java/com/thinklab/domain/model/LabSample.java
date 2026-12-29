package com.thinklab.domain.model;

import com.thinklab.domain.exception.InvalidLabSampleStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Aggregate Root (BIAN Control Record) of the {@code it-lab-sample-registry} Service Domain. It is never deleted: one that is no longer used is
 * deactivated. Every change leaves an {@link AuditEntry}.
 */
public class LabSample {

    public static final int MAX_NAME_LENGTH = 80;
    public static final int MAX_DESCRIPTION_LENGTH = 400;

    private final UUID id;
    private final UUID organisationId;
    private String name;
    private String description;
    private Status status;
    private final Instant createdAt;
    private Instant updatedAt;
    private final List<AuditEntry> auditTrail;

    /** As it is stored. A new one starts at {@link #createNew}. */
    public LabSample(UUID id, UUID organisationId, String name, String description, Status status, Instant createdAt, Instant updatedAt, List<AuditEntry> auditTrail) {
        this.id = Objects.requireNonNull(id, "id");
        this.organisationId = Objects.requireNonNull(organisationId, "organisationId");
        this.name = Objects.requireNonNull(name, "name");
        this.description = description;
        this.status = Objects.requireNonNull(status, "status");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt");
        this.auditTrail = new ArrayList<>(auditTrail);
    }

    /** Behavior Qualifier: {@code initiate}. */
    public static LabSample createNew(UUID id, UUID organisationId, String name, String description, String executor) {
        requireText(name, description);
        Instant now = Instant.now();
        LabSample created = new LabSample(id, organisationId, name, description, Status.ACTIVE, now, now, List.of());
        created.auditTrail.add(new AuditEntry(now, "INITIATED", executor, null, Status.ACTIVE));
        return created;
    }

    /** Behavior Qualifier: {@code update}. The whole definition again, in any status. */
    public AuditEntry update(String newName, String newDescription, String executor) {
        requireText(newName, newDescription);
        this.name = newName;
        this.description = newDescription;
        return record("UPDATED", executor, status);
    }

    /** Behavior Qualifier: {@code control/deactivate}. ACTIVE to INACTIVE. */
    public AuditEntry deactivate(String executor) {
        requireStatus(Status.ACTIVE);
        return record("DEACTIVATED", executor, Status.INACTIVE);
    }

    /** Behavior Qualifier: {@code control/activate}. INACTIVE to ACTIVE. */
    public AuditEntry activate(String executor) {
        requireStatus(Status.INACTIVE);
        return record("ACTIVATED", executor, Status.ACTIVE);
    }

    private AuditEntry record(String action, String executor, Status to) {
        AuditEntry entry = new AuditEntry(Instant.now(), action, executor, status, to);
        this.status = to;
        this.updatedAt = entry.occurredAt();
        this.auditTrail.add(entry);
        return entry;
    }

    private void requireStatus(Status expected) {
        if (status != expected) {
            throw new InvalidLabSampleStatusException("The lab sample is " + status + ", and this needs it to be " + expected + ".");
        }
    }

    private static void requireText(String name, String description) {
        if (name == null || name.isBlank() || name.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("The name is mandatory, up to " + MAX_NAME_LENGTH + " characters.");
        }
        if (description != null && description.length() > MAX_DESCRIPTION_LENGTH) {
            throw new IllegalArgumentException("The description has up to " + MAX_DESCRIPTION_LENGTH + " characters.");
        }
    }

    public UUID getId() { return id; }
    public UUID getOrganisationId() { return organisationId; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public Status getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public List<AuditEntry> getAuditTrail() { return List.copyOf(auditTrail); }

    public enum Status { ACTIVE, INACTIVE }

    /** One change: who made it, when, and the status before (none for the first) and after. */
    public record AuditEntry(Instant occurredAt, String action, String executor, Status fromStatus, Status toStatus) {
    }
}
