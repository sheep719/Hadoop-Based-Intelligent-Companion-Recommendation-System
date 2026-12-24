package com.companion.aggregate;

import com.companion.common.AggregateStats;
import com.companion.common.Event;
import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import org.apache.hadoop.io.Writable;

/** Hadoop Writable wrapper for AggregateStats. Field order MUST match in write/readFields. */
public final class AggregateWritable implements Writable {
    private AggregateStats stats = new AggregateStats();

    public AggregateWritable() {}

    public AggregateWritable(Event event) {
        stats.add(event);
    }

    public AggregateWritable(AggregateStats stats) {
        this.stats = stats;
    }

    public AggregateStats getStats() {
        return stats;
    }

    public void merge(AggregateWritable other) {
        stats.merge(other.stats);
    }

    @Override
    public void write(DataOutput out) throws IOException {
        out.writeUTF(stats.getTopic());
        out.writeLong(stats.getCount());
        out.writeLong(stats.getPositive());
        out.writeLong(stats.getNegative());
        out.writeLong(stats.getDurationSum());
        out.writeUTF(stats.getLastTs());
        for (long v : stats.getEmotionCounts()) {
            out.writeLong(v);
        }
        for (long v : stats.getHourBuckets()) {
            out.writeLong(v);
        }
    }

    @Override
    public void readFields(DataInput in) throws IOException {
        stats = AggregateStats.fromFields(in.readUTF(), in.readLong(), in.readLong(), in.readLong(),
                in.readLong(), in.readUTF(), readArray(in, AggregateStats.EMOTIONS.length),
                readArray(in, AggregateStats.TIME_BUCKETS.length));
    }

    private static long[] readArray(DataInput in, int length) throws IOException {
        long[] arr = new long[length];
        for (int i = 0; i < length; i++) {
            arr[i] = in.readLong();
        }
        return arr;
    }
}
