package com.companion.common;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import org.apache.hadoop.io.Text;
import org.apache.hadoop.io.WritableComparable;

/**
 * Hadoop serialization wrapper for Event.
 * Field order in readFields and write MUST stay identical.
 */
public final class EventWritable implements WritableComparable<EventWritable> {
    private final Event event = new Event();

    public EventWritable() {}

    public EventWritable(Event event) {
        this.event.setEventId(event.getEventId());
        this.event.setUserId(event.getUserId());
        this.event.setSessionId(event.getSessionId());
        this.event.setTs(event.getTs());
        this.event.setEventType(event.getEventType());
        this.event.setContentId(event.getContentId());
        this.event.setTopic(event.getTopic());
        this.event.setEmotion(event.getEmotion());
        this.event.setFeedback(event.getFeedback());
        this.event.setDurationSec(event.getDurationSec());
    }

    public Event getEvent() {
        return event;
    }

    @Override
    public void write(DataOutput out) throws IOException {
        Text.writeString(out, nullToEmpty(event.getEventId()));
        Text.writeString(out, nullToEmpty(event.getUserId()));
        Text.writeString(out, nullToEmpty(event.getSessionId()));
        Text.writeString(out, nullToEmpty(event.getTs()));
        Text.writeString(out, nullToEmpty(event.getEventType()));
        Text.writeString(out, nullToEmpty(event.getContentId()));
        Text.writeString(out, nullToEmpty(event.getTopic()));
        Text.writeString(out, nullToEmpty(event.getEmotion()));
        out.writeInt(event.getFeedback());
        out.writeInt(event.getDurationSec());
    }

    @Override
    public void readFields(DataInput in) throws IOException {
        event.setEventId(Text.readString(in));
        event.setUserId(Text.readString(in));
        event.setSessionId(Text.readString(in));
        event.setTs(Text.readString(in));
        event.setEventType(Text.readString(in));
        event.setContentId(Text.readString(in));
        event.setTopic(Text.readString(in));
        String emotion = Text.readString(in);
        event.setEmotion(emotion.isEmpty() ? null : emotion);
        event.setFeedback(in.readInt());
        event.setDurationSec(in.readInt());
    }

    @Override
    public int compareTo(EventWritable other) {
        return nullToEmpty(event.getEventId()).compareTo(
                nullToEmpty(other.event.getEventId()));
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof EventWritable)) return false;
        return event.equals(((EventWritable) o).event);
    }

    @Override
    public int hashCode() {
        return event.hashCode();
    }

    @Override
    public String toString() {
        return event.toString();
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
