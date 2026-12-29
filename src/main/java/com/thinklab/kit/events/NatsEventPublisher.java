package com.thinklab.kit.events;

import io.micronaut.context.annotation.Requires;
import io.nats.client.JetStream;
import io.nats.client.JetStreamApiException;
import io.nats.client.PublishOptions;
import jakarta.inject.Inject;
import jakarta.inject.Provider;
import jakarta.inject.Singleton;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * Default {@link EventPublisher}: publishes to NATS JetStream on the subject the event carries.
 *
 * <p>JetStream is asked for at each publish, not at construction: the broker is a soft dependency, so a service has to
 * start without it, and connects at the first publish after it comes back (kit ADR-003, 0.7.0 addendum). The id of the
 * event travels as the message id, so an event relayed twice within the stream's duplicate window is stored once.
 */
@Singleton
@Requires(property = "thinklab.events.enabled", value = "true")
public class NatsEventPublisher implements EventPublisher {

    private final Provider<JetStream> jetStream;

    @Inject
    public NatsEventPublisher(Provider<JetStream> jetStream) {
        this.jetStream = Objects.requireNonNull(jetStream, "Infrastructure constraint violated: JetStream cannot be null.");
    }

    @Override
    public Mono<Void> publish(OutboxEvent event) {
        Objects.requireNonNull(event, "Infrastructure constraint violated: OutboxEvent cannot be null.");
        PublishOptions once = PublishOptions.builder().messageId(event.id().toString()).build();
        return Mono.fromCallable(() -> jetStream.get().publish(event.subject(), event.payloadJson().getBytes(StandardCharsets.UTF_8), once))
                .onErrorMap(NatsEventPublisher::refused, EventRefusedException::new)
                .subscribeOn(Schedulers.boundedElastic())
                .then();
    }

    /**
     * A 4xx of JetStream is about the message, and so is what the client itself does not send (larger than the broker takes,
     * a subject that is not one). A 5xx is a broker without room or without a leader: it would refuse any other event too.
     */
    private static boolean refused(Throwable failure) {
        return failure instanceof IllegalArgumentException
                || failure instanceof JetStreamApiException answered && answered.getErrorCode() < 500;
    }
}
