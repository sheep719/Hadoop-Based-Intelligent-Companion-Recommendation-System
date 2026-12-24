package com.companion.common;

import java.util.Locale;

/** Recommendation TSV contract (TECHNICAL_DESIGN 4.3). */
public final class RecommendRow {
    public final String userId;
    public final String contentId;
    public final double score;
    public final int rank;
    public final String recallSource;
    public final String dt;
    public final String generatedAt;

    public RecommendRow(String userId, String contentId, double score, int rank,
                        String recallSource, String dt, String generatedAt) {
        this.userId = userId;
        this.contentId = contentId;
        this.score = score;
        this.rank = rank;
        this.recallSource = recallSource;
        this.dt = dt;
        this.generatedAt = generatedAt;
    }

    public String toTsv() {
        return String.join("\t",
                userId, contentId, String.format(Locale.ROOT, "%.4f", score),
                Integer.toString(rank), recallSource, dt, generatedAt);
    }

    public static RecommendRow fromTsv(String line) throws InvalidEventException {
        String[] c = line.split("\t", -1);
        if (c.length != 7) {
            throw new InvalidEventException("recommend TSV expects 7 columns, got " + c.length);
        }
        try {
            return new RecommendRow(c[0], c[1], Double.parseDouble(c[2]),
                    Integer.parseInt(c[3]), c[4], c[5], c[6]);
        } catch (NumberFormatException ex) {
            throw new InvalidEventException("invalid numeric recommend column", ex);
        }
    }
}
