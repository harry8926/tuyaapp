package com.iot.tuyaapp.demo;

import android.os.Handler;
import android.os.Looper;

import com.iot.tuyaapp.control.DevicePairing;
import com.iot.tuyaapp.model.Device;
import com.iot.tuyaapp.model.DeviceType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.UUID;

/** A search that finds invented devices, one after the other. */
final class DemoPairing implements DevicePairing {
    private static final Object[][] PRODUCTS = {
            {"Mesh bulb RGBCW", DeviceType.LAMP, 1},
            {"Mesh switch 2 gang", DeviceType.WALL_SWITCH, 2},
            {"Curtain motor", DeviceType.CURTAIN_MOTOR, 1},
            {"Mesh relay module", DeviceType.RELAY, 1},
    };
    private static final Object[][] HUBS = {{"MHUB-YR-W-IR", DeviceType.IR_HUB, 1},
            {"IR hub that needs Wi-Fi", DeviceType.IR_HUB, 1, "wifi"}};

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private final Listener listener;
    private final Object[][] products;

    DemoPairing(Listener listener, boolean hubs) {
        products = hubs ? HUBS : PRODUCTS;
        this.listener = listener;
    }

    @Override
    public void startSearch() {
        stopSearch();
        List<Found> found = new ArrayList<>();
        for (int i = 0; i < products.length; i++) {
            Object[] p = products[i];
            main.postDelayed(() -> {
                String mac = String.format(Locale.US, "DC:23:4D:%02X:%02X:%02X", random.nextInt(256), random.nextInt(256), random.nextInt(256));
                found.add(new Found(mac, (String) p[0], -45 - random.nextInt(35), p.length > 3, p));
                listener.onFound(new ArrayList<>(found));
            }, 700L * (i + 1));
        }
        main.postDelayed(() -> listener.onSearchFinished(null), 5000);
    }

    @Override
    public void stopSearch() {
        main.removeCallbacksAndMessages(null);
    }

    @Override
    public void pair(Found f, String ssid, String password) {
        stopSearch();
        main.postDelayed(() -> {
            Object[] p = (Object[]) f.handle;
            Device d = new Device();
            d.id = UUID.randomUUID().toString();
            d.tuyaId = "demo-" + d.id.substring(0, 8);
            d.name = f.name;
            d.model = f.name;
            d.mac = f.mac;
            d.link = "Demo";
            d.type = (DeviceType) p[1];
            if ((int) p[2] > 1) d.gangs = new boolean[(int) p[2]];
            listener.onPaired(d);
        }, 1500);
    }

    @Override
    public void close() {
        main.removeCallbacksAndMessages(null);
    }
}
