package com.thinklab.kit.web;

import com.thinklab.kit.domain.BusinessException;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import jakarta.validation.ConstraintViolationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.MDC;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GlobalExceptionHandlerTest {

    private static class Refused extends BusinessException {
        Refused(String code) {
            super(code, "refused");
        }
    }

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler(List.of());

    @AfterEach
    void noTraceIsLeftBehind() {
        assertNull(MDC.get("traceId"));
    }

    private static Map<String, Object> assertProblem(HttpResponse<Map<String, Object>> response, HttpStatus status, String code) {
        assertEquals(status, response.getStatus());
        Map<String, Object> body = response.body();
        assertEquals(List.of("type", "title", "status", "error_code", "detail", "instance", "timestamp", "trace_id"),
                body.keySet().stream().limit(8).toList());
        assertEquals(status.getCode(), body.get("status"));
        assertEquals(status.getReason(), body.get("title"));
        assertEquals(code, body.get("error_code"));
        assertEquals("/lab/v1/retrieve", body.get("instance"));
        Instant.parse(body.get("timestamp").toString());
        return body;
    }

    private static HttpRequest<?> request() {
        return HttpRequest.GET("/lab/v1/retrieve");
    }

    @ParameterizedTest(name = "{0} answers {1}")
    @CsvSource({
            "ERR-DRR-00404, NOT_FOUND", "ERR-CTC-00400, BAD_REQUEST", "ERR-USR-00401, UNAUTHORIZED",
            "ERR-DRR-00403, FORBIDDEN", "ERR-DRR-00409, CONFLICT", "ERR-GTW-00413, REQUEST_ENTITY_TOO_LARGE",
            "ERR-AST-00422, UNPROCESSABLE_ENTITY", "ERR-GTW-00429, TOO_MANY_REQUESTS", "ERR-ALR-00502, BAD_GATEWAY",
            "ERR-LED-00503, SERVICE_UNAVAILABLE", "ERR-GTW-00504, GATEWAY_TIMEOUT"
    })
    @DisplayName("a business rule answers the status its own code ends in")
    void statusComesFromTheCode(String code, HttpStatus status) {
        Map<String, Object> body = assertProblem(handler.handle(request(), new Refused(code)), status, code);

        assertEquals("refused", body.get("detail"));
        assertEquals("https://api.thinklab.com/errors/" + code.toLowerCase(), body.get("type"));
        assertEquals(8, body.size());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ERR-HASH-001", "ERR-X", "ERR-X-00200", "ERR-X-00499", "ERR-X-004040"})
    @DisplayName("a code that does not end in an HTTP error status answers 409")
    void otherCodesAreConflicts(String code) {
        assertProblem(handler.handle(request(), new Refused(code)), HttpStatus.CONFLICT, code);
    }

    @Test
    @DisplayName("a service can add members to the problem, and cannot replace the ones the platform defines")
    void extensions() {
        GlobalExceptionHandler extended = new GlobalExceptionHandler(List.of(
                exception -> Map.of(),
                exception -> exception instanceof Refused ? Map.of("violations", List.of("ram"), "status", 200) : Map.of()));

        Map<String, Object> body = assertProblem(extended.handle(request(), new Refused("ERR-AST-00422")),
                HttpStatus.UNPROCESSABLE_ENTITY, "ERR-AST-00422");

        assertEquals(List.of("ram"), body.get("violations"));
    }

    @Test
    @DisplayName("input that fails validation or is malformed is a 400")
    void invalidInput() {
        assertEquals("The request failed structural validation constraints: name: must not be blank",
                assertProblem(handler.handle(request(), new ConstraintViolationException("name: must not be blank", Set.of())),
                        HttpStatus.BAD_REQUEST, "ERR-VALIDATION-00400").get("detail"));
        assertEquals("The request failed structural validation constraints: The limit must be between 1 and 200.",
                assertProblem(handler.handle(request(), new IllegalArgumentException("The limit must be between 1 and 200.")),
                        HttpStatus.BAD_REQUEST, "ERR-VALIDATION-00400").get("detail"));
        assertProblem(handler.handle(request(), new IllegalArgumentException()), HttpStatus.BAD_REQUEST, "ERR-VALIDATION-00400");
    }

    @Test
    @DisplayName("a value outside a fixed list and a date that cannot be read are 400s that never repeat what was sent")
    void whatWasSentIsNotEchoed() {
        IllegalArgumentException unknown = assertThrows(IllegalArgumentException.class, () -> HttpStatus.valueOf("hunter2"));
        DateTimeParseException unreadable = assertThrows(DateTimeParseException.class, () -> LocalDate.parse("hunter2"));

        Map<String, Object> list = assertProblem(handler.handle(request(), unknown), HttpStatus.BAD_REQUEST, "ERR-VALIDATION-00400");
        Map<String, Object> date = assertProblem(handler.handle(request(), unreadable), HttpStatus.BAD_REQUEST, "ERR-VALIDATION-00400");

        assertTrue(list.get("detail").toString().endsWith("A value outside the allowed list was given."));
        assertTrue(date.get("detail").toString().contains("YYYY-MM-DD"));
        assertFalse(list.toString().contains("hunter2"));
        assertFalse(date.toString().contains("hunter2"));
    }

    @Test
    @DisplayName("anything else is a 500 that says nothing about the failure: that stays in the log")
    void technicalFailure() {
        Map<String, Object> body = assertProblem(
                handler.handle(request(), new IllegalStateException("Timed out connecting to mongodb://10.0.0.5:27017")),
                HttpStatus.INTERNAL_SERVER_ERROR, "ERR-INTERNAL-00500");

        assertEquals("An unexpected technical failure occurred within the processing pipeline.", body.get("detail"));
        assertEquals(8, body.size());
        assertFalse(body.toString().contains("10.0.0.5"));
        assertFalse(body.toString().contains("IllegalStateException"));
    }

    @Test
    @DisplayName("a value a library refuses is a 400 that repeats neither the value nor the library's message")
    void libraryMessagesAreNotRepeated() {
        IllegalArgumentException notAnId = assertThrows(IllegalArgumentException.class, () -> UUID.fromString("hunter2"));
        IllegalArgumentException notANumber = assertThrows(IllegalArgumentException.class, () -> Integer.parseInt("hunter2"));

        IllegalArgumentException untraceable = new IllegalArgumentException("nobody knows who wrote this");
        untraceable.setStackTrace(new StackTraceElement[0]);

        for (IllegalArgumentException refused : List.of(notAnId, notANumber, untraceable, new IllegalArgumentException())) {
            Object detail = assertProblem(handler.handle(request(), refused), HttpStatus.BAD_REQUEST, "ERR-VALIDATION-00400").get("detail");
            assertEquals("The request failed structural validation constraints: A value is not in the format it must have.", detail);
        }
    }

    @Test
    @DisplayName("an extension that fails costs its own members, never the answer")
    void failingExtension() {
        GlobalExceptionHandler extended = new GlobalExceptionHandler(List.of(
                exception -> {
                    throw new IllegalStateException("broken extension");
                },
                exception -> null,
                exception -> Map.of("violations", List.of("ram"))));

        Map<String, Object> body = assertProblem(extended.handle(request(), new Refused("ERR-AST-00422")),
                HttpStatus.UNPROCESSABLE_ENTITY, "ERR-AST-00422");

        assertEquals(List.of("ram"), body.get("violations"));
        assertEquals(9, body.size());
    }

    @Test
    @DisplayName("the log and the answer carry the trace of the request, else of its header, else a new one")
    void trace() {
        AtomicReference<String> seen = new AtomicReference<>();
        GlobalExceptionHandler watching = new GlobalExceptionHandler(List.of(exception -> {
            seen.set(MDC.get("traceId"));
            return Map.of();
        }));

        Map<String, Object> body = watching.handle(HttpRequest.GET("/").setAttribute("traceId", "from-attribute"), new Refused("ERR-X")).body();
        assertEquals("from-attribute", seen.get());
        assertEquals("from-attribute", body.get("trace_id"));

        watching.handle(HttpRequest.GET("/").header("X-Trace-Id", "from-header"), new Refused("ERR-X"));
        assertEquals("from-header", seen.get());

        watching.handle(HttpRequest.GET("/"), new Refused("ERR-X"));
        assertDoesNotThrow(() -> UUID.fromString(seen.get()));

        watching.handle(HttpRequest.GET("/").setAttribute("traceId", " "), new Refused("ERR-X"));
        assertDoesNotThrow(() -> UUID.fromString(seen.get()));
    }

    @Test
    @DisplayName("a missing request or exception is a programming error")
    void guards() {
        assertThrows(NullPointerException.class, () -> handler.handle(null, new Refused("ERR-X")));
        assertThrows(NullPointerException.class, () -> handler.handle(request(), null));
    }
}
