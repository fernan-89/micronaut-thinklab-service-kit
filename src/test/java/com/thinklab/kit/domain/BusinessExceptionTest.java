package com.thinklab.kit.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BusinessExceptionTest {

    private static class Refused extends BusinessException {
        Refused(String code, String message) {
            super(code, message);
        }

        Refused(String code, String message, Throwable cause) {
            super(code, message, cause);
        }
    }

    @Test
    @DisplayName("carries its code, its message and, when there is one, its cause")
    void carriesWhatItWasGiven() {
        Refused plain = new Refused("ERR-X-00409", "refused");
        assertEquals("ERR-X-00409", plain.getErrorCode());
        assertEquals("refused", plain.getMessage());
        assertNull(plain.getCause());

        Throwable cause = new IllegalStateException("root");
        assertSame(cause, new Refused("ERR-X-00409", "refused", cause).getCause());
    }

    @Test
    @DisplayName("refuses a missing or blank code or message, and a null cause")
    void guards() {
        assertThrows(NullPointerException.class, () -> new Refused(null, "refused"));
        assertThrows(IllegalArgumentException.class, () -> new Refused(" ", "refused"));
        assertThrows(NullPointerException.class, () -> new Refused("ERR-X-00409", null));
        assertThrows(IllegalArgumentException.class, () -> new Refused("ERR-X-00409", " "));
        assertThrows(NullPointerException.class, () -> new Refused("ERR-X-00409", "refused", null));
    }
}
