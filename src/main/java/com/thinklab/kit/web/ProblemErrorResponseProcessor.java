package com.thinklab.kit.web;

import com.thinklab.kit.telemetry.RequestTrace;
import io.micronaut.context.annotation.Requires;
import io.micronaut.core.convert.exceptions.ConversionErrorException;
import io.micronaut.core.type.Argument;
import io.micronaut.http.HttpMethod;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpStatus;
import io.micronaut.http.MediaType;
import io.micronaut.http.MutableHttpResponse;
import io.micronaut.http.annotation.Body;
import io.micronaut.http.server.exceptions.response.ErrorContext;
import io.micronaut.http.server.exceptions.response.ErrorResponseProcessor;
import io.micronaut.web.router.exceptions.UnsatisfiedRouteException;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import java.util.Map;

/**
 * Writes the errors Micronaut itself answers (no such route, a method or media type the route does not take, a body that
 * is not JSON, a missing header, an id that is not one) in the platform's problem document (ADR-007).
 *
 * <p>Those never reach {@link GlobalExceptionHandler}: each built-in handler ends in the {@link ErrorResponseProcessor},
 * whose default writes Micronaut's own envelope, with no {@code error_code} and no {@code trace_id}. The default is
 * {@code @Secondary}, so this bean takes its place in every service that has the kit.
 *
 * <p>What was sent is never repeated. Micronaut's text for a value that cannot be converted quotes it, so only the name
 * of the parameter is used; its text for a missing one only names it.
 */
@Singleton
@Requires(classes = {ErrorResponseProcessor.class, UnsatisfiedRouteException.class})
public class ProblemErrorResponseProcessor implements ErrorResponseProcessor<Map<String, Object>> {

    private static final Logger log = LoggerFactory.getLogger(ProblemErrorResponseProcessor.class);

    private static final String VALIDATION_CODE = "ERR-VALIDATION-00400";
    private static final String HTTP_CODE_PREFIX = "ERR-HTTP-00";

    @Override
    @SuppressWarnings("unchecked")
    public MutableHttpResponse<Map<String, Object>> processResponse(ErrorContext context, MutableHttpResponse<?> response) {
        HttpRequest<?> request = context.getRequest();
        HttpStatus status = response.status();
        String traceId = RequestTrace.idOf(request);
        MDC.put(RequestTrace.KEY, traceId);
        try {
            log.info("[ACTION: HTTP_ERROR] [PATH: {}] [STATUS: {}] - Answered before reaching a use case: {}",
                    request.getPath(), status.getCode(), detailOf(context, status));
        } finally {
            MDC.remove(RequestTrace.KEY);
        }
        if (request.getMethod() == HttpMethod.HEAD) {
            return (MutableHttpResponse<Map<String, Object>>) response;
        }
        return response.body(ProblemDocument.of(status, codeOf(status), detailOf(context, status), request.getPath(), traceId))
                .contentType(MediaType.APPLICATION_JSON_TYPE);
    }

    private static String codeOf(HttpStatus status) {
        return switch (status) {
            case BAD_REQUEST -> VALIDATION_CODE;
            case INTERNAL_SERVER_ERROR -> GlobalExceptionHandler.TECHNICAL_CODE;
            default -> HTTP_CODE_PREFIX + status.getCode();
        };
    }

    private static String detailOf(ErrorContext context, HttpStatus status) {
        return switch (status) {
            case BAD_REQUEST -> GlobalExceptionHandler.VALIDATION_DETAIL + unreadable(context.getRootCause().orElse(null));
            case NOT_FOUND -> "There is nothing at this address.";
            case METHOD_NOT_ALLOWED -> "This address does not take this method.";
            case NOT_ACCEPTABLE -> "This address cannot answer in a media type the request accepts.";
            case REQUEST_ENTITY_TOO_LARGE -> "The request is larger than this service takes.";
            case UNSUPPORTED_MEDIA_TYPE -> "This address does not take a body in this media type.";
            case INTERNAL_SERVER_ERROR -> GlobalExceptionHandler.TECHNICAL_DETAIL;
            default -> status.getReason() + ".";
        };
    }

    private static String unreadable(Throwable cause) {
        if (cause instanceof UnsatisfiedRouteException missing) {
            return missing.getMessage();
        }
        if (cause instanceof ConversionErrorException conversion) {
            Argument<?> argument = conversion.getArgument();
            return argument.getAnnotationMetadata().hasAnnotation(Body.class)
                    ? "The body is not in the format it must have."
                    : "The value of '" + argument.getName() + "' is not in the format it must have.";
        }
        return "The request could not be read.";
    }
}
