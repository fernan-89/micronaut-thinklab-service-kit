package com.thinklab.domain.repository;

import com.thinklab.domain.model.LabSample;
import com.thinklab.domain.model.LabSample.AuditEntry;
import com.thinklab.domain.model.LabSample.Status;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.UUID;

/** Outbound Port for the persistence. Every read is of one organisation: what belongs to another one is not found. */
public interface LabSampleRepository {

    /** A name already used in the organisation is {@link com.thinklab.domain.exception.DuplicateLabSampleException}. */
    Mono<LabSample> create(LabSample labSample);

    Mono<LabSample> findById(UUID id, UUID organisationId);

    /** Oldest first; every status when {@code status} is null. */
    Flux<LabSample> findAll(UUID organisationId, Status status);

    /**
     * Guarded write: it applies only if the stored status is still the one the change started from, the {@code fromStatus} of the entry. Of two
     * requests that read the same status and change it, one wins and the other is
     * {@link com.thinklab.domain.exception.InvalidLabSampleStatusException}.
     */
    Mono<Void> save(LabSample labSample, AuditEntry entry);
}
