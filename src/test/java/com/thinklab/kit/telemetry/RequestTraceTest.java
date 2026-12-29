package com.thinklab.kit.telemetry;

import io.micronaut.http.HttpRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RequestTraceTest {

    private static final String TRACE = "4bf92f3577b34da6a3ce929d0e0e4736";

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    @DisplayName("decided once: whoever asks later gets the same id")
    void once() {
        HttpRequest<?> request = HttpRequest.GET("/");
        String first = RequestTrace.idOf(request);

        assertTrue(first.startsWith("UNTRACED-"), first);
        assertEquals(first, RequestTrace.idOf(request));
        assertEquals(first, request.getAttribute(RequestTrace.KEY, String.class).orElseThrow());
    }

    @Test
    @DisplayName("the caller's own trace comes first, W3C before B3 before the platform's header, then the MDC")
    void order() {
        MDC.put(RequestTrace.KEY, "from-mdc");

        assertEquals("from-mdc", RequestTrace.idOf(HttpRequest.GET("/").header("X-Trace-Id", " ")));
        assertEquals("ours", RequestTrace.idOf(HttpRequest.GET("/").header("X-Trace-Id", "ours")));
        assertEquals("b3", RequestTrace.idOf(HttpRequest.GET("/").header("X-Trace-Id", "ours").header("X-B3-TraceId", "b3")));
        assertEquals(TRACE, RequestTrace.idOf(HttpRequest.GET("/").header("X-B3-TraceId", "b3")
                .header("traceparent", "00-" + TRACE + "-00f067aa0ba902b7-01")));
        assertEquals("from-mdc", RequestTrace.idOf(HttpRequest.GET("/").header("traceparent", "not one")));
    }
}
