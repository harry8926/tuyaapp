package com.iot.tuyaapp.data;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.AtomicFile;
import android.util.Log;

import com.iot.tuyaapp.mesh.MeshController;
import com.iot.tuyaapp.mesh.MeshKeys;
import com.iot.tuyaapp.mesh.MeshNode;
import com.iot.tuyaapp.model.Alarm;
import com.iot.tuyaapp.model.Caps;
import com.iot.tuyaapp.model.Device;
import com.iot.tuyaapp.model.DeviceType;
import com.iot.tuyaapp.model.Room;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Rooms, devices and alarms of the signed-in user, stored as JSON in the app's private files.
 * All methods must be called on the main thread; listeners are called synchronously.
 */
public final class HomeRepository {

    public interface Listener {
        void onHomeChanged();
    }

    public interface AlarmListener {
        void onNewAlarm(Alarm alarm, Device device);
    }

    private static final String TAG = "HomeRepository";
    private static final int MAX_ALARMS = 200;

    private static HomeRepository instance;

    public static synchronized HomeRepository get(Context context) {
        if (instance == null) {
            instance = new HomeRepository(context.getApplicationContext());
        }
        return instance;
    }

    private final Context app;
    private final List<Room> rooms = new ArrayList<>();
    private final List<Device> devices = new ArrayList<>();
    private final List<Alarm> alarms = new ArrayList<>();
    private final List<Listener> listeners = new ArrayList<>();
    private AlarmListener alarmListener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final OfflineWatch offline = new OfflineWatch();
    private String user;
    private boolean simulation = true;

    private HomeRepository(Context app) {
        this.app = app;
    }

    // ------------------------------------------------------------------ session

    /** @param demo fill an empty home with example devices; else it gets one empty room */
    public void open(String username, boolean demo) {
        if (username.equals(user)) return;
        user = username;
        offline.clear();
        rooms.clear();
        devices.clear();
        alarms.clear();
        simulation = true;
        load();
        if (rooms.isEmpty()) {
            if (demo) seed();
            else rooms.add(new Room(newId(), "Living Room", 0, 0));
            save();
        }
        notifyChanged();
        main.removeCallbacks(checkOffline);
        main.post(checkOffline); // devices may be missing since the last time
    }

    public void close() {
        main.removeCallbacks(checkOffline);
        offline.clear();
        user = null;
        alarmListener = null;
        rooms.clear();
        devices.clear();
        alarms.clear();
    }

    public boolean isOpen() {
        return user != null;
    }

    public void addListener(Listener l) {
        if (!listeners.contains(l)) listeners.add(l);
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    public void setAlarmListener(AlarmListener l) {
        alarmListener = l;
    }

    public boolean isSimulation() {
        return simulation;
    }

    public void setSimulation(boolean on) {
        simulation = on;
        notifyChanged();
    }

    // ------------------------------------------------------------------ rooms

    public List<Room> getRooms() {
        List<Room> list = new ArrayList<>(rooms);
        Collections.sort(list, (a, b) -> Integer.compare(a.position, b.position));
        return list;
    }

    public Room getRoom(String id) {
        for (Room r : rooms) if (r.id.equals(id)) return r;
        return null;
    }

    public Room addRoom(String name, int colorIndex) {
        Room r = new Room(newId(), name, colorIndex, rooms.size());
        rooms.add(r);
        notifyChanged();
        return r;
    }

    public void renameRoom(String id, String name) {
        Room r = getRoom(id);
        if (r == null) return;
        r.name = name;
        notifyChanged();
    }

    /** The colour replaces a picture. */
    public void setRoomColor(String id, int colorIndex) {
        Room r = getRoom(id);
        if (r == null) return;
        r.colorIndex = colorIndex;
        dropImage(r);
        notifyChanged();
    }

    /** Folder of the rooms' background pictures. */
    public File roomImageDir() {
        return new File(app.getFilesDir(), "room_images");
    }

    /** @param fileName a picture that was just written to {@link #roomImageDir()} */
    public void setRoomImage(String id, String fileName) {
        Room r = getRoom(id);
        if (r == null) return;
        dropImage(r);
        r.image = fileName;
        notifyChanged();
    }

    private void dropImage(Room r) {
        if (!r.image.isEmpty() && !new File(roomImageDir(), r.image).delete()) Log.w(TAG, "Picture was already gone");
        r.image = "";
    }

    /** Deletes the room; its devices move to the first other room. The last room cannot be deleted. */
    public boolean deleteRoom(String id) {
        return deleteRooms(Collections.singletonList(id));
    }

    /** The room that takes over the devices when these rooms are deleted; null if no room would be left. */
    public Room roomAfterDeleting(Collection<String> ids) {
        for (Room r : getRooms()) if (!ids.contains(r.id)) return r;
        return null;
    }

    /** Deletes several rooms at once; their devices move to the first room that stays. */
    public boolean deleteRooms(Collection<String> ids) {
        Room target = roomAfterDeleting(ids);
        if (target == null) return false;
        boolean any = false;
        for (Room r : getRooms()) {
            if (!ids.contains(r.id)) continue;
            for (Device d : getDevices(r.id)) {
                d.position = getDevices(target.id).size();
                d.roomId = target.id;
                for (Alarm a : alarms) if (a.deviceId.equals(d.id)) a.roomId = target.id;
            }
            dropImage(r);
            rooms.remove(r);
            any = true;
        }
        if (!any) return false;
        List<String> order = new ArrayList<>();
        for (Room room : getRooms()) order.add(room.id);
        applyRoomOrder(order);
        notifyChanged();
        return true;
    }

    public void reorderRooms(List<String> orderedIds) {
        applyRoomOrder(orderedIds);
        notifyChanged();
    }

    private void applyRoomOrder(List<String> orderedIds) {
        for (int i = 0; i < orderedIds.size(); i++) {
            Room r = getRoom(orderedIds.get(i));
            if (r != null) r.position = i;
        }
    }

    // ------------------------------------------------------------------ devices

    public List<Device> getDevices(String roomId) {
        List<Device> list = new ArrayList<>();
        for (Device d : devices) if (d.roomId.equals(roomId)) list.add(d);
        Collections.sort(list, (a, b) -> Integer.compare(a.position, b.position));
        return list;
    }

    public List<Device> getAllDevices() {
        return new ArrayList<>(devices);
    }

    public Device getDevice(String id) {
        for (Device d : devices) if (d.id.equals(id)) return d;
        return null;
    }

    public Device getByTuyaId(String tuyaId) {
        if (tuyaId == null || tuyaId.isEmpty()) return null;
        for (Device d : devices) if (d.tuyaId.equals(tuyaId)) return d;
        return null;
    }

    public List<Device> getIrHubs() {
        List<Device> list = new ArrayList<>();
        for (Device d : devices) if (d.type.has(Caps.IR_HUB)) list.add(d);
        return list;
    }

    /** Adds a tile without a device ID; the user sets the ID, or the IR hub, in its properties. */
    public Device addDevice(DeviceType type, String roomId) {
        Device d = new Device();
        d.id = newId();
        d.type = type;
        d.model = "-";
        d.added = true;
        int n = 0;
        for (Device other : devices) if (other.type == type) n++;
        d.name = n == 0 ? type.label : type.label + " " + (n + 1);
        List<Device> hubs = getIrHubs();
        if (d.isRemote() && hubs.size() == 1) d.hubId = hubs.get(0).id;
        place(d, roomId);
        notifyChanged();
        return d;
    }

    /** Gives a tile its Tuya device ID ("" removes it). A second tile with the same ID is merged into this one. */
    public void link(Device d, String tuyaId) {
        Device other = getByTuyaId(tuyaId);
        if (other != null && other != d) {
            for (Device r : devices) if (r.hubId.equals(other.id)) r.hubId = d.id;
            devices.remove(other);
            offline.remove(other.id);
            removeAlarmsOf(other.id);
            renumber(other.roomId);
        }
        if (!tuyaId.equals(d.tuyaId)) removeAlarmsOf(d.id);
        d.tuyaId = tuyaId;
        notifyChanged();
    }

    private void place(Device d, String roomId) {
        d.roomId = roomId;
        d.position = getDevices(roomId).size();
        d.updatedAt = System.currentTimeMillis();
        devices.add(d);
    }

    /** The room with this name; created when missing. */
    private Room roomNamed(String name) {
        for (Room r : rooms) if (r.name.equalsIgnoreCase(name)) return r;
        Room r = new Room(newId(), name, rooms.size() % 6, rooms.size());
        rooms.add(r);
        return r;
    }

    /**
     * Rooms and devices for another phone.
     *
     * @param learned also the learned infrared buttons; they are too long for QR codes
     */
    public HomeShare share(boolean learned) {
        HomeShare h = new HomeShare();
        List<Device> order = new ArrayList<>();
        for (Room r : getRooms()) {
            HomeShare.SharedRoom s = new HomeShare.SharedRoom();
            s.name = r.name;
            s.color = r.colorIndex;
            h.rooms.add(s);
            order.addAll(getDevices(r.id));
        }
        List<Room> all = getRooms();
        for (Device d : order) {
            HomeShare.SharedDevice s = new HomeShare.SharedDevice();
            s.name = d.name;
            s.type = d.type.name();
            s.model = d.model;
            s.id = d.tuyaId;
            s.room = all.indexOf(getRoom(d.roomId));
            s.hub = order.indexOf(getDevice(d.hubId));
            s.gangs = d.gangs.length;
            s.missing = d.missing;
            s.alarm = d.alarmEnabled;
            s.reversed = d.curtainReversed;
            s.tempMin = d.tempMin;
            s.tempMax = d.tempMax;
            if (d.isRemote()) {
                try {
                    JSONObject ir = new JSONObject(d.ir.toString());
                    if (!learned) ir.remove("learned");
                    s.ir = ir.toString();
                } catch (JSONException e) {
                    Log.w(TAG, "Remote not shared", e);
                }
            }
            h.devices.add(s);
        }
        return h;
    }

    /**
     * Adds shared rooms and devices that are not here yet. What is already in this home stays as it is.
     *
     * @param keys the own mesh keys of this phone after the import, or null
     * @return how many rooms and devices were added
     */
    public int[] addShared(HomeShare h, MeshKeys keys) {
        int roomsBefore = rooms.size(), devicesBefore = devices.size();
        List<Room> target = new ArrayList<>();
        for (HomeShare.SharedRoom s : h.rooms) {
            boolean known = false;
            for (Room r : rooms) known |= r.name.equalsIgnoreCase(s.name);
            Room r = roomNamed(s.name);
            if (!known) r.colorIndex = s.color;
            target.add(r);
        }
        List<Device> here = new ArrayList<>();
        for (HomeShare.SharedDevice s : h.devices) {
            Room room = target.get(s.room);
            Device d = findShared(s, room);
            if (d == null) {
                d = fromShared(s, keys);
                place(d, room.id);
            }
            here.add(d);
        }
        for (int i = 0; i < here.size(); i++) {
            Device d = here.get(i);
            int hub = h.devices.get(i).hub;
            if (d.isRemote() && d.hubId.isEmpty() && hub >= 0) d.hubId = here.get(hub).id;
        }
        notifyChanged();
        return new int[]{rooms.size() - roomsBefore, devices.size() - devicesBefore};
    }

    /** Tiles that were shared before the keys arrived learn what the keys know about them. */
    public void completeOwn(MeshKeys keys) {
        if (keys == null) return;
        for (Device d : devices) {
            MeshNode n = keys.byId(d.tuyaId);
            if (n == null || !d.link.isEmpty()) continue;
            Device known = MeshController.describe(keys, n, d.type);
            known.name = d.name;
            d.copyStateFrom(known);
        }
        notifyChanged();
    }

    /** The same device by its ID; one without an ID, such as a TV, by name, type and room. */
    private Device findShared(HomeShare.SharedDevice s, Room room) {
        if (!s.id.isEmpty()) return getByTuyaId(s.id);
        for (Device d : devices) {
            if (d.tuyaId.isEmpty() && d.roomId.equals(room.id) && d.type.name().equals(s.type) && d.name.equals(s.name)) return d;
        }
        return null;
    }

    private static Device fromShared(HomeShare.SharedDevice s, MeshKeys keys) {
        MeshNode node = keys == null ? null : keys.byId(s.id);
        Device d;
        if (node != null) {
            d = MeshController.describe(keys, node, DeviceType.parse(s.type));
        } else {
            d = new Device();
            d.type = DeviceType.parse(s.type);
            d.tuyaId = s.id;
            d.model = s.model;
            d.missing = s.missing;
            if (s.gangs > 1) d.gangs = new boolean[s.gangs];
            d.online = s.id.isEmpty(); // until Tuya reports it
        }
        d.id = newId();
        d.added = true;
        d.name = s.name.isEmpty() ? d.type.label : s.name;
        d.alarmEnabled = s.alarm;
        d.curtainReversed = s.reversed;
        d.tempMin = s.tempMin;
        d.tempMax = s.tempMax;
        if (!s.ir.isEmpty()) {
            try {
                d.ir = new JSONObject(s.ir);
            } catch (JSONException e) {
                Log.w(TAG, "Remote without settings", e);
            }
        }
        return d;
    }

    /**
     * Makes the home contain these devices, as Tuya reports them, and no others except those the user added. The user's own settings (room,
     * order, alarm limits) of known devices stay. New devices go to the room they have in the Tuya home.
     *
     * @param cloudRooms Tuya device id -> name of its room in the Tuya home
     */
    public void sync(Collection<Device> current, Map<String, String> cloudRooms) {
        Set<String> ids = new HashSet<>();
        for (Device n : current) {
            ids.add(n.tuyaId);
            Device d = getByTuyaId(n.tuyaId);
            if (d == null) {
                String room = cloudRooms.get(n.tuyaId);
                place(n, room == null || room.trim().isEmpty() ? getRooms().get(0).id : roomNamed(room.trim()).id);
                d = n;
            } else {
                d.copyStateFrom(n);
            }
            evaluateAlarms(d);
        }
        for (Device d : getAllDevices()) {
            if (d.tuyaId.isEmpty() || ids.contains(d.tuyaId) || MeshKeys.isOwnId(d.tuyaId)) continue; // Tuya does not know own-key devices
            if (d.added) {
                d.online = false;
            } else {
                drop(d);
            }
        }
        notifyChanged();
    }

    public void removeDevice(String id) {
        Device d = getDevice(id);
        if (d == null) return;
        drop(d);
        notifyChanged();
    }

    private void drop(Device d) {
        devices.remove(d);
        offline.remove(d.id);
        removeAlarmsOf(d.id);
        renumber(d.roomId);
        for (Device r : devices) if (r.hubId.equals(d.id)) r.hubId = "";
    }

    public void reorderDevices(String roomId, List<String> orderedIds) {
        for (int i = 0; i < orderedIds.size(); i++) {
            Device d = getDevice(orderedIds.get(i));
            if (d != null && d.roomId.equals(roomId)) d.position = i;
        }
        notifyChanged();
    }

    public void moveDeviceToRoom(String deviceId, String roomId) {
        Device d = getDevice(deviceId);
        if (d == null || d.roomId.equals(roomId) || getRoom(roomId) == null) return;
        String oldRoom = d.roomId;
        d.position = getDevices(roomId).size();
        d.roomId = roomId;
        renumber(oldRoom);
        for (Alarm a : alarms) if (a.deviceId.equals(deviceId)) a.roomId = roomId;
        notifyChanged();
    }

    /**
     * Average temperature and humidity of the room's online temperature sensors, or null when the room
     * has none: {temperature, humidity}.
     */
    public double[] roomClimate(String roomId) {
        double t = 0, h = 0;
        int n = 0;
        for (Device d : devices) {
            if (d.roomId.equals(roomId) && d.online && d.has(Caps.TEMP)) {
                t += d.temperature;
                h += d.humidity;
                n++;
            }
        }
        return n == 0 ? null : new double[]{t / n, h / n};
    }

    public void renameDevice(String id, String name) {
        Device d = getDevice(id);
        if (d == null) return;
        d.name = name;
        notifyChanged();
    }

    /** Call after changing a device's state or settings. */
    public void updateDevice(Device d) {
        d.updatedAt = System.currentTimeMillis();
        evaluateAlarms(d);
        notifyChanged();
    }

    /** Like {@link #updateDevice} for many devices, with a single change notification. */
    public void updateDevices(Collection<Device> changed) {
        long now = System.currentTimeMillis();
        for (Device d : changed) {
            d.updatedAt = now;
            evaluateAlarms(d);
        }
        notifyChanged();
    }

    private void renumber(String roomId) {
        List<Device> list = getDevices(roomId);
        for (int i = 0; i < list.size(); i++) list.get(i).position = i;
    }

    // ------------------------------------------------------------------ alarms

    public List<Alarm> getAlarms() {
        List<Alarm> list = new ArrayList<>(alarms);
        Collections.sort(list, (a, b) -> Long.compare(b.time, a.time));
        return list;
    }

    public List<Alarm> getAlarmsOf(String deviceId) {
        List<Alarm> list = new ArrayList<>();
        for (Alarm a : getAlarms()) if (a.deviceId.equals(deviceId)) list.add(a);
        return list;
    }

    public int unacknowledgedCount() {
        int n = 0;
        for (Alarm a : alarms) if (!a.acknowledged) n++;
        return n;
    }

    public int unacknowledgedCount(String roomId) {
        int n = 0;
        for (Alarm a : alarms) if (!a.acknowledged && a.roomId.equals(roomId)) n++;
        return n;
    }

    /** IDs of devices that have an alarm the user has not acknowledged yet. */
    public Set<String> alarmedDeviceIds() {
        Set<String> ids = new HashSet<>();
        for (Alarm a : alarms) if (!a.acknowledged) ids.add(a.deviceId);
        return ids;
    }

    public void acknowledge(String alarmId) {
        for (Alarm a : alarms) {
            if (a.id.equals(alarmId)) {
                a.acknowledged = true;
                notifyChanged();
                return;
            }
        }
    }

    public void acknowledgeAll() {
        for (Alarm a : alarms) a.acknowledged = true;
        notifyChanged();
    }

    /** Removes alarms that are acknowledged and whose condition has cleared. */
    public void clearHistory() {
        for (Iterator<Alarm> it = alarms.iterator(); it.hasNext(); ) {
            Alarm a = it.next();
            if (a.acknowledged && !a.active) it.remove();
        }
        notifyChanged();
    }

    private void removeAlarmsOf(String deviceId) {
        for (Iterator<Alarm> it = alarms.iterator(); it.hasNext(); ) {
            if (it.next().deviceId.equals(deviceId)) it.remove();
        }
    }

    private void evaluateAlarms(Device d) {
        if (d.isRemote()) return; // the hub raises the alarm
        checkOffline(d);
        if (d.has(Caps.BATTERY)) {
            check(d, Alarm.BATTERY_LOW, d.online && d.battery <= 15,
                    d.name + " battery is low (" + d.battery + "%)");
        }
        if (d.has(Caps.DOOR)) {
            check(d, Alarm.DOOR_OPEN, d.alarmEnabled && d.online && d.doorOpen, d.name + " was opened");
        }
        if (d.has(Caps.TEMP)) {
            check(d, Alarm.TEMP_HIGH, d.alarmEnabled && d.online && d.temperature > d.tempMax,
                    String.format(Locale.US, "%s: temperature %.1f°C is above %.1f°C", d.name, d.temperature, d.tempMax));
            check(d, Alarm.TEMP_LOW, d.alarmEnabled && d.online && d.temperature < d.tempMin,
                    String.format(Locale.US, "%s: temperature %.1f°C is below %.1f°C", d.name, d.temperature, d.tempMin));
        }
    }

    private void checkOffline(Device d) {
        if (!d.isSetUp()) {
            offline.remove(d.id);
            check(d, Alarm.OFFLINE, false, "");
            return;
        }
        long now = SystemClock.elapsedRealtime();
        if (offline.set(d.id, MeshKeys.isOwnId(d.tuyaId) ? "own" : "tuya", d.online, now)) {
            main.postDelayed(checkOffline, OfflineWatch.WAIT_MS + 500);
        }
        if (d.online) check(d, Alarm.OFFLINE, false, "");
        else if (offline.isAlarm(d.id, now)) check(d, Alarm.OFFLINE, true, d.name + " is offline");
        // else: not known yet, an earlier alarm stays
    }

    private final Runnable checkOffline = () -> {
        for (Device d : new ArrayList<>(devices)) if (!d.isRemote()) checkOffline(d);
        if (isOpen()) notifyChanged();
    };

    /** Raises an alarm when a condition starts, and marks it resolved when the condition ends. */
    private void check(Device d, String kind, boolean condition, String message) {
        Alarm current = null;
        for (Alarm a : alarms) {
            if (a.active && a.deviceId.equals(d.id) && a.kind.equals(kind)) {
                current = a;
                break;
            }
        }
        if (condition && current == null) {
            Alarm a = new Alarm();
            a.id = newId();
            a.deviceId = d.id;
            a.roomId = d.roomId;
            a.kind = kind;
            a.message = message;
            a.time = System.currentTimeMillis();
            alarms.add(a);
            trimAlarms();
            if (alarmListener != null) alarmListener.onNewAlarm(a, d);
        } else if (!condition && current != null) {
            current.active = false;
        }
    }

    private void trimAlarms() {
        if (alarms.size() <= MAX_ALARMS) return;
        List<Alarm> sorted = getAlarms();
        for (int i = MAX_ALARMS; i < sorted.size(); i++) alarms.remove(sorted.get(i));
    }

    // ------------------------------------------------------------------ storage

    /** Tells the screens to redraw, e.g. because the connection state changed. */
    public void refreshScreens() {
        for (Listener l : new ArrayList<>(listeners)) l.onHomeChanged();
    }

    private void notifyChanged() {
        for (Device d : devices) { // an infrared appliance can be reached when its hub can
            Device hub = d.isRemote() ? getDevice(d.hubId) : null;
            if (d.isRemote()) d.online = hub == null || (hub.isSetUp() && hub.online);
        }
        save();
        for (Listener l : new ArrayList<>(listeners)) l.onHomeChanged();
    }

    private AtomicFile file() {
        return new AtomicFile(new File(app.getFilesDir(), "home_" + user.replaceAll("[^A-Za-z0-9_-]", "_") + ".json"));
    }

    private void load() {
        AtomicFile f = file();
        if (!f.getBaseFile().exists()) return;
        try {
            JSONObject o = new JSONObject(new String(f.readFully(), StandardCharsets.UTF_8));
            simulation = o.optBoolean("simulation", true);
            JSONArray r = o.optJSONArray("rooms");
            JSONArray d = o.optJSONArray("devices");
            JSONArray a = o.optJSONArray("alarms");
            if (r != null) for (int i = 0; i < r.length(); i++) rooms.add(Room.fromJson(r.getJSONObject(i)));
            if (d != null) for (int i = 0; i < d.length(); i++) devices.add(Device.fromJson(d.getJSONObject(i)));
            if (a != null) for (int i = 0; i < a.length(); i++) alarms.add(Alarm.fromJson(a.getJSONObject(i)));
        } catch (IOException | JSONException e) {
            Log.w(TAG, "Could not read home data", e);
        }
    }

    private void save() {
        if (user == null) return;
        AtomicFile f = file();
        FileOutputStream out = null;
        try {
            JSONObject o = new JSONObject();
            o.put("simulation", simulation);
            JSONArray r = new JSONArray();
            for (Room room : rooms) r.put(room.toJson());
            JSONArray d = new JSONArray();
            for (Device device : devices) d.put(device.toJson());
            JSONArray a = new JSONArray();
            for (Alarm alarm : alarms) a.put(alarm.toJson());
            o.put("rooms", r);
            o.put("devices", d);
            o.put("alarms", a);
            out = f.startWrite();
            out.write(o.toString().getBytes(StandardCharsets.UTF_8));
            f.finishWrite(out);
        } catch (IOException | JSONException e) {
            if (out != null) f.failWrite(out);
            Log.w(TAG, "Could not save home data", e);
        }
    }

    /** First sign-in: three rooms with devices from the catalog. */
    private void seed() {
        Room living = new Room(newId(), "Living Room", 0, 0);
        Room kitchen = new Room(newId(), "Kitchen", 1, 1);
        Room bedroom = new Room(newId(), "Bedroom", 2, 2);
        rooms.add(living);
        rooms.add(kitchen);
        rooms.add(bedroom);

        example(DeviceType.LAMP, "RGBCW bulb E27", "Ceiling Light", living, 1).on = true;
        example(DeviceType.SMART_PLUG, "Mesh plug 16 A", "TV Plug", living, 1);
        example(DeviceType.TEMP_SENSOR, "T&H sensor LCD", "Climate", living, 1);
        example(DeviceType.DOOR_SENSOR, "Contact sensor", "Front Door", living, 1);
        example(DeviceType.GATEWAY, "Mesh gateway", "Mesh Gateway", living, 1);

        Device hub = example(DeviceType.IR_HUB, "MHUB-YR-W-IR", "IR Hub", living, 1);
        remote(DeviceType.TV, "TV", living, hub, "brand", "Samsung");
        remote(DeviceType.AIR_CONDITIONER, "Air Conditioner", living, hub, "acBrand", 2);

        example(DeviceType.LAMP, "RGBCW bulb E27", "Pantry Light", kitchen, 1);
        example(DeviceType.RELAY, "Mesh relay module", "Cooker Hood", kitchen, 1);
        example(DeviceType.FINGERBOT, "Fingerbot", "Coffee Maker", kitchen, 1);

        example(DeviceType.LAMP, "RGBCW bulb E27", "Nightstand", bedroom, 1);
        example(DeviceType.WALL_SWITCH, "Mesh switch 3 gang", "Wall Switch", bedroom, 3);
        example(DeviceType.CURTAIN_MOTOR, "Curtain motor", "Curtain", bedroom, 1).openPercent = 60;
        example(DeviceType.TEMP_SENSOR, "T&H sensor LCD", "Bedroom Climate", bedroom, 1).temperature = 21.0;
    }

    private Device example(DeviceType type, String model, String name, Room room, int gangs) {
        Device d = new Device();
        d.id = newId();
        d.type = type;
        d.model = model;
        d.name = name;
        d.link = "Demo";
        d.tuyaId = "demo-" + (devices.size() + 1);
        if (gangs > 1) d.gangs = new boolean[gangs];
        place(d, room.id);
        return d;
    }

    private void remote(DeviceType type, String name, Room room, Device hub, String key, Object value) {
        Device d = example(type, "-", name, room, 1);
        d.tuyaId = "";
        d.hubId = hub.id;
        try {
            d.ir.put(key, value);
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String newId() {
        return UUID.randomUUID().toString();
    }
}
