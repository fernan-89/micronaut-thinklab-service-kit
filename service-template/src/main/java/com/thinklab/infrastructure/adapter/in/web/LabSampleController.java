package com.thinklab.infrastructure.adapter.in.web;

import com.thinklab.application.dto.request.LabSampleRequest;
import com.thinklab.application.dto.response.AuditEntryResponse;
import com.thinklab.application.dto.response.LabSampleResponse;
import com.thinklab.application.usecase.ChangeLabSampleUseCase;
import com.thinklab.application.usecase.InitiateLabSampleUseCase;
import com.thinklab.application.usecase.RetrieveLabSampleUseCase;
import com.thinklab.domain.model.LabSample.Status;
import com.thinklab.kit.page.PageRequest;
import com.thinklab.kit.web.PageResponse;
import io.micronaut.core.annotation.Nullable;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.annotation.Body;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Get;
import io.micronaut.http.annotation.Header;
import io.micronaut.http.annotation.PathVariable;
import io.micronaut.http.annotation.Post;
import io.micronaut.http.annotation.Put;
import io.micronaut.http.annotation.QueryValue;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.UUID;

/**
 * Inbound Web Adapter of the {@code it-lab-sample-registry} Service Domain. {@code X-Tenant-Id} scopes every route; {@code X-Executor} is who the audit
 * trail names. With the security of the platform on, both come from the token, and the kit already refuses who only reads and who only files
 * requests (kit ADR-011). There is no {@code DELETE}.
 */
@Controller("/it-lab-sample-registry/v1")
public class LabSampleController {

    static final String TENANT = "X-Tenant-Id";
    static final String EXECUTOR = "X-Executor";

    private final InitiateLabSampleUseCase initiate;
    private final RetrieveLabSampleUseCase retrieve;
    private final ChangeLabSampleUseCase change;

    public LabSampleController(InitiateLabSampleUseCase initiate, RetrieveLabSampleUseCase retrieve, ChangeLabSampleUseCase change) {
        this.initiate = initiate;
        this.retrieve = retrieve;
        this.change = change;
    }

    @Post("/initiate")
    public Mono<HttpResponse<LabSampleResponse>> initiate(@Header(TENANT) UUID tenantId, @Header(EXECUTOR) @NotBlank String executor,
                                                         @Body @Valid LabSampleRequest request) {
        return initiate.execute(tenantId, request, executor).map(HttpResponse::created);
    }

    @Get("/{id}/retrieve")
    public Mono<LabSampleResponse> retrieve(@PathVariable UUID id, @Header(TENANT) UUID tenantId) {
        return retrieve.byId(id, tenantId);
    }

    /** Newest first, {@code limit} at a time (100, at most 500); the {@code Link} header has the address of the next part (kit ADR-018). */
    @Get("/retrieve")
    public Mono<HttpResponse<List<LabSampleResponse>>> retrieveAll(HttpRequest<?> request, @Header(TENANT) UUID tenantId, @QueryValue @Nullable Status status,
                                                                @QueryValue @Nullable Integer limit, @QueryValue @Nullable String cursor) {
        return Mono.defer(() -> retrieve.all(tenantId, status, PageRequest.of(limit, cursor))).map(page -> PageResponse.of(request, page));
    }

    @Put("/{id}/update")
    public Mono<HttpResponse<Void>> update(@PathVariable UUID id, @Header(TENANT) UUID tenantId, @Header(EXECUTOR) @NotBlank String executor,
                                           @Body @Valid LabSampleRequest request) {
        return change.update(id, tenantId, request, executor).thenReturn(HttpResponse.noContent());
    }

    @Put("/{id}/control/deactivate")
    public Mono<HttpResponse<Void>> deactivate(@PathVariable UUID id, @Header(TENANT) UUID tenantId, @Header(EXECUTOR) @NotBlank String executor) {
        return change.deactivate(id, tenantId, executor).thenReturn(HttpResponse.noContent());
    }

    @Put("/{id}/control/activate")
    public Mono<HttpResponse<Void>> activate(@PathVariable UUID id, @Header(TENANT) UUID tenantId, @Header(EXECUTOR) @NotBlank String executor) {
        return change.activate(id, tenantId, executor).thenReturn(HttpResponse.noContent());
    }

    @Get("/{id}/audit-log/retrieve")
    public Mono<List<AuditEntryResponse>> auditLog(@PathVariable UUID id, @Header(TENANT) UUID tenantId) {
        return retrieve.auditLog(id, tenantId);
    }
}
