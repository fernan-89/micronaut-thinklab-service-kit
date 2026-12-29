package com.thinklab.kit.hash;

import io.micronaut.http.annotation.Body;
import io.micronaut.http.annotation.Header;
import io.micronaut.http.annotation.Post;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.serde.annotation.Serdeable;
import reactor.core.publisher.Mono;

import java.util.UUID;

/** The Hash Token Registry over HTTP. The service sets its address in {@code micronaut.http.services.hash-service.url}. */
@Client(id = "hash-service", path = "/hash-token-registry/v1")
interface HashApiClient {

    @Post("/initiate")
    Mono<HashTokenResponse> initiate(
            @Header("X-Tenant-Id") String tenantId,
            @Header("X-Source-Service") String sourceService,
            @Header("X-Executor") String executor,
            @Body InitiateHashRequest request
    );

    @Serdeable
    record InitiateHashRequest(String payload, String algorithm, boolean asSerialKey) {}

    @Serdeable
    record HashTokenResponse(UUID id, String generatedHash) {}
}
