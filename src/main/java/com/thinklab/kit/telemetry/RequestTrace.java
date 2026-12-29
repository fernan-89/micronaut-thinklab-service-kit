package com.thinklab.kit.telemetry;

import io.micronaut.http.HttpRequest;
import org.slf4j.MDC;

import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The trace id of a request: decided once, kept on the request, and the same in its log lines and in its error answer.
 *
 * <p>It is a class of its own because {@link TraceIdFilter} is not always the first to need it: Micronaut writes the
 * answer to a route that does not exist before it runs the filters (kit ADR-007).
 */
public final class RequestTrace {

    /** The name of the request attribute, and of the MDC entry. */
    public static final String KEY = "traceId";

    private static final String W3C_TRACE_PARENT_HEADER = "traceparent";
    /** version-traceId-parentId-flags; a later version may append more after another dash. */
    private static final Pattern W3C_TRACE_PARENT = Pattern.compile("\\p{XDigit}{2}-(\\p{XDigit}{32})-\\p{XDigit}{16}-\\p{XDigit}{2}");
    private static final String[] TRACE_HEADERS = {"X-B3-TraceId", "X-Trace-Id"};

    private RequestTrace() {
    }

    public static String idOf(HttpRequest<?> request) {
        return request.getAttribute(KEY, String.class).filter(id -> !id.isBlank()).orElseGet(() -> {
            String traceId = resolve(request);
            request.setAttribute(KEY, traceId);
            return traceId;
        });
    }

    private static String resolve(HttpRequest<?> request) {
        String traceparent = request.getHeaders().get(W3C_TRACE_PARENT_HEADER);
        if (traceparent != null) {
            Matcher w3c = W3C_TRACE_PARENT.matcher(traceparent);
            if (w3c.lookingAt()) {
                return w3c.group(1);
            }
        }
        for (String header : TRACE_HEADERS) {
            String traceId = request.getHeaders().get(header);
            if (traceId != null && !traceId.isBlank()) {
                return traceId;
            }
        }
        String mdcTraceId = MDC.get(KEY);
        if (mdcTraceId != null && !mdcTraceId.isBlank()) {
            return mdcTraceId;
        }
        return "UNTRACED-" + UUID.randomUUID().toString().substring(0, 8);
    }
}
