package com.companion.common;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Per-(user_id, content_id) aggregated statistics and its TSV contract.
 * Also used by ProfileJob and RecommendJob as the canonical intermediate schema.
 */
public final class AggregateStats {
    public static final String[] EMOTIONS = {"calm", "happy", "anxious", "low", "angry", "neutral"};
    public static final String[] TIME_BUCKETS = {"00-05", "06-11", "12-17", "18-23"};

    private String topic = "";
    private long count;
    private long positive;
    private long negative;
    private long durationSum;
    private String lastTs = "";
    private final long[] emotionCounts = new long[EMOTIONS.length];
    private final long[] hourBuckets = new long[TIME_BUCKETS.length];

    public void add(Event e) {
        if (topic.isEmpty() && e.getTopic() != null && !e.getTopic().isEmpty()) {
            topic = e.getTopic();
        }
        count++;
        if (e.getFeedback() == 1) {
            positive++;
        } else if (e.getFeedback() == 0) {
            negative++;
        }
        if (e.getDurationSec() > 0) {
            durationSum += e.getDurationSec();
        }
        if (e.getTs() != null && e.getTs().compareTo(lastTs) > 0) {
            lastTs = e.getTs();
        }
        int emotionIdx = indexOf(EMOTIONS, e.getEmotion());
        if (emotionIdx >= 0) {
            emotionCounts[emotionIdx]++;
        }
        int bucket = hourBucket(e.getTs());
        if (bucket >= 0) {
            hourBuckets[bucket]++;
        }
    }

    public void merge(AggregateStats other) {
        if (topic.isEmpty() && !other.topic.isEmpty()) {
            topic = other.topic;
        }
        count += other.count;
        positive += other.positive;
        negative += other.negative;
        durationSum += other.durationSum;
        if (other.lastTs.compareTo(lastTs) > 0) {
            lastTs = other.lastTs;
        }
        for (int i = 0; i < emotionCounts.length; i++) {
            emotionCounts[i] += other.emotionCounts[i];
        }
        for (int i = 0; i < hourBuckets.length; i++) {
            hourBuckets[i] += other.hourBuckets[i];
        }
    }

    public String getTopic() { return topic; }
    public long getCount() { return count; }
    public long getPositive() { return positive; }
    public long getNegative() { return negative; }
    public long getDurationSum() { return durationSum; }
    public String getLastTs() { return lastTs; }
    public long[] getEmotionCounts() { return emotionCounts.clone(); }
    public long[] getHourBuckets() { return hourBuckets.clone(); }

    public String toTsv(String userId, String contentId) {
        return String.join("\t",
                userId,
                contentId,
                topic,
                Long.toString(count),
                Long.toString(positive),
                Long.toString(negative),
                Long.toString(durationSum),
                lastTs,
                formatCounts(EMOTIONS, emotionCounts),
                formatCounts(TIME_BUCKETS, hourBuckets));
    }

    public static AggregateRow fromTsv(String line) throws InvalidEventException {
        String[] c = line.split("\t", -1);
        if (c.length != 10) {
            throw new InvalidEventException("aggregate TSV expects 10 columns, got " + c.length);
        }
        AggregateStats s = new AggregateStats();
        try {
            s.topic = c[2];
            s.count = Long.parseLong(c[3]);
            s.positive = Long.parseLong(c[4]);
            s.negative = Long.parseLong(c[5]);
            s.durationSum = Long.parseLong(c[6]);
            s.lastTs = c[7];
            parseCounts(c[8], EMOTIONS, s.emotionCounts);
            parseCounts(c[9], TIME_BUCKETS, s.hourBuckets);
        } catch (NumberFormatException ex) {
            throw new InvalidEventException("invalid numeric aggregate column", ex);
        }
        return new AggregateRow(c[0], c[1], s);
    }

    /** Constructs a stats instance from serialized fields (used by AggregateWritable). */
    public static AggregateStats fromFields(String topic, long count, long positive, long negative,
                                            long durationSum, String lastTs,
                                            long[] emotionCounts, long[] hourBuckets) {
        AggregateStats s = new AggregateStats();
        s.topic = topic;
        s.count = count;
        s.positive = positive;
        s.negative = negative;
        s.durationSum = durationSum;
        s.lastTs = lastTs;
        System.arraycopy(emotionCounts, 0, s.emotionCounts, 0, s.emotionCounts.length);
        System.arraycopy(hourBuckets, 0, s.hourBuckets, 0, s.hourBuckets.length);
        return s;
    }

    public static int hourBucket(String ts) {
        if (ts == null || ts.length() < 13 || ts.charAt(10) != ' ') {
            return -1;
        }
        try {
            int hour = Integer.parseInt(ts.substring(11, 13));
            return hour >= 0 && hour <= 23 ? Math.min(3, hour / 6) : -1;
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    private static int indexOf(String[] values, String key) {
        if (key == null || key.isEmpty()) {
            return -1;
        }
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(key)) {
                return i;
            }
        }
        return -1;
    }

    private static String formatCounts(String[] labels, long[] counts) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < labels.length; i++) {
            if (counts[i] > 0) {
                if (sb.length() > 0) {
                    sb.append(',');
                }
                sb.append(labels[i]).append('=').append(counts[i]);
            }
        }
        return sb.toString();
    }

    private static void parseCounts(String raw, String[] labels, long[] counts)
            throws InvalidEventException {
        if (raw == null || raw.isEmpty()) {
            return;
        }
        for (String token : raw.split(",")) {
            int eq = token.indexOf('=');
            if (eq < 0) {
                throw new InvalidEventException("invalid count token: " + token);
            }
            String key = token.substring(0, eq);
            int idx = indexOf(labels, key);
            if (idx < 0) {
                throw new InvalidEventException("unknown count key: " + key);
            }
            counts[idx] = Long.parseLong(token.substring(eq + 1));
        }
    }

    /** One row of the aggregate TSV. */
    public static final class AggregateRow {
        public final String userId;
        public final String contentId;
        public final AggregateStats stats;

        public AggregateRow(String userId, String contentId, AggregateStats stats) {
            this.userId = userId;
            this.contentId = contentId;
            this.stats = stats;
        }
    }

    /** Small helper for formatting JSON maps without external dependencies. */
    public static String jsonWeights(Map<String, Double> weights) {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Double> e : weights.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append('"').append(e.getKey()).append("\":")
                    .append(String.format(Locale.ROOT, "%.4f", e.getValue()));
        }
        return sb.append('}').toString();
    }

    /** Parses {"key":0.1234,...} into an ordered map. */
    public static Map<String, Double> parseJsonWeights(String json) throws InvalidEventException {
        Map<String, Double> result = new LinkedHashMap<>();
        if (json == null || !json.startsWith("{") || !json.endsWith("}")) {
            throw new InvalidEventException("invalid weight json: " + json);
        }
        String body = json.substring(1, json.length() - 1).trim();
        if (body.isEmpty()) {
            return result;
        }
        for (String part : body.split(",")) {
            int colon = part.indexOf(':');
            if (colon < 0) {
                throw new InvalidEventException("invalid weight entry: " + part);
            }
            String key = part.substring(0, colon).trim().replace("\"", "");
            try {
                result.put(key, Double.parseDouble(part.substring(colon + 1).trim()));
            } catch (NumberFormatException ex) {
                throw new InvalidEventException("invalid weight value: " + part, ex);
            }
        }
        return result;
    }

    public static List<String> csvKeys(String csv) {
        List<String> out = new ArrayList<>();
        if (csv == null || csv.isEmpty()) {
            return out;
        }
        for (String s : csv.split(",")) {
            if (!s.isEmpty()) {
                out.add(s);
            }
        }
        return out;
    }
}
