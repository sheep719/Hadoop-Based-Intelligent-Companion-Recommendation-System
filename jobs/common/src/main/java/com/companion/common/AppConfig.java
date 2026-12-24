package com.companion.common;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Loads project properties from a file path or classpath resource, with typed getters. */
public final class AppConfig {
    private final Properties props = new Properties();

    public AppConfig(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            props.load(in);
        }
    }

    public AppConfig(String classpathResource) throws IOException {
        try (InputStream in = AppConfig.class.getClassLoader().getResourceAsStream(classpathResource)) {
            if (in == null) {
                throw new IOException("classpath resource not found: " + classpathResource);
            }
            props.load(in);
        }
    }

    public AppConfig(Properties properties) {
        this.props.putAll(properties);
    }

    public String get(String key, String defaultValue) {
        return props.getProperty(key, defaultValue);
    }

    public int getInt(String key, int defaultValue) {
        String value = props.getProperty(key);
        return value == null || value.isBlank() ? defaultValue : Integer.parseInt(value.trim());
    }

    public long getLong(String key, long defaultValue) {
        String value = props.getProperty(key);
        return value == null || value.isBlank() ? defaultValue : Long.parseLong(value.trim());
    }

    public double getDouble(String key, double defaultValue) {
        String value = props.getProperty(key);
        return value == null || value.isBlank() ? defaultValue : Double.parseDouble(value.trim());
    }
}
