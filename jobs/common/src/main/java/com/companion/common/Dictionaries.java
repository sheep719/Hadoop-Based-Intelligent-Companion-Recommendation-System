package com.companion.common;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import org.apache.hadoop.conf.Configuration;
import org.apache.hadoop.fs.FileSystem;
import org.apache.hadoop.fs.Path;

/**
 * Enum dictionaries loaded from dictionaries.json (local FS or HDFS).
 * The path can be overridden with -D companion.dict=<path>.
 */
public final class Dictionaries {
    private final Set<String> topic;
    private final Set<String> emotion;
    private final Set<String> eventType;

    public Dictionaries(Set<String> topic, Set<String> emotion, Set<String> eventType) {
        this.topic = Collections.unmodifiableSet(new LinkedHashSet<>(topic));
        this.emotion = Collections.unmodifiableSet(new LinkedHashSet<>(emotion));
        this.eventType = Collections.unmodifiableSet(new LinkedHashSet<>(eventType));
    }

    public boolean validTopic(String value) { return value != null && topic.contains(value); }
    public boolean validEmotion(String value) { return value == null || value.isEmpty() || emotion.contains(value); }
    public boolean validEventType(String value) { return value != null && eventType.contains(value); }

    public Set<String> topics() { return topic; }
    public Set<String> emotions() { return emotion; }
    public Set<String> eventTypes() { return eventType; }

    public static Dictionaries load(Configuration conf, String defaultPath) throws IOException {
        String path = conf.get("companion.dict", defaultPath);
        Path p = new Path(path);
        FileSystem fs = p.getFileSystem(conf);
        String json;
        try (InputStream in = fs.open(p)) {
            json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        return parse(json);
    }

    public static Dictionaries parse(String json) {
        return new Dictionaries(
                stringArray(json, "topic"),
                stringArray(json, "emotion"),
                stringArray(json, "event_type"));
    }

    private static Set<String> stringArray(String json, String key) {
        Set<String> result = new LinkedHashSet<>();
        int keyPos = json.indexOf('"' + key + '"');
        if (keyPos < 0) {
            return result;
        }
        int open = json.indexOf('[', keyPos);
        int close = json.indexOf(']', open + 1);
        if (open < 0 || close < 0) {
            return result;
        }
        String body = json.substring(open + 1, close);
        int i = 0;
        while (i < body.length()) {
            if (body.charAt(i) != '"') {
                i++;
                continue;
            }
            StringBuilder sb = new StringBuilder();
            i++;
            while (i < body.length() && body.charAt(i) != '"') {
                char c = body.charAt(i++);
                if (c == '\\' && i < body.length()) {
                    sb.append(body.charAt(i++));
                } else {
                    sb.append(c);
                }
            }
            if (i < body.length()) {
                i++;
            }
            String value = sb.toString().trim();
            if (!value.isEmpty()) {
                result.add(value);
            }
        }
        return result;
    }
}
