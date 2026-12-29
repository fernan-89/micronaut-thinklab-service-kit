package com.thinklab.kit.startup;

import com.thinklab.kit.support.HostInfo;
import com.thinklab.kit.telemetry.ReactorMdcBridge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Hooks;

import java.util.TimeZone;

/** What has to be true in the process before the first bean of a service exists (ADR-013). */
final class JvmPreparation {

    private static final Logger log = LoggerFactory.getLogger(JvmPreparation.class);

    private JvmPreparation() {
    }

    static void run() {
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
