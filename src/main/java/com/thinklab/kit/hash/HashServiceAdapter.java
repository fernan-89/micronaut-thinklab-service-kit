package com.thinklab.kit.hash;

import com.thinklab.kit.client.DependencyFailures;
import com.thinklab.kit.domain.DependencyUnavailableException;
import com.thinklab.kit.domain.HashServicePort;
import com.thinklab.kit.hash.HashApiClient.HashTokenResponse;
import com.thinklab.kit.hash.HashApiClient.InitiateHashRequest;
import io.micronaut.context.annotation.Property;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Mono;

import java.util.UUID;

/**
 * The {@link HashServicePort} every service uses, backed by the Hash Token Registry.
 *
 * <p>Who is asking comes from {@code micronaut.application.name}: {@code thinklab-it-dr-registry-service} calls as source
 * {@code it-dr-registry-service} and tenant {@code it-dr-registry}, the values each service used to write by hand.
 */
@Singleton
public class HashServiceAdapter implements HashServicePort {

    private static final Logger log = LoggerFactory.getLogger(HashServiceAdapter.class);

    private static final String PLATFORM_PREFIX = "thinklab-";
    private static final String SERVICE_SUFFIX = "-service";
    private static final String SYSTEM_EXECUTOR = "system";
    private static final String ALGORITHM = "SHA3_512";

    private final HashApiClient apiClient;
    private final String sourceService;
    private final String tenantId;

    HashServiceAdapter(HashApiClient apiClient, @Property(name = "micronaut.application.name") String applicationName) {
        this.apiClient = apiClient;
        this.sourceService = applicationName.startsWith(PLATFORM_PREFIX)
                ? applicationName.substring(PLATFORM_PREFIX.length()) : applicationName;
        this.tenantId = sourceService.endsWith(SERVICE_SUFFIX)
                ? sourceService.substring(0, sourceService.length() - SERVICE_SUFFIX.length()) : sourceService;
    }

    @Override
    public Mono<UUID> generateSovereignId(String context) {
        log.debug("[INTEGRATION] Requesting secure Sovereign ID from Hash Token Registry. Context: {}", context);
        return initiate(context + "::" + UUID.randomUUID())
                .map(HashTokenResponse::id)
                .doOnSuccess(id -> log.debug("[INTEGRATION] Successfully retrieved Sovereign ID: {}", id))
                .doOnError(error -> log.error("[INTEGRATION FAILURE] Failed to fetch Sovereign ID from Hash Token Registry", error))
                // The caller learns that the dependency failed, never how: the details stay in the log.
                .onErrorMap(error -> failure("Dependency Failure: the Hash Token Registry did not issue an id", error));
    }

    @Override
    public Mono<String> hashSensitiveData(String rawData) {
        log.debug("[INTEGRATION] Requesting cryptographic hash for sensitive data from Hash Token Registry.");
        return initiate(rawData)
                .map(HashTokenResponse::generatedHash)
                .doOnError(error -> log.error("[INTEGRATION FAILURE] Failed to hash sensitive data", error))
                .onErrorMap(error -> failure("Dependency Failure: the Hash Token Registry did not hash the value", error));
    }

    /** A registry that is down is a 503 the caller can try again; one that refuses what the kit sent is a defect of ours, a 500. */
    private static Throwable failure(String message, Throwable error) {
        Throwable translated = DependencyFailures.translate("The Hash Token Registry", error);
        return translated instanceof DependencyUnavailableException ? translated : new IllegalStateException(message, error);
    }

    private Mono<HashTokenResponse> initiate(String payload) {
        return apiClient.initiate(tenantId, sourceService, SYSTEM_EXECUTOR, new InitiateHashRequest(payload, ALGORITHM, false))
                // Without this an answer with no body completes the caller's chain early: nothing is created and nothing fails.
                .switchIfEmpty(Mono.error(() -> new IllegalStateException("The Hash Token Registry answered with no body.")));
    }
}
