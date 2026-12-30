package com.thinklab.kit.page;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

/**
 * Where a part of a list ended: what the list is ordered by, an {@link Instant} or a text, and the id, which tells apart two items
 * with the same value. A caller receives it as a cursor and gives it back without reading it.
 */
public record PagePosition(Object value, UUID id) {

    private static final char MOMENT = 'm';
    private static final char TEXT = 't';
    private static final int ID_LENGTH = 36;

    public String cursor() {
        String text = value instanceof Instant moment ? MOMENT + String.valueOf(moment.toEpochMilli()) : TEXT + (String) value;
        return Base64.getUrlEncoder().withoutPadding().encodeToString((id + text).getBytes(StandardCharsets.UTF_8));
    }

    /** What a caller sent is never repeated in the answer, only that no list gave it. */
    public static PagePosition of(String cursor) {
        try {
            String text = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            UUID id = UUID.fromString(text.substring(0, ID_LENGTH));
            String value = text.substring(ID_LENGTH + 1);
            return new PagePosition(text.charAt(ID_LENGTH) == MOMENT ? Instant.ofEpochMilli(Long.parseLong(value)) : value, id);
        } catch (IllegalArgumentException | IndexOutOfBoundsException unreadable) {
            throw new IllegalArgumentException("The cursor is not one a list gave.");
        }
    }
}
