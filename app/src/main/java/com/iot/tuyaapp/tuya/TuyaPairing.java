package com.iot.tuyaapp.tuya;

import com.iot.tuyaapp.control.DevicePairing;
import com.thingclips.smart.android.blemesh.api.IThingBlueMeshActivatorListener;
import com.thingclips.smart.android.blemesh.api.IThingBlueMeshSearch;
import com.thingclips.smart.android.blemesh.api.IThingBlueMeshSearchListener;
import com.thingclips.smart.android.blemesh.bean.SearchDeviceBean;
import com.thingclips.smart.android.blemesh.builder.SearchBuilder;
import com.thingclips.smart.android.blemesh.builder.ThingSigMeshActivatorBuilder;
import com.thingclips.smart.home.sdk.ThingHomeSdk;
import com.thingclips.smart.sdk.api.bluemesh.IThingBlueMeshActivator;
import com.thingclips.smart.sdk.bean.DeviceBean;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Searches for unpaired Bluetooth Mesh devices and brings one into the home's mesh (needs internet). */
final class TuyaPairing implements DevicePairing {
    /** Bluetooth SIG "Mesh Provisioning Service": sent by every mesh device that is ready to be paired. */
    private static final UUID MESH_PROVISIONING = UUID.fromString("00001827-0000-1000-8000-00805f9b34fb");
    private static final int SEARCH_SECONDS = 60;
    private static final int PAIR_SECONDS = 100;

    private final TuyaController controller;
    private final Listener listener;
    private final Map<String, Found> found = new LinkedHashMap<>();
    private IThingBlueMeshSearch search;
    private IThingBlueMeshActivator activator;
    private boolean closed;

    TuyaPairing(TuyaController controller, Listener listener) {
        this.controller = controller;
        this.listener = listener;
    }

    @Override
    public void startSearch() {
        stopSearch();
        if (controller.meshBean() == null) {
            listener.onSearchFinished("Your Tuya home is not loaded yet. Check the internet connection and try again.");
            controller.refresh(null);
            return;
        }
        controller.setPairing(true);
        found.clear();
        listener.onFound(new ArrayList<>());
        IThingBlueMeshSearch[] self = new IThingBlueMeshSearch[1];
        self[0] = ThingHomeSdk.getThingBlueMeshConfig().newThingBlueMeshSearch(new SearchBuilder()
                .setServiceUUIDs(new UUID[]{MESH_PROVISIONING})
                .setTimeOut(SEARCH_SECONDS)
                .setThingBlueMeshSearchListener(new IThingBlueMeshSearchListener() {
                    @Override
                    public void onSearched(SearchDeviceBean bean) {
                        ui(() -> {
                            if (search == self[0]) add(bean);
                        });
                    }

                    @Override
                    public void onSearchFinish() {
                        ui(() -> {
                            if (search != self[0]) return; // stopped by the user, or an older search
                            search = null;
                            listener.onSearchFinished(null);
                        });
                    }
                }).build());
        search = self[0];
        search.startSearch();
    }

    private void add(SearchDeviceBean bean) {
        String mac = bean.getMacAdress();
        if (mac == null) return;
        String name = bean.getMeshName();
        found.put(mac, new Found(mac, name == null || name.trim().isEmpty() ? "Bluetooth Mesh device" : name.trim(), bean.getRssi(), false, bean));
        List<Found> list = new ArrayList<>(found.values());
        Collections.sort(list, (a, b) -> Integer.compare(b.rssi, a.rssi)); // nearest first
        listener.onFound(list);
    }

    @Override
    public void stopSearch() {
        IThingBlueMeshSearch s = search;
        search = null;
        if (s != null) s.stopSearch();
    }

    @Override
    public void pair(Found f, String ssid, String password) {
        stopSearch();
        controller.setPairing(true);
        boolean[] answered = new boolean[1];
        activator = ThingHomeSdk.getThingBlueMeshConfig().newSigActivator(new ThingSigMeshActivatorBuilder()
                .setSearchDeviceBeans(new ArrayList<>(Collections.singletonList((SearchDeviceBean) f.handle)))
                .setSigMeshBean(controller.meshBean())
                .setHomeId(controller.homeId())
                .setTimeOut(PAIR_SECONDS)
                .setThingBlueMeshActivatorListener(new IThingBlueMeshActivatorListener() {
                    @Override
                    public void onSuccess(String mac, DeviceBean bean) {
                        ui(() -> {
                            answered[0] = true;
                            listener.onPaired(controller.toDevice(bean));
                        });
                    }

                    @Override
                    public void onError(String mac, String code, String error) {
                        ui(() -> {
                            answered[0] = true;
                            listener.onPairFailed(TuyaSdk.text(code, error));
                        });
                    }

                    @Override
                    public void onFinish() {
                        ui(() -> {
                            if (!answered[0]) listener.onPairFailed("No answer from the device.");
                        });
                    }
                }));
        activator.startActivator();
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        stopSearch();
        if (activator != null) activator.stopActivator();
        controller.setPairing(false);
    }

    private void ui(Runnable r) {
        TuyaSdk.onMain(() -> {
            if (!closed) r.run();
        });
    }
}
