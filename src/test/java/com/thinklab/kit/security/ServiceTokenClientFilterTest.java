package com.thinklab.kit.security;

import com.thinklab.kit.domain.HashServicePort;
import io.micronaut.context.ApplicationContext;
import io.micronaut.context.annotation.Replaces;
import io.micronaut.context.annotation.Requires;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.MutableHttpRequest;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Header;
import io.micronaut.http.annotation.Post;
import io.micronaut.runtime.server.EmbeddedServer;
import jakarta.inject.Singleton;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;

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
}
