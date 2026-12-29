package com.thinklab.kit.events;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ParkedEventAlertTest {

    @Test
    @DisplayName("each event set aside adds one to the counter of its collection")
    void counts() {
        SimpleMeterRegistry meters = new SimpleMeterRegistry();
        ParkedEventAlert alert = new ParkedEventAlert(meters);

        alert.raise("outbox_events", "id-1", "subject", 10, "too large");
        alert.raise("outbox_events", "id-2", "subject", 10, "too large");
        alert.raise("parked_events", "id-3", "subject", 10, "a defect");

        assertEquals(2, meters.counter(ParkedEventAlert.COUNTER, "collection", "outbox_events").count());
        assertEquals(1, meters.counter(ParkedEventAlert.COUNTER, "collection", "parked_events").count());
    }

    @Test
    @DisplayName("a service without metrics still logs it")
    void withoutMetrics() {
        assertDoesNotThrow(() -> new ParkedEventAlert(null).raise("outbox_events", "id", "subject", 10, "too large"));
    }
}
