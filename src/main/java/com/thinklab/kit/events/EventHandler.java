package com.thinklab.kit.events;

import reactor.core.publisher.Mono;

/** What a service does with a message. It may receive the same one more than once, so it must be idempotent (kit ADR-003). */
@FunctionalInterface
public interface EventHandler {

    Mono<Void> handle(String subject, String payloadJson);
}
