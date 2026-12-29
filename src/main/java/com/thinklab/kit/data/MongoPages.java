package com.thinklab.kit.data;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Projections;
import com.mongodb.reactivestreams.client.FindPublisher;
import com.mongodb.reactivestreams.client.MongoCollection;
import com.thinklab.kit.page.Page;
import com.thinklab.kit.page.PageRequest;
import org.bson.conversions.Bson;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.List;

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

    private static <D> Page<D> pageOf(List<D> read, ListOrder<D> order, int limit) {
        if (read.size() <= limit) {
            return new Page<>(read, null);
        }
        List<D> items = List.copyOf(read.subList(0, limit));
        return new Page<>(items, order.positionOf(items.getLast()).cursor());
    }
}
