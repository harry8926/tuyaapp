package com.iot.tuyaapp.mesh;

import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.util.ArrayDeque;
import java.util.UUID;

/** A Bluetooth LE connection to one mesh device, for pairing or as proxy. The listener is called on the main thread. */
final class MeshConnection {
    static final UUID PROVISIONING = uuid(0x1827), PROXY = uuid(0x1828);
    private static final UUID NOTIFY = uuid(0x2902);
    private static final long OPEN_MS = 20_000, MTU_MS = 2000;

    interface Listener {
        void onReady();

        void onMessage(int type, byte[] message);

        /** Also when the connection could not be made. Called once, not after {@link #close()}. */
        void onClosed();
    }

    static UUID uuid(int id) {
        return UUID.fromString(String.format("0000%04x-0000-1000-8000-00805f9b34fb", id));
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final UUID service;
    private final Listener listener;
    private final ProxyPackets packets = new ProxyPackets();
    private final ArrayDeque<byte[]> toSend = new ArrayDeque<>();
    private final BluetoothGatt gatt;
    private BluetoothGattCharacteristic in;
    private int packetSize = 20;
    private boolean discovering, ready, writing, closed;

    MeshConnection(Context app, BluetoothDevice device, UUID service, Listener listener) {
        this.service = service;
        this.listener = listener;
        gatt = device.connectGatt(app, false, new Callback(), BluetoothDevice.TRANSPORT_LE);
        if (gatt == null) main.post(this::lost);
        else main.postDelayed(() -> {
            if (!ready) lost();
        }, OPEN_MS);
    }

    void send(int type, byte[] message) {
        if (closed) return;
        toSend.addAll(ProxyPackets.split(type, message, packetSize));
        write();
    }

    private void write() {
        if (!ready || writing || closed || toSend.isEmpty()) return;
        in.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE);
        in.setValue(toSend.peek());
        if (gatt.writeCharacteristic(in)) {
            toSend.poll();
            writing = true;
        } else {
            main.postDelayed(this::write, 30); // Android is busy
        }
    }

    void close() {
        if (closed) return;
        closed = true;
        main.removeCallbacksAndMessages(null);
        if (gatt == null) return;
        // The services change when a device is paired, but Android would remember the old ones.
        try {
            gatt.getClass().getMethod("refresh").invoke(gatt);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w("MeshConnection", "Could not clear the list of services", e);
        }
        gatt.disconnect();
        gatt.close();
    }

    private void lost() {
        if (closed) return;
        close();
        listener.onClosed();
    }

    private void discover() {
        if (discovering || closed) return;
        discovering = true;
        if (!gatt.discoverServices()) lost();
    }

    private void prepare() {
        BluetoothGattService s = gatt.getService(service);
        boolean pairing = service.equals(PROVISIONING);
        in = s == null ? null : s.getCharacteristic(uuid(pairing ? 0x2ADB : 0x2ADD));
        BluetoothGattCharacteristic out = s == null ? null : s.getCharacteristic(uuid(pairing ? 0x2ADC : 0x2ADE));
        BluetoothGattDescriptor d = out == null ? null : out.getDescriptor(NOTIFY);
        if (in == null || d == null || !gatt.setCharacteristicNotification(out, true)) {
            lost();
            return;
        }
        d.setValue(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE);
        if (!gatt.writeDescriptor(d)) lost();
    }

    private void ui(Runnable r) {
        main.post(() -> {
            if (!closed) r.run();
        });
    }

    private final class Callback extends BluetoothGattCallback {
        @Override
        public void onConnectionStateChange(BluetoothGatt g, int status, int state) {
            ui(() -> {
                if (state != BluetoothProfile.STATE_CONNECTED) {
                    lost();
                } else if (g.requestMtu(247)) {
                    main.postDelayed(MeshConnection.this::discover, MTU_MS); // some devices never answer this
                } else {
                    discover();
                }
            });
        }

        @Override
        public void onMtuChanged(BluetoothGatt g, int mtu, int status) {
            ui(() -> {
                if (status == BluetoothGatt.GATT_SUCCESS && mtu > 23) packetSize = mtu - 3;
                discover();
            });
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt g, int status) {
            ui(MeshConnection.this::prepare);
        }

        @Override
        public void onDescriptorWrite(BluetoothGatt g, BluetoothGattDescriptor d, int status) {
            ui(() -> {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    lost();
                    return;
                }
                ready = true;
                listener.onReady();
                write();
            });
        }

        @Override
        public void onCharacteristicWrite(BluetoothGatt g, BluetoothGattCharacteristic c, int status) {
            ui(() -> {
                writing = false;
                write();
            });
        }

        @Override
        public void onCharacteristicChanged(BluetoothGatt g, BluetoothGattCharacteristic c) {
            byte[] value = c.getValue().clone(); // the next packet reuses the object
            ui(() -> packets.receive(value, listener::onMessage));
        }
    }
}
