package com.companion.recommend;

import static org.junit.jupiter.api.Assertions.*;

import com.companion.common.RecommendRow;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ScoreEngineTest {
    private static Map<String, ScoreEngine.ContentInfo> catalog() {
        Map<String, ScoreEngine.ContentInfo> m = new HashMap<>();
        m.put("c-001", new ScoreEngine.ContentInfo("c-001", "daily_chat", 10));
        m.put("c-002", new ScoreEngine.ContentInfo("c-002", "daily_chat", 5));
        m.put("c-003", new ScoreEngine.ContentInfo("c-003", "sleep_aid", 20));
        m.put("c-004", new ScoreEngine.ContentInfo("c-004", "knowledge", 1));
        return m;
    }

    @Test
    void excludesConsumedAndKeepsStableDescendingTopN() throws Exception {
        Set<String> consumed = new HashSet<>();
        consumed.add("c-001");
        Map<String, Double> topics = new HashMap<>();
        topics.put("daily_chat", 0.8);
        topics.put("sleep_aid", 0.2);

        Map<String, Map<String, Double>> sim = ScoreEngine.loadSimilarity(
                "c-002\tc-001\t0.900000\n");
        List<RecommendRow> rows = ScoreEngine.rank("u-1", consumed, topics, catalog(),
                sim, 0.5, 0.3, 0.2, 3, "2026-12-16", "2026-12-16 00:00:00");

        assertEquals(3, rows.size());
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < rows.size(); i++) {
            RecommendRow r = rows.get(i);
            assertFalse(consumed.contains(r.contentId), "consumed item leaked: " + r.contentId);
            assertTrue(ids.add(r.contentId), "duplicate recommendation: " + r.contentId);
            assertEquals(i + 1, r.rank);
            if (i > 0) {
                assertTrue(rows.get(i - 1).score >= r.score);
            }
        }
        assertEquals("c-002", rows.get(0).contentId);
        assertEquals("cf", rows.get(0).recallSource);
    }

    @Test
    void coldStartUsesContentAndPopularity() {
        List<RecommendRow> rows = ScoreEngine.rank("u-new", Set.of(), Map.of(),
                catalog(), Map.of(), 0.5, 0.3, 0.2, 5,
                "2026-12-16", "2026-12-16 00:00:00");
        assertEquals(4, rows.size());
        assertEquals("c-003", rows.get(0).contentId); // highest popularity
        for (RecommendRow r : rows) {
            assertTrue(r.recallSource.equals("popularity") || r.recallSource.equals("content"));
        }
    }

    @Test
    void parsesContentMetaAndSimilarity() throws Exception {
        assertEquals(2, ScoreEngine.loadContentMeta(
                "c-001\tdaily_chat\t10\nc-002\tsleep_aid\t3\n").size());
        Map<String, Map<String, Double>> sim = ScoreEngine.loadSimilarity("c-001\tc-002\t0.5\n");
        assertEquals(0.5, sim.get("c-001").get("c-002"), 1e-9);
        assertEquals(0.5, sim.get("c-002").get("c-001"), 1e-9);
    }
}
