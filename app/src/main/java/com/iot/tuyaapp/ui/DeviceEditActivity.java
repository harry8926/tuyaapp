package com.iot.tuyaapp.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.SwitchCompat;

import com.google.android.material.appbar.MaterialToolbar;
import com.iot.tuyaapp.R;
import com.iot.tuyaapp.control.Controllers;
import com.iot.tuyaapp.control.DeviceController;
import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.data.Session;
import com.iot.tuyaapp.ir.IrEncoder;
import com.iot.tuyaapp.ir.IrSender;
import com.iot.tuyaapp.mesh.MeshController;
import com.iot.tuyaapp.model.Device;
import com.iot.tuyaapp.model.DeviceType;
import com.iot.tuyaapp.model.Room;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

/** Properties of a device: name, room, and its Tuya device ID, or the IR hub and brand of an infrared appliance. */
public class DeviceEditActivity extends BaseActivity {
    private static final String EXTRA_ID = "device_id";
    private static final String NO_BRAND = "Not set (use learned buttons)";

    public static Intent intent(Context c, String deviceId) {
        return new Intent(c, DeviceEditActivity.class).putExtra(EXTRA_ID, deviceId);
    }

    private HomeRepository repo;
    private DeviceController controller;
    private IrSender sender;
    private String deviceId;
    private EditText name, tuyaId;
    private Spinner room, hub, brand, set;
    private TextView message;
    private SwitchCompat reversed;
    private List<Room> rooms;
    private List<Device> hubs;
    /** The name when the screen was opened. */
    private String oldName;
    private boolean pairing;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_device_edit);
        repo = HomeRepository.get(this);
        deviceId = getIntent().getStringExtra(EXTRA_ID);
        if (device() == null) {
            finish();
            return;
        }
        controller = Controllers.get(this);
        sender = new IrSender(this);
        ((MaterialToolbar) findViewById(R.id.toolbar)).setNavigationOnClickListener(v -> finish());
        name = findViewById(R.id.editName);
        tuyaId = findViewById(R.id.editTuyaId);
        room = findViewById(R.id.editRoom);
        hub = findViewById(R.id.editHub);
        brand = findViewById(R.id.editBrand);
        set = findViewById(R.id.editSet);
        message = findViewById(R.id.editMessage);
        reversed = findViewById(R.id.editReversed);
        findViewById(R.id.btnChoose).setOnClickListener(v -> chooseId());
        findViewById(R.id.btnPair).setOnClickListener(v -> pair());
        findViewById(R.id.btnPairOwn).setOnClickListener(v -> pairOwn());
        findViewById(R.id.btnSave).setOnClickListener(v -> save());
        findViewById(R.id.btnRemove).setOnClickListener(v -> {
            if (device() != null) RoomActivity.confirmRemove(this, device(), this::finish);
        });
        show(device());
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (device() == null) {
            finish();
            return;
        }
        controller.startUpdates();
        if (pairing) { // back from the pairing screen
            pairing = false;
            show(device());
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (controller != null) controller.stopUpdates();
    }

    private Device device() {
        return repo.isOpen() ? repo.getDevice(deviceId) : null;
    }

    private void show(Device d) {
        TextView type = findViewById(R.id.editType);
        type.setText(d.type.label);
        oldName = d.name;
        name.setText(d.name);
        rooms = repo.getRooms();
        List<String> names = new ArrayList<>();
        int selected = 0;
        for (Room r : rooms) {
            if (r.id.equals(d.roomId)) selected = names.size();
            names.add(r.name);
        }
        Ui.fill(room, names, selected, null);

        Ui.show(findViewById(R.id.sectionId), !d.isRemote());
        tuyaId.setText(d.tuyaId);
        Session session = new Session(this);
        boolean ownPossible = !session.isDemo() && MeshController.supports(d.type);
        Ui.show(findViewById(R.id.btnPairOwn), ownPossible);
        Ui.show(findViewById(R.id.btnPair), !session.isLocal());
        ((TextView) findViewById(R.id.btnChoose)).setText(session.isLocal() ? "Choose from my paired devices" : "Choose from my Tuya home");
        Ui.show(reversed, d.type == DeviceType.CURTAIN_MOTOR);
        reversed.setChecked(d.curtainReversed);
        Ui.show(findViewById(R.id.sectionIr), d.isRemote());
        if (d.isRemote()) showHubs(d);
        boolean hasBrands = d.type == DeviceType.AIR_CONDITIONER || sender.brands(d.type).length() > 0;
        Ui.show(findViewById(R.id.sectionBrand), hasBrands);
        if (hasBrands) showBrands(d);
        message.setText(d.isRemote() || d.isSetUp() ? ""
                : !session.isLocal() ? "Set the device ID: type it, choose it from your Tuya home, or pair a new device."
                : ownPossible ? "Pair a new device, or choose one that is already paired."
                : "This kind of device needs a Tuya account. Without one, lamps, wall switches, relays and plugs can be paired.");
    }

    private void showHubs(Device d) {
        hubs = repo.getIrHubs();
        List<String> names = new ArrayList<>();
        names.add("Not set");
        int selected = 0;
        for (Device h : hubs) {
            if (h.id.equals(d.hubId)) selected = names.size();
            Room r = repo.getRoom(h.roomId);
            names.add(h.name + (r == null ? "" : " · " + r.name));
        }
        Ui.fill(hub, names, selected, null);
        ((TextView) findViewById(R.id.hubHint)).setText(hubs.isEmpty()
                ? "There is no IR hub yet. Add \"IR hub\" to a room first."
                : "The hub must be in the same room as the appliance and see it: infrared does not pass walls.");
    }

    private void showBrands(Device d) {
        List<String> names = new ArrayList<>();
        names.add(NO_BRAND);
        int selected;
        if (d.type == DeviceType.AIR_CONDITIONER) {
            for (int i = 1; i < IrEncoder.AC_BRANDS.length; i++) names.add(IrEncoder.AC_BRANDS[i]);
            selected = Math.min(names.size() - 1, d.ir.optInt("acBrand"));
        } else {
            JSONArray all = sender.brands(d.type);
            for (int i = 0; i < all.length(); i++) names.add(all.optJSONObject(i).optString("name"));
            selected = Math.max(0, names.indexOf(d.ir.optString("brand")));
        }
        Ui.fill(brand, names, selected, i -> showSets(d.type, i, 0));
        showSets(d.type, selected, d.ir.optInt("set"));
    }

    private void showSets(DeviceType type, int brandIndex, int selected) {
        int n = type == DeviceType.TV && brandIndex > 0
                ? sender.brands(type).optJSONObject(brandIndex - 1).optJSONArray("sets").length() : 0;
        Ui.show(findViewById(R.id.sectionSet), n > 1);
        List<String> names = new ArrayList<>();
        for (int i = 1; i <= Math.max(1, n); i++) names.add("Set " + i + (i == 1 ? " (most common)" : ""));
        Ui.fill(set, names, Math.min(names.size() - 1, selected), null);
    }

    // ------------------------------------------------------------------ device ID

    private void chooseId() {
        List<Device> list = controller.homeDevices();
        if (list.isEmpty()) {
            message.setText(new Session(this).isLocal() ? "There are no paired devices yet. Pair a new device first."
                    : "Your Tuya home has no devices yet, or it is not loaded. Pair a new device first.");
            return;
        }
        String[] items = new String[list.size()];
        for (int i = 0; i < items.length; i++) {
            Device d = list.get(i);
            Device used = repo.getByTuyaId(d.tuyaId);
            items[i] = d.name + " (" + d.type.label + ")\n" + d.tuyaId
                    + (used == null ? "" : used.id.equals(deviceId) ? " · this device" : " · in use: " + used.name);
        }
        new AlertDialog.Builder(this).setTitle("My paired devices")
                .setItems(items, (dialog, i) -> {
                    tuyaId.setText(list.get(i).tuyaId);
                    message.setText("Tap Save to use this ID.");
                })
                .setNegativeButton("Cancel", null).show();
    }

    private void pair() {
        saveSettings();
        pairing = true;
        startActivity(PairActivity.intent(this, deviceId));
    }

    private void pairOwn() {
        saveSettings();
        pairing = true;
        startActivity(PairActivity.ownKeys(this, deviceId));
    }

    // ------------------------------------------------------------------ saving

    private void save() {
        Device d = device();
        if (d == null) return;
        String id = tuyaId.getText().toString().trim();
        if (d.isRemote() || id.equals(d.tuyaId)) {
            saveSettings();
            finish();
            return;
        }
        if (!id.isEmpty() && !id.matches("[A-Za-z0-9_-]{4,64}")) {
            message.setText("A device ID has only letters and digits, for example bf1234567890abcdefghij.");
            return;
        }
        Device other = repo.getByTuyaId(id);
        if (other != null && other != d) {
            Dialogs.confirm(this, "ID already in use", "\"" + other.name + "\" has this ID. Its tile is replaced by this one.",
                    "Replace", () -> link(id));
        } else {
            link(id);
        }
    }

    private void link(String id) {
        Device d = device();
        repo.link(d, id);
        String problem = id.isEmpty() ? null : controller.load(d);
        saveSettings(); // after load(), which takes the name from Tuya
        if (problem == null) finish();
        else message.setText("Saved. " + problem);
    }

    private void saveSettings() {
        Device d = device();
        if (d == null) return;
        if (room.getSelectedItemPosition() >= 0) repo.moveDeviceToRoom(d.id, rooms.get(room.getSelectedItemPosition()).id);
        if (d.isRemote()) saveIr(d);
        if (d.type == DeviceType.CURTAIN_MOTOR && d.curtainReversed != reversed.isChecked()) {
            d.curtainReversed = reversed.isChecked();
            d.openPercent = 100 - d.openPercent;
            repo.updateDevice(d);
        }
        String text = name.getText().toString().trim();
        if (text.isEmpty() || text.equals(oldName) || text.equals(d.name)) return;
        oldName = text;
        if (d.isRemote() || !d.isSetUp()) {
            repo.renameDevice(d.id, text);
            return;
        }
        Context app = getApplicationContext();
        controller.rename(d, text, error -> {
            if (error != null) Toast.makeText(app, "Not renamed: " + error, Toast.LENGTH_LONG).show();
        });
    }

    private void saveIr(Device d) {
        int h = hub.getSelectedItemPosition();
        d.hubId = h <= 0 ? "" : hubs.get(h - 1).id;
        int b = brand.getSelectedItemPosition();
        try {
            if (d.type == DeviceType.AIR_CONDITIONER) {
                d.ir.put("acBrand", Math.max(0, b));
            } else if (findViewById(R.id.sectionBrand).getVisibility() == View.VISIBLE) {
                d.ir.put("brand", b <= 0 ? null : brand.getSelectedItem());
                d.ir.put("set", Math.max(0, set.getSelectedItemPosition()));
            }
        } catch (JSONException e) {
            throw new IllegalStateException(e); // only for NaN
        }
        repo.updateDevice(d);
    }
}
