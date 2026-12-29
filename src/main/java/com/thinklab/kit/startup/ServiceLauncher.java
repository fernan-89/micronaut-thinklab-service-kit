package com.thinklab.kit.startup;

import com.thinklab.kit.support.HostInfo;
import com.thinklab.kit.telemetry.ReactorMdcBridge;
import io.micronaut.context.ApplicationContext;
import io.micronaut.runtime.Micronaut;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Hooks;

import java.util.TimeZone;

/**
 * Starts a service of the platform, with what has to be true before the first bean exists (ADR-013). The whole
 * {@code main} of a service is {@code ServiceLauncher.run(Application.class, args);}.
 */
public final class ServiceLauncher {

    private static final Logger log = LoggerFactory.getLogger(ServiceLauncher.class);

    private ServiceLauncher() {
    }

    /** Returns only when the service stops. One that cannot start is logged by Micronaut, which ends the process with a 1. */
    public static ApplicationContext run(Class<?> service, String... args) {
        prepare();
        return Micronaut.run(service, args);
    }

    static void prepare() {
        // An instant written by one service and read by another must not depend on where each one runs.
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        // The log lines of the start say which machine they come from, as those of a request do.
        HostInfo.injectSystemContext("SYSTEM-BOOT", HostInfo.ipAddress("INTERNAL-MESH"), "Micronaut-Engine/Startup");
        // The trace of a request follows it from thread to thread.
        Hooks.enableAutomaticContextPropagation();
        ReactorMdcBridge.register();
        // A thread that dies outside a reactive chain would otherwise leave its reason only in the error output.
        Thread.setDefaultUncaughtExceptionHandler((thread, failure) ->
                log.error("[JVM_FATAL] - Unhandled exception in thread [{}]: {}", thread.getName(), failure.getMessage(), failure));
    }
}
