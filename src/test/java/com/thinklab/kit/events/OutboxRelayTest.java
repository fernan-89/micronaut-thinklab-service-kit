package com.thinklab.kit.events;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxRelayTest {

    @Mock private OutboxStore store;
    @Mock private EventPublisher publisher;
    @Mock private ParkedEventAlert alert;

    private final EventsProperties properties = new EventsProperties();

    @Test
    @DisplayName("every unpublished event is published and then marked published")
    void relaysEveryPendingEvent() {
        OutboxEvent first = OutboxEvent.newEvent("subject.one", "{}");
        OutboxEvent second = OutboxEvent.newEvent("subject.two", "{}");
        when(store.findUnpublished(properties.getRelayBatchSize())).thenReturn(Flux.just(first, second));
        when(publisher.publish(any())).thenReturn(Mono.empty());
        when(store.markPublished(any())).thenReturn(Mono.empty());

        new OutboxRelay(store, publisher, properties, alert).relay();

        verify(publisher).publish(first);
        verify(publisher).publish(second);
        verify(store).markPublished(first.id());
        verify(store).markPublished(second.id());
    }

    @Test
    @DisplayName("a publish failure for one event is logged and does not stop the batch")
    void publishFailureIsContained() {
        OutboxEvent failing = OutboxEvent.newEvent("subject.fails", "{}");
        OutboxEvent ok = OutboxEvent.newEvent("subject.ok", "{}");
        when(store.findUnpublished(properties.getRelayBatchSize())).thenReturn(Flux.just(failing, ok));
        when(publisher.publish(failing)).thenReturn(Mono.error(new IllegalStateException("broker down")));
        when(publisher.publish(ok)).thenReturn(Mono.empty());
        when(store.markPublished(ok.id())).thenReturn(Mono.empty());

        new OutboxRelay(store, publisher, properties, alert).relay();

        verify(store, never()).markPublished(failing.id());
        verify(store, never()).markRefused(any(), any(), anyBoolean());
        verify(store).markPublished(ok.id());
    }

    private static OutboxEvent refusedBefore(int times) {
        return new OutboxEvent(UUID.randomUUID(), "subject.refused", "{}", Instant.now(), null, times);
    }

    @Test
    @DisplayName("a refusal counts, and the tenth sets the event aside and says so")
    void refusals() {
        OutboxEvent first = refusedBefore(0);
        OutboxEvent last = refusedBefore(9);
        OutboxEvent ok = OutboxEvent.newEvent("subject.ok", "{}");
        when(store.findUnpublished(properties.getRelayBatchSize())).thenReturn(Flux.just(first, last, ok));
        when(publisher.publish(any())).thenReturn(Mono.error(new EventRefusedException(new IllegalArgumentException("too large"))));
        when(publisher.publish(ok)).thenReturn(Mono.empty());
        when(store.markRefused(any(), any(), anyBoolean())).thenReturn(Mono.empty());
        when(store.markPublished(ok.id())).thenReturn(Mono.empty());

        new OutboxRelay(store, publisher, properties, alert).relay();

        verify(store).markRefused(first.id(), "too large", false);
        verify(store).markRefused(last.id(), "too large", true);
        verify(alert).raise("outbox_events", last.id().toString(), "subject.refused", 10, "too large");
        verifyNoMoreInteractions(alert);
        verify(store).markPublished(ok.id());
    }

    @Test
    @DisplayName("a refusal that cannot be written does not stop the batch, and raises no alert")
    void refusalNotWritten() {
        OutboxEvent last = refusedBefore(9);
        when(store.findUnpublished(properties.getRelayBatchSize())).thenReturn(Flux.just(last));
        when(publisher.publish(last)).thenReturn(Mono.error(new EventRefusedException(new IllegalArgumentException("too large"))));
        when(store.markRefused(any(), any(), anyBoolean())).thenReturn(Mono.error(new IllegalStateException("mongo down")));

        new OutboxRelay(store, publisher, properties, alert).relay();

        verifyNoInteractions(alert);
    }

    @Test
    @DisplayName("a failure reading the outbox itself is contained and never escapes the scheduled tick")
    void findUnpublishedFailureIsContained() {
        when(store.findUnpublished(properties.getRelayBatchSize()))
                .thenReturn(Flux.error(new IllegalStateException("mongo down")));

        new OutboxRelay(store, publisher, properties, alert).relay();

        verify(publisher, never()).publish(any());
    }

    @Test
    @DisplayName("mandatory collaborators are null-checked")
    void nullGuards() {
        assertThrows(NullPointerException.class, () -> new OutboxRelay(null, publisher, properties, alert));
        assertThrows(NullPointerException.class, () -> new OutboxRelay(store, null, properties, alert));
        assertThrows(NullPointerException.class, () -> new OutboxRelay(store, publisher, null, alert));
        assertThrows(NullPointerException.class, () -> new OutboxRelay(store, publisher, properties, null));
    }
}
