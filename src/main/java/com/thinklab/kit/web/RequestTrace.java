package com.thinklab.kit.web;

import io.micronaut.http.HttpRequest;

import java.util.UUID;

/** The trace id a request already has, or a new one: an error answer always carries the id its log lines have. */
public final class RequestTrace {

    static final String KEY = "traceId";
    private static final String HEADER = "X-Trace-Id";

    private RequestTrace() {
    }

    /** Set by {@code TraceIdFilter}, which runs first; else the caller's own header; else a new id. */
    public static String idOf(HttpRequest<?> request) {
        String traceId = request.getAttribute(KEY, String.class).orElseGet(() -> request.getHeaders().get(HEADER));
        return traceId == null || traceId.isBlank() ? UUID.randomUUID().toString() : traceId;
    }
}
