package com.iot.tuyaapp.mesh;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;

import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;

/** A Bluetooth search for mesh devices. The listener is called on the main thread. */
final class MeshScan {
    interface Listener {
        void onDevice(ScanResult result, byte[] serviceData);

        void onFailed();
    }

    /** What is missing for a search, as a message for the user; null when all is there. */
    static String problem(Context c) {
        BluetoothAdapter bluetooth = BluetoothAdapter.getDefaultAdapter();
        if (bluetooth == null) return "This phone has no Bluetooth";
        if (!bluetooth.isEnabled()) return "Bluetooth is off";
        if (c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            return "Location permission is missing";
        }
        LocationManager lm = c.getSystemService(LocationManager.class);
        return lm != null && !lm.isLocationEnabled() ? "Location is off: Android needs it for Bluetooth" : null;
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final BluetoothLeScanner scanner;
    private final ScanCallback callback;
    private boolean stopped;

    /**
     * Check {@link #problem} first.
     *
     * @param saving needs less battery, but finds devices later
     */
    MeshScan(UUID service, boolean saving, Listener listener) {
        ParcelUuid id = new ParcelUuid(service);
        BluetoothAdapter bluetooth = BluetoothAdapter.getDefaultAdapter();
        scanner = bluetooth == null ? null : bluetooth.getBluetoothLeScanner();
        callback = new ScanCallback() {
            @Override
            public void onScanResult(int type, ScanResult r) {
                byte[] data = r.getScanRecord() == null ? null : r.getScanRecord().getServiceData(id);
                if (data != null) main.post(() -> {
                    if (!stopped) listener.onDevice(r, data);
                });
            }

            @Override
            public void onScanFailed(int code) {
                main.post(() -> {
                    if (!stopped) listener.onFailed();
                });
            }
        };
        if (scanner == null) {
            callback.onScanFailed(0);
            return;
        }
        scanner.startScan(Collections.singletonList(new ScanFilter.Builder().setServiceUuid(id).build()),
                new ScanSettings.Builder().setScanMode(saving ? ScanSettings.SCAN_MODE_LOW_POWER : ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback);
    }

    void stop() {
        if (stopped) return;
        stopped = true;
        try {
            if (scanner != null) scanner.stopScan(callback);
        } catch (IllegalStateException e) {
            // Bluetooth was turned off meanwhile
        }
    }

    /** True when the proxy service data (type 1828) comes from a device of this network. @param extra one that is just being paired, or null */
    static boolean isOurs(byte[] data, MeshKeys keys, MeshNode extra) {
        if (data.length == 9 && data[0] == 0) {
            return Arrays.equals(Arrays.copyOfRange(data, 1, 9), MeshCrypto.k3(keys.netKey));
        }
        if (data.length != 17 || data[0] != 1) return false;
        byte[] key = MeshCrypto.identityKey(keys.netKey), random = Arrays.copyOfRange(data, 9, 17);
        for (MeshNode n : keys.nodes) if (isNode(data, key, random, n.address)) return true;
        return extra != null && isNode(data, key, random, extra.address);
    }

    private static boolean isNode(byte[] data, byte[] key, byte[] random, int address) {
        byte[] hash = MeshCrypto.aes(key, MeshCrypto.concat(new byte[6], random, MeshCrypto.big(address, 2)));
        return Arrays.equals(Arrays.copyOfRange(hash, 8, 16), Arrays.copyOfRange(data, 1, 9));
    }
}
