package com.thinklab.kit.data;

import com.mongodb.client.model.Filters;
import com.mongodb.client.model.IndexModel;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;
import com.thinklab.kit.page.PagePosition;
import org.bson.Document;
import org.bson.conversions.Bson;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/**
 * The order of a list that is read in parts (ADR-018): one field, a moment or a text that never changes, and then the id, so that two
 * items with the same value always come in the same order and none is repeated or left out between two parts.
 *
 * @param <D> the document of the collection
 */
public final class ListOrder<D> {

    private static final String ID = "_id";

    private final String field;
    private final boolean descending;
    private final Function<D, Object> value;
    private final Function<D, UUID> id;

    private ListOrder(String field, boolean descending, Function<D, Object> value, Function<D, UUID> id) {
        this.field = field;
        this.descending = descending;
        this.value = value;
        this.id = id;
    }

    /** From the newest moment, or the last text, on. */
    public static <D> ListOrder<D> descending(String field, Function<D, Object> value, Function<D, UUID> id) {
        return new ListOrder<>(field, true, value, id);
    }

    /** The order of a collection that Micronaut Data maps, from the newest moment on: for {@link MongoPages#readMapped}. */
    public static ListOrder<Document> newestFirst(String field) {
        return descending(field, document -> document.getDate(field).toInstant(), document -> document.get(ID, UUID.class));
    }

    public static <D> ListOrder<D> ascending(String field, Function<D, Object> value, Function<D, UUID> id) {
        return new ListOrder<>(field, false, value, id);
    }

    /** The index that gives this order without sorting, to declare in {@link DeclaredIndexes}: the fields the list always filters by come first. */
    public IndexModel index(String... filteredBy) {
        List<String> name = new ArrayList<>();
        List.of(filteredBy).forEach(filtered -> name.add(filtered + "_1"));
        String way = descending ? "_-1" : "_1";
        name.add(field + way);
        name.add(ID + way);
        return new IndexModel(Indexes.compoundIndex(Indexes.ascending(filteredBy), sort()), new IndexOptions().name(String.join("_", name)));
    }

    Bson sort() {
        return descending ? Indexes.descending(field, ID) : Indexes.ascending(field, ID);
    }

    /** The first condition alone says the same as the second one starts with; it is what lets MongoDB begin at the right place of the index. */
    Bson after(PagePosition position) {
        Object last = position.value();
        return descending
                ? Filters.and(Filters.lte(field, last), Filters.or(Filters.lt(field, last), Filters.lt(ID, position.id())))
                : Filters.and(Filters.gte(field, last), Filters.or(Filters.gt(field, last), Filters.gt(ID, position.id())));
    }

    UUID idOf(D document) {
        return id.apply(document);
    }

    PagePosition positionOf(D document) {
        return new PagePosition(value.apply(document), idOf(document));
    }
}
