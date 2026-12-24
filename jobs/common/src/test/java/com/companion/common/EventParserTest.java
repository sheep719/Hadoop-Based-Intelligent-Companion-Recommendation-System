package com.companion.common;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class EventParserTest {
    private static final String VALID =
            "{\"event_id\":\"e-001\",\"user_id\":\"u-01\",\"session_id\":\"s-01\","
            + "\"ts\":\"2026-12-16 10:00:00\",\"event_type\":\"feedback\","
            + "\"content_id\":\"c-10\",\"topic\":\"emotion_support\","
            + "\"emotion\":\"calm\",\"feedback\":1,\"duration_sec\":42}";

    @Test
    void parsesValidEvent() throws Exception {
        Event e = EventParser.parse(VALID);
        assertEquals("e-001", e.getEventId());
        assertEquals("u-01", e.getUserId());
        assertEquals("s-01", e.getSessionId());
        assertEquals("feedback", e.getEventType());
        assertEquals("c-10", e.getContentId());
        assertEquals("emotion_support", e.getTopic());
        assertEquals("calm", e.getEmotion());
        assertEquals(1, e.getFeedback());
        assertEquals(42, e.getDurationSec());
        assertNull(e.validationError());
    }

    @Test
    void parsesNullEmotionAndNegativeFeedback() throws Exception {
        String line = VALID.replace("\"emotion\":\"calm\"", "\"emotion\":null")
                .replace("\"feedback\":1", "\"feedback\":-1");
        Event e = EventParser.parse(line);
        assertNull(e.getEmotion());
        assertEquals(-1, e.getFeedback());
    }

    @Test
    void handlesEscapedCharacters() throws Exception {
        String line = VALID.replace("u-01", "u-\\u0030\\u0031");
        assertEquals("u-01", EventParser.parse(line).getUserId());
    }

    @Test
    void rejectsMissingRequiredField() {
        String line = VALID.replace("\"user_id\":\"u-01\",", "");
        InvalidEventException ex = assertThrows(InvalidEventException.class,
                () -> EventParser.parse(line));
        assertEquals("missing user_id", ex.getReason());
    }

    @Test
    void rejectsInvalidEnumLikeFeedback() {
        String line = VALID.replace("\"feedback\":1", "\"feedback\":9");
        assertThrows(InvalidEventException.class, () -> EventParser.parse(line));
    }

    @Test
    void rejectsMalformedJson() {
        assertThrows(InvalidEventException.class, () -> EventParser.parse("not json"));
        assertThrows(InvalidEventException.class, () -> EventParser.parse("{\"event_id\":\"e1\""));
    }
}
