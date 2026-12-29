package com.thinklab.kit.hash;

import com.thinklab.kit.domain.HashServicePort;
import io.micronaut.context.ApplicationContext;
import io.micronaut.context.annotation.Requires;
import io.micronaut.http.annotation.Body;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Header;
import io.micronaut.http.annotation.Post;
import io.micronaut.runtime.server.EmbeddedServer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** The port, the declarative client and the JSON of the registry, over a real HTTP call. */
class HashServiceHttpTest {

    private static final UUID ISSUED = UUID.fromString("7b7f7a5e-6c0e-4a39-9b6e-0d6f3a2f1c11");

    @Controller("/hash-token-registry/v1")
    @Requires(property = "spec.name", value = "HashServiceHttpTest")
    static class Registry {
        @Post("/initiate")
        Map<String, Object> initiate(@Header("X-Tenant-Id") String tenant, @Header("X-Source-Service") String source,
                                     @Header("X-Executor") String executor, @Body Map<String, Object> body) {
            return Map.of("id", ISSUED, "status", "ACTIVE",
                    "generatedHash", String.join("|", tenant, source, executor, body.get("algorithm") + "", body.get("payload") + ""));
        }
    }

    @Test
    @DisplayName("the injected port reaches the registry with the headers it mandates and reads its answer")
    void overHttp() {
        try (EmbeddedServer registry = ApplicationContext.run(EmbeddedServer.class, Map.of("spec.name", "HashServiceHttpTest"));
             ApplicationContext service = ApplicationContext.run(Map.of(
                     "micronaut.application.name", "thinklab-it-dr-registry-service",
                     "micronaut.http.services.hash-service.url", registry.getURL().toString()))) {
            HashServicePort port = service.getBean(HashServicePort.class);

            assertEquals(ISSUED, port.generateSovereignId("plan").block());
            assertEquals("it-dr-registry|it-dr-registry-service|system|SHA3_512|secret", port.hashSensitiveData("secret").block());
        }
    }

    @Test
    @DisplayName("an address with no registry behind it (404) fails the call")
    void notTheRegistry() {
        try (EmbeddedServer other = ApplicationContext.run(EmbeddedServer.class);
             ApplicationContext service = ApplicationContext.run(Map.of(
                     "micronaut.application.name", "thinklab-it-dr-registry-service",
                     "micronaut.http.services.hash-service.url", other.getURL().toString()))) {
            HashServicePort port = service.getBean(HashServicePort.class);

            assertThrows(IllegalStateException.class, () -> port.generateSovereignId("plan").block());
        }
    }
}
