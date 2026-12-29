package com.thinklab.kit.web;

import io.micronaut.context.annotation.Replaces;
import io.micronaut.context.annotation.Requires;
import io.micronaut.context.annotation.Secondary;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.annotation.Produces;
import io.micronaut.http.server.exceptions.ExceptionHandler;
import io.micronaut.validation.exceptions.ConstraintExceptionHandler;
import jakarta.inject.Singleton;
import jakarta.validation.ConstraintViolationException;

import java.util.Map;

/**
 * Routes bean-validation failures through the platform's problem document.
 *
 * <p>Micronaut ships a {@link ConstraintExceptionHandler} whose type is more specific than the catch-all
 * {@link GlobalExceptionHandler}, so the framework always picked it and a body that failed {@code @Valid} came back in
 * Micronaut's own envelope, with no {@code error_code}. Replacing the built-in handler restores the contract.
 */
@Produces
@Singleton
@Secondary
@Replaces(ConstraintExceptionHandler.class)
@Requires(classes = ConstraintExceptionHandler.class)
public class ValidationExceptionHandler
        implements ExceptionHandler<ConstraintViolationException, HttpResponse<Map<String, Object>>> {

    private final GlobalExceptionHandler delegate;

    public ValidationExceptionHandler(GlobalExceptionHandler delegate) {
        this.delegate = delegate;
    }

    @Override
    @SuppressWarnings("rawtypes")
    public HttpResponse<Map<String, Object>> handle(HttpRequest request, ConstraintViolationException exception) {
        return delegate.handle(request, exception);
    }
}
