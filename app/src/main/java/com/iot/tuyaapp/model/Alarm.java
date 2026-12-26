package com.iot.tuyaapp.model;

import org.json.JSONException;
import org.json.JSONObject;

public class Alarm {
    public static final String OFFLINE = "OFFLINE";
    public static final String BATTERY_LOW = "BATTERY_LOW";
    public static final String DOOR_OPEN = "DOOR_OPEN";
    public static final String TEMP_HIGH = "TEMP_HIGH";
    public static final String TEMP_LOW = "TEMP_LOW";

    public String id;
    public String deviceId;
    public String roomId;
    public String kind;
    public String message;
    public long time;
    /** The user has seen it. */
    public boolean acknowledged;
    /** The condition that raised it is still present. */
    public boolean active = true;

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("deviceId", deviceId);
        o.put("roomId", roomId);
        o.put("kind", kind);
        o.put("message", message);
        o.put("time", time);
        o.put("acknowledged", acknowledged);
        o.put("active", active);
        return o;
    }

    public static Alarm fromJson(JSONObject o) {
        Alarm a = new Alarm();
        a.id = o.optString("id");
        a.deviceId = o.optString("deviceId");
        a.roomId = o.optString("roomId");
        a.kind = o.optString("kind");
        a.message = o.optString("message");
        a.time = o.optLong("time");
        a.acknowledged = o.optBoolean("acknowledged");
        a.active = o.optBoolean("active", true);
        return a;
    }
}
