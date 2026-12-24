package com.companion.profile;

import static org.junit.jupiter.api.Assertions.*;

import com.companion.common.AggregateStats;
import com.companion.common.Event;
import com.companion.common.ProfileRow;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import org.junit.jupiter.api.Test;

class ProfileJobTest {
    @Test
    void buildsNormalizedProfileFromAggregateRows() throws Exception {
        ProfileBuilder b = new ProfileBuilder();
        b.add(makeRow("daily_chat", "calm", 3, 2, 1, 30, "2026-12-16 01:00:00"));
        b.add(makeRow("daily_chat", "calm", 2, 1, 1, 40, "2026-12-16 20:00:00"));
        b.add(makeRow("sleep_aid", "low", 5, 0, 2, 60, "2026-12-16 22:00:00"));

        ProfileRow row = b.build("u-1", "1.0.0", "2026-12-16 00:00:00");
        assertEquals("u-1", row.userId);
        assertEquals(10, row.eventCount);
        assertEquals("2026-12-16 22:00:00", row.lastActiveTs);
        assertEquals(0.5, row.topTopics.get("daily_chat"), 1e-9);
        assertEquals(0.5, row.topTopics.get("sleep_aid"), 1e-9);
        assertEquals(1.0, row.topTopics.values().stream().mapToDouble(Double::doubleValue).sum(), 1e-9);
        assertEquals(1.0, row.emotionDist.values().stream().mapToDouble(Double::doubleValue).sum(), 1e-9);
        assertEquals("calm", row.dominantEmotion); // tie broken by dictionary order
        assertEquals(0.4286, row.positiveFeedbackRate, 1e-4); // 3 / (3 + 4)
        assertEquals(47, row.preferredSessionLen);
        assertEquals("18-23", row.preferredTimeBucket);
        assertEquals(11, row.toTsv().split("\t", -1).length);
        assertEquals(row.userId, ProfileRow.fromTsv(row.toTsv()).userId);
    }

    @Test
    void writableRoundTrip() throws Exception {
        ProfileWritable w = new ProfileWritable(makeRow("knowledge", "happy", 4, 3, 1, 20,
                "2026-12-16 08:00:00"));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        w.write(new DataOutputStream(out));
        ProfileWritable restored = new ProfileWritable();
        restored.readFields(new DataInputStream(new ByteArrayInputStream(out.toByteArray())));
        assertEquals(w.getBuilder().build("u-1", "1.0.0", "t").toTsv(),
                restored.getBuilder().build("u-1", "1.0.0", "t").toTsv());
    }

    private static AggregateStats.AggregateRow makeRow(String topic, String emotion,
                                                       int count, int positive, int negative,
                                                       int duration, String ts) {
        AggregateStats s = new AggregateStats();
        Event e = new Event();
        e.setEventId("e-1");
        e.setUserId("u-1");
        e.setSessionId("s-1");
        e.setTs(ts);
        e.setEventType("feedback");
        e.setContentId("c-1");
        e.setTopic(topic);
        e.setEmotion(emotion);
        e.setDurationSec(duration);
        for (int i = 0; i < count; i++) {
            e.setFeedback(i < positive ? 1 : (i < positive + negative ? 0 : -1));
            s.add(e);
        }
        return new AggregateStats.AggregateRow("u-1", "c-1", s);
    }
}
