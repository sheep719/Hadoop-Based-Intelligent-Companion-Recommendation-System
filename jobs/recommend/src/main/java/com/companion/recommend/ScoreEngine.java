package com.companion.recommend;

import com.companion.common.InvalidEventException;
import com.companion.common.RecommendRow;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Pure ranking logic for hybrid CF + content + popularity recommendation. */
public final class ScoreEngine {
    private ScoreEngine() {}

    public static final class ContentInfo {
        public final String contentId;
        public final String topic;
        public final long positive;

        public ContentInfo(String contentId, String topic, long positive) {
            this.contentId = contentId;
            this.topic = topic;
            this.positive = positive;
        }
    }

    public static Map<String, ContentInfo> loadContentMeta(String tsv) throws InvalidEventException {
        Map<String, ContentInfo> map = new LinkedHashMap<>();
        for (String line : tsv.split("\n")) {
            if (line.isBlank()) {
                continue;
            }
            String[] c = line.trim().split("\t", -1);
            if (c.length != 3) {
                throw new InvalidEventException("content_meta expects 3 columns: " + line);
            }
            try {
                map.put(c[0], new ContentInfo(c[0], c[1], Long.parseLong(c[2])));
            } catch (NumberFormatException ex) {
                throw new InvalidEventException("invalid content_meta positive: " + line, ex);
            }
        }
        return map;
    }

    /** Loads a symmetric item-item similarity matrix from "a\tb\tsim" lines. */
    public static Map<String, Map<String, Double>> loadSimilarity(String tsv) throws InvalidEventException {
        Map<String, Map<String, Double>> matrix = new HashMap<>();
        for (String line : tsv.split("\n")) {
            if (line.isBlank()) {
                continue;
            }
            String[] c = line.trim().split("\t", -1);
            if (c.length != 3) {
                throw new InvalidEventException("similarity expects 3 columns: " + line);
            }
            double sim;
            try {
                sim = Double.parseDouble(c[2]);
            } catch (NumberFormatException ex) {
                throw new InvalidEventException("invalid similarity: " + line, ex);
            }
            matrix.computeIfAbsent(c[0], k -> new HashMap<>()).put(c[1], sim);
            matrix.computeIfAbsent(c[1], k -> new HashMap<>()).put(c[0], sim);
        }
        return matrix;
    }

    public static List<RecommendRow> rank(String userId,
                                          Set<String> consumed,
                                          Map<String, Double> topTopics,
                                          Map<String, ContentInfo> catalog,
                                          Map<String, Map<String, Double>> similarity,
                                          double alpha, double beta, double gamma,
                                          int topN, String dt, String generatedAt) {
        long maxPositive = 0;
        for (ContentInfo info : catalog.values()) {
            maxPositive = Math.max(maxPositive, info.positive);
        }
        boolean coldStart = consumed.isEmpty();
        double a = coldStart ? 0.0 : alpha;
        double b = coldStart ? beta / (beta + gamma) : beta;
        double g = coldStart ? gamma / (beta + gamma) : gamma;
        if (beta + gamma <= 0.0) {
            b = 0.0;
            g = 1.0;
        }

        List<Scored> candidates = new ArrayList<>();
        for (ContentInfo info : catalog.values()) {
            if (consumed.contains(info.contentId)) {
                continue;
            }
            double cf = cfScore(info.contentId, consumed, similarity);
            double cm = topTopics.getOrDefault(info.topic, 0.0);
            double pop = maxPositive > 0 ? (double) info.positive / maxPositive : 0.0;
            double cfPart = a * cf;
            double cmPart = b * cm;
            double popPart = g * pop;
            double score = cfPart + cmPart + popPart;
            String source = "popularity";
            if (cfPart >= cmPart && cfPart >= popPart && cfPart > 0) {
                source = "cf";
            } else if (cmPart >= popPart && cmPart > 0) {
                source = "content";
            }
            candidates.add(new Scored(info.contentId, score, source));
        }
        candidates.sort(Comparator.comparingDouble((Scored s) -> s.score)
                .reversed().thenComparing(s -> s.contentId));

        List<RecommendRow> out = new ArrayList<>(Math.min(topN, candidates.size()));
        for (int i = 0; i < Math.min(topN, candidates.size()); i++) {
            Scored s = candidates.get(i);
            out.add(new RecommendRow(userId, s.contentId, s.score, i + 1, s.source, dt, generatedAt));
        }
        return out;
    }

    private static double cfScore(String item, Set<String> consumed,
                                  Map<String, Map<String, Double>> similarity) {
        if (consumed.isEmpty()) {
            return 0.0;
        }
        Map<String, Double> row = similarity.get(item);
        if (row == null || row.isEmpty()) {
            return 0.0;
        }
        double sum = 0.0;
        for (String other : consumed) {
            sum += row.getOrDefault(other, 0.0);
        }
        return sum / consumed.size();
    }

    private static final class Scored {
        final String contentId;
        final double score;
        final String source;

        Scored(String contentId, double score, String source) {
            this.contentId = contentId;
            this.score = score;
            this.source = source;
        }

        @Override
        public String toString() {
            return String.format(Locale.ROOT, "%s:%.4f(%s)", contentId, score, source);
        }
    }
}
