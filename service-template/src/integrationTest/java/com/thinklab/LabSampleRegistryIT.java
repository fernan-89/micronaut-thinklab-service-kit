package com.thinklab;

import com.thinklab.application.dto.request.LabSampleRequest;
import com.thinklab.application.dto.response.AuditEntryResponse;
import com.thinklab.application.dto.response.LabSampleResponse;
import com.thinklab.domain.exception.InvalidLabSampleStatusException;
import com.thinklab.domain.model.LabSample;
import com.thinklab.domain.repository.LabSampleRepository;
import com.thinklab.kit.data.ServiceDatabase;
import com.thinklab.kit.domain.HashServicePort;
import com.thinklab.kit.test.Containers;
import io.micronaut.core.type.Argument;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.MutableHttpRequest;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.annotation.Client;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import io.micronaut.test.annotation.MockBean;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.test.support.TestPropertyProvider;
import jakarta.inject.Inject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.function.Executable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The whole service over HTTP, against a real MongoDB. Only the Hash Token Registry is a double. */
@MicronautTest(packages = "com.thinklab", transactional = false)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class LabSampleRegistryIT implements TestPropertyProvider {

    private static final String BASE = "/it-lab-sample-registry/v1";

    @Inject @Client("/") HttpClient http;
    @Inject LabSampleRepository repository;
    @Inject ServiceDatabase database;

    @Override
    public Map<String, String> getProperties() {
        return Map.of("mongodb.uri", Containers.mongoUri("it_lab_sample_registry_it"), "micronaut.server.port", "-1");
    }

    @MockBean(HashServicePort.class)
    HashServicePort hashService() {
        return new HashServicePort() {
            @Override
            public Mono<UUID> generateSovereignId(String context) {
                return Mono.fromSupplier(UUID::randomUUID);
            }

            @Override
            public Mono<String> hashSensitiveData(String rawData) {
                return Mono.error(new UnsupportedOperationException());
            }
        };
    }

    private <T extends MutableHttpRequest<?>> T from(UUID organisation, T request) {
        request.header("X-Tenant-Id", organisation.toString()).header("X-Executor", "op-1");
        return request;
    }

    private LabSampleResponse create(UUID organisation, String name) {
        return http.toBlocking().retrieve(from(organisation, HttpRequest.POST(BASE + "/initiate", new LabSampleRequest(name, null))), LabSampleResponse.class);
    }

    private HttpStatus control(UUID organisation, UUID id, String action) {
        return http.toBlocking().exchange(from(organisation, HttpRequest.PUT(BASE + "/" + id + "/control/" + action, null))).getStatus();
    }

    private void assertRefused(HttpStatus status, String code, Executable call) {
        HttpClientResponseException refused = assertThrows(HttpClientResponseException.class, call);
        assertEquals(status, refused.getStatus());
        assertTrue(refused.getResponse().getBody(String.class).orElse("").contains(code), refused.getResponse().getBody(String.class).toString());
    }

    @Test
    @DisplayName("one is created, read, changed, deactivated and activated, and its trail tells it all")
    void lifecycle() {
        UUID organisation = UUID.randomUUID();
        var request = from(organisation, HttpRequest.POST(BASE + "/initiate", new LabSampleRequest("First", "What it is")));
        HttpResponse<LabSampleResponse> created = http.toBlocking().exchange(request, LabSampleResponse.class);
        assertEquals(HttpStatus.CREATED, created.getStatus());
        UUID id = created.body().id();

        var update = from(organisation, HttpRequest.PUT(BASE + "/" + id + "/update", new LabSampleRequest("Renamed", null)));
        assertEquals(HttpStatus.NO_CONTENT, http.toBlocking().exchange(update).getStatus());
        assertEquals(HttpStatus.NO_CONTENT, control(organisation, id, "deactivate"));
        assertRefused(HttpStatus.CONFLICT, "ERR-LSM-00409", () -> control(organisation, id, "deactivate"));

        LabSampleResponse found = http.toBlocking().retrieve(from(organisation, HttpRequest.GET(BASE + "/" + id + "/retrieve")), LabSampleResponse.class);
        assertEquals(List.of("Renamed", "INACTIVE"), List.of(found.name(), found.status()));
        assertNull(found.description());
        assertEquals(HttpStatus.NO_CONTENT, control(organisation, id, "activate"));

        List<AuditEntryResponse> trail = http.toBlocking().retrieve(from(organisation, HttpRequest.GET(BASE + "/" + id + "/audit-log/retrieve")),
                Argument.listOf(AuditEntryResponse.class));
        assertEquals(List.of("INITIATED", "UPDATED", "DEACTIVATED", "ACTIVATED"), trail.stream().map(AuditEntryResponse::action).toList());
    }

    @Test
    @DisplayName("a repeated name is a 409 only in the same organisation; what is of another one, or badly written, is refused")
    void refusals() {
        UUID organisation = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        UUID id = create(organisation, "Unique").id();
        create(other, "Unique");

        assertRefused(HttpStatus.CONFLICT, "ERR-LSM-00409", () -> create(organisation, "Unique"));
        assertRefused(HttpStatus.NOT_FOUND, "ERR-LSM-00404", () -> control(other, id, "deactivate"));
        assertRefused(HttpStatus.BAD_REQUEST, "ERR-VALIDATION-00400", () -> create(organisation, " "));
        assertRefused(HttpStatus.BAD_REQUEST, "ERR-", () -> http.toBlocking().retrieve(HttpRequest.GET(BASE + "/retrieve")));
    }

    @Test
    @DisplayName("the list has only what is of the organisation, newest first and in parts, and the status narrows it")
    void lists() {
        UUID organisation = UUID.randomUUID();
        UUID first = create(organisation, "First").id();
        create(organisation, "Second");
        create(organisation, "Third");
        create(UUID.randomUUID(), "Elsewhere");
        control(organisation, first, "deactivate");

        assertEquals(List.of("Third", "Second", "First"), names(organisation, "/retrieve"));
        assertEquals(List.of("Third", "Second"), names(organisation, "/retrieve?status=ACTIVE"));

        HttpResponse<?> part = http.toBlocking().exchange(from(organisation, HttpRequest.GET(BASE + "/retrieve?limit=2")), String.class);
        String next = part.header("Link").replaceAll("^<" + BASE + "|>; rel=\"next\"$", "");
        create(organisation, "Created meanwhile");
        assertEquals(List.of("First"), names(organisation, next));
        assertRefused(HttpStatus.BAD_REQUEST, "ERR-VALIDATION-00400", () -> names(organisation, "/retrieve?cursor=mine"));
    }

    private List<String> names(UUID organisation, String query) {
        return http.toBlocking().retrieve(from(organisation, HttpRequest.GET(BASE + query)), Argument.listOf(LabSampleResponse.class))
                .stream().map(LabSampleResponse::name).toList();
    }

    @Test
    @DisplayName("of ten that read the same status and deactivate it, exactly one wins")
    void race() {
        UUID organisation = UUID.randomUUID();
        UUID id = create(organisation, "Contested").id();
        List<LabSample> readers = IntStream.range(0, 10).mapToObj(i -> repository.findById(id, organisation).block()).toList();

        List<String> outcomes = Flux.fromIterable(readers)
                .flatMap(reader -> repository.save(reader, reader.deactivate("op-1")).thenReturn("WON")
                        .onErrorResume(InvalidLabSampleStatusException.class, lost -> Mono.just("LOST")), 10)
                .collectList().block(Duration.ofSeconds(30));

        assertEquals(1, outcomes.stream().filter("WON"::equals).count(), outcomes.toString());
        assertEquals(2, repository.findById(id, organisation).block().getAuditTrail().size());
    }

    @Test
    @DisplayName("the declared indexes were created at startup")
    void indexesExist() {
        List<String> names = Flux.from(database.collection("lab_samples").listIndexes()).map(index -> index.getString("name")).collectList().block();

        assertTrue(names.containsAll(List.of("organisationId_1_name_1", "organisationId_1_createdAt_-1__id_-1")), names.toString());
    }
}
