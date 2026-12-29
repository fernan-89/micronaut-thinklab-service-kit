package com.thinklab.application.usecase;

import com.thinklab.application.dto.request.LabSampleRequest;
import com.thinklab.domain.exception.LabSampleNotFoundException;
import com.thinklab.domain.model.LabSample;
import com.thinklab.domain.model.LabSample.AuditEntry;
import com.thinklab.domain.repository.LabSampleRepository;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;

import java.util.UUID;
import java.util.function.Function;

/** Behavior Qualifiers: {@code update} and {@code control/*}. Each one loads, lets the domain decide, and saves guarded by the status it loaded. */
@Singleton
public class ChangeLabSampleUseCase {

    private static final Logger log = LoggerFactory.getLogger(ChangeLabSampleUseCase.class);

    private final LabSampleRepository repository;

    public ChangeLabSampleUseCase(LabSampleRepository repository) {
        this.repository = repository;
    }

    public Mono<Void> update(UUID id, UUID organisationId, LabSampleRequest request, String executor) {
        return change("update", id, organisationId, labSample -> labSample.update(request.name(), request.description(), executor));
    }

    public Mono<Void> deactivate(UUID id, UUID organisationId, String executor) {
        return change("deactivate", id, organisationId, labSample -> labSample.deactivate(executor));
    }

    public Mono<Void> activate(UUID id, UUID organisationId, String executor) {
        return change("activate", id, organisationId, labSample -> labSample.activate(executor));
    }

    private Mono<Void> change(String action, UUID id, UUID organisationId, Function<LabSample, AuditEntry> decision) {
        log.info("[USE CASE] {} on ID: {}", action, id);
        return repository.findById(id, organisationId)
                .switchIfEmpty(Mono.error(() -> new LabSampleNotFoundException(id)))
                .flatMap(labSample -> {
                    AuditEntry entry = decision.apply(labSample);
                    return repository.save(labSample, entry);
                });
    }
}
