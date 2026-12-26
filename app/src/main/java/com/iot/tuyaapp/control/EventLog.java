package com.iot.tuyaapp.control;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** The last commands sent to devices and reports received from them, for the Signal log screen. Main thread only. */
public final class EventLog {
    public static final int MAX = 300;

    public static final class Entry {
        public final long time = System.currentTimeMillis();
        public final String deviceId;
        public final boolean sent;
        public final String text;
        public final String data;

        Entry(String deviceId, boolean sent, String text, String data) {
            this.deviceId = deviceId;
            this.sent = sent;
            this.text = text;
            this.data = data;
        }
    }

    public interface Listener {
        void onEvent(Entry e);
    }

    private static final ArrayDeque<Entry> ENTRIES = new ArrayDeque<>();
    private static final List<Listener> LISTENERS = new ArrayList<>();

    public static void add(String deviceId, boolean sent, String text, String data) {
        Entry e = new Entry(deviceId, sent, text, data);
        ENTRIES.addLast(e);
        if (ENTRIES.size() > MAX) ENTRIES.removeFirst();
        for (Listener l : new ArrayList<>(LISTENERS)) l.onEvent(e);
    }

    public static List<Entry> entries() {
        return new ArrayList<>(ENTRIES);
    }

    public static void clear() {
        ENTRIES.clear();
    }

    public static void addListener(Listener l) {
        LISTENERS.add(l);
    }

    public static void removeListener(Listener l) {
        LISTENERS.remove(l);
    }

    private EventLog() {
    }
}
