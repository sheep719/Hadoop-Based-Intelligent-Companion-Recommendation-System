package com.companion.aggregate;

import static org.junit.jupiter.api.Assertions.*;

import com.companion.common.AggregateStats;
import com.companion.common.Event;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import org.junit.jupiter.api.Test;

class AggregateJobTest {
    private static Event event(String user, String content, String emotion,
                               int feedback, int duration, String ts) {
        Event e = new Event();
        e.setEventId("e-1");
        e.setUserId(user);
        e.setSessionId("s-1");
        e.setTs(ts);
        e.setEventType("feedback");
        e.setContentId(content);
        e.setTopic("daily_chat");
        e.setEmotion(emotion);
        e.setFeedback(feedback);
        e.setDurationSec(duration);
        return e;
    }

    @Test
    void statsAggregateMergeAndTsvRoundTrip() throws Exception {
        AggregateStats a = new AggregateStats();
        a.add(event("u-1", "c-1", "calm", 1, 30, "2026-12-16 01:10:00"));
        AggregateStats b = new AggregateStats();
        b.add(event("u-1", "c-1", "happy", 0, 45, "2026-12-16 13:10:00"));
        a.merge(b);

        assertEquals(2, a.getCount());
        assertEquals(1, a.getPositive());
        assertEquals(1, a.getNegative());
        assertEquals(75, a.getDurationSum());
        assertEquals("2026-12-16 13:10:00", a.getLastTs());
        assertEquals(2, a.getHourBuckets()[0] + a.getHourBuckets()[2]);

        String tsv = a.toTsv("u-1", "c-1");
        assertEquals(10, tsv.split("\t", -1).length);
        AggregateStats.AggregateRow row = AggregateStats.fromTsv(tsv);
        assertEquals("u-1", row.userId);
        assertEquals("c-1", row.contentId);
        assertEquals(a.getCount(), row.stats.getCount());
        assertEquals(a.getEmotionCounts()[1], row.stats.getEmotionCounts()[1]);
    }

    @Test
    void writableRoundTrip() throws Exception {
        AggregateStats stats = new AggregateStats();
        stats.add(event("u-1", "c-1", "anxious", 1, 120, "2026-12-16 20:00:00"));
        AggregateWritable w = new AggregateWritable(stats);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        w.write(new DataOutputStream(out));

        AggregateWritable restored = new AggregateWritable();
        restored.readFields(new DataInputStream(new ByteArrayInputStream(out.toByteArray())));
        assertEquals(stats.toTsv("u-1", "c-1"), restored.getStats().toTsv("u-1", "c-1"));
    }
}
