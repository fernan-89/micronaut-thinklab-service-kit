package com.thinklab.kit.time;

import io.micronaut.context.annotation.Factory;
import io.micronaut.context.annotation.Secondary;
import jakarta.inject.Singleton;

import java.time.Clock;

/** The clock a service reads time from, so tests can freeze it. A service that declares its own keeps its own. */
@Factory
public class ClockConfig {

    @Singleton
    @Secondary
    Clock clock() {
        return Clock.systemUTC();
    }
}
