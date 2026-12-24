package com.companion.profile;

import com.companion.common.AggregateStats;
import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.Map;
import org.apache.hadoop.io.Writable;

/** Writable carrier for ProfileBuilder. Field order MUST match in write/readFields. */
public final class ProfileWritable implements Writable {
    private final ProfileBuilder builder = new ProfileBuilder();

    public ProfileWritable() {}

    public ProfileWritable(AggregateStats.AggregateRow row) {
        builder.add(row);
    }

    public ProfileBuilder getBuilder() {
        return builder;
    }

    public void merge(ProfileWritable other) {
        builder.merge(other.builder);
    }

    @Override
    public void write(DataOutput out) throws IOException {
        out.writeUTF(builder.getLastTs());
        out.writeLong(builder.getEventCount());
        out.writeLong(builder.getPositive());
        out.writeLong(builder.getNegative());
        out.writeLong(builder.getDurationSum());
        for (long v : builder.getEmotionCounts()) {
            out.writeLong(v);
        }
        for (long v : builder.getHourBuckets()) {
            out.writeLong(v);
        }
        Map<String, Long> topics = builder.getTopicCounts();
        out.writeInt(topics.size());
        for (Map.Entry<String, Long> e : topics.entrySet()) {
            out.writeUTF(e.getKey());
            out.writeLong(e.getValue());
        }
    }

    @Override
    public void readFields(DataInput in) throws IOException {
        String lastTs = in.readUTF();
        long eventCount = in.readLong();
        long positive = in.readLong();
        long negative = in.readLong();
        long durationSum = in.readLong();
        long[] emotions = new long[AggregateStats.EMOTIONS.length];
        for (int i = 0; i < emotions.length; i++) {
            emotions[i] = in.readLong();
        }
        long[] hours = new long[AggregateStats.TIME_BUCKETS.length];
        for (int i = 0; i < hours.length; i++) {
            hours[i] = in.readLong();
        }
        java.util.Map<String, Long> topics = new java.util.LinkedHashMap<>();
        int n = in.readInt();
        for (int i = 0; i < n; i++) {
            topics.put(in.readUTF(), in.readLong());
        }
        builder.restore(lastTs, topics, emotions, hours, eventCount, positive, negative, durationSum);
    }
}
