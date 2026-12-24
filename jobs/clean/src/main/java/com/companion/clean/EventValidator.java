package com.companion.clean;

import com.companion.common.Dictionaries;
import com.companion.common.Event;
import com.companion.common.EventParser;
import com.companion.common.InvalidEventException;
import java.util.regex.Pattern;

/** Contract validation shared by CleanJob mapper and unit tests. */
public final class EventValidator {
    private static final Pattern TS = Pattern.compile("^\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}$");

    private EventValidator() {}

    /** Returns the validated Event, or throws InvalidEventException with a stable reason. */
    public static Event validate(String line, Dictionaries dict) throws InvalidEventException {
        Event e = EventParser.parse(line);
        if (!TS.matcher(e.getTs()).matches()) {
            throw new InvalidEventException("invalid_ts");
        }
        if (!dict.validTopic(e.getTopic())) {
            throw new InvalidEventException("invalid_topic");
        }
        if (!dict.validEventType(e.getEventType())) {
            throw new InvalidEventException("invalid_event_type");
        }
        if (!dict.validEmotion(e.getEmotion())) {
            throw new InvalidEventException("invalid_emotion");
        }
        return e;
    }
}
