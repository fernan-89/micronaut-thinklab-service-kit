package com.thinklab.kit.web;

import io.micronaut.http.HttpStatus;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** The members every error answer of the platform has, in the order they are written (RFC 7807, ADR-006 and ADR-007). */
public final class ProblemDocument {

    private static final String TYPE_BASE_URI = "https://api.thinklab.com/errors/";

    private ProblemDocument() {
    }

    /** A new, mutable problem: the caller may add members of its own. */
    public static Map<String, Object> of(HttpStatus status, String code, String detail, String path, String traceId) {
        Map<String, Object> problem = new LinkedHashMap<>();
        problem.put("type", TYPE_BASE_URI + code.toLowerCase(Locale.ROOT).replace('_', '-'));
        problem.put("title", status.getReason());
        problem.put("status", status.getCode());
        problem.put("error_code", code);
        problem.put("detail", detail);
        problem.put("instance", path);
        problem.put("timestamp", Instant.now().toString());
        problem.put("trace_id", traceId);
        return problem;
    }
}
