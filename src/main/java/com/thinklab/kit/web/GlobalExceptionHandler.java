package com.thinklab.kit.web;

import com.thinklab.kit.domain.BusinessException;
import com.thinklab.kit.domain.DependencyUnavailableException;
import com.thinklab.kit.telemetry.RequestTrace;
import io.micronaut.context.annotation.Requires;
import io.micronaut.context.annotation.Secondary;
import io.micronaut.http.HttpHeaders;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.MutableHttpResponse;
import io.micronaut.http.annotation.Produces;
import io.micronaut.http.server.exceptions.ExceptionHandler;
import jakarta.inject.Singleton;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
    static final String TECHNICAL_CODE = "ERR-INTERNAL-00500";
    static final String TECHNICAL_DETAIL = "An unexpected technical failure occurred within the processing pipeline.";
    static final String VALIDATION_DETAIL = "The request failed structural validation constraints: ";
    /** How long a caller should wait before it tries again when a dependency is down. */
    private static final String RETRY_AFTER_SECONDS = "5";

    private final List<ProblemExtension> extensions;

    public GlobalExceptionHandler(List<ProblemExtension> extensions) {
        this.extensions = List.copyOf(extensions);
    }

    @Override
    @SuppressWarnings("rawtypes")
    public HttpResponse<Map<String, Object>> handle(HttpRequest request, Throwable exception) {
        Objects.requireNonNull(request, "HTTP request context cannot be null.");
        Objects.requireNonNull(exception, "Caught exception cannot be null.");

        String traceId = RequestTrace.idOf(request);
        MDC.put(RequestTrace.KEY, traceId);
        try {
            return answer(request.getPath(), traceId, exception);
        } finally {
            MDC.remove(RequestTrace.KEY);
        }
    }

    private HttpResponse<Map<String, Object>> answer(String path, String traceId, Throwable exception) {
        if (exception instanceof DependencyUnavailableException unavailable) {
            // Kept with its cause: the answer never says what failed, only this line does.
            log.error("[ACTION: GLOBAL_EXCEPTION_HANDLER] [PATH: {}] - A dependency is down: {}", path, unavailable.getMessage(), unavailable);
            return businessProblem(unavailable, path, traceId).header(HttpHeaders.RETRY_AFTER, RETRY_AFTER_SECONDS);
        }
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

    private MutableHttpResponse<Map<String, Object>> businessProblem(BusinessException exception, String path, String traceId) {
        HttpStatus status = statusOf(exception.getErrorCode());
        Map<String, Object> problem = ProblemDocument.of(status, exception.getErrorCode(), exception.getMessage(), path, traceId);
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
        return HttpResponse.badRequest(ProblemDocument.of(HttpStatus.BAD_REQUEST, "ERR-VALIDATION-00400",
                VALIDATION_DETAIL + message, path, traceId));
    }

    /** Takes no exception on purpose: its message can hold an address or a query, so only the log gets it. */
    private static HttpResponse<Map<String, Object>> technicalProblem(String path, String traceId) {
        return HttpResponse.serverError(ProblemDocument.of(HttpStatus.INTERNAL_SERVER_ERROR, TECHNICAL_CODE,
                TECHNICAL_DETAIL, path, traceId));
    }
}
