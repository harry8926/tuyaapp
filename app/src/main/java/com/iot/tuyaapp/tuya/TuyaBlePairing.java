package com.iot.tuyaapp.tuya;


import android.os.Handler;
import android.os.Looper;

import com.iot.tuyaapp.control.DevicePairing;
import com.thingclips.smart.android.ble.api.LeScanSetting;
import com.thingclips.smart.android.ble.api.ScanDeviceBean;
import com.thingclips.smart.android.ble.api.ScanType;
import com.thingclips.smart.home.sdk.ThingHomeSdk;
import com.thingclips.smart.sdk.api.IMultiModeActivator;
import com.thingclips.smart.sdk.api.IMultiModeActivatorListener;
import com.thingclips.smart.sdk.api.IThingActivatorGetToken;
import com.thingclips.smart.sdk.bean.DeviceBean;
import com.thingclips.smart.sdk.bean.MultiModeActivatorBean;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pairs hubs over Bluetooth, such as the MHUB-YR-W-IR. The hub does not need Wi-Fi for this. Only a hub that cannot
 * work without Wi-Fi ({@link Found#needsWifi}) also gets the Wi-Fi name and password, over the same Bluetooth
 * connection. The phone needs internet: Tuya registers the hub in the user's home.
 */
final class TuyaBlePairing implements DevicePairing {
    private static final int SEARCH_MS = 60_000;
    private static final int PAIR_SECONDS = 120;
    /** Bit of ScanDeviceBean.flag: the device can be paired and used over Bluetooth without Wi-Fi. */
    private static final int WORKS_WITHOUT_WIFI = 1 << 3;
    /** ScanDeviceBean.configType of devices with Bluetooth and Wi-Fi. */
    private static final String BLUETOOTH_AND_WIFI = "config_type_wifi";

    private final TuyaController controller;
    private final Listener listener;
    private final Map<String, Found> found = new LinkedHashMap<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable searchEnd = () -> {
        stopSearch();
        listener().onSearchFinished(null);
    };
    private boolean searching;
    private boolean closed;
    private String activeUuid;
    private IMultiModeActivator bluetooth;

    TuyaBlePairing(TuyaController controller, Listener listener) {
        this.controller = controller;
        this.listener = listener;
    }

    private Listener listener() {
        return listener;
    }

    @Override
    public void startSearch() {
        stopSearch();
        if (!homeLoaded()) {
            listener.onSearchFinished("Your Tuya home is not loaded yet. Check the internet connection and try again.");
            return;
        }
        controller.setPairing(true);
        found.clear();
        listener.onFound(new ArrayList<>());
        searching = true;
        ThingHomeSdk.getBleOperator().startLeScan(
                new LeScanSetting.Builder().setTimeout(SEARCH_MS).addScanType(ScanType.SINGLE).build(),
                bean -> ui(() -> {
                    if (searching && bean != null && BLUETOOTH_AND_WIFI.equals(bean.getConfigType())) add(bean);
                }));
        main.postDelayed(searchEnd, SEARCH_MS);
    }

    private boolean homeLoaded() {
        if (controller.homeId() != 0) return true;
        controller.refresh(null);
        return false;
    }

    private void add(ScanDeviceBean bean) {
        String key = bean.getUuid() == null ? bean.getAddress() : bean.getUuid();
        if (key == null) return;
        String name = bean.getName();
        String mac = bean.getMac() == null || bean.getMac().isEmpty() ? bean.getAddress() : bean.getMac();
        found.put(key, new Found(mac == null ? "" : mac, name == null || name.trim().isEmpty() ? "Tuya hub" : name.trim(),
                bean.getRssi(), (bean.getFlag() & WORKS_WITHOUT_WIFI) == 0, bean));
        List<Found> list = new ArrayList<>(found.values());
        Collections.sort(list, (a, b) -> Integer.compare(b.rssi, a.rssi));
        listener.onFound(list);
    }

    @Override
    public void stopSearch() {
        main.removeCallbacks(searchEnd);
        if (!searching) return;
        searching = false;
        ThingHomeSdk.getBleOperator().stopLeScan();
    }

    @Override
    public void pair(Found f, String ssid, String password) {
        ScanDeviceBean scan = (ScanDeviceBean) f.handle;
        withToken(token -> {
            MultiModeActivatorBean b = new MultiModeActivatorBean(scan);
            b.deviceType = scan.getDeviceType();
            b.uuid = scan.getUuid();
            b.address = scan.getAddress();
            b.mac = scan.getMac();
            b.flag = scan.getFlag();
            b.token = token;
            b.homeId = controller.homeId();
            b.timeout = PAIR_SECONDS * 1000L;
            b.phase1Timeout = PAIR_SECONDS * 500L;
            activeUuid = scan.getUuid();
            bluetooth = ThingHomeSdk.getActivator().newMultiModeActivator();
            IMultiModeActivatorListener result = new IMultiModeActivatorListener() {
                @Override
                public void onSuccess(DeviceBean bean) {
                    ui(() -> listener.onPaired(controller.toDevice(bean)));
                }

                @Override
                public void onFailure(int code, String message, Object handle) {
                    ui(() -> listener.onPairFailed(TuyaSdk.text(String.valueOf(code), message)));
                }
            };
            if (ssid == null) {
                bluetooth.startBleActivator(b, result);
            } else {
                b.ssid = ssid;
                b.pwd = password;
                bluetooth.startActivator(b, result);
            }
        });
    }

    private interface TokenUser {
        void use(String token);
    }

    /** A pairing token is valid for one device and about 10 minutes. */
    private void withToken(TokenUser user) {
        stopSearch();
        if (!homeLoaded()) {
            listener.onPairFailed("Your Tuya home is not loaded yet. Check the internet connection and try again.");
            return;
        }
        controller.setPairing(true);
        ThingHomeSdk.getActivatorInstance().getActivatorToken(controller.homeId(), new IThingActivatorGetToken() {
            @Override
            public void onSuccess(String token) {
                ui(() -> user.use(token));
            }

            @Override
            public void onFailure(String code, String message) {
                ui(() -> listener.onPairFailed(TuyaSdk.text(code, message)));
            }
        });
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        stopSearch();
        if (bluetooth != null) bluetooth.stopActivator(activeUuid);
        controller.setPairing(false);
    }

    private void ui(Runnable r) {
        TuyaSdk.onMain(() -> {
            if (!closed) r.run();
        });
    }
}
