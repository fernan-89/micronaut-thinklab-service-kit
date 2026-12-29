package com.thinklab.kit.security;

import com.nimbusds.jose.util.JSONObjectUtils;
import io.micronaut.context.annotation.Requires;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.text.ParseException;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;

/**
 * OAuth2-style client-credentials flow against the issuer's service-token endpoint. The token is cached and renewed
 * shortly before it expires; when that renewal fails, the token in hand is used for as long as it is valid. The
 * authentication service replaces this bean with a local implementation, because it can sign its own service tokens
 * without a network hop.
 */
@Singleton
@Requires(property = "thinklab.security.enabled", value = "true")
public class ClientCredentialsTokenProvider implements ServiceTokenProvider {

    private static final Logger log = LoggerFactory.getLogger(ClientCredentialsTokenProvider.class);
    private static final long RENEW_MARGIN_SECONDS = 30;

    private final SecurityProperties properties;
    private final HttpTransport transport;
    private final Clock clock;
    private String cached;
    private Instant expiresAt = Instant.EPOCH;

    @Inject
    public ClientCredentialsTokenProvider(SecurityProperties properties) {
        this(properties, new HttpTransport.Default(), Clock.systemUTC());
    }

    ClientCredentialsTokenProvider(SecurityProperties properties, HttpTransport transport, Clock clock) {
        this.properties = properties;
        this.transport = transport;
        this.clock = clock;
    }

    @Override
    public synchronized String token() {
        if (clock.instant().isBefore(expiresAt.minusSeconds(RENEW_MARGIN_SECONDS))) {
            return cached;
        }
        try {
            Map<String, Object> body = JSONObjectUtils.parse(transport.postForm(properties.getTokenUrl(), Map.of(
                    "grant_type", "client_credentials",
                    "client_id", String.valueOf(properties.getClientId()),
                    "client_secret", String.valueOf(properties.getClientSecret()))));
            String token = (String) Objects.requireNonNull(body.get("accessToken"), "The issuer answered without a token.");
            expiresAt = clock.instant().plusSeconds(((Number) body.get("expiresIn")).longValue());
            cached = token;
            return token;
        } catch (IOException | ParseException | RuntimeException e) {
            if (clock.instant().isBefore(expiresAt)) {
                log.warn("[SECURITY] Unable to renew the service token; the current one is used until {}: {}", expiresAt, e.getMessage());
                return cached;
            }
            throw new IllegalStateException("Unable to obtain a service token from " + properties.getTokenUrl(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while obtaining a service token.", e);
        }
    }
}
