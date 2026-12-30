package com.thinklab.kit.page;

/**
 * The part of a list a caller asked for (ADR-018): at most {@code limit} items, after the position where the part before ended, or from
 * the start when {@code after} is null.
 */
public record PageRequest(int limit, PagePosition after) {

    public static final int DEFAULT_LIMIT = 100;
    public static final int MAX_LIMIT = 500;

    /** Both as they came in the query, null when they did not. A limit out of range becomes the nearest one that is allowed. */
    public static PageRequest of(Integer limit, String cursor) {
        return new PageRequest(limit == null ? DEFAULT_LIMIT : Math.clamp(limit, 1, MAX_LIMIT), cursor == null ? null : PagePosition.of(cursor));
    }

    /** The first part, in the usual size. */
    public static PageRequest first() {
        return new PageRequest(DEFAULT_LIMIT, null);
    }
}
