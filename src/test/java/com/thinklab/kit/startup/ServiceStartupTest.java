package com.thinklab.kit.startup;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.joran.JoranConfigurator;
import ch.qos.logback.core.status.Status;
import io.micronaut.context.ApplicationContext;
import io.micronaut.runtime.exceptions.ApplicationStartupException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import reactor.core.publisher.Hooks;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ServiceStartupTest {

    private final TimeZone zone = TimeZone.getDefault();
    private final Thread.UncaughtExceptionHandler handler = Thread.getDefaultUncaughtExceptionHandler();

    @AfterEach
    void leaveTheJvmAsItWas() {
        TimeZone.setDefault(zone);
        Thread.setDefaultUncaughtExceptionHandler(handler);
        Hooks.disableAutomaticContextPropagation();
        Hooks.resetOnEachOperator("thinklab-mdc-bridge");
        MDC.clear();
    }

    @Test
    @DisplayName("prepares the JVM and then starts Micronaut, which says why a service cannot start")
    void run() {
        TimeZone.setDefault(TimeZone.getTimeZone("America/Sao_Paulo"));

        assertThrows(ApplicationStartupException.class, () -> ServiceLauncher.run(ServiceStartupTest.class,
                "-micronaut.environments=test", "-micronaut.server.port=not-a-port"));

        assertEquals("UTC", TimeZone.getDefault().getID());
        assertEquals("SYSTEM-BOOT", MDC.get("traceId"));
        assertDoesNotThrow(() -> Thread.getDefaultUncaughtExceptionHandler()
                .uncaughtException(Thread.currentThread(), new IllegalStateException("a thread died")));
    }

    @Test
    @DisplayName("every context has the defaults of the platform")
    void defaults() {
        try (ApplicationContext service = ApplicationContext.run()) {
            assertEquals("60s", service.getRequiredProperty("micronaut.server.idle-timeout", String.class));
            assertEquals("STANDARD", service.getRequiredProperty("mongodb.uuid-representation", String.class));
            assertFalse(service.getProperty("micronaut.server.cors.enabled", Boolean.class).orElse(false));
        }
    }

    @Test
    @DisplayName("what a service says in its own file, or a test in its properties, wins over a default")
    void overridden() {
        try (ApplicationContext service = ApplicationContext.run("lab-with-its-own")) {
            assertEquals("5s", service.getRequiredProperty("micronaut.server.idle-timeout", String.class));
            assertEquals("8192", service.getRequiredProperty("micronaut.server.netty.max-header-size", String.class));
        }
        try (ApplicationContext service = ApplicationContext.run(Map.of("micronaut.server.idle-timeout", "9s"))) {
            assertEquals("9s", service.getRequiredProperty("micronaut.server.idle-timeout", String.class));
        }
    }

    @Test
    @DisplayName("the shared log configuration is valid: one asynchronous console, and the libraries quieter")
    void logback() throws Exception {
        LoggerContext context = new LoggerContext();
        JoranConfigurator configurator = new JoranConfigurator();
        configurator.setContext(context);

        configurator.doConfigure(new ByteArrayInputStream(
                "<configuration><include resource=\"thinklab/logback-base.xml\"/></configuration>".getBytes(StandardCharsets.UTF_8)));

        List<Status> problems = context.getStatusManager().getCopyOfStatusList().stream().filter(status -> status.getLevel() > Status.INFO)
                // Said because this test reads the configuration from memory: there is no file to watch.
                .filter(status -> !status.getMessage().contains("ConfigurationWatchList")).toList();
        assertTrue(problems.isEmpty(), problems::toString);
        assertNotNull(context.getLogger(Logger.ROOT_LOGGER_NAME).getAppender("ASYNC_STDOUT"));
        assertEquals("WARN", context.getLogger("io.netty").getLevel().toString());
        context.stop();
    }
}
