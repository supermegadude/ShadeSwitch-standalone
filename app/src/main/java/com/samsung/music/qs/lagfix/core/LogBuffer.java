package com.samsung.music.qs.lagfix.core;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Bounded in-memory log kept inside SystemUI and shipped to the app with each report. */
public final class LogBuffer {
    public static final int DEBUG = 3;
    public static final int INFO = 4;
    public static final int WARN = 5;
    public static final int ERROR = 6;

    private final int capacity;
    private final ArrayDeque<String> lines = new ArrayDeque<>();
    private final SimpleDateFormat format = new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US);

    public LogBuffer(int capacity) {
        if (capacity <= 0) throw new IllegalArgumentException("capacity");
        this.capacity = capacity;
    }

    public synchronized void add(long timeMillis, int level, String message) {
        if (lines.size() == capacity) lines.removeFirst();
        lines.addLast(format.format(new Date(timeMillis)) + " " + levelChar(level) + " " + message);
    }

    public synchronized List<String> snapshot() {
        return new ArrayList<>(lines);
    }

    public synchronized int size() {
        return lines.size();
    }

    public synchronized void clear() {
        lines.clear();
    }

    static char levelChar(int level) {
        return switch (level) {
            case DEBUG -> 'D';
            case INFO -> 'I';
            case WARN -> 'W';
            case ERROR -> 'E';
            default -> 'V';
        };
    }
}
