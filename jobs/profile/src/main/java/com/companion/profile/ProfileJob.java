package com.companion.profile;

import com.companion.common.AggregateStats;
import com.companion.common.InvalidEventException;
import com.companion.common.JobSupport;
import com.companion.common.ProfileRow;
import java.io.IOException;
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
import org.apache.hadoop.mapreduce.lib.output.TextOutputFormat;

/**
 * M4 ProfileJob: aggregate rows -> one interpretable profile per user.
 *
 * Usage: hadoop jar companion-profile-1.0.0-SNAPSHOT.jar com.companion.profile.ProfileJob
 *        <aggregate_output> <profile_output>
 */
public final class ProfileJob {
    private static final String USAGE = "ProfileJob <aggregate_output> <profile_output>";
    private static final Pattern DT = Pattern.compile("dt=(\\d{4}-\\d{2}-\\d{2})");

    public enum Counters { AGGREGATE_ROWS, BAD_ROWS, PROFILE_USERS }

    private ProfileJob() {}

    public static void main(String[] args) throws Exception {
        String input = JobSupport.requireArg(args, 0, USAGE);
        String output = JobSupport.requireArg(args, 1, USAGE);
        Configuration conf = new Configuration();
        Matcher m = DT.matcher(input);
        if (m.find()) {
            conf.setIfUnset("companion.batch_date", m.group(1));
        }
        JobSupport.deleteIfExists(conf, output);

        Job job = Job.getInstance(conf, "companion-profile");
        job.setJarByClass(ProfileJob.class);
        job.setMapperClass(ProfileMapper.class);
        job.setCombinerClass(ProfileCombiner.class);
        job.setReducerClass(ProfileReducer.class);
        job.setInputFormatClass(TextInputFormat.class);
        job.setOutputFormatClass(TextOutputFormat.class);
        FileInputFormat.setInputPaths(job, new Path(input));
        FileOutputFormat.setOutputPath(job, new Path(output));

        job.setMapOutputKeyClass(Text.class);
        job.setMapOutputValueClass(ProfileWritable.class);
        // Output key MUST be NullWritable: ProfileRow.toTsv() already starts with user_id.
        // A non-null key would prepend "<key>\t" and shift every downstream column.
        job.setOutputKeyClass(NullWritable.class);
        job.setOutputValueClass(Text.class);
        job.setNumReduceTasks(conf.getInt("companion.reducers", 2));

        if (!JobSupport.waitForCompletion(job, "ProfileJob")) {
            System.exit(1);
        }
    }

    public static final class ProfileMapper
            extends Mapper<LongWritable, Text, Text, ProfileWritable> {
        @Override
        protected void map(LongWritable offset, Text line, Context context)
                throws IOException, InterruptedException {
            try {
                AggregateStats.AggregateRow row = AggregateStats.fromTsv(line.toString());
                context.write(new Text(row.userId), new ProfileWritable(row));
                context.getCounter(Counters.AGGREGATE_ROWS).increment(1);
            } catch (InvalidEventException ex) {
                context.getCounter(Counters.BAD_ROWS).increment(1);
            }
        }
    }

    public static final class ProfileCombiner
            extends Reducer<Text, ProfileWritable, Text, ProfileWritable> {
        @Override
        protected void reduce(Text key, Iterable<ProfileWritable> values, Context context)
                throws IOException, InterruptedException {
            ProfileWritable sum = new ProfileWritable();
            for (ProfileWritable v : values) {
                sum.merge(v);
            }
            context.write(key, sum);
        }
    }

    public static final class ProfileReducer
            extends Reducer<Text, ProfileWritable, NullWritable, Text> {
        private String version;
        private String generatedAt;

        @Override
        protected void setup(Context context) {
            Configuration conf = context.getConfiguration();
            version = conf.get("companion.profile_version", "1.0.0");
            generatedAt = JobSupport.generatedAt(conf);
        }

        @Override
        protected void reduce(Text key, Iterable<ProfileWritable> values, Context context)
                throws IOException, InterruptedException {
            ProfileWritable sum = new ProfileWritable();
            for (ProfileWritable v : values) {
                sum.merge(v);
            }
            ProfileRow row = sum.getBuilder().build(key.toString(), version, generatedAt);
            context.write(NullWritable.get(), new Text(row.toTsv()));
            context.getCounter(Counters.PROFILE_USERS).increment(1);
        }
    }
}
