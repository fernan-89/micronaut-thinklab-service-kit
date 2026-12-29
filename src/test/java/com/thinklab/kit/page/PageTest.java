package com.thinklab.kit.page;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PageTest {

    private static final UUID ID = UUID.randomUUID();

    @Test
    @DisplayName("a cursor gives back the position it was made of, a moment or a text, and fits in an address as it is")
    void cursors() {
        for (Object value : List.of(Instant.parse("2026-12-29T10:15:30.123Z"), Instant.ofEpochMilli(-5), "Cabo de rede, 2 m | m7", "")) {
            String cursor = new PagePosition(value, ID).cursor();

            assertTrue(cursor.matches("[A-Za-z0-9_-]+"), cursor);
            assertEquals(new PagePosition(value, ID), PageRequest.of(null, cursor).after());
        }
    }

    @ParameterizedTest
    @DisplayName("what no list gave is refused, and never repeated")
    @ValueSource(strings = {"", "?", "abc", "bm90LWFuLWlkLWJ1dC1sb25nLWVub3VnaC10by1jdXQtaXQtaGVyZQ", "MDAwMDAwMDAtMDAwMC0wMDAwLTAwMDAtMDAwMDAwMDAwMDAw",
            "MDAwMDAwMDAtMDAwMC0wMDAwLTAwMDAtMDAwMDAwMDAwMDAwbW5vdy4"})
    void strangeCursors(String cursor) {
        IllegalArgumentException refused = assertThrows(IllegalArgumentException.class, () -> PageRequest.of(null, cursor));

        assertEquals("The cursor is not one a list gave.", refused.getMessage());
    }

    @Test
    @DisplayName("a part has 100 items unless asked otherwise, and never more than 500 or less than one")
    void limits() {
        assertEquals(new PageRequest(100, null), PageRequest.of(null, null));
        assertEquals(PageRequest.first(), PageRequest.of(null, null));
        assertEquals(List.of(1, 1, 30, 500, 500), List.of(-3, 0, 30, 500, 501).stream().map(asked -> PageRequest.of(asked, null).limit()).toList());
    }

    @Test
    @DisplayName("changing the items keeps the way to the next part")
    void map() {
        assertEquals(new Page<>(List.of("1", "2"), "next"), new Page<>(List.of(1, 2), "next").map(String::valueOf));
        assertNull(new Page<>(List.of(1), null).map(String::valueOf).next());
    }
}
