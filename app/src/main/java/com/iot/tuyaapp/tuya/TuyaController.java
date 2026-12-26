package com.iot.tuyaapp.tuya;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.iot.tuyaapp.control.DeviceController;
import com.iot.tuyaapp.control.EventLog;
import com.iot.tuyaapp.control.DevicePairing;
import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.data.Session;
import com.iot.tuyaapp.model.Caps;
import com.iot.tuyaapp.model.Device;
import com.thingclips.smart.android.ble.builder.BleConnectBuilder;
import com.thingclips.smart.android.blemesh.api.IThingBlueMeshDevice;
import com.thingclips.smart.android.device.bean.SchemaBean;
import com.thingclips.smart.home.sdk.ThingHomeSdk;
import com.thingclips.smart.home.sdk.api.IThingHome;
import com.thingclips.smart.home.sdk.api.IThingHomeDeviceStatusListener;
import com.thingclips.smart.home.sdk.bean.HomeBean;
import com.thingclips.smart.home.sdk.bean.RoomBean;
import com.thingclips.smart.home.sdk.callback.IThingGetHomeListCallback;
import com.thingclips.smart.home.sdk.callback.IThingHomeResultCallback;
import com.thingclips.smart.home.sdk.callback.IThingResultCallback;
import com.thingclips.smart.sdk.api.IResultCallback;
import com.thingclips.smart.sdk.api.bluemesh.IMeshDevListener;
import com.thingclips.smart.sdk.bean.DeviceBean;
import com.thingclips.smart.sdk.bean.SigMeshBean;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The user's Tuya home: loads it, keeps the Bluetooth Mesh connected while the app is open, sends commands
 * and passes reports on to the {@link HomeRepository}. Without internet the home comes from the SDK's cache.
 */
public final class TuyaController implements DeviceController {
    private static final long RELOAD_MS = 60_000;
    /** Moving from one screen to the next must not drop the mesh connection. */
    private static final long STOP_DELAY_MS = 3000;

    private final Context app;
    private final HomeRepository repo;
    private final Session session;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, DpMapper> mappers = new HashMap<>();
    /** Devices with their own Bluetooth connection (devId). */
    private final Set<String> bluetooth = new HashSet<>();

    private int clients;
    private boolean closed;
    private boolean loading;
    private boolean pairing;
    private boolean meshRunning;
    private long loadedAt;
    private String status = "Connecting…";
    private final List<Callback> waiting = new ArrayList<>();

    private long homeId;
    private IThingHome home;
    private SigMeshBean meshBean;
    private IThingBlueMeshDevice mesh;

    public TuyaController(Context app, HomeRepository repo) {
        this.app = app;
        this.repo = repo;
        session = new Session(app);
    }

    // ------------------------------------------------------------------ life cycle

    @Override
    public void startUpdates() {
        main.removeCallbacks(stopMesh);
        if (closed) return;
        if (clients++ == 0) startMesh();
        if (loadedAt == 0 || System.currentTimeMillis() - loadedAt > RELOAD_MS) refresh(null);
    }

    @Override
    public void stopUpdates() {
        if (clients > 0 && --clients == 0) main.postDelayed(stopMesh, STOP_DELAY_MS);
    }

    private final Runnable stopMesh = this::stopMeshNow;

    private void startMesh() {
        connectBluetooth();
        if (closed || pairing || meshRunning || meshBean == null || clients == 0) return;
        ThingHomeSdk.getThingSigMeshClient().startClient(meshBean);
        meshRunning = true;
    }

    /** Hubs are not mesh devices: the phone keeps its own Bluetooth connection to each while the app is open. */
    private void connectBluetooth() {
        if (closed || pairing || clients == 0 || homeId == 0) return;
        List<DeviceBean> beans = ThingHomeSdk.getDataInstance().getHomeDeviceList(homeId);
        if (beans == null) return;
        List<BleConnectBuilder> connect = new ArrayList<>();
        for (DeviceBean b : beans) {
            String id = b.getDevId();
            if (b.isSigMesh() || !(b.isBluetooth() || b.isHasBleCommunication()) || !bluetooth.add(id)) continue;
            ThingHomeSdk.getBleManager().registerDeviceConnectStatus(id, (devId, state) -> ui(() -> {
                DeviceBean now = bean(devId);
                if (now != null) setOnline(devId, isOnline(now));
            }));
            connect.add(new BleConnectBuilder().setDevId(id).setAutoConnect(true));
        }
        if (!connect.isEmpty()) ThingHomeSdk.getBleManager().connectBleDevice(connect);
    }

    private void disconnectBluetooth() {
        List<BleConnectBuilder> all = new ArrayList<>();
        for (String id : bluetooth) {
            ThingHomeSdk.getBleManager().unregisterDevcieConnectStatus(id);
            all.add(new BleConnectBuilder().setDevId(id));
        }
        bluetooth.clear();
        if (!all.isEmpty()) ThingHomeSdk.getBleManager().disconnectBleDevice(all);
    }

    private static boolean isOnline(DeviceBean b) {
        return Boolean.TRUE.equals(b.getIsOnline())
                || (!b.isSigMesh() && ThingHomeSdk.getBleManager().isBleLocalOnline(b.getDevId()));
    }

    private void stopMeshNow() {
        disconnectBluetooth();
        if (!meshRunning) return;
        ThingHomeSdk.getThingSigMeshClient().stopClient();
        meshRunning = false;
    }

    @Override
    public void close() {
        closed = true;
        clients = 0;
        main.removeCallbacksAndMessages(null);
        waiting.clear();
        stopMeshNow();
        forgetHome();
    }

    private void forgetHome() {
        if (mesh != null) {
            mesh.unRegisterMeshDevListener();
            mesh.onDestroy();
        }
        if (home != null) {
            home.unRegisterHomeDeviceStatusListener(homeListener);
            home.onDestroy();
        }
        mesh = null;
        meshBean = null;
        home = null;
        homeId = 0;
    }

    @Override
    public String status() {
        return status;
    }

    private void setStatus(String s) {
        if (s.equals(status)) return;
        status = s;
        repo.refreshScreens();
    }

    // ------------------------------------------------------------------ loading the home

    @Override
    public void refresh(Callback callback) {
        if (closed) return;
        if (callback != null) waiting.add(callback);
        if (loading) return;
        loading = true;
        ThingHomeSdk.getHomeManagerInstance().queryHomeList(new IThingGetHomeListCallback() {
            @Override
            public void onSuccess(List<HomeBean> homes) {
                ui(() -> {
                    if (homes == null || homes.isEmpty()) {
                        createHome();
                        return;
                    }
                    long id = homes.get(0).getHomeId();
                    for (HomeBean h : homes) if (h.getHomeId() == session.homeId()) id = h.getHomeId();
                    openHome(id, true);
                });
            }

            @Override
            public void onError(String code, String error) {
                ui(() -> {
                    if (session.homeId() != 0) openHome(session.homeId(), false);
                    else loaded(TuyaSdk.text(code, error));
                });
            }
        });
    }

    private void createHome() {
        ThingHomeSdk.getHomeManagerInstance().createHome("My Home", 0, 0, "",
                new ArrayList<>(Collections.singletonList("Living Room")), new IThingHomeResultCallback() {
                    @Override
                    public void onSuccess(HomeBean bean) {
                        ui(() -> openHome(bean.getHomeId(), true));
                    }

                    @Override
                    public void onError(String code, String error) {
                        ui(() -> loaded(TuyaSdk.text(code, error)));
                    }
                });
    }

    private void openHome(long id, boolean online) {
        if (home == null || homeId != id) {
            stopMeshNow();
            forgetHome();
            homeId = id;
            session.setHomeId(id);
            home = ThingHomeSdk.newHomeInstance(id);
            home.registerHomeDeviceStatusListener(homeListener);
        }
        if (online) {
            home.getHomeDetail(new IThingHomeResultCallback() {
                @Override
                public void onSuccess(HomeBean bean) {
                    ui(() -> show(bean, true));
                }

                @Override
                public void onError(String code, String error) {
                    ui(() -> openHome(id, false));
                }
            });
        } else {
            home.getHomeLocalCache(new IThingHomeResultCallback() {
                @Override
                public void onSuccess(HomeBean bean) {
                    ui(() -> show(bean, false));
                }

                @Override
                public void onError(String code, String error) {
                    ui(() -> loaded(TuyaSdk.text(code, error)));
                }
            });
        }
    }

    private void show(HomeBean bean, boolean online) {
        // An empty answer from the cache means "not cached", not "no devices": keep what is stored.
        boolean known = bean != null && (online || (bean.getDeviceList() != null && !bean.getDeviceList().isEmpty()));
        if (known && repo.isOpen()) {
            Map<String, String> roomOf = new HashMap<>();
            if (bean.getRooms() != null) {
                for (RoomBean r : bean.getRooms()) {
                    if (r.getDeviceList() == null) continue;
                    for (DeviceBean d : r.getDeviceList()) roomOf.put(d.getDevId(), r.getName());
                }
            }
            List<Device> list = new ArrayList<>();
            if (bean.getDeviceList() != null) for (DeviceBean d : bean.getDeviceList()) list.add(toDevice(d));
            repo.sync(list, roomOf);
        }
        if (online) loadedAt = System.currentTimeMillis();
        List<SigMeshBean> meshes = bean == null ? null : bean.getSigMeshList();
        if (meshes != null && !meshes.isEmpty()) {
            openMesh(meshes.get(0));
        } else if (online) {
            createMesh();
        }
        connectBluetooth();
        setStatus(online ? "Tuya connected" : "No internet · saved home");
        loaded(null);
    }

    /** Every home needs one Bluetooth Mesh network before mesh devices can join. */
    private void createMesh() {
        home.createSigMesh(new IThingResultCallback<SigMeshBean>() {
            @Override
            public void onSuccess(SigMeshBean bean) {
                ui(() -> openMesh(bean));
            }

            @Override
            public void onError(String code, String error) {
                ui(() -> setStatus("Mesh not created: " + TuyaSdk.text(code, error)));
            }
        });
    }

    private void openMesh(SigMeshBean bean) {
        if (mesh == null || !bean.getMeshId().equals(meshBean.getMeshId())) {
            if (mesh != null) {
                stopMeshNow();
                mesh.unRegisterMeshDevListener();
                mesh.onDestroy();
            }
            mesh = ThingHomeSdk.newSigMeshDeviceInstance(bean.getMeshId());
            mesh.registerMeshDevListener(meshListener);
        }
        meshBean = bean;
        startMesh();
    }

    private void loaded(String error) {
        loading = false;
        if (error != null) setStatus("Not connected: " + error);
        List<Callback> callbacks = new ArrayList<>(waiting);
        waiting.clear();
        for (Callback c : callbacks) c.onDone(error);
    }

    // ------------------------------------------------------------------ devices

    private static DeviceBean bean(String devId) {
        return ThingHomeSdk.getDataInstance().getDeviceBean(devId);
    }

    private DpMapper mapper(DeviceBean b) {
        DpMapper m = mappers.get(b.getDevId());
        if (m == null) {
            List<DpMapper.Spec> specs = new ArrayList<>();
            Map<String, SchemaBean> schema = b.getSchemaMap();
            if (schema != null) {
                for (SchemaBean s : schema.values()) {
                    specs.add(new DpMapper.Spec(s.getId(), s.getCode(), s.getMode(), s.getProperty(), s.getSchemaType()));
                }
            }
            m = new DpMapper(specs);
            if (!specs.isEmpty()) mappers.put(b.getDevId(), m);
        }
        return m;
    }

    Device toDevice(DeviceBean b) {
        DpMapper m = mapper(b);
        Device d = new Device();
        d.id = b.getDevId();
        d.tuyaId = b.getDevId();
        d.name = b.getName() == null ? "Tuya device" : b.getName();
        String category = b.getProductBean() == null ? null : b.getProductBean().getCategory();
        if (category == null || category.isEmpty()) category = b.getDeviceCategory();
        if (category == null || category.isEmpty()) category = b.getCategoryCode();
        d.type = m.typeOf(category);
        d.missing = m.missingCaps(d.type);
        d.model = b.getProductId() == null ? "-" : b.getProductId();
        d.mac = b.getMac() == null ? "" : b.getMac();
        d.link = b.isSigMesh() ? "Bluetooth Mesh" : b.isBluetooth() || b.isHasBleCommunication() ? "Bluetooth" : "Wi-Fi / other";
        d.online = isOnline(b);
        if (b.getDps() != null) m.apply(d, b.getDps());
        return d;
    }

    private void report(String devId, String dps) {
        Device d = repo.getByTuyaId(devId);
        DeviceBean b = bean(devId);
        if (d == null || b == null || dps == null) return;
        Map<String, Object> values;
        try {
            values = JSON.parseObject(dps);
        } catch (RuntimeException e) {
            return;
        }
        if (values == null) return;
        mapper(b).apply(d, values);
        d.online = true;
        d.updatedAt = System.currentTimeMillis();
        String learned = mapper(b).irLearned(values);
        EventLog.add(d.id, false, learned != null ? "Learned a signal" : d.stateText(), dps);
        repo.updateDevice(d);
        if (learned != null && irListener != null) irListener.onLearned(d.id, learned);
    }

    private void setOnline(String devId, boolean online) {
        Device d = repo.getByTuyaId(devId);
        if (d == null || d.online == online) return;
        d.online = online;
        EventLog.add(d.id, false, online ? "Online" : "Offline", "");
        repo.updateDevice(d);
    }

    private void readName(String devId) {
        Device d = repo.getByTuyaId(devId);
        DeviceBean b = bean(devId);
        if (d != null && b != null && b.getName() != null && !b.getName().equals(d.name)) repo.renameDevice(d.id, b.getName());
    }

    /** Mesh reports name a node, not a device. */
    private String deviceOfNode(String nodeId) {
        if (mesh == null || nodeId == null || mesh.getMeshSubDevList() == null) return null;
        for (DeviceBean b : mesh.getMeshSubDevList()) if (nodeId.equalsIgnoreCase(b.getNodeId())) return b.getDevId();
        return null;
    }

    private final IThingHomeDeviceStatusListener homeListener = new IThingHomeDeviceStatusListener() {
        @Override
        public void onDeviceDpUpdate(String devId, String dps) {
            ui(() -> {
                DeviceBean b = bean(devId);
                // Devices in the mesh report through meshListener.
                if (b != null && !(b.isSigMesh() && mesh != null)) report(devId, dps);
            });
        }

        @Override
        public void onDeviceStatusChanged(String devId, boolean online) {
            ui(() -> {
                DeviceBean b = bean(devId);
                setOnline(devId, online || (b != null && isOnline(b)));
            });
        }

        @Override
        public void onDeviceInfoUpdate(String devId) {
            ui(() -> readName(devId));
        }
    };

    private final IMeshDevListener meshListener = new IMeshDevListener() {
        @Override
        public void onDpUpdate(String nodeId, String dps, boolean fromLocal) {
            ui(() -> report(deviceOfNode(nodeId), dps));
        }

        @Override
        public void onStatusChanged(List<String> online, List<String> offline, String gatewayId) {
            ui(() -> {
                if (online != null) for (String node : online) setOnline(deviceOfNode(node), true);
                if (offline == null) return;
                for (String node : offline) {
                    String devId = deviceOfNode(node);
                    DeviceBean b = devId == null ? null : bean(devId);
                    // Out of the phone's reach, but perhaps still online through a gateway.
                    if (b != null) setOnline(devId, Boolean.TRUE.equals(b.getIsOnline()));
                }
            });
        }

        @Override
        public void onNetworkStatusChanged(String devId, boolean connected) {
        }

        @Override
        public void onRawDataUpdate(byte[] data) {
        }

        @Override
        public void onDevInfoUpdate(String devId) {
            ui(() -> readName(devId));
        }

        @Override
        public void onRemoved(String devId) {
            ui(() -> {
                Device d = repo.getByTuyaId(devId);
                if (d != null) repo.removeDevice(d.id);
            });
        }
    };

    // ------------------------------------------------------------------ commands

    private boolean send(Device d, String text, Command command) {
        DeviceBean b = d == null || !d.isSetUp() || !d.online ? null : bean(d.tuyaId);
        if (b == null) return false;
        Map<String, Object> dps = command.dps(mapper(b));
        if (dps.isEmpty()) {
            failed(d.tuyaId, "This product does not support it");
            return true;
        }
        String json = new JSONObject(dps).toJSONString();
        EventLog.add(d.id, true, text, json);
        String id = d.tuyaId;
        IResultCallback result = new IResultCallback() {
            @Override
            public void onSuccess() {
                // Not every mesh product confirms with a report, so an accepted command counts as done.
                ui(() -> {
                    Device now = repo.getByTuyaId(id);
                    DeviceBean nowBean = bean(id);
                    if (now == null || nowBean == null) return;
                    mapper(nowBean).apply(now, dps);
                    repo.updateDevice(now);
                });
            }

            @Override
            public void onError(String code, String error) {
                ui(() -> failed(id, TuyaSdk.text(code, error)));
            }
        };
        if (b.isSigMesh() && mesh != null) mesh.publishDps(b.getNodeId(), b.getCategory(), json, result);
        else if (ThingHomeSdk.getBleManager().isBleLocalOnline(id)) ThingHomeSdk.getBleManager().publishDps(id, json, result);
        else ThingHomeSdk.newDeviceInstance(id).publishDps(json, result);
        return true;
    }

    private interface Command {
        Map<String, Object> dps(DpMapper m);
    }

    private void failed(String devId, String error) {
        Device d = repo.getByTuyaId(devId);
        EventLog.add(d == null ? devId : d.id, false, "Failed", error);
        Toast.makeText(app, (d == null ? "Device" : d.name) + ": " + error, Toast.LENGTH_LONG).show();
        repo.refreshScreens(); // put the controls back to the real state
    }

    @Override
    public boolean setPower(Device d, boolean on) {
        return send(d, on ? "Turn on" : "Turn off", m -> m.power(d, on));
    }

    @Override
    public boolean setGang(Device d, int gang, boolean on) {
        return send(d, "Switch " + (gang + 1) + (on ? " on" : " off"), m -> m.gang(gang, on));
    }

    @Override
    public boolean setBrightness(Device d, int percent) {
        return send(d, "Brightness " + percent + "%", m -> m.brightness(percent));
    }

    @Override
    public boolean setColorTemp(Device d, int mode) {
        return send(d, "Light mode " + Device.CCT_NAMES[mode], m -> m.colorTemp(mode));
    }

    @Override
    public boolean press(Device d) {
        return send(d, "Press", DpMapper::press);
    }

    @Override
    public boolean moveCurtain(Device d, String action) {
        return send(d, "Curtain " + action, m -> m.curtain(action));
    }

    @Override
    public boolean setCurtain(Device d, int open) {
        return send(d, "Curtain " + open + "% open", m -> m.curtainPosition(d, open));
    }

    @Override
    public void rename(Device d, String name, Callback cb) {
        IResultCallback result = result(cb, () -> repo.renameDevice(d.id, name));
        if (inMesh(d)) mesh.renameMeshSubDev(d.tuyaId, name, result);
        else ThingHomeSdk.newDeviceInstance(d.tuyaId).renameDevice(name, result);
    }

    @Override
    public void remove(Device d, Callback cb) {
        if (d.tuyaId.isEmpty() || bean(d.tuyaId) == null) { // only a tile: Tuya does not know it
            repo.removeDevice(d.id);
            cb.onDone(null);
            return;
        }
        IResultCallback result = result(cb, () -> {
            mappers.remove(d.tuyaId);
            repo.removeDevice(d.id);
        });
        if (inMesh(d)) mesh.removeMeshSubDev(d.tuyaId, result);
        else ThingHomeSdk.newDeviceInstance(d.tuyaId).removeDevice(result);
    }

    @Override
    public String load(Device d) {
        DeviceBean b = bean(d.tuyaId);
        if (b == null) {
            d.online = false;
            repo.updateDevice(d);
            return "Your Tuya home has no device with this ID. Pair it first, or check the ID.";
        }
        d.copyStateFrom(toDevice(b));
        repo.updateDevice(d);
        return null;
    }

    @Override
    public List<Device> homeDevices() {
        List<Device> list = new ArrayList<>();
        List<DeviceBean> beans = homeId == 0 ? null : ThingHomeSdk.getDataInstance().getHomeDeviceList(homeId);
        if (beans != null) for (DeviceBean b : beans) list.add(toDevice(b));
        return list;
    }

    private IrListener irListener;

    @Override
    public void setIrListener(IrListener l) {
        irListener = l;
    }

    @Override
    public boolean sendIr(Device hub, String code, String description) {
        return send(hub, description, m -> m.irSend(code));
    }

    @Override
    public boolean learnIr(Device hub, boolean start) {
        return send(hub, start ? "Learn a button" : "Stop learning", m -> m.irLearn(start));
    }

    private boolean inMesh(Device d) {
        DeviceBean b = bean(d.tuyaId);
        return mesh != null && b != null && b.isSigMesh();
    }

    private IResultCallback result(Callback cb, Runnable onSuccess) {
        return new IResultCallback() {
            @Override
            public void onSuccess() {
                ui(() -> {
                    onSuccess.run();
                    cb.onDone(null);
                });
            }

            @Override
            public void onError(String code, String error) {
                ui(() -> cb.onDone(TuyaSdk.text(code, error)));
            }
        };
    }

    // ------------------------------------------------------------------ pairing

    @Override
    public DevicePairing newPairing(DevicePairing.Listener listener, boolean hubs) {
        return hubs ? new TuyaBlePairing(this, listener) : new TuyaPairing(this, listener);
    }

    SigMeshBean meshBean() {
        return meshBean;
    }

    long homeId() {
        return homeId;
    }

    /** The phone cannot search for new devices and stay connected to the mesh at the same time. */
    void setPairing(boolean on) {
        pairing = on;
        if (on) stopMeshNow();
        else startMesh();
    }

    /** Runs on the main thread, unless the user has signed out meanwhile. */
    private void ui(Runnable r) {
        TuyaSdk.onMain(() -> {
            if (!closed) r.run();
        });
    }
}
