package com.companion.clean;

import com.companion.common.Dictionaries;
import com.companion.common.Event;
import com.companion.common.EventKeyWritable;
import com.companion.common.EventTsv;
import com.companion.common.InvalidEventException;
import com.companion.common.JobSupport;
import com.companion.common.Paths;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
import org.apache.hadoop.mapreduce.lib.output.MultipleOutputs;
import org.apache.hadoop.mapreduce.lib.output.TextOutputFormat;

/**
 * M3 CleanJob: JSONL -> validated TSV + isolated invalid records.
 *
 * Usage: hadoop jar companion-clean-1.0.0-SNAPSHOT.jar com.companion.clean.CleanJob
 *        <raw_input> <clean_output>
 * Invalid rows are written to <clean_output>/invalid-m-* and invalid-r-* with the reason appended
 * (Hadoop MultipleOutputs names files "<name>-<taskType>-<id>", not "<name>/part-*").
 * Duplicate event IDs keep the first occurrence by input offset; later copies are invalid.
 */
public final class CleanJob {
    private static final String USAGE = "CleanJob <raw_input> <clean_output>";
    private static final Pattern DT = Pattern.compile("dt=(\\d{4}-\\d{2}-\\d{2})");

    public enum Counters {
        TOTAL_LINES, VALID_SHAPE, INVALID_FIELD, CLEAN_ROWS, DUPLICATE_EVENT_ID
    }

    private CleanJob() {}

    public static void main(String[] args) throws Exception {
        String input = JobSupport.requireArg(args, 0, USAGE);
        String output = JobSupport.requireArg(args, 1, USAGE);
        Configuration conf = new Configuration();
        Matcher m = DT.matcher(input);
        if (m.find()) {
            conf.setIfUnset("companion.batch_date", m.group(1));
        }
        JobSupport.deleteIfExists(conf, output);

        Job job = Job.getInstance(conf, "companion-clean");
        job.setJarByClass(CleanJob.class);
        job.setMapperClass(CleanMapper.class);
        job.setReducerClass(CleanReducer.class);
        job.setInputFormatClass(TextInputFormat.class);
        FileInputFormat.setInputPaths(job, new Path(input));
        FileOutputFormat.setOutputPath(job, new Path(output));

        job.setMapOutputKeyClass(EventKeyWritable.class);
        job.setMapOutputValueClass(Text.class);
        job.setOutputKeyClass(NullWritable.class);
        job.setOutputValueClass(Text.class);
        job.setGroupingComparatorClass(EventKeyWritable.EventIdGroupingComparator.class);
        job.setNumReduceTasks(conf.getInt("companion.reducers", 2));
        MultipleOutputs.addNamedOutput(job, "invalid", TextOutputFormat.class, Text.class, Text.class);

        if (!JobSupport.waitForCompletion(job, "CleanJob")) {
            System.exit(1);
        }
    }

    public static final class CleanMapper extends Mapper<LongWritable, Text, EventKeyWritable, Text> {
        private Dictionaries dict;
        private MultipleOutputs<EventKeyWritable, Text> mos;

        @Override
        protected void setup(Context context) throws IOException {
            dict = Dictionaries.load(context.getConfiguration(), Paths.meta("dictionaries.json"));
            mos = new MultipleOutputs<EventKeyWritable, Text>(context);
        }

        @Override
        protected void map(LongWritable offset, Text line, Context context)
                throws IOException, InterruptedException {
            context.getCounter(Counters.TOTAL_LINES).increment(1);
            try {
                Event e = EventValidator.validate(line.toString(), dict);
                context.getCounter(Counters.VALID_SHAPE).increment(1);
                context.write(new EventKeyWritable(e.getEventId(), offset.get()),
                        new Text(EventTsv.format(e)));
            } catch (InvalidEventException ex) {
                context.getCounter(Counters.INVALID_FIELD).increment(1);
                mos.write("invalid", line, new Text(ex.getMessage() == null ? "invalid" : ex.getMessage()));
            }
        }

        @Override
        protected void cleanup(Context context) throws IOException, InterruptedException {
            mos.close();
        }
    }

    public static final class CleanReducer extends Reducer<EventKeyWritable, Text, NullWritable, Text> {
        private MultipleOutputs<NullWritable, Text> mos;

        @Override
        protected void setup(Context context) {
            mos = new MultipleOutputs<NullWritable, Text>(context);
        }

        @Override
        protected void reduce(EventKeyWritable key, Iterable<Text> values, Context context)
                throws IOException, InterruptedException {
            List<Text> rows = new ArrayList<>(2);
            for (Text v : values) {
                rows.add(new Text(v));
            }
            if (rows.isEmpty()) {
                return;
            }
            context.write(NullWritable.get(), rows.get(0));
            context.getCounter(Counters.CLEAN_ROWS).increment(1);
            for (int i = 1; i < rows.size(); i++) {
                context.getCounter(Counters.DUPLICATE_EVENT_ID).increment(1);
                mos.write("invalid", rows.get(i), new Text("duplicate_event_id"));
            }
        }

        @Override
        protected void cleanup(Context context) throws IOException, InterruptedException {
            mos.close();
        }
    }
}
