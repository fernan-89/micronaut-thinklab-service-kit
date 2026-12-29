package com.thinklab.kit.data;

import com.mongodb.MongoClientSettings;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.IndexModel;
import com.mongodb.reactivestreams.client.FindPublisher;
import com.mongodb.reactivestreams.client.MongoCollection;
import com.thinklab.kit.page.Page;
import com.thinklab.kit.page.PagePosition;
import com.thinklab.kit.page.PageRequest;
import org.bson.BsonDocument;
import org.bson.conversions.Bson;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.reactivestreams.Subscriber;
import reactor.core.publisher.Flux;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** What is asked of MongoDB. That the parts join without a gap is proved in the integration suite. */
@SuppressWarnings("unchecked")
class MongoPagesTest {

    record Ticket(UUID id, String code, Instant createdAt) {}

    private static final ListOrder<Ticket> NEWEST = ListOrder.descending("createdAt", Ticket::createdAt, Ticket::id);
    private static final ListOrder<Ticket> BY_CODE = ListOrder.ascending("code", Ticket::code, Ticket::id);
    private static final Bson MINE = Filters.eq("organisationId", "mine");

    private final MongoCollection<Ticket> collection = mock(MongoCollection.class);
    private final FindPublisher<Ticket> found = mock(FindPublisher.class, RETURNS_SELF);

    private List<Ticket> stored(int count) {
        List<Ticket> tickets = IntStream.range(0, count).mapToObj(i -> new Ticket(UUID.randomUUID(), "T" + i, Instant.ofEpochMilli(1000 - i))).toList();
        doAnswer(call -> {
            Flux.fromIterable(tickets).subscribe(call.<Subscriber<Ticket>>getArgument(0));
            return null;
        }).when(found).subscribe(any());
        when(collection.find(any(Bson.class))).thenReturn(found);
        return tickets;
    }

    private static String json(Bson bson) {
        return bson.toBsonDocument(BsonDocument.class, MongoClientSettings.getDefaultCodecRegistry()).toJson();
    }

    @Test
    @DisplayName("one more than asked is read, and only to say that there is another part")
    void moreToCome() {
        List<Ticket> tickets = stored(3);

        Page<Ticket> page = MongoPages.read(collection, MINE, NEWEST, new PageRequest(2, null), "auditTrail", "comments").block();

        assertEquals(tickets.subList(0, 2), page.items());
        assertEquals(new PagePosition(tickets.get(1).createdAt(), tickets.get(1).id()), PagePosition.of(page.next()));
        verify(collection).find(MINE);
        verify(found).limit(3);
        ArgumentCaptor<Bson> sort = ArgumentCaptor.forClass(Bson.class);
        verify(found).sort(sort.capture());
        assertEquals("{\"createdAt\": -1, \"_id\": -1}", json(sort.getValue()));
        ArgumentCaptor<Bson> fields = ArgumentCaptor.forClass(Bson.class);
        verify(found).projection(fields.capture());
        assertEquals("{\"auditTrail\": 0, \"comments\": 0}", json(fields.getValue()));
    }

    @Test
    @DisplayName("the last part says there is no other, even when it is full")
    void lastPart() {
        List<Ticket> tickets = stored(2);

        Page<Ticket> page = MongoPages.read(collection, MINE, NEWEST, new PageRequest(2, null)).block();

        assertEquals(tickets, page.items());
        assertNull(page.next());
    }

    @Test
    @DisplayName("the next part starts after the last item, and the filter of the list stays")
    void nextPart() {
        stored(1);
        ArgumentCaptor<Bson> filter = ArgumentCaptor.forClass(Bson.class);

        MongoPages.read(collection, MINE, BY_CODE, new PageRequest(2, new PagePosition("T7", UUID.randomUUID()))).block();

        verify(collection).find(filter.capture());
        String sent = filter.getValue().toString();
        assertEquals(true, sent.contains("mine") && sent.contains("$gte") && sent.contains("$gt") && sent.contains("T7"), sent);

        String newest = NEWEST.after(new PagePosition(Instant.EPOCH, UUID.randomUUID())).toString();
        assertEquals(true, newest.contains("$lte") && newest.contains("$lt"), newest);
    }

    @Test
    @DisplayName("the index of an order starts by what the list filters by, and says so in its name")
    void indexes() {
        IndexModel newest = NEWEST.index("organisationId");
        IndexModel byCode = BY_CODE.index("organisationId", "status");

        assertEquals("organisationId_1_createdAt_-1__id_-1", newest.getOptions().getName());
        assertEquals("{\"organisationId\": 1, \"createdAt\": -1, \"_id\": -1}", json(newest.getKeys()));
        assertEquals("organisationId_1_status_1_code_1__id_1", byCode.getOptions().getName());
        assertEquals("{\"organisationId\": 1, \"status\": 1, \"code\": 1, \"_id\": 1}", json(byCode.getKeys()));
    }
}
