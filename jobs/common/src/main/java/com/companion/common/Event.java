package com.companion.common;

import java.util.Objects;

/**
 * Structured companion interaction event matching the JSONL contract in TECHNICAL_DESIGN 4.1.
 */
public final class Event {
    private String eventId;
    private String userId;
    private String sessionId;
    private String ts;
    private String eventType;
    private String contentId;
    private String topic;
    private String emotion;
    private int feedback = -1;
    private int durationSec = 0;

    public String getEventId() { return eventId; }
    public void setEventId(String eventId) { this.eventId = eventId; }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }

    public String getSessionId() { return sessionId; }
    public void setSessionId(String sessionId) { this.sessionId = sessionId; }

    public String getTs() { return ts; }
    public void setTs(String ts) { this.ts = ts; }

    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }

    public String getContentId() { return contentId; }
    public void setContentId(String contentId) { this.contentId = contentId; }

    public String getTopic() { return topic; }
    public void setTopic(String topic) { this.topic = topic; }

    public String getEmotion() { return emotion; }
    public void setEmotion(String emotion) { this.emotion = emotion; }

    public int getFeedback() { return feedback; }
    public void setFeedback(int feedback) { this.feedback = feedback; }

    public int getDurationSec() { return durationSec; }
    public void setDurationSec(int durationSec) { this.durationSec = durationSec; }

    /** Returns a short reason string when required fields are missing, or null when valid. */
    public String validationError() {
        if (isBlank(eventId)) return "missing event_id";
        if (isBlank(userId)) return "missing user_id";
        if (isBlank(sessionId)) return "missing session_id";
        if (isBlank(ts)) return "missing ts";
        if (isBlank(eventType)) return "missing event_type";
        if (isBlank(contentId)) return "missing content_id";
        if (isBlank(topic)) return "missing topic";
        if (feedback < -1 || feedback > 1) return "invalid feedback";
        if (durationSec < 0) return "invalid duration_sec";
        return null;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Event)) return false;
        Event other = (Event) o;
        return feedback == other.feedback
                && durationSec == other.durationSec
                && Objects.equals(eventId, other.eventId)
                && Objects.equals(userId, other.userId)
                && Objects.equals(sessionId, other.sessionId)
                && Objects.equals(ts, other.ts)
                && Objects.equals(eventType, other.eventType)
                && Objects.equals(contentId, other.contentId)
                && Objects.equals(topic, other.topic)
                && Objects.equals(emotion, other.emotion);
    }

    @Override
    public int hashCode() {
        return Objects.hash(eventId, userId, sessionId, ts, eventType,
                contentId, topic, emotion, feedback, durationSec);
    }

    @Override
    public String toString() {
        return "Event{eventId='" + eventId + "', userId='" + userId
                + "', topic='" + topic + "', eventType='" + eventType
                + "', feedback=" + feedback + '}';
    }
}
