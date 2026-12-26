package com.iot.tuyaapp.demo;

import android.os.Handler;
import android.os.Looper;

import com.iot.tuyaapp.control.DeviceController;
import com.iot.tuyaapp.control.EventLog;
import com.iot.tuyaapp.control.DevicePairing;
import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.ir.IrCode;
import com.iot.tuyaapp.ir.IrEncoder;
import com.iot.tuyaapp.model.Caps;
import com.iot.tuyaapp.model.Device;
import com.iot.tuyaapp.model.DeviceType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/** Pretends to be a home full of devices: no account, no internet, no Bluetooth. */
public final class DemoController implements DeviceController {
    private static final long REPLY_MS = 250;
    private static final long EVENT_MS = 4000;

    private final HomeRepository repo;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private int clients;

    public DemoController(HomeRepository repo) {
        this.repo = repo;
    }

    private interface Change {
        void apply(Device d);
    }

    private boolean send(Device d, String text, Change change) {
        if (d == null || !d.isSetUp() || !d.online) return false;
        String id = d.id;
        EventLog.add(id, true, text, "demo");
        main.postDelayed(() -> {
            Device now = repo.getDevice(id);
            if (now == null) return;
            change.apply(now);
            if (now.has(Caps.ENERGY)) now.powerW = now.on ? 40 + random.nextInt(60) : 0;
            EventLog.add(id, false, now.stateText(), "demo");
            repo.updateDevice(now);
        }, REPLY_MS);
        return true;
    }

    @Override
    public boolean setPower(Device d, boolean on) {
        return send(d, on ? "Turn on" : "Turn off", x -> {
            x.on = on;
            java.util.Arrays.fill(x.gangs, on);
        });
    }

    @Override
    public boolean setGang(Device d, int gang, boolean on) {
        return send(d, "Switch " + (gang + 1) + (on ? " on" : " off"), x -> {
            if (gang < x.gangs.length) x.gangs[gang] = on;
            x.on = false;
            for (boolean g : x.gangs) x.on |= g;
        });
    }

    @Override
    public boolean setBrightness(Device d, int percent) {
        return send(d, "Brightness " + percent + "%", x -> x.brightness = percent);
    }

    @Override
    public boolean setColorTemp(Device d, int mode) {
        return send(d, "Light mode " + Device.CCT_NAMES[mode], x -> x.colorTemp = mode);
    }

    @Override
    public boolean press(Device d) {
        return send(d, "Press", x -> x.lastPressed = System.currentTimeMillis());
    }

    @Override
    public boolean moveCurtain(Device d, String action) {
        return send(d, "Curtain " + action, x -> {
            if (!action.equals("stop")) x.openPercent = action.equals("open") ? 100 : 0;
        });
    }

    @Override
    public boolean setCurtain(Device d, int open) {
        return send(d, "Curtain " + open + "% open", x -> x.openPercent = open);
    }

    @Override
    public void rename(Device d, String name, Callback cb) {
        repo.renameDevice(d.id, name);
        cb.onDone(null);
    }

    @Override
    public void remove(Device d, Callback cb) {
        repo.removeDevice(d.id);
        cb.onDone(null);
    }

    @Override
    public String load(Device d) {
        d.online = true;
        d.link = "Demo";
        if (d.type == DeviceType.WALL_SWITCH && d.gangs.length == 0) d.gangs = new boolean[2];
        repo.updateDevice(d);
        return null; // every ID works in the demo
    }

    @Override
    public List<Device> homeDevices() {
        List<Device> list = new ArrayList<>();
        for (Device d : repo.getAllDevices()) if (!d.isRemote() && d.isSetUp()) list.add(d);
        DeviceType[] types = {DeviceType.LAMP, DeviceType.WALL_SWITCH, DeviceType.SMART_PLUG, DeviceType.TEMP_SENSOR,
                DeviceType.CURTAIN_MOTOR, DeviceType.IR_HUB};
        for (DeviceType t : types) {
            Device d = new Device();
            d.tuyaId = "demo-new-" + t.name().toLowerCase(Locale.ROOT);
            d.type = t;
            d.name = "New " + t.label;
            if (repo.getByTuyaId(d.tuyaId) == null) list.add(d);
        }
        return list;
    }

    @Override
    public boolean sendIr(Device hub, String code, String description) {
        if (hub == null || !hub.isSetUp() || !hub.online) return false;
        EventLog.add(hub.id, true, description, code);
        return true;
    }

    @Override
    public boolean learnIr(Device hub, boolean start) {
        main.removeCallbacks(learned);
        if (hub == null || !hub.isSetUp() || !hub.online) return false;
        EventLog.add(hub.id, true, start ? "Learn a button" : "Stop learning", "demo");
        learningHub = hub.id;
        if (start) main.postDelayed(learned, 2500);
        return true;
    }

    private String learningHub;
    private IrListener irListener;

    /** Pretends that a key of some NEC remote was pressed. */
    private final Runnable learned = () -> {
        String code = IrCode.fromPulses(IrEncoder.key(IrEncoder.NEC, 0x20, random.nextInt(256), false));
        EventLog.add(learningHub, false, "Learned a signal", code);
        if (irListener != null) irListener.onLearned(learningHub, code);
    };

    @Override
    public void setIrListener(IrListener l) {
        irListener = l;
    }

    @Override
    public DevicePairing newPairing(DevicePairing.Listener listener, boolean hubs) {
        return new DemoPairing(listener, hubs);
    }

    @Override
    public void refresh(Callback cb) {
        cb.onDone(null);
    }

    @Override
    public String status() {
        return "Demo: no real devices";
    }

    @Override
    public void startUpdates() {
        if (clients++ == 0) main.postDelayed(event, EVENT_MS);
    }

    @Override
    public void stopUpdates() {
        if (clients > 0 && --clients == 0) main.removeCallbacks(event);
    }

    @Override
    public void close() {
        clients = 0;
        main.removeCallbacksAndMessages(null);
    }

    /** Now and then a sensor changes, a door opens or a device drops out. */
    private final Runnable event = new Runnable() {
        @Override
        public void run() {
            main.postDelayed(this, EVENT_MS);
            if (!repo.isOpen() || !repo.isSimulation()) return;
            List<Device> all = repo.getAllDevices();
            if (all.isEmpty()) return;
            Device d = all.get(random.nextInt(all.size()));
            if (!d.isSetUp() || d.isRemote()) return;
            if (!d.online) {
                d.online = true;
            } else if (random.nextInt(25) == 0) {
                d.online = false;
            } else if (d.type == DeviceType.TEMP_SENSOR) {
                d.temperature = Math.max(12, Math.min(34, d.temperature + random.nextGaussian() * 0.6));
                d.humidity = Math.max(20, Math.min(80, d.humidity + random.nextGaussian() * 2));
            } else if (d.type == DeviceType.DOOR_SENSOR) {
                d.doorOpen = !d.doorOpen;
            } else {
                return;
            }
            EventLog.add(d.id, false, d.stateText(), "demo");
            repo.updateDevice(d);
        }
    };
}
