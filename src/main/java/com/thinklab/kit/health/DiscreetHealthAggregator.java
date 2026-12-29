package com.thinklab.kit.health;

import io.micronaut.context.annotation.Replaces;
import io.micronaut.context.annotation.Requires;
import io.micronaut.health.HealthStatus;
import io.micronaut.management.endpoint.health.HealthEndpoint;
import io.micronaut.management.endpoint.health.HealthLevelOfDetail;
import io.micronaut.management.health.aggregator.DefaultHealthAggregator;
import io.micronaut.management.health.indicator.HealthResult;
import io.micronaut.runtime.ApplicationConfiguration;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
 * Keeps the reason of a failed check in the log and out of the answer (ADR-008).
 *
 * <p>The health routes are public. Micronaut's own indicators answer the text of the exception, and the one of a MongoDB
 * that is down names the host, the port and the driver's settings.
 */
@Singleton
@Requires(beans = HealthEndpoint.class)
@Replaces(DefaultHealthAggregator.class)
public class DiscreetHealthAggregator extends DefaultHealthAggregator {

    private static final Logger log = LoggerFactory.getLogger(DiscreetHealthAggregator.class);

    private static final String ERROR = "error";

    public DiscreetHealthAggregator(ApplicationConfiguration applicationConfiguration) {
        super(applicationConfiguration);
    }

    @Override
    protected HealthResult buildResult(HealthStatus status, Object details, HealthLevelOfDetail healthLevelOfDetail) {
        if (details instanceof Map<?, ?> reason && reason.containsKey(ERROR)) {
            log.warn("[HEALTH] - A check is {}: {}", status, reason.get(ERROR));
            return super.buildResult(status, Map.of(ERROR, "The reason is in the log of the service."), healthLevelOfDetail);
        }
        return super.buildResult(status, details, healthLevelOfDetail);
    }
}
