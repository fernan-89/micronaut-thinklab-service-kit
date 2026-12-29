package com.thinklab.kit.health;

import com.thinklab.kit.support.HostInfo;
import io.micronaut.context.annotation.Property;
import io.micronaut.context.annotation.Requires;
import io.micronaut.context.event.ApplicationEventListener;
import io.micronaut.context.event.StartupEvent;
import io.micronaut.core.annotation.Nullable;
import io.micronaut.health.HealthStatus;
import io.micronaut.management.health.indicator.HealthIndicator;
import io.micronaut.management.health.indicator.HealthResult;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import lombok.extern.slf4j.Slf4j;
import org.reactivestreams.Publisher;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;

/**
 * Infrastructure Component: Integrates external dependency validation into application startup and telemetry.
 *
 * <p><b>Architectural Role:</b>
 * Dual-phase resilient monitor:
 * <ol>
 * <li><b>Startup (Phase 1):</b> Eagerly warms up DNS resolution, TCP sockets, and SSL handshakes.</li>
 * <li><b>Runtime (Phase 2):</b> Shows in the health answer which dependency is missing, without taking the service down with it.</li>
 * </ol>
 *
 * @author Thinklab Systems Engineering Team
 * @version 2.0.0
 * @since 1.0
 */
@Singleton
@Requires(notEnv = "test")
@Slf4j
public class ExternalEndpointsHealthIndicator implements HealthIndicator, ApplicationEventListener<StartupEvent> {

    /**
     * Works, with something it depends on missing. Micronaut puts it between UP and DOWN and answers it with a 200, so the
     * service keeps receiving requests: what needs the dependency answers 503 by itself (ADR-007), the rest goes on (ADR-008).
     */
    static final HealthStatus DEGRADED = new HealthStatus("DEGRADED", null, null, 100);

    private static final String NAME = "external-endpoints";

    private final Map<String, String> targetEndpoints;
    private final String infrastructureHostname;
    private final String infrastructureIpAddress;
    private final String executionEnvironment;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .build();

    private final Duration warmupTimeout;

    @Inject
    public ExternalEndpointsHealthIndicator(
            @Nullable @Property(name = "warmup.endpoints") Map<String, String> targetEndpoints
    ) {
        this(targetEndpoints, Duration.ofSeconds(10));
    }

    /** Test seam: how long the startup barrier may block. */
    ExternalEndpointsHealthIndicator(Map<String, String> targetEndpoints, Duration warmupTimeout) {
        this.warmupTimeout = warmupTimeout;
        this.targetEndpoints = targetEndpoints != null ? targetEndpoints : Map.of();
        this.infrastructureHostname = HostInfo.hostname();
        this.infrastructureIpAddress = HostInfo.ipAddress("unknown-ip");
        this.executionEnvironment = HostInfo.executionEnvironment();
    }

    private void injectBootContext() {
        HostInfo.injectSystemContext("SYSTEM-BOOT", this.infrastructureIpAddress, "Micronaut-Engine/Startup");
    }

    @Override
    public void onApplicationEvent(StartupEvent event) {
        Objects.requireNonNull(event, "Application constraint violated: StartupEvent cannot be null.");

        injectBootContext();

        if (targetEndpoints.isEmpty()) {
            log.info("[EXTERNAL_HEALTH_WARMUP] - No external targets configured. Skipping warmup phase.");
            return;
        }

        log.info("[EXTERNAL_HEALTH_WARMUP] - Environment: [{}]", executionEnvironment);
        log.info("[EXTERNAL_HEALTH_WARMUP] - Hostname:    [{}]", infrastructureHostname);
        log.info("[EXTERNAL_HEALTH_WARMUP] - IP Address:  [{}]", infrastructureIpAddress);
        log.info("[EXTERNAL_HEALTH_WARMUP] - Initiating proactive warmup for {} external dependencies...", targetEndpoints.size());

        try {
            Flux.fromIterable(targetEndpoints.entrySet())
                    .flatMap(this::checkEndpoint)
                    .doOnNext(entry -> {
                        injectBootContext();
                        log.info("[EXTERNAL_HEALTH_WARMUP] - Warmup state: [{}] -> {}", entry.getKey(), entry.getValue());
                    })
                    .blockLast(warmupTimeout);
        } catch (Exception e) {
            log.warn("[EXTERNAL_HEALTH_WARMUP] Warmup barrier interrupted or timed out. Reason: {}", e.getMessage());
        } finally {
            injectBootContext();
        }
    }

    /** Never DOWN: what is configured here belongs to another service. Nor does it say where this one runs: the route is public. */
    @Override
    public Publisher<HealthResult> getResult() {
        if (targetEndpoints.isEmpty()) {
            return Mono.just(HealthResult.builder(NAME, HealthStatus.UP)
                    .details(Map.of("message", "No external endpoints configured for telemetry."))
                    .build());
        }

        return Flux.fromIterable(targetEndpoints.entrySet())
                .flatMap(this::checkEndpoint)
                .collectMap(Map.Entry::getKey, Map.Entry::getValue)
                .map(details -> HealthResult.builder(NAME, details.values().stream().allMatch("UP"::equals) ? HealthStatus.UP : DEGRADED)
                        .details(details)
                        .build());
    }

    private Mono<Map.Entry<String, String>> checkEndpoint(Map.Entry<String, String> endpointDefinition) {
        String alias = endpointDefinition.getKey();
        String url = endpointDefinition.getValue();

        // Deferred, so an address that cannot be called is one endpoint DOWN instead of a health check that fails.
        return Mono.defer(() -> Mono.fromFuture(httpClient.sendAsync(HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .GET()
                        .timeout(Duration.ofSeconds(3))
                        .build(), HttpResponse.BodyHandlers.discarding())))
                .map(response -> {
                    boolean isUp = response.statusCode() < 400;
                    String statusMessage = isUp ? "UP" : "DOWN (HTTP " + response.statusCode() + ")";
                    return (Map.Entry<String, String>) Map.entry(alias, statusMessage);
                })
                .onErrorResume(error -> {
                    injectBootContext();
                    // The health endpoint is public: the reason stays in the log.
                    log.warn("[EXTERNAL_HEALTH_PROBE] - [{}] ({}) could not be reached. Reason: {}", alias, url, error.toString());
                    return Mono.just((Map.Entry<String, String>) Map.entry(alias, "DOWN (unreachable)"));
                });
    }

}
