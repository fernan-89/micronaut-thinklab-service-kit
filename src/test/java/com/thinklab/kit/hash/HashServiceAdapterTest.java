package com.thinklab.kit.hash;

import com.thinklab.kit.domain.DependencyUnavailableException;
import com.thinklab.kit.hash.HashApiClient.HashTokenResponse;
import com.thinklab.kit.hash.HashApiClient.InitiateHashRequest;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.client.exceptions.HttpClientException;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HashServiceAdapterTest {

    private static final String APPLICATION = "thinklab-it-dr-registry-service";

    @Mock private HashApiClient apiClient;

    @Test
    @DisplayName("a sovereign id is asked for with the service's identity and a payload that is never the same twice")
    void sovereignId() {
        UUID sovereign = UUID.randomUUID();
        when(apiClient.initiate(any(), any(), any(), any())).thenReturn(Mono.just(new HashTokenResponse(sovereign, "hash")));

        StepVerifier.create(new HashServiceAdapter(apiClient, APPLICATION).generateSovereignId("recovery-plan-creation"))
                .expectNext(sovereign)
                .verifyComplete();

        ArgumentCaptor<InitiateHashRequest> sent = ArgumentCaptor.forClass(InitiateHashRequest.class);
        verify(apiClient).initiate(eq("it-dr-registry"), eq("it-dr-registry-service"), eq("system"), sent.capture());
        String payload = sent.getValue().payload();
        assertTrue(payload.startsWith("recovery-plan-creation::"));
        UUID.fromString(payload.substring("recovery-plan-creation::".length()));
        assertEquals("SHA3_512", sent.getValue().algorithm());
        assertFalse(sent.getValue().asSerialKey());
    }

    @ParameterizedTest(name = "{0} calls as {1} for tenant {2}")
    @CsvSource({
            "thinklab-it-service-request-service, it-service-request-service, it-service-request",
            "ci-type-catalog-service, ci-type-catalog-service, ci-type-catalog",
            "thinklab-lab, lab, lab"
    })
    @DisplayName("who is asking comes from the application name")
    void identity(String application, String source, String tenant) {
        when(apiClient.initiate(any(), any(), any(), any())).thenReturn(Mono.just(new HashTokenResponse(UUID.randomUUID(), "hash")));

        StepVerifier.create(new HashServiceAdapter(apiClient, application).hashSensitiveData("secret")).expectNext("hash").verifyComplete();

        ArgumentCaptor<InitiateHashRequest> sent = ArgumentCaptor.forClass(InitiateHashRequest.class);
        verify(apiClient).initiate(eq(tenant), eq(source), eq("system"), sent.capture());
        assertEquals("secret", sent.getValue().payload());
    }

    @Test
    @DisplayName("a registry that is down is a 503 the caller can try again, with the cause kept for the log")
    void unavailable() {
        HttpClientException refused = new HttpClientException("connection refused");
        when(apiClient.initiate(any(), any(), any(), any())).thenReturn(Mono.error(refused));
        HashServiceAdapter adapter = new HashServiceAdapter(apiClient, APPLICATION);

        for (Mono<?> call : List.of(adapter.generateSovereignId("x"), adapter.hashSensitiveData("x"))) {
            StepVerifier.create(call).expectErrorSatisfies(error -> {
                assertInstanceOf(DependencyUnavailableException.class, error);
                assertEquals("The Hash Token Registry is not answering right now. Try again in a moment.", error.getMessage());
                assertEquals(refused, error.getCause());
            }).verify();
        }
    }

    @Test
    @DisplayName("a registry that refuses what the kit sent is a defect of ours, with the cause kept for the log")
    void refusal() {
        RuntimeException refused = new HttpClientResponseException("Bad Request", HttpResponse.badRequest());
        when(apiClient.initiate(any(), any(), any(), any())).thenReturn(Mono.error(refused));
        HashServiceAdapter adapter = new HashServiceAdapter(apiClient, APPLICATION);

        StepVerifier.create(adapter.generateSovereignId("x")).expectErrorSatisfies(error -> {
            assertInstanceOf(IllegalStateException.class, error);
            assertEquals("Dependency Failure: the Hash Token Registry did not issue an id", error.getMessage());
            assertEquals(refused, error.getCause());
        }).verify();
        StepVerifier.create(adapter.hashSensitiveData("x")).expectErrorSatisfies(error -> {
            assertInstanceOf(IllegalStateException.class, error);
            assertEquals("Dependency Failure: the Hash Token Registry did not hash the value", error.getMessage());
            assertEquals(refused, error.getCause());
        }).verify();
    }

    @Test
    @DisplayName("an answer with no body is a failure, not a value that never comes")
    void emptyAnswer() {
        when(apiClient.initiate(any(), any(), any(), any())).thenReturn(Mono.empty());
        HashServiceAdapter adapter = new HashServiceAdapter(apiClient, APPLICATION);

        StepVerifier.create(adapter.generateSovereignId("x")).expectError(IllegalStateException.class).verify();
        StepVerifier.create(adapter.hashSensitiveData("x")).expectError(IllegalStateException.class).verify();
    }
}
