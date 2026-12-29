package com.thinklab.kit.data;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.IndexModel;
import com.thinklab.kit.page.Page;
import com.thinklab.kit.page.PageRequest;
import com.thinklab.kit.test.Containers;
import io.micronaut.context.event.StartupEvent;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import io.micronaut.test.support.TestPropertyProvider;
import jakarta.inject.Inject;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The parts of a list on a real MongoDB: together they are the whole list, whatever happens while they are read. */
@MicronautTest(transactional = false)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class MongoPagesIT implements TestPropertyProvider {

    private static final String COLLECTION = "tickets";
    private static final Instant START = Instant.parse("2026-01-01T00:00:00Z");
    private static final ListOrder<Ticket> NEWEST = ListOrder.descending("createdAt", Ticket::createdAt, Ticket::id);
    private static final ListOrder<Ticket> BY_CODE = ListOrder.ascending("code", Ticket::code, Ticket::id);

    public record Ticket(@org.bson.codecs.pojo.annotations.BsonId UUID id, UUID organisationId, String code, Instant createdAt, List<String> trail) {}

    @Override
    public Map<String, String> getProperties() {
        return Map.of("mongodb.uri", Containers.mongoUri("kit_pages_it"), "mongodb.uuid-representation", "STANDARD");
    }

    @Inject
    ServiceDatabase database;

    /** Five of each moment and of each code, so that only the id tells them apart. */
    private List<Ticket> store(UUID organisation, int count, Instant from) {
        List<Ticket> tickets = IntStream.range(0, count)
                .mapToObj(i -> new Ticket(UUID.randomUUID(), organisation, "code-%03d".formatted(i / 5), from.plusMillis(i / 5), List.of("INITIATED"))).toList();
        Mono.from(database.collection(COLLECTION, Ticket.class).insertMany(tickets)).block();
        return tickets;
    }

    private Page<Ticket> read(UUID organisation, ListOrder<Ticket> order, int limit, String cursor) {
        return MongoPages.read(database.collection(COLLECTION, Ticket.class), Filters.eq("organisationId", organisation), order,
                PageRequest.of(limit, cursor), "trail").block();
    }

    private List<Ticket> readAll(UUID organisation, ListOrder<Ticket> order, int limit, Runnable between) {
        List<Ticket> all = new ArrayList<>();
        String cursor = null;
        do {
            Page<Ticket> page = read(organisation, order, limit, cursor);
            all.addAll(page.items());
            cursor = page.next();
            between.run();
        } while (cursor != null);
        return all;
    }

    @Test
    @DisplayName("the parts joined are every item once, in order, whatever their size; the field left out does not come")
    void joined() {
        UUID organisation = UUID.randomUUID();
        List<Ticket> stored = store(organisation, 53, START);
        store(UUID.randomUUID(), 7, START);

        for (int limit : List.of(1, 7, 53, 500)) {
            List<Ticket> newest = readAll(organisation, NEWEST, limit, () -> { });
            assertEquals(new HashSet<>(stored.stream().map(Ticket::id).toList()), new HashSet<>(newest.stream().map(Ticket::id).toList()));
            assertEquals(53, newest.size());
            assertTrue(IntStream.range(1, 53).noneMatch(i -> newest.get(i).createdAt().isAfter(newest.get(i - 1).createdAt())));
            assertTrue(newest.stream().allMatch(ticket -> ticket.trail() == null));

            List<Ticket> byCode = readAll(organisation, BY_CODE, limit, () -> { });
            assertEquals(53, new HashSet<>(byCode.stream().map(Ticket::id).toList()).size());
            assertTrue(IntStream.range(1, 53).noneMatch(i -> byCode.get(i).code().compareTo(byCode.get(i - 1).code()) < 0));
        }
    }

    @Test
    @DisplayName("what is created while the parts are read repeats nothing and hides nothing that was there")
    void createdMeanwhile() {
        UUID organisation = UUID.randomUUID();
        List<Ticket> before = store(organisation, 40, START);

        List<UUID> read = readAll(organisation, NEWEST, 6, () -> store(organisation, 5, Instant.now())).stream().map(Ticket::id).toList();

        assertEquals(40, read.size());
        assertEquals(new HashSet<>(before.stream().map(Ticket::id).toList()), new HashSet<>(read));
    }

    @Test
    @DisplayName("the index of an order is created over what is already stored, and MongoDB uses it instead of sorting")
    void indexOverStoredData() {
        UUID organisation = UUID.randomUUID();
        store(organisation, 300, START);
        DeclaredIndexes declared = new DeclaredIndexes() {
            @Override
            public String collection() {
                return COLLECTION;
            }

            @Override
            public List<IndexModel> indexes() {
                return List.of(NEWEST.index("organisationId"));
            }
        };

        new DeclaredIndexInitializer(database, List.of(declared)).onApplicationEvent((StartupEvent) null);

        assertTrue(Flux.from(database.collection(COLLECTION).listIndexes()).map(index -> index.getString("name")).collectList().block()
                .contains("organisationId_1_createdAt_-1__id_-1"));
        String cursor = read(organisation, NEWEST, 10, null).next();
        Bson filter = Filters.and(Filters.eq("organisationId", organisation), NEWEST.after(PageRequest.of(null, cursor).after()));
        Document explained = Mono.from(database.collection(COLLECTION).find(filter).sort(NEWEST.sort()).limit(11).explain(Document.class)).block();
        String plan = explained.get("queryPlanner", Document.class).get("winningPlan", Document.class).toJson();
        assertTrue(plan.contains("organisationId_1_createdAt_-1__id_-1") && !plan.contains("\"SORT\""), plan);
        int read = explained.get("executionStats", Document.class).getInteger("totalKeysExamined");
        assertTrue(read < 20, "The part begins at the right place of the index, instead of walking over what came before: " + read + " keys read.");
    }
}
