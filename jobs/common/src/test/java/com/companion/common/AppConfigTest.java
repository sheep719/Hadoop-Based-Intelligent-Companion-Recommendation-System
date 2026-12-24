package com.companion.common;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Properties;
import org.junit.jupiter.api.Test;

class AppConfigTest {
    @Test
    void readsTypedValuesAndDefaults() {
        Properties p = new Properties();
        p.setProperty("event.count", "20000");
        p.setProperty("dirty.ratio", "0.03");
        AppConfig cfg = new AppConfig(p);
        assertEquals(20000, cfg.getInt("event.count", 0));
        assertEquals(0.03, cfg.getDouble("dirty.ratio", 0.0));
        assertEquals("fallback", cfg.get("missing.key", "fallback"));
        assertEquals(7L, cfg.getLong("missing.key", 7L));
    }
}
