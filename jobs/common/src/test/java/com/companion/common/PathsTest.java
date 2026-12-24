package com.companion.common;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class PathsTest {
    @Test
    void buildsPartitionPaths() {
        assertEquals("/companion/raw/dt=2026-12-16", Paths.raw("2026-12-16"));
        assertEquals("/companion/clean/dt=2026-12-16", Paths.clean("2026-12-16"));
        assertEquals("/companion/profile/dt=2026-12-16", Paths.profile("2026-12-16"));
        assertEquals("/companion/recommend/dt=2026-12-16", Paths.recommend("2026-12-16"));
        assertEquals("/companion/_meta/dictionaries.json", Paths.meta("dictionaries.json"));
    }

    @Test
    void rejectsBadDate() {
        assertThrows(IllegalArgumentException.class, () -> Paths.raw("2026/12/16"));
        assertThrows(IllegalArgumentException.class, () -> Paths.clean(null));
    }
}
