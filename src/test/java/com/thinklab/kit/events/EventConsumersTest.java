package com.thinklab.kit.events;

import com.mongodb.MongoSocketException;
import com.mongodb.MongoTimeoutException;
import com.mongodb.ServerAddress;
import com.thinklab.kit.domain.DependencyUnavailableException;
import io.micronaut.http.client.exceptions.HttpClientException;
import io.micronaut.scheduling.TaskScheduler;
import io.nats.client.Connection;
import io.nats.client.ConsumerContext;
import io.nats.client.Message;
import io.nats.client.MessageConsumer;
import io.nats.client.MessageHandler;
import io.nats.client.StreamContext;
import io.nats.client.api.ConsumerConfiguration;
import io.nats.client.impl.NatsJetStreamMetaData;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EventConsumersTest {

    private static final Duration REDELIVERY = Duration.ofSeconds(10);
    private static final EventHandler DEFECT = (subject, payload) -> Mono.error(new IllegalStateException("a defect"));

    @Mock private Connection connection;
    @Mock private ParkedEventStore parkedEvents;
    @Mock private ParkedEventAlert alert;
    @Mock private TaskScheduler scheduler;

    private EventConsumers consumers() {
        return new EventConsumers(() -> connection, new EventsProperties(), parkedEvents, alert, scheduler, REDELIVERY);
    }

    private static Message message(int deliveries) {
        NatsJetStreamMetaData metadata = mock(NatsJetStreamMetaData.class);
        lenient().when(metadata.deliveredCount()).thenReturn((long) deliveries);
        lenient().when(metadata.streamSequence()).thenReturn(42L);
        Message message = mock(Message.class);
        when(message.getSubject()).thenReturn("thinklab.x.y");
        when(message.getData()).thenReturn("{\"a\":1}".getBytes(StandardCharsets.UTF_8));
        lenient().when(message.metaData()).thenReturn(metadata);
        return message;
    }

    @Test
    @DisplayName("subscribes a durable consumer that the broker never gives up on, hands it the messages and stops it at shutdown")
    void subscribes() throws Exception {
        StreamContext stream = mock(StreamContext.class);
        ConsumerContext context = mock(ConsumerContext.class);
        MessageConsumer running = mock(MessageConsumer.class);
        ArgumentCaptor<ConsumerConfiguration> configuration = ArgumentCaptor.forClass(ConsumerConfiguration.class);
        ArgumentCaptor<MessageHandler> received = ArgumentCaptor.forClass(MessageHandler.class);
        when(connection.getStreamContext("THINKLAB_EVENTS")).thenReturn(stream);
        when(stream.createOrUpdateConsumer(configuration.capture())).thenReturn(context);
        when(context.consume(received.capture())).thenReturn(running);
        List<String> handled = new ArrayList<>();
        EventConsumers consumers = consumers();

        consumers.subscribe("worker", "x.*", (subject, payload) -> Mono.fromRunnable(() -> handled.add(subject + payload)));

        assertEquals("worker", configuration.getValue().getDurable());
        assertEquals("thinklab.x.*", configuration.getValue().getFilterSubject());
        assertEquals(-1, configuration.getValue().getMaxDeliver());
        Message message = message(1);
        received.getValue().onMessage(message);
        assertEquals(List.of("thinklab.x.y{\"a\":1}"), handled);
        verify(message).ack();
        verifyNoInteractions(scheduler);

        consumers.shutdown();
        verify(running).stop();
    }

    @Test
    @DisplayName("a broker or a stream that is not there yet is tried again, until the service stops")
    void subscribesAgain() throws Exception {
        when(connection.getStreamContext(any())).thenThrow(new IllegalStateException("no stream yet"));
        ArgumentCaptor<Runnable> again = ArgumentCaptor.forClass(Runnable.class);
        EventConsumers consumers = consumers();

        consumers.subscribe("worker", "x.*", DEFECT);
        verify(scheduler).schedule(eq(EventConsumers.SUBSCRIBE_RETRY), again.capture());

        consumers.shutdown();
        again.getValue().run();
        verify(connection).getStreamContext(any());
    }

    @Test
    @DisplayName("a message that fails comes back, and the tenth time is set aside with its reason")
    void failures() {
        Message ninth = message(9);
        consumers().onMessage("worker", DEFECT, ninth);
        verify(ninth).nakWithDelay(REDELIVERY);
        verifyNoInteractions(parkedEvents, alert);

        String reason = "java.lang.IllegalStateException: a defect";
        when(parkedEvents.park("worker:42", "worker", "thinklab.x.y", "{\"a\":1}", reason)).thenReturn(Mono.empty());
        Message tenth = message(10);
        consumers().onMessage("worker", DEFECT, tenth);
        verify(tenth).term();
        verify(tenth, never()).nakWithDelay(any(Duration.class));
        verify(alert).raise("parked_events", "worker:42", "thinklab.x.y", 10, reason);
    }

    @Test
    @DisplayName("something that is down never sets a message aside")
    void outages() {
        for (Throwable down : List.of(new MongoTimeoutException("no server"), new MongoSocketException("reset", new ServerAddress("h")),
                new DependencyUnavailableException("The registry", new IllegalStateException("down")), new HttpClientException("refused"),
                new IllegalStateException("wrapped", new MongoTimeoutException("no server")), new TimeoutException("5s"))) {
            Message message = message(500);

            consumers().onMessage("worker", (subject, payload) -> Mono.error(down), message);

            verify(message).nakWithDelay(REDELIVERY);
        }
        verifyNoInteractions(parkedEvents, alert);
    }

    @Test
    @DisplayName("a message that cannot be set aside comes back instead of being lost")
    void notParked() {
        when(parkedEvents.park(any(), any(), any(), any(), any())).thenReturn(Mono.error(new IllegalStateException("mongo down")));
        Message message = message(10);

        consumers().onMessage("worker", DEFECT, message);

        verify(message).nakWithDelay(REDELIVERY);
        verify(message, never()).term();
        verify(alert, never()).raise(any(), any(), any(), anyInt(), any());
    }
}
