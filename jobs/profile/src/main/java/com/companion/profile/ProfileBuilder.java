package com.companion.profile;

import com.companion.common.AggregateStats;
import com.companion.common.ProfileRow;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Builds an interpretable per-user profile from aggregate rows. */
public final class ProfileBuilder {
    private final Map<String, Long> topicCounts = new TreeMap<>();
    private final long[] emotionCounts = new long[AggregateStats.EMOTIONS.length];
    private final long[] hourBuckets = new long[AggregateStats.TIME_BUCKETS.length];
    private long eventCount;
    private long positive;
    private long negative;
    private long durationSum;
    private String lastTs = "";

    public void add(AggregateStats.AggregateRow row) {
        AggregateStats s = row.stats;
        eventCount += s.getCount();
        positive += s.getPositive();
        negative += s.getNegative();
        durationSum += s.getDurationSum();
        if (s.getLastTs().compareTo(lastTs) > 0) {
            lastTs = s.getLastTs();
        }
        if (!s.getTopic().isEmpty()) {
            topicCounts.merge(s.getTopic(), s.getCount(), Long::sum);
        }
        long[] e = s.getEmotionCounts();
        long[] h = s.getHourBuckets();
        for (int i = 0; i < emotionCounts.length; i++) {
            emotionCounts[i] += e[i];
        }
        for (int i = 0; i < hourBuckets.length; i++) {
            hourBuckets[i] += h[i];
        }
    }

    public void merge(ProfileBuilder other) {
        eventCount += other.eventCount;
        positive += other.positive;
        negative += other.negative;
        durationSum += other.durationSum;
        if (other.lastTs.compareTo(lastTs) > 0) {
            lastTs = other.lastTs;
        }
        other.topicCounts.forEach((k, v) -> topicCounts.merge(k, v, Long::sum));
        for (int i = 0; i < emotionCounts.length; i++) {
            emotionCounts[i] += other.emotionCounts[i];
        }
        for (int i = 0; i < hourBuckets.length; i++) {
            hourBuckets[i] += other.hourBuckets[i];
        }
    }

    public ProfileRow build(String userId, String version, String generatedAt) {
        Map<String, Double> topTopics = normalize(topicCounts);
        Map<String, Long> emotionMap = new TreeMap<>();
        for (int i = 0; i < AggregateStats.EMOTIONS.length; i++) {
            if (emotionCounts[i] > 0) {
                emotionMap.put(AggregateStats.EMOTIONS[i], emotionCounts[i]);
            }
        }
        Map<String, Double> emotionDist = normalize(emotionMap);
        String dominantEmotion = argMax(emotionCounts, AggregateStats.EMOTIONS);
        String preferredTimeBucket = argMax(hourBuckets, AggregateStats.TIME_BUCKETS);
        double feedbackRate = (positive + negative) == 0
                ? 0.0 : (double) positive / (positive + negative);
        long avgSessionLen = eventCount == 0 ? 0 : Math.round((double) durationSum / eventCount);
        return new ProfileRow(userId, eventCount, lastTs, topTopics, dominantEmotion,
                emotionDist, feedbackRate, avgSessionLen, preferredTimeBucket,
                version, generatedAt);
    }

    public long getEventCount() { return eventCount; }

    public void restore(String lastTs, Map<String, Long> topics, long[] emotionCounts,
                        long[] hourBuckets, long eventCount, long positive, long negative,
                        long durationSum) {
        this.lastTs = lastTs;
        this.topicCounts.clear();
        this.topicCounts.putAll(topics);
        System.arraycopy(emotionCounts, 0, this.emotionCounts, 0, this.emotionCounts.length);
        System.arraycopy(hourBuckets, 0, this.hourBuckets, 0, this.hourBuckets.length);
        this.eventCount = eventCount;
        this.positive = positive;
        this.negative = negative;
        this.durationSum = durationSum;
    }

    public String getLastTs() { return lastTs; }
    public Map<String, Long> getTopicCounts() { return topicCounts; }
    public long[] getEmotionCounts() { return emotionCounts.clone(); }
    public long[] getHourBuckets() { return hourBuckets.clone(); }
    public long getPositive() { return positive; }
    public long getNegative() { return negative; }
    public long getDurationSum() { return durationSum; }

    /** Normalizes positive counts to 4 decimal places with sum exactly 1.0000. */
    public static Map<String, Double> normalize(Map<String, Long> counts) {
        long total = 0;
        for (long v : counts.values()) {
            total += Math.max(0, v);
        }
        if (total <= 0) {
            return new LinkedHashMap<>();
        }
        List<Map.Entry<String, Long>> entries = new ArrayList<>();
        for (Map.Entry<String, Long> e : counts.entrySet()) {
            if (e.getValue() > 0) {
                entries.add(e);
            }
        }
        entries.sort(Comparator.<Map.Entry<String, Long>>comparingLong(Map.Entry::getValue)
                .reversed().thenComparing(Map.Entry::getKey));
        long[] units = new long[entries.size()];
        long sum = 0;
        for (int i = 0; i < entries.size(); i++) {
            units[i] = Math.round(10000.0 * entries.get(i).getValue() / total);
            sum += units[i];
        }
        // Absorb rounding residue into the dominant entry so weights sum to exactly 1.0000.
        if (!entries.isEmpty()) {
            units[0] += 10000 - sum;
        }
        Map<String, Double> out = new LinkedHashMap<>();
        for (int i = 0; i < entries.size(); i++) {
            out.put(entries.get(i).getKey(), units[i] / 10000.0);
        }
        return out;
    }

    private static String argMax(long[] values, String[] labels) {
        int best = -1;
        for (int i = 0; i < values.length; i++) {
            if (values[i] > 0 && (best < 0 || values[i] > values[best])) {
                best = i;
            }
        }
        return best < 0 ? "" : labels[best];
    }
}
