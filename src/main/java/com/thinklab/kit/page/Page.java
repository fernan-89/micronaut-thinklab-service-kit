package com.thinklab.kit.page;

import java.util.List;
import java.util.function.Function;

/** One part of a list (ADR-018). {@code next} is the cursor of the part after this one, null when this is the last. */
public record Page<T>(List<T> items, String next) {

    public <R> Page<R> map(Function<? super T, ? extends R> change) {
        return new Page<>(items.stream().<R>map(change).toList(), next);
    }
}
