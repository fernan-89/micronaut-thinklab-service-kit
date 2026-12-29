package com.thinklab.kit.web;

import com.mongodb.MongoException;
import com.mongodb.MongoSocketException;
import com.mongodb.MongoTimeoutException;
import com.thinklab.kit.domain.DependencyUnavailableException;
import io.micronaut.context.annotation.Requires;
import io.micronaut.context.annotation.Secondary;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.annotation.Produces;
import io.micronaut.http.server.exceptions.ExceptionHandler;
import jakarta.inject.Singleton;

import java.util.Map;

/** A database that does not answer is a dependency that is down (503, try again), not a failure of the service (500). */
@Produces
@Singleton
@Secondary
@Requires(classes = {ExceptionHandler.class, MongoException.class})
@Requires(beans = GlobalExceptionHandler.class)
public class MongoExceptionHandler implements ExceptionHandler<MongoException, HttpResponse<Map<String, Object>>> {

    private final GlobalExceptionHandler delegate;

    public MongoExceptionHandler(GlobalExceptionHandler delegate) {
        this.delegate = delegate;
    }

    @Override
    @SuppressWarnings("rawtypes")
    public HttpResponse<Map<String, Object>> handle(HttpRequest request, MongoException exception) {
        boolean unreachable = exception instanceof MongoTimeoutException || exception instanceof MongoSocketException;
        return delegate.handle(request, unreachable ? new DependencyUnavailableException("The database", exception) : exception);
    }
}
