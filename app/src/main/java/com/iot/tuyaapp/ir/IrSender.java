package com.iot.tuyaapp.ir;

import android.content.Context;

import com.iot.tuyaapp.control.Controllers;
import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.model.Device;
import com.iot.tuyaapp.model.DeviceType;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Turns "power key of this TV" or "this air conditioner state" into a signal and sends it through the
 * appliance's IR hub. The methods return an error message for the user, or null when the signal was sent.
 * An appliance never answers, so "sent" does not mean that it reacted.
 */
public final class IrSender {
    private static JSONObject codes;
    private static boolean toggle;

    private final Context context;
    private final HomeRepository repo;

    public IrSender(Context context) {
        this.context = context.getApplicationContext();
        repo = HomeRepository.get(context);
    }

    // ------------------------------------------------------------------ codes: assets/ir_codes.json

    private JSONArray list(String name) {
        if (codes == null) {
            try (InputStream in = context.getAssets().open("ir_codes.json")) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] b = new byte[8192];
                for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
                codes = new JSONObject(out.toString("UTF-8"));
            } catch (IOException | JSONException e) {
                throw new IllegalStateException("assets/ir_codes.json is damaged", e);
            }
        }
        return codes.optJSONArray(name);
    }

    /** Brands of this kind of appliance: [{name, sets}] or [{name, keys}]; empty when it can only learn. */
    public JSONArray brands(DeviceType type) {
        return type == DeviceType.TV ? list("tv") : type == DeviceType.CURTAIN ? list("curtains") : new JSONArray();
    }

    private JSONObject brand(Device d) {
        JSONArray all = brands(d.type);
        for (int i = 0; i < all.length(); i++) {
            if (all.optJSONObject(i).optString("name").equals(d.ir.optString("brand"))) return all.optJSONObject(i);
        }
        return null;
    }

    public int tvSetCount(Device d) {
        JSONObject b = brand(d);
        return b == null ? 0 : b.optJSONArray("sets").length();
    }

    private JSONObject tvSet(Device d) {
        int n = tvSetCount(d);
        return n == 0 ? null : brand(d).optJSONArray("sets").optJSONObject(Math.min(n - 1, d.ir.optInt("set")));
    }

    public boolean hasTvKey(Device d, String key) {
        JSONObject set = tvSet(d);
        return set != null && set.optJSONObject("keys").has(key);
    }

    // ------------------------------------------------------------------ sending

    public String tvKey(Device d, String key, String label) {
        if (!hasTvKey(d, key)) return "No \"" + label + "\" key in this code set. Set the brand, or learn the key.";
        JSONObject set = tvSet(d);
        JSONArray k = set.optJSONObject("keys").optJSONArray(key); // [command] or [command, protocol, address]
        toggle = !toggle;
        return send(d, IrCode.fromPulses(IrEncoder.key(k.optInt(1, set.optInt("proto")), k.optInt(2, set.optInt("addr")),
                k.optInt(0), toggle)), label);
    }

    /** Sends the complete state that is stored in the device. */
    public String airConditioner(Device d, boolean on) {
        int brand = d.ir.optInt("acBrand");
        if (brand < 1 || brand >= IrEncoder.AC_BRANDS.length) return "Set the brand in the properties first.";
        int mode = d.ir.optInt("mode"), temp = temperature(d);
        String error = send(d, IrCode.fromPulses(IrEncoder.ac(brand, on, mode, temp, d.ir.optInt("fan"),
                d.ir.optBoolean("swing") && IrEncoder.hasSwing(brand))), on ? Device.AC_MODES[mode] + " " + temp + " °C" : "Off");
        if (error == null) {
            d.on = on;
            repo.updateDevice(d);
        }
        return error;
    }

    public static int temperature(Device d) {
        int brand = Math.max(0, Math.min(IrEncoder.AC_BRANDS.length - 1, d.ir.optInt("acBrand")));
        return Math.max(IrEncoder.minTemp(brand), Math.min(IrEncoder.maxTemp(brand), d.ir.optInt("temp", 24)));
    }

    /** @param action "open", "stop" or "close" */
    public String curtain(Device d, String action) {
        JSONObject b = brand(d);
        JSONObject k = b == null ? null : b.optJSONObject("keys").optJSONObject(action);
        if (k == null) return "Set the brand in the properties, or learn the buttons.";
        JSONArray t = k.optJSONArray("t");
        int[] times = new int[2 * t.length()]; // these remotes send every signal twice
        for (int i = 0; i < times.length; i++) times[i] = t.optInt(i % t.length());
        return send(d, IrCode.fromPulses(times), action);
    }

    /** The round button of a tile. */
    public String power(Device d) {
        return d.type == DeviceType.AIR_CONDITIONER ? airConditioner(d, !d.on) : tvKey(d, "power", "Power");
    }

    public String send(Device d, String code, String label) {
        Device hub = repo.getDevice(d.hubId);
        if (hub == null) return "Choose the IR hub in the properties first.";
        if (!hub.isSetUp()) return "Set the device ID of \"" + hub.name + "\" first.";
        return Controllers.get(context).sendIr(hub, code, d.name + ": " + label) ? null
                : "\"" + hub.name + "\" is offline. Nothing was sent.";
    }
}
