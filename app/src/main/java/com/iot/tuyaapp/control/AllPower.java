package com.iot.tuyaapp.control;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.ir.IrSender;
import com.iot.tuyaapp.model.Caps;
import com.iot.tuyaapp.model.Device;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns many devices on or off, one after the other, so that the mesh and the IR hubs are not flooded.
 * Only devices with separate "on" and "off" commands take part. The power key of a TV, projector or other
 * remote only toggles, so "all off" could turn it on.
 */
public final class AllPower {
    private static final long GAP_MS = 150;
    /** An air conditioner signal lasts up to about half a second, and a hub sends one at a time. */
    private static final long IR_GAP_MS = 1000;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** The devices of this list that can be turned on and off. */
    public static List<Device> switchable(List<Device> devices) {
        List<Device> list = new ArrayList<>();
        for (Device d : devices) if (d.has(Caps.POWER) && (!d.isRemote() || d.hasBrand())) list.add(d);
        return list;
    }

    /** Starts at once and shows a message at the end. A newer call replaces one that is still running. */
    public static void start(Context context, List<Device> devices, boolean on) {
        MAIN.removeCallbacksAndMessages(null);
        Context app = context.getApplicationContext();
        List<String> ids = new ArrayList<>();
        for (Device d : switchable(devices)) ids.add(d.id);
        if (ids.isEmpty()) {
            Toast.makeText(app, "No devices that can be turned on and off", Toast.LENGTH_SHORT).show();
            return;
        }
        next(app, ids, 0, on, new ArrayList<>());
    }

    private static void next(Context app, List<String> ids, int i, boolean on, List<String> offline) {
        HomeRepository repo = HomeRepository.get(app);
        if (!repo.isOpen()) return; // signed out meanwhile
        if (i == ids.size()) {
            int sent = ids.size() - offline.size();
            String text = (on ? "Turned on " : "Turned off ") + sent + (sent == 1 ? " device" : " devices");
            if (!offline.isEmpty()) text += "\nOffline: " + String.join(", ", offline);
            Toast.makeText(app, text, offline.isEmpty() ? Toast.LENGTH_SHORT : Toast.LENGTH_LONG).show();
            return;
        }
        Device d = repo.getDevice(ids.get(i));
        long gap = 0;
        if (d != null) {
            boolean ok = d.isRemote() ? new IrSender(app).airConditioner(d, on) == null
                    : Controllers.get(app).setPower(d, on);
            if (!ok) offline.add(d.name);
            else gap = d.isRemote() ? IR_GAP_MS : GAP_MS;
        }
        MAIN.postDelayed(() -> next(app, ids, i + 1, on, offline), gap);
    }

    private AllPower() {
    }
}
