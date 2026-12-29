package com.thinklab.application.usecase;

import com.thinklab.application.dto.request.LabSampleRequest;
import com.thinklab.application.dto.response.LabSampleResponse;
import com.thinklab.application.mapper.LabSampleMapper;
import com.thinklab.domain.model.LabSample;
import com.thinklab.domain.repository.LabSampleRepository;
import com.thinklab.kit.domain.HashServicePort;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;

import java.util.UUID;

/** Behavior Qualifier: {@code initiate}. The id comes from the Hash Token Registry. */
@Singleton
public class InitiateLabSampleUseCase {

    private static final Logger log = LoggerFactory.getLogger(InitiateLabSampleUseCase.class);

    private final HashServicePort hashService;
    private final LabSampleRepository repository;

    public InitiateLabSampleUseCase(HashServicePort hashService, LabSampleRepository repository) {
        this.hashService = hashService;
        this.repository = repository;
    }

    public Mono<LabSampleResponse> execute(UUID organisationId, LabSampleRequest request, String executor) {
        log.info("[USE CASE] Initiating in organisation: {}", organisationId);
        return hashService.generateSovereignId("lab-sample-creation")
                .map(id -> LabSample.createNew(id, organisationId, request.name(), request.description(), executor))
                .flatMap(repository::create)
                .map(LabSampleMapper::toResponse);
    }
}
