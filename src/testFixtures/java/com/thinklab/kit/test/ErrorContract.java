package com.thinklab.kit.test;

import com.thinklab.kit.web.GlobalExceptionHandler;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/** What a caller receives for an exception of the domain, without starting a server. */
public final class ErrorContract {

    private static final String PATH = "/contract";

    private ErrorContract() {
    }

    /**
     * The exception is answered with this status and this code, in the platform's problem document and with its own message.
     *
     * @return the document, for what else the test wants to look at
     */
    public static Map<String, Object> assertAnswered(RuntimeException exception, HttpStatus status, String code) {
        HttpResponse<Map<String, Object>> response = new GlobalExceptionHandler(List.of()).handle(HttpRequest.GET(PATH), exception);

        assertEquals(status, response.getStatus());
        Map<String, Object> problem = response.body();
        assertNotNull(problem);
        assertEquals("https://api.thinklab.com/errors/" + code.toLowerCase(Locale.ROOT).replace('_', '-'), problem.get("type"));
        assertEquals(status.getReason(), problem.get("title"));
        assertEquals(status.getCode(), problem.get("status"));
        assertEquals(code, problem.get("error_code"));
        assertEquals(exception.getMessage(), problem.get("detail"));
        assertEquals(PATH, problem.get("instance"));
        assertNotNull(problem.get("timestamp"));
        assertNotNull(problem.get("trace_id"));
        return problem;
    }
}
