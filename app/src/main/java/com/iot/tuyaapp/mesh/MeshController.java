package com.iot.tuyaapp.mesh;

import android.bluetooth.le.ScanResult;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import com.iot.tuyaapp.control.DeviceController;
import com.iot.tuyaapp.control.DevicePairing;
import com.iot.tuyaapp.control.EventLog;
import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.model.Caps;
import com.iot.tuyaapp.model.Device;
import com.iot.tuyaapp.model.DeviceType;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Controls devices that were paired with the app's own keys: Bluetooth only, no Tuya account and no internet. While a
 * screen is open or the service runs, the phone is connected to one of them, the proxy, which passes the messages on to the others.
 */
public final class MeshController implements DeviceController {
    /** Moving from one screen to the next must not drop the connection. */
    private static final long STOP_DELAY_MS = 3000;
    /** Android blocks an app that starts more than 5 searches in 30 seconds. */
    private static final long RETRY_MS = 7000;
    private static final long OFFLINE_MS = 15_000;
    /** A switch that was pressed by hand is noticed this late. */
    private static final long POLL_MS = 30_000;
    /** The same while no screen is open, to save battery. */
    private static final long SLOW_RETRY_MS = 30_000, SLOW_POLL_MS = 60_000;
    /** Android quietly ends a search after 30 minutes. */
    private static final long RESTART_SCAN_MS = 20 * 60_000;
    private static final String NOT_OWN = "Only devices paired with your own keys work without a Tuya account.";

    private final Context app;
    private final HomeRepository repo;
    private final MeshStore store;
    private final Handler main = new Handler(Looper.getMainLooper());
    private int clients;
    /** The service wants the connection, also without a screen. */
    private boolean watching;
    private boolean closed, pairing;
    private String status = "Own keys: not connected";
    private int counter = new Random().nextInt(256);

    private MeshScan scan;
    private MeshConnection connection;
    private MeshNetwork net;

    public MeshController(Context app, HomeRepository repo) {
        this.app = app;
        this.repo = repo;
        store = MeshStore.get(app);
    }

    /** The own keys can only do what the standard messages allow. */
    public static boolean supports(DeviceType t) {
        return t == DeviceType.LAMP || t == DeviceType.WALL_SWITCH || t == DeviceType.RELAY || t == DeviceType.SMART_PLUG;
    }

    public boolean hasDevices() {
        return store.keys() != null && !store.keys().nodes.isEmpty();
    }

    // ------------------------------------------------------------------ connection

    @Override
    public void startUpdates() {
        main.removeCallbacks(stop);
        if (clients++ > 0) return;
        if (scan != null) stopScan(); // search faster now
        connect();
    }

    @Override
    public void stopUpdates() {
        if (clients > 0 && --clients == 0) main.postDelayed(stop, STOP_DELAY_MS);
    }

    @Override
    public void watch(boolean on) {
        watching = on;
        if (on) connect();
        else if (clients == 0) main.postDelayed(stop, STOP_DELAY_MS);
    }

    private boolean needed() {
        return !closed && !pairing && (clients > 0 || watching);
    }

    /** The last screen was closed. */
    private final Runnable stop = () -> {
        if (!needed()) {
            disconnect();
        } else if (scan != null) {
            stopScan();
            connect(); // search more slowly now
        }
    };
    private final Runnable restartScan = () -> {
        stopScan();
        connect();
    };
    private final Runnable retry = this::connect;
    private final Runnable poll = this::poll;
    /** Runs {@link #unreachable}; further failed tries must not put it off. */
    private boolean waiting;
    private final Runnable unreachable = () -> {
        for (Device d : own()) setOnline(d, false);
        if (net == null) setStatus("No own-key device in reach");
    };

    private void connect() {
        if (!needed() || scan != null || connection != null) return;
        if (!hasDevices()) {
            setStatus("No own-key devices yet");
            return;
        }
        expectConnection();
        String problem = MeshScan.problem(app);
        if (problem != null) {
            setStatus(problem);
            retryLater();
            return;
        }
        setStatus("Searching for your devices…");
        main.postDelayed(restartScan, RESTART_SCAN_MS);
        scan = new MeshScan(MeshConnection.PROXY, clients == 0, new MeshScan.Listener() {
            @Override
            public void onDevice(ScanResult r, byte[] data) {
                if (scan == null || !MeshScan.isOurs(data, store.keys(), null)) return;
                stopScan();
                connection = new MeshConnection(app, r.getDevice(), MeshConnection.PROXY, new Proxy());
            }

            @Override
            public void onFailed() {
                stopScan();
                retryLater();
            }
        });
    }

    private void expectConnection() {
        if (waiting) return;
        waiting = true;
        main.postDelayed(unreachable, OFFLINE_MS);
    }

    private void stopWaiting() {
        waiting = false;
        main.removeCallbacks(unreachable);
    }

    private void retryLater() {
        main.removeCallbacks(retry);
        main.postDelayed(retry, clients == 0 ? SLOW_RETRY_MS : RETRY_MS);
    }

    private void stopScan() {
        main.removeCallbacks(restartScan);
        if (scan != null) scan.stop();
        scan = null;
    }

    private void disconnect() {
        main.removeCallbacks(retry);
        main.removeCallbacks(poll);
        stopWaiting();
        stopScan();
        MeshNetwork n = net;
        net = null;
        if (n != null) n.close();
        if (connection != null) connection.close();
        connection = null;
    }

    /** Call when keys were created or imported. */
    public void restart() {
        disconnect();
        connect();
    }

    /** The search for new devices needs the Bluetooth connection for itself. */
    void setPairing(boolean on) {
        pairing = on;
        restart();
    }

    @Override
    public void close() {
        closed = true;
        watching = false;
        clients = 0;
        disconnect();
        main.removeCallbacksAndMessages(null);
    }

    private final class Proxy implements MeshConnection.Listener {
        @Override
        public void onReady() {
            MeshConnection c = connection;
            net = new MeshNetwork(store.keys(), c::send, (ms, r) -> main.postDelayed(r, ms), MeshController.this::onMessage);
            stopWaiting();
            setStatus("Connected with your own keys");
            main.postDelayed(poll, 500); // first the proxy tells the IV index
        }

        @Override
        public void onMessage(int type, byte[] message) {
            if (net != null) net.receive(type, message);
        }

        @Override
        public void onClosed() {
            disconnect();
            setStatus("Connection lost");
            expectConnection();
            retryLater();
        }
    }

    private void setStatus(String s) {
        if (s.equals(status)) return;
        status = s;
        if (repo.isOpen()) repo.refreshScreens();
    }

    @Override
    public String status() {
        return status;
    }

    @Override
    public void refresh(Callback callback) {
        if (net != null) poll();
        if (callback != null) callback.onDone(null);
    }

    // ------------------------------------------------------------------ state

    private List<Device> own() {
        List<Device> list = new ArrayList<>();
        if (repo.isOpen()) for (Device d : repo.getAllDevices()) if (MeshKeys.isOwnId(d.tuyaId)) list.add(d);
        return list;
    }

    private MeshNode node(Device d) {
        return d == null || store.keys() == null ? null : store.keys().byId(d.tuyaId);
    }

    /** Asks every device for its state; one that does not answer is offline. */
    private void poll() {
        main.removeCallbacks(poll);
        if (net == null) return;
        main.postDelayed(poll, clients == 0 ? SLOW_POLL_MS : POLL_MS);
        for (Device d : own()) {
            MeshNode n = node(d);
            if (n == null || n.switches.length == 0) {
                setOnline(d, false);
                continue;
            }
            String id = d.id;
            net.request(n.address + n.switches[0], MeshMessages.getOnOff(), null, MeshMessages.ON_OFF_STATUS, false, answer -> {
                if (net == null) return; // the connection was lost, not the device
                if (answer == null) {
                    setOnline(repo.getDevice(id), false);
                    return;
                }
                for (int i = 1; i < n.switches.length; i++) {
                    ask(n.address + n.switches[i], MeshMessages.getOnOff(), MeshMessages.ON_OFF_STATUS);
                }
                if (n.light >= 0) ask(n.address + n.light, MeshMessages.getLightness(), MeshMessages.LIGHTNESS_STATUS);
                if (n.warmth >= 0) ask(n.address + n.warmth, MeshMessages.getTemperature(), MeshMessages.TEMPERATURE_STATUS);
            });
        }
    }

    /** The answer arrives in {@link #onMessage}. */
    private void ask(int element, byte[] message, int answer) {
        net.request(element, message, null, answer, false, a -> {
        });
    }

    private void setOnline(Device d, boolean online) {
        if (d == null || d.online == online || !repo.isOpen()) return;
        d.online = online;
        EventLog.add(d.id, false, online ? "Online" : "Offline", "");
        repo.updateDevice(d);
    }

    private void onMessage(int source, int opcode, byte[] p) {
        MeshNode n = repo.isOpen() ? store.keys().node(source) : null;
        Device d = n == null ? null : repo.getByTuyaId(store.keys().idOf(n));
        if (d == null) return;
        if (opcode == MeshMessages.ON_OFF_STATUS && p.length >= 1) {
            boolean on = MeshMessages.isOn(p);
            for (int i = 0; i < d.gangs.length && i < n.switches.length; i++) {
                if (n.address + n.switches[i] == source) d.gangs[i] = on;
            }
            if (d.gangs.length > 0) {
                on = false;
                for (boolean g : d.gangs) on |= g;
            }
            d.on = on;
        } else if (opcode == MeshMessages.LIGHTNESS_STATUS && p.length >= 2) {
            int percent = MeshMessages.percent(p);
            if (percent > 0) d.brightness = percent; // 0 only means "off"
        } else if (opcode == MeshMessages.TEMPERATURE_STATUS && p.length >= 4) {
            d.colorTemp = MeshMessages.mode(p);
        } else {
            return;
        }
        d.online = true;
        EventLog.add(d.id, false, d.stateText(), MeshCrypto.hex(MeshCrypto.big(opcode, 2)) + MeshCrypto.hex(p));
        repo.updateDevice(d);
    }

    /** A device as it is shown in the app. @param type what the user added; the device itself knows only its functions */
    public static Device describe(MeshKeys keys, MeshNode n, DeviceType type) {
        Device d = new Device();
        d.tuyaId = keys.idOf(n);
        if (n.light >= 0) d.type = DeviceType.LAMP;
        else if (n.switches.length > 1 || !supports(type)) d.type = DeviceType.WALL_SWITCH;
        else d.type = type;
        d.id = d.tuyaId;
        d.name = n.name.isEmpty() ? d.type.label : n.name;
        d.model = "Standard Bluetooth Mesh";
        d.link = "Bluetooth Mesh, own keys";
        d.mac = n.mac;
        if (n.switches.length > 1) d.gangs = new boolean[n.switches.length];
        int can = Caps.POWER | (n.light >= 0 ? Caps.DIM : 0) | (n.warmth >= 0 ? Caps.CCT : 0);
        d.missing = d.type.caps & ~can;
        return d;
    }

    // ------------------------------------------------------------------ commands

    private boolean send(Device d, String text, int element, byte[] message, int answer) {
        MeshNode n = node(d);
        if (n == null || element < 0 || !d.online || net == null) return false;
        String id = d.id;
        EventLog.add(id, true, text, MeshCrypto.hex(message));
        net.request(n.address + element, message, null, answer, true, a -> {
            if (a != null || net == null || !repo.isOpen()) return;
            Device now = repo.getDevice(id);
            if (now == null) return;
            Toast.makeText(app, now.name + " does not answer", Toast.LENGTH_LONG).show();
            setOnline(now, false);
        });
        return true;
    }

    /** A repeated command with the same number is carried out only once. */
    private int count() {
        return counter = counter + 1 & 0xFF;
    }

    @Override
    public boolean setPower(Device d, boolean on) {
        MeshNode n = node(d);
        if (n == null || n.switches.length == 0) return false;
        boolean ok = true;
        for (byte element : n.switches) {
            ok &= send(d, on ? "Turn on" : "Turn off", element, MeshMessages.setOnOff(on, count()), MeshMessages.ON_OFF_STATUS);
        }
        return ok;
    }

    @Override
    public boolean setGang(Device d, int gang, boolean on) {
        MeshNode n = node(d);
        return n != null && gang < n.switches.length && send(d, "Switch " + (gang + 1) + (on ? " on" : " off"),
                n.switches[gang], MeshMessages.setOnOff(on, count()), MeshMessages.ON_OFF_STATUS);
    }

    @Override
    public boolean setBrightness(Device d, int percent) {
        MeshNode n = node(d);
        return n != null && send(d, "Brightness " + percent + "%", n.light, MeshMessages.setLightness(percent, count()),
                MeshMessages.LIGHTNESS_STATUS);
    }

    @Override
    public boolean setColorTemp(Device d, int mode) {
        MeshNode n = node(d);
        return n != null && send(d, "Light mode " + Device.CCT_NAMES[mode], n.warmth, MeshMessages.setTemperature(mode, count()),
                MeshMessages.TEMPERATURE_STATUS);
    }

    @Override
    public void rename(Device d, String name, Callback cb) {
        repo.renameDevice(d.id, name);
        cb.onDone(null);
    }

    /** Tells the device to forget the keys. If it does not answer, only its button can do that. */
    @Override
    public void remove(Device d, Callback cb) {
        MeshNode n = node(d);
        if (n == null) {
            repo.removeDevice(d.id);
            cb.onDone(null);
            return;
        }
        String name = d.name, id = d.id;
        MeshNetwork.Answer done = answer -> {
            if (!repo.isOpen()) return;
            store.keys().nodes.remove(n);
            store.save();
            repo.removeDevice(id);
            if (answer == null) {
                Toast.makeText(app, name + " did not answer. Reset it with its button before you pair it again.", Toast.LENGTH_LONG).show();
            }
            cb.onDone(null);
        };
        if (net == null || !d.online) done.onAnswer(null);
        else net.request(n.address, MeshMessages.reset(), n.deviceKey, MeshMessages.RESET_STATUS, true, done);
    }

    @Override
    public String load(Device d) {
        MeshNode n = node(d);
        if (n == null) {
            d.online = false;
            repo.updateDevice(d);
            return MeshKeys.isOwnId(d.tuyaId) ? "Your keys do not contain a device with this ID. Pair it, or import the keys." : NOT_OWN;
        }
        Device now = describe(store.keys(), n, d.type);
        now.name = d.name;
        d.copyStateFrom(now);
        repo.updateDevice(d);
        poll();
        return null;
    }

    @Override
    public List<Device> homeDevices() {
        List<Device> list = new ArrayList<>();
        if (store.keys() != null) for (MeshNode n : store.keys().nodes) list.add(describe(store.keys(), n, DeviceType.WALL_SWITCH));
        return list;
    }

    /** @param type of the tile the new device is for */
    public DevicePairing newPairing(DevicePairing.Listener listener, DeviceType type) {
        return new MeshPairing(app, store, this, listener, type);
    }

    @Override
    public DevicePairing newPairing(DevicePairing.Listener listener, boolean hubs) {
        return newPairing(listener, DeviceType.WALL_SWITCH);
    }

    // ------------------------------------------------------------------ not possible with the standard messages

    @Override
    public boolean press(Device d) {
        return false;
    }

    @Override
    public boolean moveCurtain(Device d, String action) {
        return false;
    }

    @Override
    public boolean setCurtain(Device d, int open) {
        return false;
    }

    @Override
    public boolean sendIr(Device hub, String code, String description) {
        return false;
    }

    @Override
    public boolean learnIr(Device hub, boolean start) {
        return false;
    }

    @Override
    public void setIrListener(IrListener listener) {
    }
}
