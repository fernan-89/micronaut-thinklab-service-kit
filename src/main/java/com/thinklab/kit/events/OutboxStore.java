package com.thinklab.kit.events;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.UUID;

/**
 * Port for the transactional-outbox pattern. An {@code append} inside a caller's {@code @Transactional} boundary commits
 * or rolls back with it. Outside one it is a write of its own, made right after the aggregate's, and a crash between the
 * two loses the event (kit ADR-003 and its 0.4.2 addendum).
 */
public interface OutboxStore {

    Mono<OutboxEvent> append(OutboxEvent event);

    /** The oldest first, without the ones that were set aside. */
    Flux<OutboxEvent> findUnpublished(int batchSize);

    Mono<Void> markPublished(UUID eventId);

    /**
     * The broker refused this event: one more attempt, and why. {@code park} sets it aside, kept but no longer found by
     * {@link #findUnpublished} (kit ADR-009).
     */
    Mono<Void> markRefused(UUID eventId, String reason, boolean park);
}
