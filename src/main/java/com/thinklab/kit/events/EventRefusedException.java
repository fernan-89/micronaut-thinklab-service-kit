package com.thinklab.kit.events;

/**
 * The broker answered, and will never take this event as it is (too large, a subject that is not one). Only this counts
 * towards parking an event: a broker that is down or full says nothing about the event (kit ADR-009).
 */
public class EventRefusedException extends RuntimeException {

    public EventRefusedException(Throwable cause) {
        super(cause.getMessage(), cause);
    }
}
