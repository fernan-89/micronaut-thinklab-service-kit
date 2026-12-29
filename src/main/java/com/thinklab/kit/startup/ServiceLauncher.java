package com.thinklab.kit.startup;

import io.micronaut.runtime.Micronaut;

/**
 * Starts a service of the platform (ADR-013). The whole {@code main} of a service is
 * {@code ServiceLauncher.run(Application.class, args);}.
 *
 * <p>As {@code NatsConnectionFactory}, it is not in the coverage gate (see build.gradle): Micronaut only comes back from
 * the last line when the service stops.
 */
public final class ServiceLauncher {

    private ServiceLauncher() {
    }

    /** Returns only when the service stops. One that cannot start is logged by Micronaut, which ends the process with a 1. */
    public static void run(Class<?> service, String... args) {
        JvmPreparation.run();
        Micronaut.run(service, args);
    }
}
