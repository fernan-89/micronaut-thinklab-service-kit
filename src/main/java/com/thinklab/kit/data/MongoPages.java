package com.thinklab.kit.data;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Projections;
import com.mongodb.reactivestreams.client.FindPublisher;
import com.mongodb.reactivestreams.client.MongoCollection;
import com.thinklab.kit.page.Page;
import com.thinklab.kit.page.PageRequest;
import org.bson.Document;
import org.bson.conversions.Bson;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/** Reads one part of a collection (ADR-018), never the whole of it. */
public final class MongoPages {

    private MongoPages() {
    }

    /**
     * The part of what {@code filter} finds that {@code request} asks for, in {@code order}. One item more than asked is read, only to
     * know whether there is another part.
     *
     * @param leftOut the fields the list does not show, such as the audit trail: MongoDB does not send them, so they come back empty
     */
    public static <D> Mono<Page<D>> read(MongoCollection<D> collection, Bson filter, ListOrder<D> order, PageRequest request, String... leftOut) {
        Bson from = request.after() == null ? filter : Filters.and(filter, order.after(request.after()));
        FindPublisher<D> found = collection.find(from).sort(order.sort()).limit(request.limit() + 1).projection(Projections.exclude(leftOut));
        return Flux.from(found).collectList().map(read -> pageOf(read, order, request.limit()));
    }

    /**
     * The same for a collection that Micronaut Data maps, whose repositories have no query that goes on from an item: the driver says
     * which items the part has, and {@code load} brings them, usually the {@code findByIdIn} of the repository.
     *
     * @param id the id of what {@code load} brings, to put them back in order
     */
    public static <E> Mono<Page<E>> readMapped(MongoCollection<Document> collection, Bson filter, ListOrder<Document> order, PageRequest request,
                                               Function<List<UUID>, Flux<E>> load, Function<E, UUID> id) {
        return read(collection, filter, order, request).flatMap(part -> {
            List<UUID> ids = part.items().stream().map(order::idOf).toList();
            return load.apply(ids).collectMap(id).map(loaded -> new Page<>(ids.stream().filter(loaded::containsKey).map(loaded::get).toList(), part.next()));
        });
    }

    private static <D> Page<D> pageOf(List<D> read, ListOrder<D> order, int limit) {
        if (read.size() <= limit) {
            return new Page<>(read, null);
        }
        List<D> items = List.copyOf(read.subList(0, limit));
        return new Page<>(items, order.positionOf(items.getLast()).cursor());
    }
}
