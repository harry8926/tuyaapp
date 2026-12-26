package com.iot.tuyaapp.mesh;

import android.bluetooth.BluetoothDevice;
import android.bluetooth.le.ScanResult;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.iot.tuyaapp.control.DevicePairing;
import com.iot.tuyaapp.model.DeviceType;

import java.security.GeneralSecurityException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pairs a device with the app's own keys, without internet: 1. gives it the network key and an address, 2. connects
 * again, now as a member of the network, 3. gives it the application key and allows its functions to use it.
 */
final class MeshPairing implements DevicePairing {
    private static final long SEARCH_MS = 60_000, PAIR_MS = 90_000;
    /** The device needs a moment to start as a member of the network. */
    private static final long PAUSE_MS = 2000;
    private static final String RESET_HINT = " Reset the device with its button and try again.";

    private final Context app;
    private final MeshStore store;
    private final MeshController controller;
    private final Listener listener;
    private final DeviceType type;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, Found> found = new LinkedHashMap<>();
    private MeshScan scan;
    private MeshConnection connection;
    private MeshNetwork net;
    private MeshKeys keys;
    private MeshNode node;
    private String mac;
    private boolean closed;

    MeshPairing(Context app, MeshStore store, MeshController controller, Listener listener, DeviceType type) {
        this.app = app;
        this.store = store;
        this.controller = controller;
        this.listener = listener;
        this.type = type;
    }

    @Override
    public void startSearch() {
        stopSearch();
        if (closed) return;
        String problem = MeshScan.problem(app);
        if (problem != null) {
            listener.onSearchFinished(problem + ".");
            return;
        }
        controller.setPairing(true);
        found.clear();
        listener.onFound(new ArrayList<>());
        scan = new MeshScan(MeshConnection.PROVISIONING, false, new MeshScan.Listener() {
            @Override
            public void onDevice(ScanResult r, byte[] data) {
                String address = r.getDevice().getAddress();
                Found old = found.get(address);
                String name = r.getScanRecord() == null ? null : r.getScanRecord().getDeviceName();
                if (name == null || name.trim().isEmpty()) name = old == null ? "Bluetooth Mesh device" : old.name;
                found.put(address, new Found(address, name.trim(), r.getRssi(), false, r.getDevice()));
                List<Found> list = new ArrayList<>(found.values());
                Collections.sort(list, (a, b) -> Integer.compare(b.rssi, a.rssi)); // nearest first
                listener.onFound(list);
            }

            @Override
            public void onFailed() {
                stopSearch();
                listener.onSearchFinished("Android did not allow the search. Wait half a minute and try again.");
            }
        });
        main.postDelayed(searchEnd, SEARCH_MS);
    }

    private final Runnable searchEnd = this::endSearch;

    private void endSearch() {
        stopSearch();
        listener.onSearchFinished(null);
    }

    @Override
    public void stopSearch() {
        main.removeCallbacks(searchEnd);
        if (scan != null) scan.stop();
        scan = null;
    }

    // ------------------------------------------------------------------ step 1

    @Override
    public void pair(Found f, String ssid, String password) {
        stopSearch();
        keys = store.keys() != null ? store.keys() : store.create();
        node = null;
        mac = f.mac;
        main.postDelayed(() -> fail("It took too long."), PAIR_MS);
        Provisioner[] p = new Provisioner[1];
        connection = new MeshConnection(app, (BluetoothDevice) f.handle, MeshConnection.PROVISIONING, new MeshConnection.Listener() {
            @Override
            public void onReady() {
                p[0].begin();
            }

            @Override
            public void onMessage(int type, byte[] message) {
                if (type == ProxyPackets.PROVISIONING) p[0].receive(message);
            }

            @Override
            public void onClosed() {
                if (node == null) fail("The Bluetooth connection was lost.");
            }
        });
        try {
            p[0] = new Provisioner(keys, new Provisioner.Listener() {
                @Override
                public void send(byte[] pdu) {
                    connection.send(ProxyPackets.PROVISIONING, pdu);
                }

                @Override
                public void onDone(MeshNode n) {
                    node = n;
                    node.mac = mac;
                    main.postDelayed(() -> {
                        connection.close();
                        findMember();
                    }, PAUSE_MS);
                }

                @Override
                public void onFailed(String error) {
                    fail(error);
                }
            });
        } catch (GeneralSecurityException e) {
            fail("This phone does not support the encryption.");
        }
    }

    // ------------------------------------------------------------------ step 2

    private void findMember() {
        scan = new MeshScan(MeshConnection.PROXY, false, new MeshScan.Listener() {
            @Override
            public void onDevice(ScanResult r, byte[] data) {
                // Any member would do as proxy, but the new device itself is certainly in reach.
                if (scan == null || !r.getDevice().getAddress().equals(mac) || !MeshScan.isOurs(data, keys, node)) return;
                scan.stop();
                scan = null;
                connect(r.getDevice());
            }

            @Override
            public void onFailed() {
                fail("Android did not allow the search." + RESET_HINT);
            }
        });
    }

    private void connect(BluetoothDevice device) {
        connection = new MeshConnection(app, device, MeshConnection.PROXY, new MeshConnection.Listener() {
            @Override
            public void onReady() {
                net = new MeshNetwork(keys, connection::send, (ms, r) -> main.postDelayed(r, ms), (source, opcode, parameters) -> {
                });
                main.postDelayed(MeshPairing.this::setUp, 500);
            }

            @Override
            public void onMessage(int type, byte[] message) {
                if (net != null) net.receive(type, message);
            }

            @Override
            public void onClosed() {
                fail("The Bluetooth connection was lost." + RESET_HINT);
            }
        });
    }

    // ------------------------------------------------------------------ step 3

    private void setUp() {
        ask(MeshMessages.getComposition(), MeshMessages.COMPOSITION, c -> {
            MeshMessages.readComposition(c, node);
            if (node.switches.length == 0) {
                giveBack("It has no standard on/off function, so it cannot be used with your own keys.");
                return;
            }
            ask(MeshMessages.addAppKey(keys.appKey), MeshMessages.APP_KEY_STATUS, a -> {
                if (a.length < 1 || a[0] != 0) {
                    giveBack("It did not accept the key.");
                    return;
                }
                ArrayDeque<int[]> models = new ArrayDeque<>();
                for (byte s : node.switches) models.add(new int[]{node.address + s, MeshMessages.ON_OFF});
                if (node.light >= 0) models.add(new int[]{node.address + node.light, MeshMessages.LIGHTNESS});
                if (node.warmth >= 0) models.add(new int[]{node.address + node.warmth, MeshMessages.TEMPERATURE});
                bind(models);
            });
        });
    }

    private void bind(ArrayDeque<int[]> models) {
        int[] m = models.poll();
        if (m == null) {
            keys.nodes.add(node);
            store.save();
            stopAll();
            listener.onPaired(MeshController.describe(keys, node, type));
            return;
        }
        ask(MeshMessages.bind(m[0], m[1]), MeshMessages.BIND_STATUS, b -> {
            if (b.length < 1 || b[0] != 0) giveBack("It did not accept the key for its functions.");
            else bind(models);
        });
    }

    private void ask(byte[] message, int answer, MeshNetwork.Answer next) {
        net.request(node.address, message, node.deviceKey, answer, false, a -> {
            if (closed || net == null) return;
            if (a == null) fail("The device did not answer during the setup." + RESET_HINT);
            else next.onAnswer(a);
        });
    }

    /** Makes the device forget the keys, so that it can be paired again. */
    private void giveBack(String reason) {
        net.request(node.address, MeshMessages.reset(), node.deviceKey, MeshMessages.RESET_STATUS, false,
                a -> fail(reason + (a == null ? RESET_HINT : "")));
    }

    // ------------------------------------------------------------------ end

    private void stopAll() {
        main.removeCallbacksAndMessages(null);
        stopSearch();
        MeshNetwork n = net;
        net = null;
        if (n != null) n.close();
        if (connection != null) connection.close();
        connection = null;
    }

    private void fail(String error) {
        if (closed || (connection == null && scan == null && net == null)) return; // already told
        stopAll();
        listener.onPairFailed(error);
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        stopAll();
        controller.setPairing(false);
    }
}
