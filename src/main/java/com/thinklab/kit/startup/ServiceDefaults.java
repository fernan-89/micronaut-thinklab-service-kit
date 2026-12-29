package com.thinklab.kit.startup;

import io.micronaut.context.ApplicationContextBuilder;
import io.micronaut.context.ApplicationContextConfigurer;
import io.micronaut.context.annotation.ContextConfigurer;
import io.micronaut.context.env.PropertiesPropertySourceLoader;
import io.micronaut.core.io.scan.ClassPathResourceLoader;

/**
 * Gives every service the settings of {@code thinklab/service-defaults.properties} (ADR-013). They come before anything
 * else, so the {@code application.yml} of the service, an environment variable or a test wins over each one of them.
 */
@ContextConfigurer
public class ServiceDefaults implements ApplicationContextConfigurer {

    @Override
    public void configure(ApplicationContextBuilder builder) {
        builder.propertySources(new Loader()
                .load("thinklab/service-defaults", ClassPathResourceLoader.defaultLoader(ServiceDefaults.class.getClassLoader()))
                .orElseThrow());
    }

    /** Micronaut reads the sources in order, and the last one to say something wins: this one is before application.yml. */
    private static final class Loader extends PropertiesPropertySourceLoader {
        @Override
        public int getOrder() {
            return DEFAULT_POSITION - 100;
        }
    }
}
