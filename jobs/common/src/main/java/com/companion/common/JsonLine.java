package com.companion.common;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Minimal dependency-free parser for flat JSON object lines.
 * Values are returned as strings; JSON null becomes an empty string.
 */
public final class JsonLine {
    private JsonLine() {}

    public static Map<String, String> parseObject(String line) throws InvalidEventException {
        if (line == null) {
            throw new InvalidEventException("null line");
        }
        String s = line.trim();
        if (s.isEmpty() || s.charAt(0) != '{') {
            throw new InvalidEventException("not a JSON object");
        }
        Map<String, String> fields = new LinkedHashMap<>();
        int i = skipWhitespaceIndex(s, 1);
        if (i < s.length() && s.charAt(i) == '}') {
            return fields;
        }
        while (i < s.length()) {
            if (s.charAt(i) != '"') {
                throw new InvalidEventException("expected quoted key at position " + i);
            }
            ParseResult key = parseString(s, i);
            i = skipWhitespaceIndex(s, key.nextIndex);
            if (i >= s.length() || s.charAt(i) != ':') {
                throw new InvalidEventException("expected ':' at position " + i);
            }
            i = skipWhitespaceIndex(s, i + 1);
            String value;
            if (i < s.length() && s.charAt(i) == '"') {
                ParseResult val = parseString(s, i);
                value = val.value;
                i = val.nextIndex;
            } else {
                int start = i;
                while (i < s.length() && s.charAt(i) != ',' && s.charAt(i) != '}' && !isSpace(s.charAt(i))) {
                    i++;
                }
                String token = s.substring(start, i);
                value = "null".equals(token) ? "" : token;
            }
            fields.put(key.value, value);
            i = skipWhitespaceIndex(s, i);
            if (i >= s.length()) {
                throw new InvalidEventException("unterminated JSON object");
            }
            char c = s.charAt(i++);
            if (c == '}') {
                return fields;
            }
            if (c != ',') {
                throw new InvalidEventException("expected ',' or '}' at position " + (i - 1));
            }
            i = skipWhitespaceIndex(s, i);
        }
        throw new InvalidEventException("unterminated JSON object");
    }

    private static int skipWhitespaceIndex(String s, int i) {
        while (i < s.length() && isSpace(s.charAt(i))) {
            i++;
        }
        return i;
    }

    private static boolean isSpace(char c) {
        return c == ' ' || c == '\t' || c == '\r' || c == '\n';
    }

    private static ParseResult parseString(String s, int start) throws InvalidEventException {
        StringBuilder out = new StringBuilder();
        int i = start + 1;
        while (i < s.length()) {
            char c = s.charAt(i++);
            if (c == '"') {
                return new ParseResult(out.toString(), i);
            }
            if (c == '\\') {
                if (i >= s.length()) {
                    throw new InvalidEventException("dangling escape");
                }
                char esc = s.charAt(i++);
                switch (esc) {
                    case '"': out.append('"'); break;
                    case '\\': out.append('\\'); break;
                    case '/': out.append('/'); break;
                    case 'n': out.append('\n'); break;
                    case 'r': out.append('\r'); break;
                    case 't': out.append('\t'); break;
                    case 'b': out.append('\b'); break;
                    case 'f': out.append('\f'); break;
                    case 'u':
                        if (i + 4 > s.length()) {
                            throw new InvalidEventException("truncated unicode escape");
                        }
                        String hex = s.substring(i, i + 4);
                        try {
                            out.append((char) Integer.parseInt(hex, 16));
                        } catch (NumberFormatException e) {
                            throw new InvalidEventException("invalid unicode escape", e);
                        }
                        i += 4;
                        break;
                    default:
                        throw new InvalidEventException("invalid escape: \\" + esc);
                }
            } else {
                out.append(c);
            }
        }
        throw new InvalidEventException("unterminated string");
    }

    private static final class ParseResult {
        final String value;
        final int nextIndex;

        ParseResult(String value, int nextIndex) {
            this.value = value;
            this.nextIndex = nextIndex;
        }
    }
}
