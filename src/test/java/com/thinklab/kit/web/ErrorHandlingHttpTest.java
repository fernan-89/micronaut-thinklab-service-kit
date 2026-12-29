package com.thinklab.kit.web;

import com.thinklab.kit.domain.BusinessException;
import io.micronaut.context.annotation.Replaces;
import io.micronaut.context.annotation.Requires;
import io.micronaut.core.type.Argument;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.annotation.Body;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Get;
import io.micronaut.http.annotation.Post;
import io.micronaut.http.client.HttpClient;
import io.micronaut.http.client.exceptions.HttpClientResponseException;
import io.micronaut.http.server.exceptions.ExceptionHandler;
import io.micronaut.runtime.server.EmbeddedServer;
import io.micronaut.serde.annotation.Serdeable;
import io.micronaut.validation.exceptions.ConstraintExceptionHandler;
import jakarta.inject.Singleton;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import static io.micronaut.context.ApplicationContext.run;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** What a caller receives over HTTP, in a service that uses the kit's handlers and in one that still has its own. */
class ErrorHandlingHttpTest {

    @Serdeable
    record Named(@NotBlank String name) {}

    static class Missing extends BusinessException {
        Missing() {
            super("ERR-LAB-00404", "Nothing here.");
        }
    }

    @Controller("/lab")
    @Requires(property = "spec.name", value = "ErrorHandlingHttpTest")
    static class LabController {
        @Get("/missing")
        String missing() {
            throw new Missing();
        }

        @Get("/date")
        String date() {
            return LocalDate.parse("yesterday").toString();
        }

        @Get("/broken")
        String broken() {
            throw new IllegalStateException("Timed out connecting to mongodb://10.0.0.5:27017");
        }

        @Post("/named")
        String named(@Valid @Body Named named) {
            return named.name();
        }
    }

    @Singleton
    @Requires(property = "spec.name", value = "ErrorHandlingHttpTest")
    static class Hint implements ProblemExtension {
        @Override
        public Map<String, Object> membersFor(BusinessException exception) {
            return Map.of("hints", List.of("look elsewhere"));
        }
    }

    /** The copies a service has before it is migrated. */
    @Singleton
    @Requires(property = "own.handlers", value = "true")
    static class OwnGlobalHandler implements ExceptionHandler<Throwable, HttpResponse<Map<String, Object>>> {
        @Override
        @SuppressWarnings("rawtypes")
        public HttpResponse<Map<String, Object>> handle(HttpRequest request, Throwable exception) {
            return HttpResponse.<Map<String, Object>>status(HttpStatus.I_AM_A_TEAPOT).body(Map.of("error_code", "OWN"));
        }
    }

    @Singleton
    @Replaces(ConstraintExceptionHandler.class)
    @Requires(property = "own.handlers", value = "true")
    static class OwnValidationHandler implements ExceptionHandler<ConstraintViolationException, HttpResponse<Map<String, Object>>> {
        @Override
        @SuppressWarnings("rawtypes")
        public HttpResponse<Map<String, Object>> handle(HttpRequest request, ConstraintViolationException exception) {
            return HttpResponse.<Map<String, Object>>status(HttpStatus.I_AM_A_TEAPOT).body(Map.of("error_code", "OWN-VALIDATION"));
        }
    }

    @Singleton
    @Requires(property = "own.handlers", value = "true")
    static class OwnClock extends Clock {
        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return Instant.EPOCH;
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> failure(HttpClient client, HttpRequest<?> request, HttpStatus expected) {
        HttpClientResponseException failure = assertThrows(HttpClientResponseException.class,
                () -> client.toBlocking().exchange(request, Argument.of(Map.class), Argument.of(Map.class)));
        assertEquals(expected, failure.getStatus());
        return failure.getResponse().getBody(Map.class).orElseThrow();
    }

    @Test
    @DisplayName("the kit answers business rules, bean validation and unreadable dates in the platform's shape")
    void kitHandlers() {
        try (EmbeddedServer server = run(EmbeddedServer.class, Map.of("spec.name", "ErrorHandlingHttpTest"));
             HttpClient client = server.getApplicationContext().createBean(HttpClient.class, server.getURL())) {
            Map<String, Object> missing = failure(client, HttpRequest.GET("/lab/missing"), HttpStatus.NOT_FOUND);
            assertEquals("ERR-LAB-00404", missing.get("error_code"));
            assertEquals("/lab/missing", missing.get("instance"));
            assertEquals(List.of("look elsewhere"), missing.get("hints"));

            assertEquals("ERR-VALIDATION-00400",
                    failure(client, HttpRequest.POST("/lab/named", Map.of("name", " ")), HttpStatus.BAD_REQUEST).get("error_code"));
            assertEquals("ERR-VALIDATION-00400",
                    failure(client, HttpRequest.GET("/lab/date"), HttpStatus.BAD_REQUEST).get("error_code"));

            Map<String, Object> broken = failure(client, HttpRequest.GET("/lab/broken"), HttpStatus.INTERNAL_SERVER_ERROR);
            assertEquals("ERR-INTERNAL-00500", broken.get("error_code"));
            assertFalse(broken.toString().contains("10.0.0.5"), broken::toString);

            Map<String, Object> traced = failure(client, HttpRequest.GET("/lab/broken")
                    .header("traceparent", "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01"), HttpStatus.INTERNAL_SERVER_ERROR);
            assertEquals("4bf92f3577b34da6a3ce929d0e0e4736", traced.get("trace_id"));
        }
    }

    @Test
    @DisplayName("a service that still has its own handlers and clock keeps them after adopting the kit")
    void ownBeansWin() {
        try (EmbeddedServer server = run(EmbeddedServer.class, Map.of("spec.name", "ErrorHandlingHttpTest", "own.handlers", "true"));
             HttpClient client = server.getApplicationContext().createBean(HttpClient.class, server.getURL())) {
            assertEquals("OWN", failure(client, HttpRequest.GET("/lab/missing"), HttpStatus.I_AM_A_TEAPOT).get("error_code"));
            assertEquals("OWN-VALIDATION",
                    failure(client, HttpRequest.POST("/lab/named", Map.of("name", " ")), HttpStatus.I_AM_A_TEAPOT).get("error_code"));
            assertEquals(Instant.EPOCH, server.getApplicationContext().getBean(Clock.class).instant());
        }
    }
}
