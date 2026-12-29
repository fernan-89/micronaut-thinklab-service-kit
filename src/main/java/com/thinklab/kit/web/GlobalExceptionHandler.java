package com.thinklab.kit.web;

import com.thinklab.kit.domain.BusinessException;
import io.micronaut.context.annotation.Requires;
import io.micronaut.context.annotation.Secondary;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.annotation.Produces;
import io.micronaut.http.server.exceptions.ExceptionHandler;
import jakarta.inject.Singleton;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns every exception a service lets out into the platform's RFC 7807 problem document (ADR-006).
 *
 * <p>The status of a {@link BusinessException} comes from its own code: {@code ERR-DRR-00404} answers 404. A code that
 * does not end in an HTTP error status answers 409, because a business rule that refuses a well-formed request is a
 * conflict with the current state (ADR-019 of the services).
 *
 * <p>Every answer carries the {@code trace_id} its log lines have, so a caller who reports it leads to the cause.
 *
 * <p>{@code @Secondary}: a service that still has its own catch-all handler keeps it, so the kit can be adopted
 * before the copy is deleted.
 */
@Produces
@Singleton
@Secondary
@Requires(classes = {ExceptionHandler.class, ConstraintViolationException.class})
public class GlobalExceptionHandler implements ExceptionHandler<Throwable, HttpResponse<Map<String, Object>>> {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static final Pattern STATUS_IN_CODE = Pattern.compile("-00([45]\\d{2})$");
    private static final String UNKNOWN_ENUM_PREFIX = "No enum constant ";
    private static final String UNKNOWN_ENUM_MESSAGE = "A value outside the allowed list was given.";
    private static final String DATE_MESSAGE =
            "A date must be written as YYYY-MM-DD and a moment as an ISO-8601 instant (2026-10-18T10:00:00Z).";
    private static final String UNREADABLE_VALUE_MESSAGE = "A value is not in the format it must have.";
    private static final String PLATFORM_PACKAGE = "com.thinklab.";
    private static final String PROBLEM_TYPE_BASE_URI = "https://api.thinklab.com/errors/";
    private static final String MDC_TRACE_KEY = "traceId";
    private static final String TRACE_ID_HEADER = "X-Trace-Id";

    private final List<ProblemExtension> extensions;

    public GlobalExceptionHandler(List<ProblemExtension> extensions) {
        this.extensions = List.copyOf(extensions);
    }

    @Override
    @SuppressWarnings("rawtypes")
    public HttpResponse<Map<String, Object>> handle(HttpRequest request, Throwable exception) {
        Objects.requireNonNull(request, "HTTP request context cannot be null.");
        Objects.requireNonNull(exception, "Caught exception cannot be null.");

        String traceId = traceIdOf(request);
        MDC.put(MDC_TRACE_KEY, traceId);
        try {
            return answer(request.getPath(), traceId, exception);
        } finally {
            MDC.remove(MDC_TRACE_KEY);
        }
    }

    private HttpResponse<Map<String, Object>> answer(String path, String traceId, Throwable exception) {
        if (exception instanceof BusinessException business) {
            log.info("[ACTION: GLOBAL_EXCEPTION_HANDLER] [PATH: {}] [CODE: {}] - Business rule violation intercepted: {}",
                    path, business.getErrorCode(), business.getMessage());
            return businessProblem(business, path, traceId);
        }
        if (exception instanceof ConstraintViolationException constraint) {
            log.warn("[ACTION: GLOBAL_EXCEPTION_HANDLER] [PATH: {}] - JSR-380 input validation failure intercepted: {}",
                    path, constraint.getMessage());
            return validationProblem(constraint.getMessage(), path, traceId);
        }
        if (exception instanceof DateTimeParseException) {
            // The text that could not be read is never repeated, to the caller or in the log: a person or a tool typed it.
            log.warn("[ACTION: GLOBAL_EXCEPTION_HANDLER] [PATH: {}] - A date or a moment that could not be read was intercepted.", path);
            return validationProblem(DATE_MESSAGE, path, traceId);
        }
        if (exception instanceof IllegalArgumentException illegalArgument) {
            String message = describe(illegalArgument);
            log.warn("[ACTION: GLOBAL_EXCEPTION_HANDLER] [PATH: {}] - Malformed input intercepted: {}", path, message);
            return validationProblem(message, path, traceId);
        }
        log.error("[ACTION: GLOBAL_EXCEPTION_HANDLER] [PATH: {}] - CRITICAL: Unhandled technical failure encountered in pipeline: {}",
                path, exception.getMessage(), exception);
        return technicalProblem(path, traceId);
    }

    @SuppressWarnings("rawtypes")
    private static String traceIdOf(HttpRequest request) {
        HttpRequest<?> typed = request;
        String traceId = typed.getAttribute(MDC_TRACE_KEY, String.class)
                .orElseGet(() -> typed.getHeaders().get(TRACE_ID_HEADER));
        return traceId == null || traceId.isBlank() ? UUID.randomUUID().toString() : traceId;
    }

    /**
     * Only a message ThinkLab's own code wrote is meant for a caller ("The limit must be between 1 and 200."). The JDK and
     * the libraries put the refused value itself, or details of their own, in theirs. What a tool or a person sent is never
     * repeated, neither to the caller nor in the log: it could hold a path or a credential.
     */
    private static String describe(IllegalArgumentException exception) {
        String message = exception.getMessage();
        if (message == null) {
            return UNREADABLE_VALUE_MESSAGE;
        }
        if (message.startsWith(UNKNOWN_ENUM_PREFIX)) {
            return UNKNOWN_ENUM_MESSAGE;
        }
        return thrownByPlatformCode(exception) ? message : UNREADABLE_VALUE_MESSAGE;
    }

    private static boolean thrownByPlatformCode(Throwable exception) {
        StackTraceElement[] trace = exception.getStackTrace();
        return trace.length > 0 && trace[0].getClassName().startsWith(PLATFORM_PACKAGE);
    }

    /** The HTTP error status a code ends in, or 409 when it does not end in one. */
    static HttpStatus statusOf(String errorCode) {
        Matcher matcher = STATUS_IN_CODE.matcher(errorCode);
        if (!matcher.find()) {
            return HttpStatus.CONFLICT;
        }
        try {
            return HttpStatus.valueOf(Integer.parseInt(matcher.group(1)));
        } catch (IllegalArgumentException notAnHttpStatus) {
            return HttpStatus.CONFLICT;
        }
    }

    private HttpResponse<Map<String, Object>> businessProblem(BusinessException exception, String path, String traceId) {
        HttpStatus status = statusOf(exception.getErrorCode());
        Map<String, Object> problem = problem(exception.getErrorCode(), status, exception.getMessage(), path, traceId);
        extensions.forEach(extension -> membersOf(extension, exception).forEach(problem::putIfAbsent));
        return HttpResponse.<Map<String, Object>>status(status).body(problem);
    }

    /** An extension only adds detail: one that fails must not turn the answer to a business rule into a 500. */
    private static Map<String, Object> membersOf(ProblemExtension extension, BusinessException exception) {
        try {
            Map<String, Object> members = extension.membersFor(exception);
            return members == null ? Map.of() : members;
        } catch (RuntimeException e) {
            log.error("[ACTION: GLOBAL_EXCEPTION_HANDLER] [CODE: {}] - The problem extension {} failed; its members are left out.",
                    exception.getErrorCode(), extension.getClass().getName(), e);
            return Map.of();
        }
    }

    private static HttpResponse<Map<String, Object>> validationProblem(String message, String path, String traceId) {
        return HttpResponse.badRequest(problem("ERR-VALIDATION-00400", HttpStatus.BAD_REQUEST,
                "The request failed structural validation constraints: " + message, path, traceId));
    }

    /** Takes no exception on purpose: its message can hold an address or a query, so only the log gets it. */
    private static HttpResponse<Map<String, Object>> technicalProblem(String path, String traceId) {
        return HttpResponse.serverError(problem("ERR-INTERNAL-00500", HttpStatus.INTERNAL_SERVER_ERROR,
                "An unexpected technical failure occurred within the processing pipeline.", path, traceId));
    }

    private static Map<String, Object> problem(String code, HttpStatus status, String detail, String path, String traceId) {
        Map<String, Object> problem = new LinkedHashMap<>();
        problem.put("type", PROBLEM_TYPE_BASE_URI + code.toLowerCase(Locale.ROOT).replace('_', '-'));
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
