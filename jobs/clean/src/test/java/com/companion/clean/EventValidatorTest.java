package com.companion.clean;

import static org.junit.jupiter.api.Assertions.*;

import com.companion.common.Dictionaries;
import com.companion.common.Event;
import com.companion.common.EventTsv;
import com.companion.common.InvalidEventException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class EventValidatorTest {
    private static final String DICT =
            "{\"topic\":[\"emotion_support\",\"daily_chat\",\"life_advice\",\"knowledge\","
                    + "\"entertainment\",\"sleep_aid\"],"
                    + "\"emotion\":[\"calm\",\"happy\",\"anxious\",\"low\",\"angry\",\"neutral\"],"
                    + "\"event_type\":[\"view\",\"click\",\"feedback\",\"duration\"]}";

    private static final String VALID =
            "{\"event_id\":\"e-000001\",\"user_id\":\"u-00872\",\"session_id\":\"s-001952\","
                    + "\"ts\":\"2026-12-16 05:45:51\",\"event_type\":\"feedback\","
                    + "\"content_id\":\"c-020\",\"topic\":\"daily_chat\",\"emotion\":\"angry\","
                    + "\"feedback\":0,\"duration_sec\":64}";

    private final Dictionaries dict = Dictionaries.parse(DICT);

    @Test
    void acceptsValidJsonLine() throws Exception {
        Event e = EventValidator.validate(VALID, dict);
        assertEquals("e-000001", e.getEventId());
        assertEquals(10, EventTsv.format(e).split("\t", -1).length);
    }

    @Test
    void rejectsInvalidEnumAndMissingField() {
        InvalidEventException badTopic = assertThrows(InvalidEventException.class,
                () -> EventValidator.validate(VALID.replace("daily_chat", "unknown_topic"), dict));
        assertEquals("invalid_topic", badTopic.getMessage());

        assertThrows(InvalidEventException.class,
                () -> EventValidator.validate(VALID.replace("\"user_id\":\"u-00872\",", ""), dict));
        assertThrows(InvalidEventException.class,
                () -> EventValidator.validate(VALID.replace("feedback\":0", "feedback\":9"), dict));
    }

    @Test
    void acceptsNullEmotionButRejectsInvalidEmotion() throws Exception {
        String nullEmotion = VALID.replace("\"angry\"", "null");
        assertNull(EventValidator.validate(nullEmotion, dict).getEmotion());
        InvalidEventException badEmotion = assertThrows(InvalidEventException.class,
                () -> EventValidator.validate(VALID.replace("\"angry\"", "\"sad\""), dict));
        assertEquals("invalid_emotion", badEmotion.getMessage());
    }

    @Test
    void parsesProjectDictionaryFile() throws Exception {
        Path p = Path.of("..", "..", "conf", "dictionaries.json");
        if (!Files.exists(p)) {
            p = Path.of("conf", "dictionaries.json");
        }
        assertTrue(Files.exists(p), "dictionaries.json not found");
        Dictionaries loaded = Dictionaries.parse(Files.readString(p));
        assertTrue(loaded.validTopic("sleep_aid"));
        assertEquals(6, loaded.topics().size());
    }
}
