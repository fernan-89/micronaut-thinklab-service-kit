package com.thinklab.kit.security;

import io.micronaut.context.annotation.Requires;
import io.micronaut.http.HttpHeaders;
import io.micronaut.http.MutableHttpRequest;
import io.micronaut.http.annotation.ClientFilter;
import io.micronaut.http.annotation.RequestFilter;
import io.micronaut.scheduling.TaskExecutors;
import io.micronaut.scheduling.annotation.ExecuteOn;
import jakarta.inject.Inject;

/**
 * Authenticates this service to the other ThinkLab services it calls with a {@link Role#SERVICE} token obtained through
 * {@link ServiceTokenProvider}. The person behind the call still travels in {@code X-Executor}, sent by the adapter.
 *
 * <p>The clients are named one by one on purpose (ADR-010): a filter on every client would hand the platform's token to
 * whatever else a service calls, such as a webhook or a ticketing provider. A new client between services is one more name.
 */
@ClientFilter(serviceId = {"hash-service", "asset-registry-service", "ci-type-catalog-service", "health-monitoring-service",
        "incident-service", "operation-window-service", "party-authentication-service", "problem-service",
        "service-request-service", "workflow-approval-service"})
@Requires(property = "thinklab.security.enabled", value = "true")
public class ServiceTokenClientFilter {

    private final ServiceTokenProvider tokenProvider;

    @Inject
    public ServiceTokenClientFilter(ServiceTokenProvider tokenProvider) {
        this.tokenProvider = tokenProvider;
    }

    /** Getting a token can take a blocking HTTP call, which must never hold the event loop that makes the request. */
    @RequestFilter
    @ExecuteOn(TaskExecutors.BLOCKING)
    public void addServiceToken(MutableHttpRequest<?> request) {
        request.getHeaders().set(HttpHeaders.AUTHORIZATION, "Bearer " + tokenProvider.token());
    }
}
