package com.companion.common;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import org.apache.hadoop.io.WritableComparable;
import org.apache.hadoop.io.WritableComparator;

/**
 * Sort key for CleanJob: (event_id, input_offset).
 * Sorting by offset inside one event_id gives deterministic duplicate resolution
 * (first occurrence wins), while the grouping comparator groups by event_id only.
 */
public final class EventKeyWritable implements WritableComparable<EventKeyWritable> {
    private String eventId = "";
    private long offset;

    public EventKeyWritable() {}

    public EventKeyWritable(String eventId, long offset) {
        this.eventId = eventId == null ? "" : eventId;
        this.offset = offset;
    }

    public String getEventId() { return eventId; }
    public long getOffset() { return offset; }

    @Override
    public void write(DataOutput out) throws IOException {
        out.writeUTF(eventId);
        out.writeLong(offset);
    }

    @Override
    public void readFields(DataInput in) throws IOException {
        eventId = in.readUTF();
        offset = in.readLong();
    }

    @Override
    public int compareTo(EventKeyWritable other) {
        int c = eventId.compareTo(other.eventId);
        return c != 0 ? c : Long.compare(offset, other.offset);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof EventKeyWritable)) return false;
        EventKeyWritable other = (EventKeyWritable) o;
        return offset == other.offset && eventId.equals(other.eventId);
    }

    /**
     * Hash by eventId ONLY: Hadoop's default HashPartitioner calls key.hashCode(),
     * so mixing offset here would scatter duplicate event IDs across reducers.
     */
    @Override
    public int hashCode() {
        return eventId.hashCode();
    }

    /** Groups all records sharing the same event_id into one Reducer call. */
    public static final class EventIdGroupingComparator extends WritableComparator {
        public EventIdGroupingComparator() {
            super(EventKeyWritable.class, true);
        }

        @Override
        public int compare(WritableComparable a, WritableComparable b) {
            return ((EventKeyWritable) a).eventId.compareTo(((EventKeyWritable) b).eventId);
        }
    }
}
