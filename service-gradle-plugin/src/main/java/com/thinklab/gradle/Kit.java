package com.thinklab.gradle;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Properties;

/** The kit this plugin was built with. */
public final class Kit {

    private Kit() {
    }

    /** Its coordinates, with the version of the plugin itself. */
    public static String coordinates() {
        Properties kit = new Properties();
        try (InputStream file = Kit.class.getResourceAsStream("kit.properties")) {
            kit.load(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return "com.thinklab:micronaut-thinklab-service-kit:" + kit.getProperty("version");
    }
}
