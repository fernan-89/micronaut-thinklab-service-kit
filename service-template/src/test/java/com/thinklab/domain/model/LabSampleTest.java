package com.thinklab.domain.model;

import com.thinklab.domain.exception.InvalidLabSampleStatusException;
import com.thinklab.domain.model.LabSample.AuditEntry;
import com.thinklab.domain.model.LabSample.Status;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LabSampleTest {

    private static final String EXECUTOR = "op-1";

    private static LabSample labSample() {
        return LabSample.createNew(UUID.randomUUID(), UUID.randomUUID(), "First", "What it is", EXECUTOR);
    }

    @Test
    @DisplayName("a new one is ACTIVE, and its trail says who created it")
    void starts() {
        LabSample created = labSample();

        assertEquals(Status.ACTIVE, created.getStatus());
        assertEquals("First", created.getName());
        assertEquals("What it is", created.getDescription());
        assertEquals(created.getCreatedAt(), created.getUpdatedAt());
        assertEquals(List.of(new AuditEntry(created.getCreatedAt(), "INITIATED", EXECUTOR, null, Status.ACTIVE)), created.getAuditTrail());
    }

    @Test
    @DisplayName("it is deactivated and activated again, one way at a time, and an update keeps the status")
    void changes() {
        LabSample labSample = labSample();
        assertThrows(InvalidLabSampleStatusException.class, () -> labSample.activate(EXECUTOR));

        labSample.deactivate(EXECUTOR);
        assertThrows(InvalidLabSampleStatusException.class, () -> labSample.deactivate(EXECUTOR));
        labSample.update("Second", null, "op-2");
        AuditEntry last = labSample.activate(EXECUTOR);

        assertEquals("Second", labSample.getName());
        assertNull(labSample.getDescription());
        assertEquals(last.occurredAt(), labSample.getUpdatedAt());
        assertEquals(List.of("INITIATED", "DEACTIVATED", "UPDATED", "ACTIVATED"), labSample.getAuditTrail().stream().map(AuditEntry::action).toList());
        AuditEntry update = labSample.getAuditTrail().get(2);
        assertEquals(List.of(Status.INACTIVE, Status.INACTIVE), List.of(update.fromStatus(), update.toStatus()));
        assertEquals("op-2", update.executor());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = " ")
    @DisplayName("a name is mandatory")
    void needsName(String name) {
        LabSample labSample = labSample();

        assertThrows(IllegalArgumentException.class, () -> labSample.update(name, null, EXECUTOR));
    }

    @Test
    @DisplayName("the texts have a limit, and what is exactly at it is accepted")
    void limits() {
        LabSample labSample = labSample();
        String name = "n".repeat(LabSample.MAX_NAME_LENGTH);
        String description = "d".repeat(LabSample.MAX_DESCRIPTION_LENGTH);

        labSample.update(name, description, EXECUTOR);

        assertEquals(name, labSample.getName());
        assertEquals(description, labSample.getDescription());
        assertThrows(IllegalArgumentException.class, () -> labSample.update(name + "n", description, EXECUTOR));
        assertThrows(IllegalArgumentException.class, () -> labSample.update(name, description + "d", EXECUTOR));
    }
}
