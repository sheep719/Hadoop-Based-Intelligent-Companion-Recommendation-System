package com.companion.recommend;

import com.companion.common.AggregateStats;
import com.companion.common.AppConfig;
import com.companion.common.Event;
import com.companion.common.EventTsv;
import com.companion.common.InvalidEventException;
import com.companion.common.JobSupport;
import com.companion.common.Paths;
import com.companion.common.ProfileRow;
import com.companion.common.RecommendRow;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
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
import org.apache.hadoop.mapreduce.lib.input.MultipleInputs;
import org.apache.hadoop.mapreduce.lib.input.TextInputFormat;
import org.apache.hadoop.mapreduce.lib.output.FileOutputFormat;
import org.apache.hadoop.mapreduce.lib.output.MultipleOutputs;
import org.apache.hadoop.mapreduce.lib.output.TextOutputFormat;

/**
 * M5 RecommendJob: a five-stage MapReduce chain producing hybrid Top-N recommendations.
 *
 * Usage: hadoop jar companion-recommend-1.0.0-SNAPSHOT.jar com.companion.recommend.RecommendJob
 *        <clean_part_glob> <aggregate_output> <profile_output> <recommend_output>
 *
 * Internal stages under /companion/_tmp/dt=<dt>/:
 *   1. content_meta  : aggregate -> content_id, topic, positive_total
 *   2. cooccur_raw   : clean -> pairs/ (positive item pairs per user) + items/ (positive items)
 *   3. item_counts   : cooccur_raw/items -> item, positive_user_count
 *   4. similarity    : cooccur_raw/pairs + item_counts -> a, b, cos_similarity
 *   5. rank          : clean + profile + content_meta + similarity -> Top-N TSV
 */
public final class RecommendJob {
    private static final String USAGE =
            "RecommendJob <clean_part_glob> <aggregate_output> <profile_output> <recommend_output>";
    private static final Pattern DT = Pattern.compile("dt=(\\d{4}-\\d{2}-\\d{2})");

    public enum Counters {
        BAD_ROWS, POSITIVE_EVENTS, USERS_WITH_POSITIVE, PAIR_ROWS,
        SIMILARITY_ROWS, RANKED_USERS, COLD_START_USERS, RECOMMEND_ROWS
    }

    private RecommendJob() {}

    public static void main(String[] args) throws Exception {
        String cleanInput = JobSupport.requireArg(args, 0, USAGE);
        String aggregateInput = JobSupport.requireArg(args, 1, USAGE);
        String profileInput = JobSupport.requireArg(args, 2, USAGE);
        String recommendOutput = JobSupport.requireArg(args, 3, USAGE);

        Configuration conf = new Configuration();
        Matcher m = DT.matcher(profileInput);
        if (!m.find()) {
            throw new IllegalArgumentException("profile input must contain dt=yyyy-MM-dd: " + profileInput);
        }
        String dt = m.group(1);
        conf.setIfUnset("companion.batch_date", dt);
        loadAppConf(conf);
        JobSupport.deleteIfExists(conf, recommendOutput);

        String tmp = "/companion/_tmp/dt=" + dt;
        String contentMeta = tmp + "/content_meta";
        String cooccurRaw = tmp + "/cooccur_raw";
        String itemCounts = tmp + "/item_counts";
        String similarity = tmp + "/similarity";

        JobSupport.deleteIfExists(conf, contentMeta);
        JobSupport.deleteIfExists(conf, cooccurRaw);
        JobSupport.deleteIfExists(conf, itemCounts);
        JobSupport.deleteIfExists(conf, similarity);

        // 1. Content catalog: content_id -> topic, positive_total
        Job meta = Job.getInstance(conf, "companion-content-meta");
        meta.setJarByClass(RecommendJob.class);
        meta.setMapperClass(ContentMetaMapper.class);
        meta.setCombinerClass(ContentMetaCombiner.class);
        meta.setReducerClass(ContentMetaReducer.class);
        meta.setMapOutputKeyClass(Text.class);
        meta.setMapOutputValueClass(Text.class);
        meta.setOutputKeyClass(Text.class);
        meta.setOutputValueClass(Text.class);
        meta.setNumReduceTasks(1);
        FileInputFormat.setInputPaths(meta, new Path(aggregateInput));
        FileOutputFormat.setOutputPath(meta, new Path(contentMeta));
        JobSupport.deleteIfExists(conf, contentMeta);
        if (!JobSupport.waitForCompletion(meta, "RecommendJob/1-ContentMeta")) {
            System.exit(1);
        }

        // 2. Per-user positive item pairs and item occurrences
        Job cooc = Job.getInstance(conf, "companion-cooccurrence");
        cooc.setJarByClass(RecommendJob.class);
        cooc.setMapperClass(CooccurrenceMapper.class);
        cooc.setReducerClass(CooccurrenceReducer.class);
        cooc.setMapOutputKeyClass(Text.class);
        cooc.setMapOutputValueClass(Text.class);
        cooc.setOutputKeyClass(Text.class);
        cooc.setOutputValueClass(Text.class);
        cooc.setNumReduceTasks(conf.getInt("companion.reducers", 2));
        MultipleOutputs.addNamedOutput(cooc, "pairs", TextOutputFormat.class, Text.class, Text.class);
        MultipleOutputs.addNamedOutput(cooc, "items", TextOutputFormat.class, Text.class, Text.class);
        FileInputFormat.setInputPaths(cooc, new Path(cleanInput));
        FileOutputFormat.setOutputPath(cooc, new Path(cooccurRaw));
        if (!JobSupport.waitForCompletion(cooc, "RecommendJob/2-Cooccurrence")) {
            System.exit(1);
        }

        // 3. Positive user count per item
        Job counts = Job.getInstance(conf, "companion-item-counts");
        counts.setJarByClass(RecommendJob.class);
        counts.setMapperClass(ItemCountMapper.class);
        counts.setCombinerClass(ItemCountReducer.class);
        counts.setReducerClass(ItemCountReducer.class);
        counts.setMapOutputKeyClass(Text.class);
        counts.setMapOutputValueClass(Text.class);
        counts.setOutputKeyClass(Text.class);
        counts.setOutputValueClass(Text.class);
        counts.setNumReduceTasks(1);
        FileInputFormat.setInputPaths(counts, new Path(cooccurRaw + "/items/part-*"));
        FileOutputFormat.setOutputPath(counts, new Path(itemCounts));
        if (!JobSupport.waitForCompletion(counts, "RecommendJob/3-ItemCounts")) {
            System.exit(1);
        }

        // 4. Item-item cosine similarity
        Job sim = Job.getInstance(conf, "companion-similarity");
        sim.setJarByClass(RecommendJob.class);
        sim.setMapperClass(SimilarityMapper.class);
        sim.setCombinerClass(SimilarityCombiner.class);
        sim.setReducerClass(SimilarityReducer.class);
        sim.setMapOutputKeyClass(Text.class);
        sim.setMapOutputValueClass(Text.class);
        sim.setOutputKeyClass(Text.class);
        sim.setOutputValueClass(Text.class);
        sim.setNumReduceTasks(1);
        sim.addCacheFile(new URI(itemCounts + "/part-r-00000#item_counts"));
        FileInputFormat.setInputPaths(sim, new Path(cooccurRaw + "/pairs/part-*"));
        FileOutputFormat.setOutputPath(sim, new Path(similarity));
        if (!JobSupport.waitForCompletion(sim, "RecommendJob/4-Similarity")) {
            System.exit(1);
        }

        // 5. Hybrid scoring and Top-N
        Job rank = Job.getInstance(conf, "companion-rank");
        rank.setJarByClass(RecommendJob.class);
        rank.setMapOutputKeyClass(Text.class);
        rank.setMapOutputValueClass(Text.class);
        rank.setOutputKeyClass(NullWritable.class);
        rank.setOutputValueClass(Text.class);
        rank.setReducerClass(RankReducer.class);
        rank.setNumReduceTasks(conf.getInt("companion.reducers", 2));
        MultipleInputs.addInputPath(rank, new Path(cleanInput),
                TextInputFormat.class, ConsumedMapper.class);
        MultipleInputs.addInputPath(rank, new Path(profileInput),
                TextInputFormat.class, ProfileInputMapper.class);
        rank.addCacheFile(new URI(contentMeta + "/part-r-00000#content_meta"));
        rank.addCacheFile(new URI(similarity + "/part-r-00000#similarity"));
        FileOutputFormat.setOutputPath(rank, new Path(recommendOutput));
        if (!JobSupport.waitForCompletion(rank, "RecommendJob/5-Rank")) {
            System.exit(1);
        }
        System.out.println("=== RECOMMEND PIPELINE DONE dt=" + dt + " ===");
    }

    private static void loadAppConf(Configuration conf) throws IOException {
        String path = conf.get("companion.conf", "/home/hadoop/conf/app.properties");
        try {
            AppConfig cfg = new AppConfig(java.nio.file.Path.of(path));
            conf.setDouble("companion.alpha.cf", cfg.getDouble("alpha.cf", 0.5));
            conf.setDouble("companion.beta.content", cfg.getDouble("beta.content", 0.3));
            conf.setDouble("companion.gamma.popularity", cfg.getDouble("gamma.popularity", 0.2));
            conf.setInt("companion.top.n", cfg.getInt("top.n", 5));
        } catch (IOException ex) {
            System.err.println("[WARN] app.properties not found at " + path + ", using defaults");
            conf.setDouble("companion.alpha.cf", 0.5);
            conf.setDouble("companion.beta.content", 0.3);
            conf.setDouble("companion.gamma.popularity", 0.2);
            conf.setInt("companion.top.n", 5);
        }
    }

    private static String readCache(String alias) throws IOException {
        File[] files = new File(".").listFiles((dir, name) -> name.equals(alias));
        if (files == null || files.length == 0) {
            throw new IOException("distributed cache file missing: " + alias);
        }
        return Files.readString(files[0].toPath(), StandardCharsets.UTF_8);
    }

    private static String mergeMetaValue(String left, String right) {
        String topicL = left.isEmpty() ? "" : left.split("\t", -1)[0];
        String topicR = right.isEmpty() ? "" : right.split("\t", -1)[0];
        String topic = !topicL.isEmpty() ? topicL : topicR;
        long posL = left.isEmpty() ? 0 : Long.parseLong(left.split("\t", -1)[1]);
        long posR = right.isEmpty() ? 0 : Long.parseLong(right.split("\t", -1)[1]);
        return topic + "\t" + (posL + posR);
    }

    // ---------- Stage 1: content_meta ----------

    public static final class ContentMetaMapper
            extends Mapper<LongWritable, Text, Text, Text> {
        @Override
        protected void map(LongWritable offset, Text line, Context context)
                throws IOException, InterruptedException {
            try {
                AggregateStats.AggregateRow row = AggregateStats.fromTsv(line.toString());
                context.write(new Text(row.contentId),
                        new Text(row.stats.getTopic() + "\t" + row.stats.getPositive()));
            } catch (InvalidEventException ex) {
                context.getCounter(Counters.BAD_ROWS).increment(1);
            }
        }
    }

    public static final class ContentMetaCombiner
            extends Reducer<Text, Text, Text, Text> {
        @Override
        protected void reduce(Text key, Iterable<Text> values, Context context)
                throws IOException, InterruptedException {
            String acc = "";
            for (Text v : values) {
                acc = mergeMetaValue(acc, v.toString());
            }
            context.write(key, new Text(acc));
        }
    }

    public static final class ContentMetaReducer
            extends Reducer<Text, Text, Text, Text> {
        @Override
        protected void reduce(Text key, Iterable<Text> values, Context context)
                throws IOException, InterruptedException {
            String acc = "";
            for (Text v : values) {
                acc = mergeMetaValue(acc, v.toString());
            }
            context.write(key, new Text(acc));
        }
    }

    // ---------- Stage 2: cooccurrence ----------

    public static final class CooccurrenceMapper
            extends Mapper<LongWritable, Text, Text, Text> {
        @Override
        protected void map(LongWritable offset, Text line, Context context)
                throws IOException, InterruptedException {
            try {
                Event e = EventTsv.parse(line.toString());
                if (e.getFeedback() == 1) {
                    context.write(new Text(e.getUserId()), new Text(e.getContentId()));
                    context.getCounter(Counters.POSITIVE_EVENTS).increment(1);
                }
            } catch (InvalidEventException ex) {
                context.getCounter(Counters.BAD_ROWS).increment(1);
            }
        }
    }

    public static final class CooccurrenceReducer
            extends Reducer<Text, Text, Text, Text> {
        private MultipleOutputs<Text, Text> mos;

        @Override
        protected void setup(Context context) {
            mos = new MultipleOutputs<Text, Text>(context);
        }

        @Override
        protected void reduce(Text key, Iterable<Text> values, Context context)
                throws IOException, InterruptedException {
            Set<String> items = new TreeSet<>();
            for (Text v : values) {
                items.add(v.toString());
            }
            if (items.isEmpty()) {
                return;
            }
            context.getCounter(Counters.USERS_WITH_POSITIVE).increment(1);
            List<String> list = new ArrayList<>(items);
            for (String item : list) {
                mos.write("items", new Text(item), new Text("1"));
            }
            for (int i = 0; i < list.size(); i++) {
                for (int j = i + 1; j < list.size(); j++) {
                    mos.write("pairs", new Text(list.get(i) + "\t" + list.get(j)), new Text("1"));
                    context.getCounter(Counters.PAIR_ROWS).increment(1);
                }
            }
        }

        @Override
        protected void cleanup(Context context) throws IOException, InterruptedException {
            mos.close();
        }
    }

    // ---------- Stage 3: item_counts ----------

    public static final class ItemCountMapper
            extends Mapper<LongWritable, Text, Text, Text> {
        @Override
        protected void map(LongWritable offset, Text line, Context context)
                throws IOException, InterruptedException {
            String[] c = line.toString().trim().split("\t", -1);
            if (c.length >= 1 && !c[0].isEmpty()) {
                context.write(new Text(c[0]), new Text("1"));
            }
        }
    }

    public static final class ItemCountReducer
            extends Reducer<Text, Text, Text, Text> {
        @Override
        protected void reduce(Text key, Iterable<Text> values, Context context)
                throws IOException, InterruptedException {
            long sum = 0;
            for (Text v : values) {
                sum += Long.parseLong(v.toString().trim());
            }
            context.write(key, new Text(Long.toString(sum)));
        }
    }

    // ---------- Stage 4: similarity ----------

    public static final class SimilarityMapper
            extends Mapper<LongWritable, Text, Text, Text> {
        private Map<String, Long> itemCounts;

        @Override
        protected void setup(Context context) throws IOException {
            itemCounts = new HashMap<>();
            for (String line : readCache("item_counts").split("\n")) {
                if (line.isBlank()) {
                    continue;
                }
                String[] c = line.trim().split("\t", -1);
                if (c.length == 2) {
                    itemCounts.put(c[0], Long.parseLong(c[1]));
                }
            }
        }

        @Override
        protected void map(LongWritable offset, Text line, Context context)
                throws IOException, InterruptedException {
            String[] c = line.toString().trim().split("\t", -1);
            if (c.length != 3) {
                context.getCounter(Counters.BAD_ROWS).increment(1);
                return;
            }
            if (!itemCounts.containsKey(c[0]) || !itemCounts.containsKey(c[1])) {
                context.getCounter(Counters.BAD_ROWS).increment(1);
                return;
            }
            context.write(new Text(c[0] + "\t" + c[1]), new Text(c[2]));
        }
    }

    public static final class SimilarityCombiner
            extends Reducer<Text, Text, Text, Text> {
        @Override
        protected void reduce(Text key, Iterable<Text> values, Context context)
                throws IOException, InterruptedException {
            long sum = 0;
            for (Text v : values) {
                sum += Long.parseLong(v.toString().trim());
            }
            context.write(key, new Text(Long.toString(sum)));
        }
    }

    public static final class SimilarityReducer
            extends Reducer<Text, Text, Text, Text> {
        private Map<String, Long> itemCounts;

        @Override
        protected void setup(Context context) throws IOException {
            itemCounts = new HashMap<>();
            for (String line : readCache("item_counts").split("\n")) {
                if (line.isBlank()) {
                    continue;
                }
                String[] c = line.trim().split("\t", -1);
                if (c.length == 2) {
                    itemCounts.put(c[0], Long.parseLong(c[1]));
                }
            }
        }

        @Override
        protected void reduce(Text key, Iterable<Text> values, Context context)
                throws IOException, InterruptedException {
            String[] pair = key.toString().split("\t", -1);
            if (pair.length != 2) {
                return;
            }
            long cooc = 0;
            for (Text v : values) {
                cooc += Long.parseLong(v.toString().trim());
            }
            long ca = itemCounts.getOrDefault(pair[0], 0L);
            long cb = itemCounts.getOrDefault(pair[1], 0L);
            double denom = Math.sqrt((double) ca * cb);
            if (denom <= 0.0) {
                return;
            }
            double sim = cooc / denom;
            context.write(key, new Text(String.format(Locale.ROOT, "%.6f", sim)));
            context.getCounter(Counters.SIMILARITY_ROWS).increment(1);
        }
    }

    // ---------- Stage 5: hybrid ranking ----------

    public static final class ConsumedMapper
            extends Mapper<LongWritable, Text, Text, Text> {
        @Override
        protected void map(LongWritable offset, Text line, Context context)
                throws IOException, InterruptedException {
            try {
                Event e = EventTsv.parse(line.toString());
                context.write(new Text(e.getUserId()), new Text("C\t" + e.getContentId()));
            } catch (InvalidEventException ex) {
                context.getCounter(Counters.BAD_ROWS).increment(1);
            }
        }
    }

    public static final class ProfileInputMapper
            extends Mapper<LongWritable, Text, Text, Text> {
        @Override
        protected void map(LongWritable offset, Text line, Context context)
                throws IOException, InterruptedException {
            try {
                ProfileRow row = ProfileRow.fromTsv(line.toString());
                context.write(new Text(row.userId),
                        new Text("P\t" + AggregateStats.jsonWeights(row.topTopics)));
            } catch (InvalidEventException ex) {
                context.getCounter(Counters.BAD_ROWS).increment(1);
            }
        }
    }

    public static final class RankReducer
            extends Reducer<Text, Text, NullWritable, Text> {
        private Map<String, ScoreEngine.ContentInfo> catalog;
        private Map<String, Map<String, Double>> similarity;
        private double alpha;
        private double beta;
        private double gamma;
        private int topN;
        private String dt;
        private String generatedAt;

        @Override
        protected void setup(Context context) throws IOException {
            try {
                catalog = ScoreEngine.loadContentMeta(readCache("content_meta"));
                similarity = ScoreEngine.loadSimilarity(readCache("similarity"));
            } catch (InvalidEventException ex) {
                throw new IOException("invalid cached metadata", ex);
            }
            Configuration conf = context.getConfiguration();
            alpha = conf.getDouble("companion.alpha.cf", 0.5);
            beta = conf.getDouble("companion.beta.content", 0.3);
            gamma = conf.getDouble("companion.gamma.popularity", 0.2);
            topN = conf.getInt("companion.top.n", 5);
            dt = conf.get("companion.batch_date", "2026-12-16");
            generatedAt = JobSupport.generatedAt(conf);
        }

        @Override
        protected void reduce(Text key, Iterable<Text> values, Context context)
                throws IOException, InterruptedException {
            Set<String> consumed = new HashSet<>();
            Map<String, Double> topics = new HashMap<>();
            for (Text v : values) {
                String s = v.toString();
                if (s.startsWith("C\t")) {
                    consumed.add(s.substring(2));
                } else if (s.startsWith("P\t")) {
                    try {
                        topics = AggregateStats.parseJsonWeights(s.substring(2));
                    } catch (InvalidEventException ex) {
                        context.getCounter(Counters.BAD_ROWS).increment(1);
                    }
                }
            }
            if (consumed.isEmpty()) {
                context.getCounter(Counters.COLD_START_USERS).increment(1);
            }
            List<RecommendRow> rows = ScoreEngine.rank(key.toString(), consumed, topics,
                    catalog, similarity, alpha, beta, gamma, topN, dt, generatedAt);
            for (RecommendRow row : rows) {
                context.write(NullWritable.get(), new Text(row.toTsv()));
                context.getCounter(Counters.RECOMMEND_ROWS).increment(1);
            }
            if (!rows.isEmpty()) {
                context.getCounter(Counters.RANKED_USERS).increment(1);
            }
        }
    }
}
