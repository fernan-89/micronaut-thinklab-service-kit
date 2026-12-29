package com.thinklab.kit.events;

import io.micrometer.core.instrument.MeterRegistry;
import io.micronaut.core.annotation.Nullable;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Says that an event was set aside and needs a person: an error line to search for and a counter to alert on. */
@Singleton
public class ParkedEventAlert {

    private static final Logger log = LoggerFactory.getLogger(ParkedEventAlert.class);

    /** In Prometheus: {@code thinklab_events_parked_total}. */
    static final String COUNTER = "thinklab.events.parked";

    private final MeterRegistry meters;

    public ParkedEventAlert(@Nullable MeterRegistry meters) {
        this.meters = meters;
    }

    /** @param where the collection the event is kept in, with its reason */
    void raise(String where, String eventId, String subject, int attempts, String reason) {
        log.error("[EVENTS_PARKED] Event [{}] on subject [{}] was set aside in [{}] after {} attempts and will not be tried again: {}",
                eventId, subject, where, attempts, reason);
        if (meters != null) {
            meters.counter(COUNTER, "collection", where).increment();
        }
    }
}
