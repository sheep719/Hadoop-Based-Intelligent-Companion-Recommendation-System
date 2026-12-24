package com.companion.common;

/** TSV serialization for validated events used between CleanJob and AggregateJob. */
public final class EventTsv {
    public static final String NULL_EMOTION = "-";

    private EventTsv() {}

    public static String format(Event e) {
        return String.join("\t",
                safe(e.getEventId()),
                safe(e.getUserId()),
                safe(e.getSessionId()),
                safe(e.getTs()),
                safe(e.getEventType()),
                safe(e.getContentId()),
                safe(e.getTopic()),
                e.getEmotion() == null || e.getEmotion().isEmpty() ? NULL_EMOTION : e.getEmotion(),
                Integer.toString(e.getFeedback()),
                Integer.toString(e.getDurationSec()));
    }

    public static Event parse(String line) throws InvalidEventException {
        if (line == null) {
            throw new InvalidEventException("null TSV line");
        }
        String[] c = line.split("\t", -1);
        if (c.length != 10) {
            throw new InvalidEventException("expected 10 TSV columns, got " + c.length);
        }
        Event e = new Event();
        e.setEventId(c[0]);
        e.setUserId(c[1]);
        e.setSessionId(c[2]);
        e.setTs(c[3]);
        e.setEventType(c[4]);
        e.setContentId(c[5]);
        e.setTopic(c[6]);
        e.setEmotion(NULL_EMOTION.equals(c[7]) || c[7].isEmpty() ? null : c[7]);
        try {
            e.setFeedback(Integer.parseInt(c[8]));
            e.setDurationSec(Integer.parseInt(c[9]));
        } catch (NumberFormatException ex) {
            throw new InvalidEventException("invalid numeric TSV column", ex);
        }
        String error = e.validationError();
        if (error != null) {
            throw new InvalidEventException(error);
        }
        return e;
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
