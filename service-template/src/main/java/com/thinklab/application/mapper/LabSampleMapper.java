package com.thinklab.application.mapper;

import com.thinklab.application.dto.response.AuditEntryResponse;
import com.thinklab.application.dto.response.LabSampleResponse;
import com.thinklab.domain.model.LabSample;
import com.thinklab.domain.model.LabSample.AuditEntry;

/** From the domain to what a caller reads. */
public final class LabSampleMapper {

    private LabSampleMapper() {
    }

    public static LabSampleResponse toResponse(LabSample labSample) {
        return new LabSampleResponse(labSample.getId(), labSample.getOrganisationId(), labSample.getName(), labSample.getDescription(),
                labSample.getStatus().name(), labSample.getCreatedAt(), labSample.getUpdatedAt());
    }

    public static AuditEntryResponse toResponse(AuditEntry entry) {
        return new AuditEntryResponse(entry.occurredAt(), entry.action(), entry.executor(),
                entry.fromStatus() == null ? null : entry.fromStatus().name(), entry.toStatus().name());
    }
}
