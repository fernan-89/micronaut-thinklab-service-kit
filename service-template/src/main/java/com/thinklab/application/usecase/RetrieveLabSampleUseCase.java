package com.thinklab.application.usecase;

import com.thinklab.application.dto.response.AuditEntryResponse;
import com.thinklab.application.dto.response.LabSampleResponse;
import com.thinklab.application.mapper.LabSampleMapper;
import com.thinklab.domain.exception.LabSampleNotFoundException;
import com.thinklab.domain.model.LabSample;
import com.thinklab.domain.model.LabSample.Status;
import com.thinklab.domain.repository.LabSampleRepository;
import com.thinklab.kit.page.Page;
import com.thinklab.kit.page.PageRequest;
import jakarta.inject.Singleton;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.UUID;

/** Behavior Qualifiers: {@code retrieve}, one or all of the organisation, and {@code audit-log/retrieve}. */
@Singleton
public class RetrieveLabSampleUseCase {

    private final LabSampleRepository repository;

    public RetrieveLabSampleUseCase(LabSampleRepository repository) {
        this.repository = repository;
    }

    public Mono<LabSampleResponse> byId(UUID id, UUID organisationId) {
        return owned(id, organisationId).map(LabSampleMapper::toResponse);
    }

    public Mono<Page<LabSampleResponse>> all(UUID organisationId, Status status, PageRequest part) {
        return repository.findAll(organisationId, status, part).map(page -> page.map(LabSampleMapper::toResponse));
    }

    public Mono<List<AuditEntryResponse>> auditLog(UUID id, UUID organisationId) {
        return owned(id, organisationId).map(labSample -> labSample.getAuditTrail().stream().map(LabSampleMapper::toResponse).toList());
    }

    private Mono<LabSample> owned(UUID id, UUID organisationId) {
        return repository.findById(id, organisationId).switchIfEmpty(Mono.error(() -> new LabSampleNotFoundException(id)));
    }
}
