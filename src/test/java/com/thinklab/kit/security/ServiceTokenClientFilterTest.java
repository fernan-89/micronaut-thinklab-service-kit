package com.thinklab.kit.security;

import com.thinklab.kit.domain.DependencyUnavailableException;
import com.thinklab.kit.domain.HashServicePort;
import io.micronaut.context.ApplicationContext;
import io.micronaut.context.annotation.Replaces;
import io.micronaut.context.annotation.Requires;
import io.micronaut.core.annotation.Nullable;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpVersion;
import io.micronaut.http.MutableHttpRequest;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Get;
import io.micronaut.http.annotation.Header;
import io.micronaut.http.annotation.Post;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.HttpClientRegistry;
import io.micronaut.http.client.HttpVersionSelection;
import io.micronaut.runtime.server.EmbeddedServer;
import jakarta.inject.Singleton;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ServiceTokenClientFilterTest {

    @Test
    @DisplayName("the client filter presents the provider's service token as a bearer credential")
    void attachesToken() {
        MutableHttpRequest<?> request = HttpRequest.GET("/x");

        new ServiceTokenClientFilter(() -> "service-token").addServiceToken(request);

        assertEquals("Bearer service-token", request.getHeaders().get("Authorization"));
    }

    @Controller("/hash-token-registry/v1")
    @Requires(property = "spec.name", value = "ServiceTokenClientFilterTest")
    static class Registry {
        @Post("/initiate")
        Map<String, Object> initiate(@Header("Authorization") String authorization) {
            return Map.of("id", UUID.randomUUID(), "generatedHash", authorization);
        }
    }

    @Singleton
    @Replaces(ClientCredentialsTokenProvider.class)
    @Requires(property = "spec.name", value = "ServiceTokenClientFilterTest")
    static class RecordingProvider implements ServiceTokenProvider {
        volatile Thread askedOn;

        @Override
        public String token() {
            askedOn = Thread.currentThread();
            return "service-token";
        }
    }

    @Test
    @DisplayName("the token, which may take an HTTP call to get, is never fetched on the thread that makes the request")
    void tokenIsFetchedOffTheCallersThread() {
        try (EmbeddedServer registry = ApplicationContext.run(EmbeddedServer.class, Map.of("spec.name", "ServiceTokenClientFilterTest"));
             ApplicationContext service = ApplicationContext.run(Map.of(
                     "spec.name", "ServiceTokenClientFilterTest",
                     "thinklab.security.enabled", "true",
                     "micronaut.application.name", "thinklab-lab-service",
                     "micronaut.http.services.hash-service.url", registry.getURL().toString()))) {
            assertEquals("Bearer service-token", service.getBean(HashServicePort.class).hashSensitiveData("x").block());
            assertNotSame(Thread.currentThread(), service.getBean(RecordingProvider.class).askedOn);
        }
    }

    @Controller("/anything")
    @Requires(property = "spec.name", value = "ServiceTokenClientFilterTest")
    static class Anything {
        @Get
        String authorization(@Nullable @Header("Authorization") String authorization) {
            return String.valueOf(authorization);
        }
    }

    @Test
    @DisplayName("every service of the platform gets the token, and nothing else a service calls does")
    void onlyThePlatformsServices() {
        List<String> platform = List.of("hash-service", "asset-registry-service", "ci-type-catalog-service", "health-monitoring-service",
                "incident-service", "operation-window-service", "party-authentication-service", "problem-service",
                "service-request-service", "workflow-approval-service");
        try (EmbeddedServer other = ApplicationContext.run(EmbeddedServer.class, Map.of("spec.name", "ServiceTokenClientFilterTest"))) {
            Map<String, Object> properties = new HashMap<>(Map.of("spec.name", "ServiceTokenClientFilterTest",
                    "thinklab.security.enabled", "true", "micronaut.http.services.a-ticketing-provider.url", other.getURL().toString()));
            platform.forEach(id -> properties.put("micronaut.http.services." + id + ".url", other.getURL().toString()));
            try (ApplicationContext service = ApplicationContext.run(properties)) {
                HttpClientRegistry<?> clients = service.getBean(HttpClientRegistry.class);
                for (String id : platform) {
                    assertEquals("Bearer service-token", authorizationSentBy(clients, id), id);
                }
                assertEquals("null", authorizationSentBy(clients, "a-ticketing-provider"));
                try (HttpClient byAddress = service.createBean(HttpClient.class, other.getURL())) {
                    assertEquals("null", byAddress.toBlocking().retrieve("/anything"));
                }
            }
        }
    }

    private static String authorizationSentBy(HttpClientRegistry<?> clients, String id) {
        return ((HttpClient) clients.getClient(HttpVersionSelection.forLegacyVersion(HttpVersion.HTTP_1_1), id, null))
                .toBlocking().retrieve("/anything");
    }

    @Singleton
    @Replaces(ClientCredentialsTokenProvider.class)
    @Requires(property = "spec.issuer", value = "down")
    static class IssuerDown implements ServiceTokenProvider {
        @Override
        public String token() {
            throw new DependencyUnavailableException("The authentication service", new IllegalStateException("down"));
        }
    }

    @Test
    @DisplayName("an issuer that is down reaches the caller as the 503 it is")
    void issuerDown() {
        try (ApplicationContext service = ApplicationContext.run(Map.of("spec.issuer", "down", "thinklab.security.enabled", "true",
                "micronaut.application.name", "thinklab-lab-service", "micronaut.http.services.hash-service.url", "http://127.0.0.1:1"))) {
            DependencyUnavailableException failure = assertThrows(DependencyUnavailableException.class,
                    () -> service.getBean(HashServicePort.class).hashSensitiveData("x").block());

            assertEquals("The authentication service is not answering right now. Try again in a moment.", failure.getMessage());
        }
    }
}
