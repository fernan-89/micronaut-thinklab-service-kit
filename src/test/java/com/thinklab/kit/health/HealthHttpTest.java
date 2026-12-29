package com.thinklab.kit.health;

import io.micronaut.context.ApplicationContext;
import io.micronaut.context.annotation.Requires;
import io.micronaut.core.type.Argument;
import io.micronaut.health.HealthStatus;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import io.micronaut.management.health.indicator.HealthIndicator;
import io.micronaut.management.health.indicator.HealthResult;
import io.micronaut.runtime.server.EmbeddedServer;
import jakarta.inject.Singleton;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.reactivestreams.Publisher;
import reactor.core.publisher.Mono;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What Docker and a load balancer receive: a dependency that is missing leaves the service in, its own database does not. */
class HealthHttpTest {

    /** Stands for the database of the service, down, with the text Micronaut's own indicator gives. */
    @Singleton
    @Requires(property = "spec.database", value = "down")
    static class DatabaseDown implements HealthIndicator {
        @Override
        public Publisher<HealthResult> getResult() {
            return Mono.just(HealthResult.builder("mongodb", HealthStatus.DOWN)
                    .exception(new IllegalStateException("Timed out: address=mongo-7f3:27017")).build());
        }
    }

    private static HttpResponse<String> readiness(Map<String, Object> properties) {
        ApplicationContext context = ApplicationContext.builder(properties).deduceEnvironment(false).start();
        try (EmbeddedServer server = context.getBean(EmbeddedServer.class).start();
             HttpClient client = HttpClient.create(server.getURL())) {
            try {
                return client.toBlocking().exchange(HttpRequest.GET("/health/readiness"), String.class);
            } catch (HttpClientResponseException answered) {
                return HttpResponse.<String>status(answered.getStatus()).body(answered.getResponse().getBody(Argument.STRING).orElseThrow());
            }
        }
    }

    private static Map<String, Object> with(String key, String value) {
        return Map.of("micronaut.server.port", -1, "endpoints.health.enabled", true, "endpoints.health.sensitive", false,
                "endpoints.health.details-visible", "ANONYMOUS",
                // Only the database of this test counts, not one Micronaut would look for on this machine.
                "endpoints.health.mongodb.enabled", false, key, value);
    }

    @Test
    @DisplayName("a dependency that is down leaves the service ready, and shows")
    void dependencyDown() {
        HttpResponse<String> answer = readiness(with("warmup.endpoints.hash-service", "http://127.0.0.1:1/health"));

        assertEquals(HttpStatus.OK, answer.getStatus());
        assertTrue(answer.body().contains("\"status\":\"DEGRADED\""), answer.body());
        assertTrue(answer.body().contains("\"hash-service\":\"DOWN (unreachable)\""), answer.body());
        assertFalse(answer.body().contains("resolved"), answer.body());
    }

    @Test
    @DisplayName("its own database takes it out, and the address of the database stays in the log")
    void databaseDown() {
        HttpResponse<String> answer = readiness(with("spec.database", "down"));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, answer.getStatus());
        assertTrue(answer.body().contains("The reason is in the log of the service."), answer.body());
        assertFalse(answer.body().contains("mongo-7f3"), answer.body());
    }
}
