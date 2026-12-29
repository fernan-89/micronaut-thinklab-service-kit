package com.thinklab.application.dto.response;

import io.micronaut.core.annotation.Nullable;
import io.micronaut.serde.annotation.Serdeable;

import java.time.Instant;
import java.util.UUID;

@Serdeable
public record LabSampleResponse(UUID id, UUID organisationId, String name, @Nullable String description, String status, Instant createdAt, Instant updatedAt) {
}
