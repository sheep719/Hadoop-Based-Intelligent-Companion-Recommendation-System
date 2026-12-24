package com.companion.aggregate;

import com.companion.common.Event;
import com.companion.common.EventTsv;
import com.companion.common.InvalidEventException;
import com.companion.common.JobSupport;
import java.io.IOException;
import org.apache.hadoop.conf.Configuration;
import org.apache.hadoop.fs.Path;
import org.apache.hadoop.io.LongWritable;
import org.apache.hadoop.io.NullWritable;
import org.apache.hadoop.io.Text;
import org.apache.hadoop.mapreduce.Job;
import org.apache.hadoop.mapreduce.Mapper;
import org.apache.hadoop.mapreduce.Reducer;
import org.apache.hadoop.mapreduce.lib.input.FileInputFormat;
import org.apache.hadoop.mapreduce.lib.input.TextInputFormat;
import org.apache.hadoop.mapreduce.lib.output.FileOutputFormat;
import org.apache.hadoop.mapreduce.lib.output.TextOutputFormat;

/**
 * M3 AggregateJob: aggregates clean events by (user_id, content_id).
 *
 * Usage: hadoop jar companion-aggregate-1.0.0-SNAPSHOT.jar com.companion.aggregate.AggregateJob
 *        <clean_part_glob> <aggregate_output>
 * Pass <clean_output>/part-* as input so invalid/ rows are excluded.
 */
public final class AggregateJob {
    private static final String USAGE = "AggregateJob <clean_part_glob> <aggregate_output>";

    public enum Counters { CLEAN_ROWS, BAD_ROWS, AGGREGATE_GROUPS }

    private AggregateJob() {}

    public static void main(String[] args) throws Exception {
        String input = JobSupport.requireArg(args, 0, USAGE);
        String output = JobSupport.requireArg(args, 1, USAGE);
        Configuration conf = new Configuration();
        JobSupport.deleteIfExists(conf, output);

        Job job = Job.getInstance(conf, "companion-aggregate");
        job.setJarByClass(AggregateJob.class);
        job.setMapperClass(AggregateMapper.class);
        job.setCombinerClass(AggregateCombiner.class);
        job.setReducerClass(AggregateReducer.class);
        job.setInputFormatClass(TextInputFormat.class);
        job.setOutputFormatClass(TextOutputFormat.class);
        FileInputFormat.setInputPaths(job, new Path(input));
        FileOutputFormat.setOutputPath(job, new Path(output));

        job.setMapOutputKeyClass(Text.class);
        job.setMapOutputValueClass(AggregateWritable.class);
        // Output key MUST be NullWritable: the TSV value already contains user_id and content_id.
        // A non-null key would prepend "<key>\t" and shift every downstream column.
        job.setOutputKeyClass(NullWritable.class);
        job.setOutputValueClass(Text.class);
        job.setNumReduceTasks(conf.getInt("companion.reducers", 2));

        if (!JobSupport.waitForCompletion(job, "AggregateJob")) {
            System.exit(1);
        }
    }

    public static final class AggregateMapper
            extends Mapper<LongWritable, Text, Text, AggregateWritable> {
        @Override
        protected void map(LongWritable offset, Text line, Context context)
                throws IOException, InterruptedException {
            try {
                Event e = EventTsv.parse(line.toString());
                String key = e.getUserId() + "\t" + e.getContentId();
                context.write(new Text(key), new AggregateWritable(e));
                context.getCounter(Counters.CLEAN_ROWS).increment(1);
            } catch (InvalidEventException ex) {
                context.getCounter(Counters.BAD_ROWS).increment(1);
            }
        }
    }

    /** Combiner keeps map-output types (Text, AggregateWritable) unchanged. */
    public static final class AggregateCombiner
            extends Reducer<Text, AggregateWritable, Text, AggregateWritable> {
        @Override
        protected void reduce(Text key, Iterable<AggregateWritable> values, Context context)
                throws IOException, InterruptedException {
            AggregateWritable sum = new AggregateWritable();
            for (AggregateWritable v : values) {
                sum.merge(v);
            }
            context.write(key, sum);
        }
    }

    public static final class AggregateReducer
            extends Reducer<Text, AggregateWritable, NullWritable, Text> {
        @Override
        protected void reduce(Text key, Iterable<AggregateWritable> values, Context context)
                throws IOException, InterruptedException {
            String[] parts = key.toString().split("\t", -1);
            if (parts.length != 2) {
                return;
            }
            AggregateWritable sum = new AggregateWritable();
            for (AggregateWritable v : values) {
                sum.merge(v);
            }
            context.write(NullWritable.get(), new Text(sum.getStats().toTsv(parts[0], parts[1])));
            context.getCounter(Counters.AGGREGATE_GROUPS).increment(1);
        }
    }
}
