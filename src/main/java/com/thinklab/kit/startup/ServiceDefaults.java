package com.thinklab.kit.startup;

import io.micronaut.context.ApplicationContextBuilder;
import io.micronaut.context.ApplicationContextConfigurer;
import io.micronaut.context.annotation.ContextConfigurer;
import io.micronaut.context.env.AbstractPropertySourceLoader;
import io.micronaut.context.env.PropertiesPropertySourceLoader;
import io.micronaut.context.env.PropertySource;
import lombok.SneakyThrows;

import java.io.IOException;
import java.io.InputStream;

/**
 * Gives every service the settings of {@code thinklab/service-defaults.properties} (ADR-013). They come before anything
 * else, so the {@code application.yml} of the service, an environment variable or a test wins over each one of them.
 */
@ContextConfigurer
public class ServiceDefaults implements ApplicationContextConfigurer {

    private static final String RESOURCE = "/thinklab/service-defaults.properties";
    /** Lower than the one of application.yml: Micronaut reads the sources in order, and the last one to say something wins. */
    private static final int ORDER = AbstractPropertySourceLoader.DEFAULT_POSITION - 100;

    @Override
    public void configure(ApplicationContextBuilder builder) {
        builder.propertySources(read());
    }

    @SneakyThrows(IOException.class)
    private static PropertySource read() {
        try (InputStream input = ServiceDefaults.class.getResourceAsStream(RESOURCE)) {
            return PropertySource.of("thinklab-service-defaults", new PropertiesPropertySourceLoader().read(RESOURCE, input), ORDER);
        }
    }
}
