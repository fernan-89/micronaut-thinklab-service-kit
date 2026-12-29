package com.thinklab.kit.events;

import com.mongodb.MongoSocketException;
import com.mongodb.MongoTimeoutException;
import com.thinklab.kit.client.DependencyFailures;
import com.thinklab.kit.domain.DependencyUnavailableException;
import io.micronaut.context.annotation.Requires;
import io.micronaut.context.annotation.Value;
import io.micronaut.scheduling.TaskExecutors;
import io.micronaut.scheduling.TaskScheduler;
import io.nats.client.Connection;
import io.nats.client.Message;
import io.nats.client.MessageConsumer;
import io.nats.client.api.AckPolicy;
import io.nats.client.api.ConsumerConfiguration;
import jakarta.annotation.PreDestroy;
import jakarta.inject.Named;
import jakarta.inject.Provider;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Subscribes a durable consumer and applies the platform's rule to a message that fails (kit ADR-009): it comes back after
 * a while, and after {@link EventsProperties#getRelayMaxAttempts()} deliveries it is set aside in {@link ParkedEventStore}.
 * A dependency or a database that is down never sets a message aside, however long it lasts.
 *
 * <p>The stream and the broker may not be up when the service starts, so a subscription that fails is tried again until it
 * works. The connection is asked for at each try, for the same reason as in {@link NatsEventPublisher}.
 */
@Singleton
@Requires(property = "thinklab.events.enabled", value = "true")
@Requires(beans = ParkedEventStore.class)
public class EventConsumers {

    private static final Logger log = LoggerFactory.getLogger(EventConsumers.class);

    static final Duration SUBSCRIBE_RETRY = Duration.ofSeconds(2);

    private final Provider<Connection> connection;
    private final EventsProperties properties;
    private final ParkedEventStore parkedEvents;
    private final ParkedEventAlert alert;
    private final TaskScheduler scheduler;
    private final Duration redelivery;
    private final List<MessageConsumer> active = new CopyOnWriteArrayList<>();
    private volatile boolean stopped;

    public EventConsumers(Provider<Connection> connection, EventsProperties properties, ParkedEventStore parkedEvents, ParkedEventAlert alert,
                          @Named(TaskExecutors.SCHEDULED) TaskScheduler scheduler,
                          @Value("${thinklab.events.redelivery:10s}") Duration redelivery) {
        this.connection = connection;
        this.properties = properties;
        this.parkedEvents = parkedEvents;
        this.alert = alert;
        this.scheduler = scheduler;
        this.redelivery = redelivery;
    }

    /**
     * Call it once per consumer, at startup.
     *
     * @param durable the name the broker remembers the consumer by; changing it starts a new one from the beginning
     * @param subject without the platform's prefix, for example {@code it-hardware-maintenance.workorder.*}
     */
    public void subscribe(String durable, String subject, EventHandler handler) {
        if (stopped) {
            return;
        }
        String filter = properties.getSubjectPrefix() + "." + subject;
        try {
            active.add(connection.get().getStreamContext(properties.getStreamName())
                    .createOrUpdateConsumer(ConsumerConfiguration.builder()
                            .durable(durable)
                            .filterSubject(filter)
                            .ackPolicy(AckPolicy.Explicit)
                            // The limit is ours: the broker's would drop a message for a database that was down.
                            .maxDeliver(-1)
                            .build())
                    .consume(message -> onMessage(durable, handler, message)));
            log.info("[EVENTS] Subscribed durable consumer [{}] to subject [{}]", durable, filter);
        } catch (Exception e) {
            log.warn("[EVENTS] Could not subscribe [{}] to the event backbone, trying again in {}s. Reason: {}",
                    durable, SUBSCRIBE_RETRY.toSeconds(), e.getMessage());
            scheduler.schedule(SUBSCRIBE_RETRY, () -> subscribe(durable, subject, handler));
        }
    }

    void onMessage(String durable, EventHandler handler, Message message) {
        String payload = new String(message.getData(), StandardCharsets.UTF_8);
        try {
            handler.handle(message.getSubject(), payload).block();
            message.ack();
        } catch (RuntimeException failure) {
            int deliveries = (int) message.metaData().deliveredCount();
            if (outage(failure) || deliveries < properties.getRelayMaxAttempts()) {
                log.warn("[EVENTS] [{}] could not process a message on [{}] (delivery {}), it comes back in {}: {}",
                        durable, message.getSubject(), deliveries, redelivery, failure.toString());
                message.nakWithDelay(redelivery);
            } else {
                park(durable, message, payload, deliveries, failure);
            }
        }
    }

    private void park(String durable, Message message, String payload, int deliveries, RuntimeException failure) {
        String id = durable + ":" + message.metaData().streamSequence();
        try {
            parkedEvents.park(id, durable, message.getSubject(), payload, failure.toString()).block();
        } catch (RuntimeException notParked) {
            log.warn("[EVENTS] [{}] could not set message [{}] aside, it comes back in {}: {}", durable, id, redelivery, notParked.toString());
            message.nakWithDelay(redelivery);
            return;
        }
        message.term();
        alert.raise(ParkedEventStore.COLLECTION, id, message.getSubject(), deliveries, failure.toString());
    }

    private static boolean outage(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof MongoTimeoutException || cause instanceof MongoSocketException
                    || cause instanceof DependencyUnavailableException || DependencyFailures.isUnavailable(cause)) {
                return true;
            }
        }
        return false;
    }

    @PreDestroy
    void shutdown() {
        stopped = true;
        active.forEach(MessageConsumer::stop);
    }
}
