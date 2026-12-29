package com.thinklab.kit.events;

import io.micronaut.context.ApplicationContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** The event backbone is a soft dependency (ADR-003): a service must start, and serve, without the broker. */
class EventsWithoutBrokerTest {

    @Test
    @DisplayName("a service with events on starts while the broker is down")
    void startsWithoutTheBroker() {
        try (ApplicationContext service = ApplicationContext.run(Map.of(
                "thinklab.events.enabled", "true",
                "thinklab.events.nats-url", "nats://127.0.0.1:1"))) {
            assertTrue(service.isRunning());
        }
    }
}
