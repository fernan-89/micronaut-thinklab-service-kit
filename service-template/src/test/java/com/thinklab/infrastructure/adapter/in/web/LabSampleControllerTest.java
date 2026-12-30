package com.thinklab.infrastructure.adapter.in.web;

import com.thinklab.application.dto.request.LabSampleRequest;
import com.thinklab.application.dto.response.AuditEntryResponse;
import com.thinklab.application.dto.response.LabSampleResponse;
import com.thinklab.application.usecase.ChangeLabSampleUseCase;
import com.thinklab.application.usecase.InitiateLabSampleUseCase;
import com.thinklab.application.usecase.RetrieveLabSampleUseCase;
import com.thinklab.domain.exception.LabSampleNotFoundException;
import com.thinklab.domain.model.LabSample;
import com.thinklab.domain.model.LabSample.Status;
import com.thinklab.domain.repository.LabSampleRepository;
import com.thinklab.kit.domain.HashServicePort;
import com.thinklab.kit.page.Page;
import com.thinklab.kit.page.PagePosition;
import com.thinklab.kit.page.PageRequest;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** From the route to the port of the persistence, with the real use cases and no server. */
class LabSampleControllerTest {

    private static final String EXECUTOR = "op-1";
    private static final LabSampleRequest REQUEST = new LabSampleRequest("First", "What it is");

    private final UUID organisation = UUID.randomUUID();
    private final UUID id = UUID.randomUUID();
    private final LabSampleRepository repository = mock(LabSampleRepository.class);
    private final HashServicePort hashService = mock(HashServicePort.class);
    private final LabSampleController controller = new LabSampleController(new InitiateLabSampleUseCase(hashService, repository),
            new RetrieveLabSampleUseCase(repository), new ChangeLabSampleUseCase(repository));

    private LabSample stored;

    @BeforeEach
    void setUp() {
        stored = LabSample.createNew(id, organisation, "First", "What it is", EXECUTOR);
        when(repository.findById(any(), any())).thenReturn(Mono.empty());
        when(repository.findById(id, organisation)).thenReturn(Mono.just(stored));
        when(repository.save(any(), any())).thenReturn(Mono.empty());
    }

    @Test
    @DisplayName("initiate answers 201 with what was created, under the id of the Hash Token Registry")
    void initiates() {
        when(hashService.generateSovereignId(anyString())).thenReturn(Mono.just(id));
        when(repository.create(any())).thenAnswer(call -> Mono.just(call.getArgument(0)));

        HttpResponse<LabSampleResponse> response = controller.initiate(organisation, EXECUTOR, REQUEST).block();

        assertEquals(HttpStatus.CREATED, response.getStatus());
        LabSampleResponse created = response.body();
        assertEquals(new LabSampleResponse(id, organisation, "First", "What it is", "ACTIVE", created.createdAt(), created.updatedAt()), created);
    }

    @Test
    @DisplayName("retrieve gives one, a part of a status with the way to the next, and the trail with the status before and after")
    void retrieves() {
        stored.deactivate("op-2");
        PagePosition last = new PagePosition(stored.getCreatedAt(), id);
        when(repository.findAll(eq(organisation), eq(Status.INACTIVE), any())).thenReturn(Mono.just(new Page<>(List.of(stored), "next")));
        HttpResponse<List<LabSampleResponse>> part = controller.retrieveAll(HttpRequest.GET("/x?limit=1"), organisation, Status.INACTIVE, 1, last.cursor()).block();

        assertEquals("INACTIVE", controller.retrieve(id, organisation).block().status());
        assertEquals(List.of(id), part.body().stream().map(LabSampleResponse::id).toList());
        assertEquals("</x?limit=1&cursor=next>; rel=\"next\"", part.header("Link"));
        ArgumentCaptor<PageRequest> asked = ArgumentCaptor.forClass(PageRequest.class);
        verify(repository).findAll(any(), any(), asked.capture());
        assertEquals(List.of(1, id), List.of(asked.getValue().limit(), asked.getValue().after().id()));
        List<AuditEntryResponse> trail = controller.auditLog(id, organisation).block();
        assertNull(trail.get(0).fromStatus());
        assertEquals(new AuditEntryResponse(stored.getUpdatedAt(), "DEACTIVATED", "op-2", "ACTIVE", "INACTIVE"), trail.get(1));
    }

    @Test
    @DisplayName("each change answers 204 and is saved with its own entry of the trail")
    void changes() {
        assertEquals(HttpStatus.NO_CONTENT, controller.update(id, organisation, EXECUTOR, new LabSampleRequest("Second", null)).block().getStatus());
        assertEquals(HttpStatus.NO_CONTENT, controller.deactivate(id, organisation, EXECUTOR).block().getStatus());
        assertEquals(HttpStatus.NO_CONTENT, controller.activate(id, organisation, EXECUTOR).block().getStatus());

        ArgumentCaptor<LabSample.AuditEntry> entries = ArgumentCaptor.forClass(LabSample.AuditEntry.class);
        verify(repository, times(3)).save(eq(stored), entries.capture());
        assertEquals(List.of("UPDATED", "DEACTIVATED", "ACTIVATED"), entries.getAllValues().stream().map(LabSample.AuditEntry::action).toList());
        assertEquals("Second", stored.getName());
    }

    @Test
    @DisplayName("what belongs to another organisation is not found, and nothing is saved")
    void otherOrganisation() {
        UUID other = UUID.randomUUID();

        assertThrows(LabSampleNotFoundException.class, () -> controller.retrieve(id, other).block());
        assertThrows(LabSampleNotFoundException.class, () -> controller.deactivate(id, other, EXECUTOR).block());
        verify(repository, never()).save(any(), any());
    }
}
