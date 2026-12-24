package com.companion.common;

import java.util.Map;

/** Parses one JSONL line into a validated Event. */
public final class EventParser {
    private EventParser() {}

    public static Event parse(String line) throws InvalidEventException {
        Map<String, String> f = JsonLine.parseObject(line);
        Event e = new Event();
        e.setEventId(f.get("event_id"));
        e.setUserId(f.get("user_id"));
        e.setSessionId(f.get("session_id"));
        e.setTs(f.get("ts"));
        e.setEventType(f.get("event_type"));
        e.setContentId(f.get("content_id"));
        e.setTopic(f.get("topic"));

        String emotion = f.get("emotion");
        e.setEmotion(emotion == null || emotion.isEmpty() ? null : emotion);
        e.setFeedback(parseIntOrDefault(f.get("feedback"), -1, "feedback"));
        e.setDurationSec(parseIntOrDefault(f.get("duration_sec"), 0, "duration_sec"));

        String error = e.validationError();
        if (error != null) {
            throw new InvalidEventException(error);
        }
        return e;
    }

    private static int parseIntOrDefault(String raw, int defaultValue, String field) throws InvalidEventException {
        if (raw == null || raw.isEmpty()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ex) {
            throw new InvalidEventException("invalid integer for " + field, ex);
        }
    }
}
