package com.iot.tuyaapp.tuya;

import com.iot.tuyaapp.ir.IrCode;
import com.iot.tuyaapp.model.Caps;
import com.iot.tuyaapp.model.Device;
import com.iot.tuyaapp.model.DeviceType;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Translates between Tuya data points (DPs) and the app's {@link Device}. DPs are recognised by their
 * standard code ("switch_led", "bright_value_v2"), because their numbers and ranges differ per product.
 * Has no Android or SDK calls, so it is tested on the PC (DpMapperTest).
 */
public final class DpMapper {

    /** One DP of a product: from the SDK's SchemaBean. */
    public static final class Spec {
        final String id;
        final String code;
        final boolean writable;
        final String property;
        /** Its values are hex text. */
        final boolean raw;
        final int min;
        final int max;
        final int scale;

        /** @param property the schema's JSON, e.g. {"unit":"","min":10,"max":1000,"scale":0,"step":1,"type":"value"} */
        public Spec(String id, String code, String mode, String property) {
            this(id, code, mode, property, "");
        }

        /** @param type the schema's type; "raw" or "obj" */
        public Spec(String id, String code, String mode, String property, String type) {
            this.id = id;
            this.code = code == null ? "" : code;
            this.writable = mode == null || mode.contains("w");
            this.property = property == null ? "" : property;
            this.raw = "raw".equalsIgnoreCase(type) || this.property.contains("\"raw\"");
            this.min = number("min", 0);
            this.max = number("max", 0);
            this.scale = number("scale", 0);
        }

        private int number(String key, int fallback) {
            Matcher m = Pattern.compile("\"" + key + "\"\\s*:\\s*\"?(-?\\d+)").matcher(property);
            return m.find() ? Integer.parseInt(m.group(1)) : fallback;
        }

        double scaled(Object v) {
            return num(v) / Math.pow(10, scale);
        }
    }

    private static final Pattern GANG = Pattern.compile("switch_([1-8])");
    private static final Pattern BRIGHT = Pattern.compile("bright_value(_v2|_1)?");
    private static final Pattern WARMTH = Pattern.compile("temp_value(_v2)?");

    private final Map<String, Spec> byId = new LinkedHashMap<>();

    public DpMapper(Collection<Spec> specs) {
        for (Spec s : specs) byId.put(s.id, s);
    }

    /** @param category Tuya's category code, e.g. "dj" or "zig_kg"; may be null */
    public DeviceType typeOf(String category) {
        String c = category == null ? "" : category.substring(category.lastIndexOf('_') + 1);
        switch (c) {
            case "kg":
                return DeviceType.WALL_SWITCH;
            case "tdq":
            case "dlq":
                return DeviceType.RELAY;
            case "cz":
            case "pc":
                return DeviceType.SMART_PLUG;
            case "dj":
            case "dd":
            case "xdd":
            case "fwd":
            case "dc":
            case "tgq":
            case "tgkg":
                return DeviceType.LAMP;
            case "wsdcg":
                return DeviceType.TEMP_SENSOR;
            case "mcs":
                return DeviceType.DOOR_SENSOR;
            case "szjqr":
                return DeviceType.FINGERBOT;
            case "cl":
            case "clkg":
                return DeviceType.CURTAIN_MOTOR;
            case "wnykq":
                return DeviceType.IR_HUB;
            case "wg":
            case "wg2":
                if (hasIr()) return DeviceType.IR_HUB;
                return DeviceType.GATEWAY;
            default:
                break;
        }
        if (hasIr()) return DeviceType.IR_HUB;
        if (curtainControl() != null) return DeviceType.CURTAIN_MOTOR;
        if (find("switch_led", "switch_led_1") != null) return DeviceType.LAMP;
        if (find("va_temperature", "temp_current") != null) return DeviceType.TEMP_SENSOR;
        if (find("doorcontact_state") != null) return DeviceType.DOOR_SENSOR;
        if (find("switch", "switch_1") != null) return DeviceType.RELAY;
        return DeviceType.OTHER;
    }

    /** Abilities of the type that this product has no DP for. Sensor values also count as missing until one arrives. */
    public int missingCaps(DeviceType type) {
        int m = 0;
        if (type == DeviceType.LAMP) {
            if (match(BRIGHT) == null) m |= Caps.DIM;
            if (match(WARMTH) == null) m |= Caps.CCT;
        }
        if (type.has(Caps.POSITION) && find("percent_control") == null) m |= Caps.POSITION;
        if (type.has(Caps.ENERGY)) m |= Caps.ENERGY;
        if (type.has(Caps.TEMP)) m |= Caps.TEMP;
        if (type.has(Caps.DOOR)) m |= Caps.DOOR;
        if (type.has(Caps.BATTERY)) m |= Caps.BATTERY;
        return m;
    }

    private int gangCount() {
        int n = 0;
        for (Spec s : byId.values()) if (GANG.matcher(s.code).matches()) n++;
        return n;
    }

    /** Writes reported DPs (id -> value) into the device; set {@code d.type} first. */
    public void apply(Device d, Map<String, ?> dps) {
        boolean light = d.type == DeviceType.LAMP;
        int gangs = light || d.type == DeviceType.FINGERBOT ? 0 : gangCount();
        if (gangs > 1 && d.gangs.length != gangs) d.gangs = new boolean[gangs];
        for (Map.Entry<String, ?> e : dps.entrySet()) {
            Spec s = byId.get(e.getKey());
            Object v = e.getValue();
            if (s == null || v == null) continue;
            Matcher gang = GANG.matcher(s.code);
            if (s.code.equals("switch_led") || s.code.equals("switch_led_1")) {
                if (light) d.on = bool(v);
            } else if (gang.matches()) {
                if (gangs > 1) {
                    int i = gangIndex(s);
                    d.gangs[i] = bool(v);
                } else if (d.type != DeviceType.FINGERBOT) {
                    d.on = bool(v);
                }
            } else if (s.code.equals("switch")) {
                if (d.type == DeviceType.FINGERBOT) {
                    if (bool(v)) d.lastPressed = System.currentTimeMillis();
                } else {
                    d.on = bool(v);
                }
            } else if (BRIGHT.matcher(s.code).matches()) {
                if (s.max > s.min) d.brightness = clamp((int) Math.round(num(v) * 100.0 / s.max), 1, 100);
            } else if (WARMTH.matcher(s.code).matches()) {
                int last = Device.CCT_NAMES.length - 1;
                if (s.max > s.min) d.colorTemp = clamp((int) Math.round((num(v) - s.min) * (double) last / (s.max - s.min)), 0, last);
            } else {
                applySensor(d, s, v);
            }
        }
        if (gangs > 1) {
            d.on = false;
            for (boolean g : d.gangs) d.on |= g;
        }
    }

    private void applySensor(Device d, Spec s, Object v) {
        switch (s.code) {
            case "percent_control": // only where the curtain shall go, if the real position has its own DP
                if (find("percent_state") != null) break;
                // fall through
            case "percent_state":
                if (d.type == DeviceType.CURTAIN_MOTOR) d.openPercent = openPercent(d, clamp((int) num(v), 0, 100));
                break;
            case "control":
                if (d.type != DeviceType.CURTAIN_MOTOR || find("percent_control") != null) break;
                if ("open".equals(v)) d.openPercent = 100;
                else if ("close".equals(v)) d.openPercent = 0;
                break;
            case "cur_power":
                d.powerW = s.scaled(v);
                d.missing &= ~Caps.ENERGY;
                break;
            case "va_temperature":
            case "temp_current":
                d.temperature = s.scaled(v);
                d.missing &= ~Caps.TEMP;
                break;
            case "va_humidity":
            case "humidity_value":
                d.humidity = s.scaled(v);
                break;
            case "battery_percentage":
            case "va_battery":
            case "residual_electricity":
                d.battery = clamp((int) num(v), 0, 100);
                d.missing &= ~Caps.BATTERY;
                break;
            case "battery_state":
                d.battery = "low".equals(v) ? 10 : "middle".equals(v) ? 50 : 100;
                d.missing &= ~Caps.BATTERY;
                break;
            case "doorcontact_state":
                d.doorOpen = bool(v);
                d.missing &= ~Caps.DOOR;
                break;
            default:
                break;
        }
    }

    // ------------------------------------------------------------------ commands: DP id -> value; empty = not supported

    public Map<String, Object> power(Device d, boolean on) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (d.type == DeviceType.LAMP) {
            put(m, find("switch_led", "switch_led_1", "switch", "switch_1"), on);
            return m;
        }
        for (Spec s : byId.values()) {
            if (GANG.matcher(s.code).matches()) put(m, s, on);
        }
        if (m.isEmpty()) put(m, find("switch"), on);
        return m;
    }

    public Map<String, Object> gang(int index, boolean on) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (Spec s : byId.values()) {
            if (GANG.matcher(s.code).matches() && gangIndex(s) == index) put(m, s, on);
        }
        return m;
    }

    public Map<String, Object> brightness(int percent) {
        Spec s = match(BRIGHT);
        if (s == null || s.max <= s.min) return new LinkedHashMap<>();
        return white(s, clamp((int) Math.round(s.max * clamp(percent, 1, 100) / 100.0), s.min, s.max));
    }

    public Map<String, Object> colorTemp(int mode) {
        Spec s = match(WARMTH);
        if (s == null || s.max <= s.min) return new LinkedHashMap<>();
        int last = Device.CCT_NAMES.length - 1;
        return white(s, s.min + (int) Math.round((s.max - s.min) * clamp(mode, 0, last) / (double) last));
    }

    public Map<String, Object> press() {
        Map<String, Object> m = new LinkedHashMap<>();
        put(m, find("switch", "switch_1"), true);
        return m;
    }

    private Spec curtainControl() {
        Spec s = find("control");
        return s != null && s.property.contains("\"open\"") ? s : null;
    }

    /** @param action "open", "stop" or "close" */
    public Map<String, Object> curtain(String action) {
        Map<String, Object> m = new LinkedHashMap<>();
        put(m, curtainControl(), action);
        return m;
    }

    /** @param open 0 closed to 100 fully open */
    public Map<String, Object> curtainPosition(Device d, int open) {
        Map<String, Object> m = new LinkedHashMap<>();
        put(m, find("percent_control"), openPercent(d, clamp(open, 0, 100)));
        return m;
    }

    /** Tuya's percent value to "how far open" and back. Tuya does not document it; most motors count 100 as closed. */
    private static int openPercent(Device d, int percent) {
        return d.curtainReversed ? percent : 100 - percent;
    }

    /** Brightness and warmth only act in white mode, so colour lamps are switched to it in the same command. */
    private Map<String, Object> white(Spec s, int value) {
        Map<String, Object> m = new LinkedHashMap<>();
        Spec mode = find("work_mode");
        if (mode != null && mode.property.contains("\"white\"")) put(m, mode, "white");
        put(m, s, value);
        return m;
    }

    // ------------------------------------------------------------------ infrared hubs
    // Two layouts exist. A: one text DP (201 "ir_send") that takes JSON, and DP 202 "ir_study_code" with the
    // learned signal. B: DP 1 "control" with the action and separate DPs for the signals.
    // Source: the open-source project tinytuya, Contrib/IRRemoteControlDevice.py.

    private Spec irSendA() {
        return find("ir_send");
    }

    private Spec irControlB() {
        Spec s = find("control", "ir_control");
        return s != null && s.property.contains("study") ? s : null;
    }

    public boolean hasIr() {
        return irSendA() != null || irControlB() != null;
    }

    /** @param code the signal in the format of {@link IrCode} */
    public Map<String, Object> irSend(String code) {
        Map<String, Object> m = new LinkedHashMap<>();
        Spec a = irSendA(), b = irControlB();
        if (a != null) {
            put(m, a, "{\"control\":\"send_ir\",\"type\":0,\"head\":\"\",\"key1\":\"1" + code + "\"}");
        } else if (b != null) {
            Spec signal = byId.get("7");
            if (signal == null) signal = find("key_study");
            if (signal == null) return m;
            put(m, b, "study_key");
            Spec type = byId.get("13");
            if (type != null) put(m, type, 0);
            put(m, signal, signal.raw ? IrCode.toHex(code) : code);
        }
        return m;
    }

    public Map<String, Object> irLearn(boolean start) {
        Map<String, Object> m = new LinkedHashMap<>();
        String action = start ? "study" : "study_exit";
        if (irSendA() != null) put(m, irSendA(), "{\"control\":\"" + action + "\"}");
        else put(m, irControlB(), action);
        return m;
    }

    /** The learned signal in a report, or null. */
    public String irLearned(Map<String, ?> dps) {
        if (!hasIr()) return null;
        Spec s = irSendA() != null ? find("ir_study_code") : byId.get("2");
        if (s == null && irSendA() != null) return IrCode.fromReport(dps.get("202"));
        return s == null ? null : IrCode.fromReport(dps.get(s.id));
    }

    // ------------------------------------------------------------------ helpers

    /** Position of a gang among the product's gangs: products may number them 1,2,3 or, rarely, with gaps. */
    private int gangIndex(Spec gang) {
        int i = 0;
        for (Spec s : byId.values()) {
            if (GANG.matcher(s.code).matches() && s.code.compareTo(gang.code) < 0) i++;
        }
        return i;
    }

    private Spec find(String... codes) {
        for (String code : codes) {
            for (Spec s : byId.values()) if (s.code.equals(code)) return s;
        }
        return null;
    }

    private Spec match(Pattern p) {
        for (Spec s : byId.values()) if (p.matcher(s.code).matches()) return s;
        return null;
    }

    private static void put(Map<String, Object> m, Spec s, Object value) {
        if (s != null && s.writable) m.put(s.id, value);
    }

    private static boolean bool(Object v) {
        return Boolean.TRUE.equals(v) || "true".equals(v) || (v instanceof Number && ((Number) v).intValue() != 0);
    }

    private static double num(Object v) {
        if (v instanceof Number) return ((Number) v).doubleValue();
        try {
            return Double.parseDouble(String.valueOf(v));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
