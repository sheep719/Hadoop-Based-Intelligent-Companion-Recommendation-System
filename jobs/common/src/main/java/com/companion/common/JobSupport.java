package com.companion.common;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import org.apache.hadoop.conf.Configuration;
import org.apache.hadoop.fs.FileSystem;
import org.apache.hadoop.fs.Path;
import org.apache.hadoop.mapreduce.Job;

/** Shared job utilities: idempotent output deletion, argument checks, deterministic timestamps. */
public final class JobSupport {
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private JobSupport() {}

    public static void deleteIfExists(Configuration conf, String path) throws IOException {
        Path p = new Path(path);
        FileSystem fs = p.getFileSystem(conf);
        if (fs.exists(p) && !fs.delete(p, true)) {
            throw new IOException("failed to delete output path: " + path);
        }
    }

    public static String requireArg(String[] args, int index, String usage) {
        if (args == null || args.length <= index || args[index] == null || args[index].isBlank()) {
            throw new IllegalArgumentException("usage: " + usage);
        }
        return args[index].trim();
    }

    public static boolean waitForCompletion(Job job, String label)
            throws IOException, InterruptedException, ClassNotFoundException {
        boolean ok = job.waitForCompletion(true);
        System.out.println((ok ? "[OK] " : "[FAIL] ") + label);
        return ok;
    }

    /**
     * Fixed generated_at per batch keeps reruns byte-identical.
     * Override with -D companion.generated_at="yyyy-MM-dd HH:mm:ss" when a real timestamp is needed.
     */
    public static String generatedAt(Configuration conf) {
        String custom = conf.get("companion.generated_at");
        if (custom != null && !custom.isBlank()) {
            return custom.trim();
        }
        String dt = conf.get("companion.batch_date");
        if (dt != null && dt.matches("\\d{4}-\\d{2}-\\d{2}")) {
            return dt + " 00:00:00";
        }
        return LocalDateTime.now().withHour(0).withMinute(0).withSecond(0).withNano(0).format(TS);
    }
}
