package com.thinklab.kit.events;

import io.nats.client.JetStream;
import io.nats.client.JetStreamApiException;
import io.nats.client.PublishOptions;
import io.nats.client.api.PublishAck;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.test.StepVerifier;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NatsEventPublisherTest {

    @Mock private JetStream jetStream;

    @Test
    @DisplayName("publish sends the payload bytes to the event's subject")
    void publishSuccess() throws Exception {
        when(jetStream.publish(eq("thinklab.party-authentication.user.initiated"), any(byte[].class), any(PublishOptions.class)))
                .thenReturn(mock(PublishAck.class));

        NatsEventPublisher publisher = new NatsEventPublisher(() -> jetStream);
        OutboxEvent event = OutboxEvent.newEvent("thinklab.party-authentication.user.initiated", "{\"a\":1}");

        StepVerifier.create(publisher.publish(event)).verifyComplete();

        ArgumentCaptor<PublishOptions> options = ArgumentCaptor.forClass(PublishOptions.class);
        verify(jetStream).publish(eq("thinklab.party-authentication.user.initiated"), eq("{\"a\":1}".getBytes()), options.capture());
        assertEquals(event.id().toString(), options.getValue().getMessageId());
    }

    @Test
    @DisplayName("a broker failure is propagated as an error")
    void publishFailure() throws Exception {
        when(jetStream.publish(any(String.class), any(byte[].class), any(PublishOptions.class)))
                .thenThrow(new java.io.IOException("nope"));

        NatsEventPublisher publisher = new NatsEventPublisher(() -> jetStream);
        OutboxEvent event = OutboxEvent.newEvent("subject", "{}");

        StepVerifier.create(publisher.publish(event)).expectError(java.io.IOException.class).verify();
    }

    private Throwable failureOf(Exception thrown) throws Exception {
        when(jetStream.publish(any(String.class), any(byte[].class), any(PublishOptions.class))).thenThrow(thrown);
        AtomicReference<Throwable> seen = new AtomicReference<>();
        StepVerifier.create(new NatsEventPublisher(() -> jetStream).publish(OutboxEvent.newEvent("subject", "{}")))
                .expectErrorSatisfies(seen::set).verify();
        return seen.get();
    }

    private static JetStreamApiException answered(int code) {
        JetStreamApiException answer = mock(JetStreamApiException.class);
        when(answer.getErrorCode()).thenReturn(code);
        lenient().when(answer.getMessage()).thenReturn("answer " + code);
        return answer;
    }

    @Test
    @DisplayName("an answer about the message, or a message the client does not send, is a refusal with its reason")
    void refusals() throws Exception {
        for (Exception thrown : List.of(answered(400), new IllegalArgumentException("answer 400"))) {
            Throwable failure = failureOf(thrown);

            assertInstanceOf(EventRefusedException.class, failure);
            assertEquals("answer 400", failure.getMessage());
            assertSame(thrown, failure.getCause());
        }
    }

    @Test
    @DisplayName("a broker without room is not a refusal of this message")
    void fullBroker() throws Exception {
        assertInstanceOf(JetStreamApiException.class, failureOf(answered(503)));
    }

    @Test
    @DisplayName("a broker that cannot be reached fails the publish, not the publisher")
    void unreachableBroker() {
        NatsEventPublisher publisher = new NatsEventPublisher(() -> {
            throw new IllegalStateException("no broker");
        });

        StepVerifier.create(publisher.publish(OutboxEvent.newEvent("subject", "{}"))).expectError(IllegalStateException.class).verify();
    }

    @Test
    @DisplayName("the JetStream collaborator is null-checked")
    void nullGuard() {
        assertThrows(NullPointerException.class, () -> new NatsEventPublisher(null));
        assertThrows(NullPointerException.class, () -> new NatsEventPublisher(() -> jetStream).publish(null));
    }
}
