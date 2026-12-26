package com.iot.tuyaapp.control;

import com.iot.tuyaapp.model.Device;

import java.util.List;

/** Finds new Bluetooth Mesh devices or hubs and adds one to the home. Callbacks run on the main thread. */
public interface DevicePairing {
    final class Found {
        public final String mac;
        public String name;
        public int rssi;
        /** It cannot work over Bluetooth alone. */
        public final boolean needsWifi;
        /** What the implementation needs to pair it. */
        public final Object handle;

        public Found(String mac, String name, int rssi, boolean needsWifi, Object handle) {
            this.mac = mac;
            this.name = name;
            this.rssi = rssi;
            this.needsWifi = needsWifi;
            this.handle = handle;
        }
    }

    interface Listener {
        void onFound(List<Found> devices);

        /** The search ended; {@code error} is null when it ran its full time. */
        void onSearchFinished(String error);

        void onPaired(Device device);

        void onPairFailed(String error);
    }

    void startSearch();

    void stopSearch();

    /** @param ssid the Wi-Fi network for a device with {@link Found#needsWifi}, else null */
    void pair(Found device, String ssid, String password);

    /** Stops everything; no callbacks after this. */
    void close();
}
