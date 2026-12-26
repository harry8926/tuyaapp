package com.iot.tuyaapp.data;

import java.util.HashMap;
import java.util.Map;

/**
 * Decides when a missing device is an alarm. When all devices disappear together, the phone left home or lost its
 * connection, and that is no alarm: only a device that is missing for a while although others of its group still
 * answer. A group is reached in one way: Tuya's devices, or those with own keys.
 */
final class OfflineWatch {
    /** A device must be missing this long. */
    static final long WAIT_MS = 20_000;

    private static final class State {
        String group;
        boolean online;
        /** Since when it is missing, or since when others of its group answer again, whichever is later. */
        long since;
    }

    private final Map<String, State> states = new HashMap<>();

    /** Reports the present state of a device. Returns true when others now have to be checked after {@link #WAIT_MS}. */
    boolean set(String id, String group, boolean online, long now) {
        State s = states.get(id);
        boolean changed = s == null || s.online != online || !s.group.equals(group);
        if (!changed) return false;
        if (online && !othersOnline(id, group)) {
            // The phone is back: give all others the time to answer.
            for (State other : states.values()) if (!other.online && other.group.equals(group)) other.since = now;
        }
        if (s == null) states.put(id, s = new State());
        s.group = group;
        s.online = online;
        s.since = now;
        return true;
    }

    boolean isAlarm(String id, long now) {
        State s = states.get(id);
        return s != null && !s.online && now - s.since >= WAIT_MS && othersOnline(id, s.group);
    }

    void remove(String id) {
        states.remove(id);
    }

    void clear() {
        states.clear();
    }

    private boolean othersOnline(String id, String group) {
        for (Map.Entry<String, State> e : states.entrySet()) {
            if (!e.getKey().equals(id) && e.getValue().online && e.getValue().group.equals(group)) return true;
        }
        return false;
    }
}
