package com.iot.tuyaapp.voice;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.iot.tuyaapp.control.Controllers;
import com.iot.tuyaapp.control.DeviceController;
import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.ir.IrSender;
import com.iot.tuyaapp.model.Device;

import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Sends the commands one after the other, so that the mesh and the IR hubs are not flooded. */
public final class VoiceRunner {
    private static final long GAP_MS = 150;
    /** A hub sends one infrared signal at a time. */
    private static final long IR_GAP_MS = 1000;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** @param done gets the problems, one per device; empty when everything was sent */
    public static void run(Context context, VoiceCommand command, Consumer<List<String>> done) {
        next(context.getApplicationContext(), command, 0, new ArrayList<>(), done);
    }

    private static void next(Context app, VoiceCommand c, int i, List<String> problems, Consumer<List<String>> done) {
        HomeRepository repo = HomeRepository.get(app);
        if (!repo.isOpen()) return; // signed out meanwhile
        if (i == c.steps.size()) {
            done.accept(problems);
            return;
        }
        Device d = repo.getDevice(c.steps.get(i).deviceId);
        if (d != null) {
            String problem = send(app, repo, d, c.steps.get(i));
            if (problem != null) problems.add(problem);
        }
        MAIN.postDelayed(() -> next(app, c, i + 1, problems, done), d != null && d.isRemote() ? IR_GAP_MS : GAP_MS);
    }

    /** @return a message for the user, or null when it was sent */
    private static String send(Context app, HomeRepository repo, Device d, VoiceCommand.Step s) {
        DeviceController controller = Controllers.get(app);
        IrSender ir = new IrSender(app);
        boolean ok = true;
        switch (s.op) {
            case POWER:
                if (d.isRemote()) return ir.airConditioner(d, s.value == 1);
                ok = controller.setPower(d, s.value == 1);
                break;
            case POWER_KEY:
                return ir.power(d);
            case BRIGHTNESS:
                ok = lampOn(controller, d, () -> controller.setBrightness(d, s.value));
                break;
            case LIGHT_COLOUR:
                ok = lampOn(controller, d, () -> controller.setColorTemp(d, s.value));
                break;
            case CURTAIN_OPEN:
            case CURTAIN_CLOSE:
            case CURTAIN_STOP:
                String action = s.op == VoiceCommand.Op.CURTAIN_OPEN ? "open" : s.op == VoiceCommand.Op.CURTAIN_CLOSE ? "close" : "stop";
                if (d.isRemote()) return ir.curtain(d, action);
                ok = controller.moveCurtain(d, action);
                break;
            case POSITION:
                ok = controller.setCurtain(d, s.value);
                break;
            case TEMPERATURE:
                int before = IrSender.temperature(d);
                try {
                    d.ir.put("temp", s.value);
                    d.ir.put("temp", IrSender.temperature(d)); // within the limits of the brand
                    String problem = ir.airConditioner(d, true);
                    if (problem != null) d.ir.put("temp", before);
                    return problem;
                } catch (JSONException e) {
                    throw new IllegalStateException(e);
                }
            case PRESS:
                ok = controller.press(d);
                break;
        }
        return ok ? null : d.name + " is offline.";
    }

    /** A lamp that is off is turned on first. */
    private static boolean lampOn(DeviceController controller, Device d, BooleanSupplier change) {
        if (!d.online) return false;
        if (d.on) return change.getAsBoolean();
        if (!controller.setPower(d, true)) return false;
        MAIN.postDelayed(change::getAsBoolean, GAP_MS);
        return true;
    }

    private VoiceRunner() {
    }
}
