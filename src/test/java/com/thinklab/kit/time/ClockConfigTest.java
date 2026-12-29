package com.thinklab.kit.time;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClockConfigTest {

    @Test
    @DisplayName("the clock is the system clock in UTC")
    void clock() {
        assertEquals(Clock.systemUTC(), new ClockConfig().clock());
    }
}
