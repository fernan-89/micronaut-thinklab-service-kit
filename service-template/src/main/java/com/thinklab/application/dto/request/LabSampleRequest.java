package com.thinklab.application.dto.request;

import com.thinklab.domain.model.LabSample;
import io.micronaut.core.annotation.Nullable;
import io.micronaut.serde.annotation.Serdeable;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The body of {@code initiate} and of {@code update}, which takes the whole definition again. */
@Serdeable
public record LabSampleRequest(
        @NotBlank @Size(max = LabSample.MAX_NAME_LENGTH) String name,
        @Nullable @Size(max = LabSample.MAX_DESCRIPTION_LENGTH) String description) {
}
