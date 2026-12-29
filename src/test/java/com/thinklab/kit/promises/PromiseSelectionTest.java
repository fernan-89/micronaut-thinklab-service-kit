package com.thinklab.kit.promises;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PromiseSelectionTest {

    private static final Instant SINCE = Instant.parse("2026-12-01T00:00:00Z");

    private static PromiseResponse promise(String name, Promise promise, Instant changedAt) {
        return new PromiseResponse(UUID.randomUUID(), name, null, promise.verdict().name(), promise.code(), "ACTIVE", changedAt);
    }

    private static List<String> names(List<PromiseResponse> promises) {
        return promises.stream().map(PromiseResponse::name).toList();
    }

    @Test
    @DisplayName("every broken promise first, however old, then the others that changed since, each kind up to the limit")
    void select() {
        List<PromiseResponse> all = List.of(
                promise("kept, old", Promise.kept(), SINCE.minusSeconds(1)),
                promise("kept, on the day", Promise.kept(), SINCE),
                promise("broken, old", Promise.broken("CAPACITY_CRITICAL"), SINCE.minusSeconds(1)),
                promise("not judged", Promise.notJudged(), SINCE.plusSeconds(1)),
                promise("broken", Promise.broken("CAPACITY_CRITICAL"), SINCE.plusSeconds(1)));

        assertEquals(List.of("broken, old", "broken", "kept, on the day", "not judged"), names(PromiseSelection.select(all, SINCE, 10)));
        assertEquals(List.of("broken, old", "kept, on the day"), names(PromiseSelection.select(all, SINCE, 1)));
    }

    @Test
    @DisplayName("the code only comes with a broken promise")
    void codes() {
        assertEquals("X", Promise.broken("X").code());
        assertEquals(null, Promise.kept().code());
        assertEquals(null, Promise.notJudged().code());
    }

    @Test
    @DisplayName("the two parameters have a default and limits, and the refusal says which")
    void parameters() {
        assertEquals(30, PromiseSelection.days(null));
        assertEquals(1, PromiseSelection.days(1));
        assertEquals(365, PromiseSelection.days(365));
        assertEquals(500, PromiseSelection.limit(null));
        assertEquals(1, PromiseSelection.limit(1));
        assertEquals(1000, PromiseSelection.limit(1000));
        for (int days : new int[]{0, 366}) {
            assertEquals("The days within which a promise changed must be between 1 and 365.",
                    assertThrows(IllegalArgumentException.class, () -> PromiseSelection.days(days)).getMessage());
        }
        for (int limit : new int[]{0, 1001}) {
            assertEquals("The limit must be between 1 and 1000.",
                    assertThrows(IllegalArgumentException.class, () -> PromiseSelection.limit(limit)).getMessage());
        }
    }
}
