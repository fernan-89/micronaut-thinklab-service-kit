package com.thinklab.kit.test;

import io.micronaut.context.env.PropertySource;
import io.micronaut.context.env.yaml.YamlPropertySourceLoader;
import io.micronaut.core.io.ResourceLoader;
import io.micronaut.core.io.scan.ClassPathResourceLoader;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What the {@code application.yml} of every service has to say. A service extends it with an empty class; each check is a
 * mistake that was made once and only showed with the whole platform running.
 */
public abstract class ServiceSettingsContract {

    private final Map<String, Object> settings;

    protected ServiceSettingsContract() {
        this("application");
    }

    ServiceSettingsContract(String file) {
        this.settings = read(file);
    }

    private static Map<String, Object> read(String name) {
        ResourceLoader classpath = ClassPathResourceLoader.defaultLoader(ServiceSettingsContract.class.getClassLoader());
        PropertySource file = new YamlPropertySourceLoader().load(name, classpath)
                .orElseThrow(() -> new AssertionError("There is no " + name + ".yml in the classpath."));
        Map<String, Object> settings = new TreeMap<>();
        file.forEach(key -> settings.put(key, file.get(key)));
        return settings;
    }

    @Test
    @DisplayName("each dependency is asked for its liveness: its bare address answers 404, and it would always look missing")
    void dependenciesAreAskedForTheirLiveness() {
        assertAll(settings.entrySet().stream().filter(setting -> setting.getKey().startsWith("warmup.endpoints."))
                .<Executable>map(setting -> () -> assertTrue(setting.getValue().toString().endsWith("/health/liveness"), setting::toString)));
    }

    @Test
    @DisplayName("the service has one name, for its tokens too: the authentication service knows it by that one")
    void oneName() {
        Object name = settings.get("micronaut.application.name");

        assertTrue(name instanceof String text && text.startsWith("thinklab-"), "micronaut.application.name is " + name);
        for (String key : new String[]{"thinklab.security.service-name", "thinklab.security.client-id"}) {
            assertEquals(name, settings.getOrDefault(key, name), key);
        }
    }
}
