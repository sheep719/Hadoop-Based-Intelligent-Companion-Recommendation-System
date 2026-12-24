package com.companion.common;

import java.util.Map;

/** Profile wide-table TSV contract (TECHNICAL_DESIGN 4.2). */
public final class ProfileRow {
    public final String userId;
    public final long eventCount;
    public final String lastActiveTs;
    public final Map<String, Double> topTopics;
    public final String dominantEmotion;
    public final Map<String, Double> emotionDist;
    public final double positiveFeedbackRate;
    public final long preferredSessionLen;
    public final String preferredTimeBucket;
    public final String profileVersion;
    public final String generatedAt;

    public ProfileRow(String userId, long eventCount, String lastActiveTs,
                      Map<String, Double> topTopics, String dominantEmotion,
                      Map<String, Double> emotionDist, double positiveFeedbackRate,
                      long preferredSessionLen, String preferredTimeBucket,
                      String profileVersion, String generatedAt) {
        this.userId = userId;
        this.eventCount = eventCount;
        this.lastActiveTs = lastActiveTs;
        this.topTopics = topTopics;
        this.dominantEmotion = dominantEmotion;
        this.emotionDist = emotionDist;
        this.positiveFeedbackRate = positiveFeedbackRate;
        this.preferredSessionLen = preferredSessionLen;
        this.preferredTimeBucket = preferredTimeBucket;
        this.profileVersion = profileVersion;
        this.generatedAt = generatedAt;
    }

    public String toTsv() {
        return String.join("\t",
                userId,
                Long.toString(eventCount),
                lastActiveTs,
                AggregateStats.jsonWeights(topTopics),
                dominantEmotion == null ? "" : dominantEmotion,
                AggregateStats.jsonWeights(emotionDist),
                String.format(java.util.Locale.ROOT, "%.4f", positiveFeedbackRate),
                Long.toString(preferredSessionLen),
                preferredTimeBucket,
                profileVersion,
                generatedAt);
    }

    public static ProfileRow fromTsv(String line) throws InvalidEventException {
        String[] c = line.split("\t", -1);
        if (c.length != 11) {
            throw new InvalidEventException("profile TSV expects 11 columns, got " + c.length);
        }
        try {
            return new ProfileRow(
                    c[0],
                    Long.parseLong(c[1]),
                    c[2],
                    AggregateStats.parseJsonWeights(c[3]),
                    c[4].isEmpty() ? null : c[4],
                    AggregateStats.parseJsonWeights(c[5]),
                    Double.parseDouble(c[6]),
                    Long.parseLong(c[7]),
                    c[8],
                    c[9],
                    c[10]);
        } catch (NumberFormatException ex) {
            throw new InvalidEventException("invalid numeric profile column", ex);
        }
    }
}
