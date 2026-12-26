package com.iot.tuyaapp.model;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Locale;

public class Device {
    public static final String[] CCT_NAMES = {"Warm", "Neutral", "Cold"};
    public static final String[] AC_MODES = {"Cool", "Heat", "Fan", "Auto", "Dry"};

    /** The app's own id of this tile. */
    public String id;
    /** The Tuya device ID (devId) this tile controls; "" until the user sets it. Not used by infrared appliances. */
    public String tuyaId = "";
    /** The user added this tile, so it stays when the Tuya home does not contain its device ID. */
    public boolean added;
    /** Infrared appliances: {@link #id} of the IR hub that controls it, or "". */
    public String hubId = "";
    /**
     * Infrared appliances: brand (TV or curtain name), set (TV code set), acBrand (1.., 0 = not chosen),
     * temp, mode, fan, swing, learned [{name, code}].
     */
    public JSONObject ir = new JSONObject();
    public String name;
    public String model;
    public String roomId;
    public DeviceType type;
    /** Bluetooth address (AA:BB:CC:DD:EE:FF), or "" when Tuya does not report one. */
    public String mac = "";
    /** "Bluetooth Mesh", "Bluetooth" or "Wi-Fi / other". */
    public String link = "";
    public int position;

    public boolean online = true;
    /** Any gang is on. */
    public boolean on;
    /** On/off of each gang of a switch with 2 or more gangs; empty for all other devices. */
    public boolean[] gangs = new boolean[0];
    public int brightness = 80;
    public int colorTemp = 1;
    public double temperature = 22.5;
    public double humidity = 48;
    public double powerW;
    /** Curtain motors: 0 closed to 100 fully open. */
    public int openPercent;
    /** Curtain motors, set by the user: this motor counts 100 % as open. */
    public boolean curtainReversed;
    public boolean doorOpen;
    public int battery = 100;
    public long lastPressed;
    public long updatedAt;

    public boolean alarmEnabled = true;
    public double tempMin = 16;
    public double tempMax = 30;

    /** Abilities of the type that this product lacks, or has not reported yet ({@link Caps} flags). */
    public int missing;

    public boolean has(int cap) {
        return isSetUp() && type.has(cap) && (missing & cap) == 0;
    }

    /** An infrared appliance: controlled through a hub and never answers. */
    public boolean isRemote() {
        return type.has(Caps.IR);
    }

    /** False while the device ID, or the IR hub of an infrared appliance, is not chosen yet. */
    public boolean isSetUp() {
        return !(isRemote() ? hubId : tuyaId).isEmpty();
    }

    public boolean hasBrand() {
        if (type == DeviceType.AIR_CONDITIONER) return ir.optInt("acBrand") > 0;
        return !ir.optString("brand").isEmpty();
    }

    /** True when the tile should be drawn "lit": switched on, or a door that is open. */
    public boolean isActive() {
        if (!online) return false;
        if (has(Caps.POWER)) return on;
        if (has(Caps.DOOR)) return doorOpen;
        if (has(Caps.CURTAIN)) return openPercent > 0;
        return false;
    }

    public String stateText() {
        if (!isSetUp()) return isRemote() ? "Choose IR hub" : "Set device ID";
        if (!online) return isRemote() ? "Hub offline" : "Offline";
        if (type == DeviceType.AIR_CONDITIONER) {
            if (!hasBrand() && ir.optJSONArray("learned") == null) return "Set brand";
            return on ? AC_MODES[ir.optInt("mode")] + " · " + ir.optInt("temp", 24) + "°C" : "Off";
        }
        if (isRemote()) {
            if (hasBrand()) return ir.optString("brand");
            return type == DeviceType.TV && ir.optJSONArray("learned") == null ? "Set brand" : "Remote";
        }
        if (has(Caps.TEMP)) return String.format(Locale.US, "%.1f°C · %.0f%%", temperature, humidity);
        if (has(Caps.DOOR)) return doorOpen ? "Open" : "Closed";
        if (has(Caps.CURTAIN)) return openPercent <= 0 ? "Closed" : openPercent >= 100 || !has(Caps.POSITION) ? "Open" : "Open " + openPercent + "%";
        if (has(Caps.PRESS)) return lastPressed == 0 ? "Ready" : "Pressed";
        if (has(Caps.DIM)) return on ? brightness + "%" : "Off";
        if (has(Caps.ENERGY)) return on ? String.format(Locale.US, "On · %.0f W", powerW) : "Off";
        if (gangs.length > 1) {
            int n = 0;
            for (boolean g : gangs) if (g) n++;
            return n == 0 ? "Off" : n + " of " + gangs.length + " on";
        }
        if (has(Caps.POWER)) return on ? "On" : "Off";
        return "Connected";
    }

    /** Takes over what Tuya knows; room, position and alarm settings stay as the user set them here. */
    public void copyStateFrom(Device n) {
        name = n.name;
        model = n.model;
        // The hub is a gateway for Tuya; the user's choice "IR hub" is more precise.
        if (type != DeviceType.IR_HUB || (n.type != DeviceType.GATEWAY && n.type != DeviceType.OTHER)) type = n.type;
        mac = n.mac;
        link = n.link;
        online = n.online;
        on = n.on;
        gangs = n.gangs;
        missing = n.missing;
        brightness = n.brightness;
        colorTemp = n.colorTemp;
        temperature = n.temperature;
        humidity = n.humidity;
        powerW = n.powerW;
        openPercent = curtainReversed ? 100 - n.openPercent : n.openPercent;
        doorOpen = n.doorOpen;
        battery = n.battery;
        updatedAt = System.currentTimeMillis();
    }

    public JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("id", id);
        o.put("tuyaId", tuyaId);
        o.put("added", added);
        o.put("hubId", hubId);
        o.put("ir", ir);
        o.put("name", name);
        o.put("model", model);
        o.put("roomId", roomId);
        o.put("type", type.name());
        o.put("mac", mac);
        o.put("link", link);
        JSONArray g = new JSONArray();
        for (boolean b : gangs) g.put(b);
        o.put("gangs", g);
        o.put("missing", missing);
        o.put("position", position);
        o.put("online", online);
        o.put("on", on);
        o.put("brightness", brightness);
        o.put("colorTemp", colorTemp);
        o.put("temperature", temperature);
        o.put("humidity", humidity);
        o.put("powerW", powerW);
        o.put("openPercent", openPercent);
        o.put("curtainReversed", curtainReversed);
        o.put("doorOpen", doorOpen);
        o.put("battery", battery);
        o.put("lastPressed", lastPressed);
        o.put("updatedAt", updatedAt);
        o.put("alarmEnabled", alarmEnabled);
        o.put("tempMin", tempMin);
        o.put("tempMax", tempMax);
        return o;
    }

    public static Device fromJson(JSONObject o) {
        Device d = new Device();
        d.id = o.optString("id");
        d.tuyaId = o.optString("tuyaId", d.id); // version 1.0 had only the Tuya id
        d.added = o.optBoolean("added");
        d.hubId = o.optString("hubId");
        JSONObject ir = o.optJSONObject("ir");
        if (ir != null) d.ir = ir;
        d.name = o.optString("name");
        d.model = o.optString("model");
        d.roomId = o.optString("roomId");
        d.type = DeviceType.parse(o.optString("type"));
        d.mac = o.optString("mac");
        d.link = o.optString("link");
        JSONArray g = o.optJSONArray("gangs");
        d.gangs = new boolean[g == null ? 0 : g.length()];
        for (int i = 0; i < d.gangs.length; i++) d.gangs[i] = g.optBoolean(i);
        d.missing = o.optInt("missing");
        d.position = o.optInt("position");
        d.online = o.optBoolean("online", true);
        d.on = o.optBoolean("on");
        d.brightness = o.optInt("brightness", 80);
        d.colorTemp = clamp(o.optInt("colorTemp", 1), 0, CCT_NAMES.length - 1);
        d.temperature = o.optDouble("temperature", 22.5);
        d.humidity = o.optDouble("humidity", 48);
        d.powerW = o.optDouble("powerW", 0);
        d.openPercent = o.optInt("openPercent");
        d.curtainReversed = o.optBoolean("curtainReversed");
        d.doorOpen = o.optBoolean("doorOpen");
        d.battery = o.optInt("battery", 100);
        d.lastPressed = o.optLong("lastPressed");
        d.updatedAt = o.optLong("updatedAt");
        d.alarmEnabled = o.optBoolean("alarmEnabled", true);
        d.tempMin = o.optDouble("tempMin", 16);
        d.tempMax = o.optDouble("tempMax", 30);
        return d;
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
