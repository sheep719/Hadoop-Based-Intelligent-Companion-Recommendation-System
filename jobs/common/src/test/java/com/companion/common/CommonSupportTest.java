package com.companion.common;

import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import org.junit.jupiter.api.Test;

class CommonSupportTest {
    private static final String DICT =
            "{\n  \"topic\": [\"emotion_support\", \"daily_chat\"],\n"
                    + "  \"emotion\": [\"calm\", \"happy\"],\n"
                    + "  \"event_type\": [\"view\", \"click\"]\n}\n";

    @Test
    void dictionariesValidateEnums() {
        Dictionaries dict = Dictionaries.parse(DICT);
        assertTrue(dict.validTopic("daily_chat"));
        assertFalse(dict.validTopic("unknown_topic"));
        assertTrue(dict.validEmotion(null));
        assertTrue(dict.validEmotion(""));
        assertTrue(dict.validEmotion("calm"));
        assertFalse(dict.validEmotion("angry"));
        assertTrue(dict.validEventType("view"));
        assertFalse(dict.validEventType("invalid_type"));
    }

    @Test
    void eventTsvRoundTrip() throws Exception {
        Event e = new Event();
        e.setEventId("e-000001");
        e.setUserId("u-00001");
        e.setSessionId("s-00001");
        e.setTs("2026-12-16 10:00:00");
        e.setEventType("click");
        e.setContentId("c-001");
        e.setTopic("daily_chat");
        e.setEmotion(null);
        e.setFeedback(1);
        e.setDurationSec(42);

        String line = EventTsv.format(e);
        assertEquals(10, line.split("\t", -1).length);
        Event copy = EventTsv.parse(line);
        assertEquals(e, copy);
        assertNull(copy.getEmotion());
    }

    @Test
    void eventTsvRejectsBadColumns() {
        assertThrows(InvalidEventException.class, () -> EventTsv.parse("a\tb\tc"));
        assertThrows(InvalidEventException.class,
                () -> EventTsv.parse("e\t u\ts\tts\tview\tc\ttopic\t-\tNaN\t1"));
    }

    @Test
    void eventKeySortsByEventIdThenOffset() throws Exception {
        EventKeyWritable a = new EventKeyWritable("e-1", 100);
        EventKeyWritable b = new EventKeyWritable("e-1", 50);
        EventKeyWritable c = new EventKeyWritable("e-2", 0);
        assertTrue(b.compareTo(a) < 0);
        assertTrue(a.compareTo(c) < 0);
        assertEquals(0, new EventKeyWritable.EventIdGroupingComparator().compare(a, b));
        // Same event_id must share a hash so HashPartitioner routes them to one reducer.
        assertEquals(a.hashCode(), b.hashCode());

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        a.write(new DataOutputStream(out));
        EventKeyWritable restored = new EventKeyWritable();
        restored.readFields(new DataInputStream(new ByteArrayInputStream(out.toByteArray())));
        assertEquals(a, restored);
    }

    @Test
    void generatedAtIsDeterministicPerBatch() {
        org.apache.hadoop.conf.Configuration conf = new org.apache.hadoop.conf.Configuration();
        conf.set("companion.batch_date", "2026-12-16");
        assertEquals("2026-12-16 00:00:00", JobSupport.generatedAt(conf));
        conf.set("companion.generated_at", "2026-12-16 13:00:00");
        assertEquals("2026-12-16 13:00:00", JobSupport.generatedAt(conf));
    }
}
