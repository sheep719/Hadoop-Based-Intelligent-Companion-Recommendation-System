package com.companion.common;

/** Centralized HDFS path construction for all pipeline stages. */
public final class Paths {
    public static final String ROOT = "/companion";

    private Paths() {}

    public static String stage(String stage, String dt) {
        return ROOT + "/" + stage + "/dt=" + requireDate(dt);
    }

    public static String raw(String dt) { return stage("raw", dt); }
    public static String clean(String dt) { return stage("clean", dt); }
    public static String aggregate(String dt) { return stage("aggregate", dt); }
    public static String profile(String dt) { return stage("profile", dt); }
    public static String recommend(String dt) { return stage("recommend", dt); }

    public static String meta(String fileName) {
        return ROOT + "/_meta/" + fileName;
    }

    public static String tmp(String stage, String dt) {
        return ROOT + "/_tmp/dt=" + requireDate(dt) + "/" + stage;
    }

    private static String requireDate(String dt) {
        if (dt == null || !dt.matches("\\d{4}-\\d{2}-\\d{2}")) {
            throw new IllegalArgumentException("dt must be yyyy-MM-dd, got: " + dt);
        }
        return dt;
    }
}
