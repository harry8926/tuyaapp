package com.iot.tuyaapp.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.SwitchCompat;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.iot.tuyaapp.R;
import com.iot.tuyaapp.control.Controllers;
import com.iot.tuyaapp.control.DeviceController;
import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.ir.IrEncoder;
import com.iot.tuyaapp.ir.IrSender;
import com.iot.tuyaapp.model.Device;
import com.iot.tuyaapp.model.DeviceType;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The remote control of one TV, air conditioner or other infrared appliance. Its settings are in {@link Device#ir}. */
public class IrRemoteActivity extends BaseActivity implements HomeRepository.Listener, DeviceController.IrListener {
    private static final String EXTRA_ID = "device_id";
    private static final int LEARN_SECONDS = 25;

    public static Intent intent(Context c, String deviceId) {
        return new Intent(c, IrRemoteActivity.class).putExtra(EXTRA_ID, deviceId);
    }

    private static final int[] MODES = {R.id.acCool, R.id.acHeat, R.id.acFanMode, R.id.acAuto, R.id.acDry};
    private static final int[] FANS = {R.id.fanAuto, R.id.fanLow, R.id.fanMed, R.id.fanHigh};

    /** The TV keypad: {key in ir_codes.json, text}. */
    private static final String[][][] TV_ROWS = {
            {{"power", "Power"}, {"source", "Source"}, {"mute", "Mute"}},
            {{"volup", "Vol +"}, {"up", "▲"}, {"chup", "Ch +"}},
            {{"left", "◀"}, {"ok", "OK"}, {"right", "▶"}},
            {{"voldn", "Vol −"}, {"down", "▼"}, {"chdn", "Ch −"}},
            {{"back", "Back"}, {"home", "Home"}, {"menu", "Menu"}},
            {{"1", "1"}, {"2", "2"}, {"3", "3"}},
            {{"4", "4"}, {"5", "5"}, {"6", "6"}},
            {{"7", "7"}, {"8", "8"}, {"9", "9"}},
            {{"info", "Info"}, {"0", "0"}, {"exit", "Exit"}}};

    private final Handler main = new Handler(Looper.getMainLooper());
    private HomeRepository repo;
    private DeviceController controller;
    private IrSender sender;
    private String deviceId;
    /** True while views are filled from the model, so listeners do not send commands. */
    private boolean binding;
    private boolean started;
    private AlertDialog learning;
    /** What the keypad was built for. */
    private String shownKeys = "";

    private TextView status, acTemp;
    private SwitchCompat acPower, acSwing;
    private MaterialButtonToggleGroup acMode, acFan;
    private MaterialButton nextSet;

    private final Runnable learnTimeout = () -> endLearning("The hub did not report a signal. Try again.");

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_ir_remote);
        repo = HomeRepository.get(this);
        controller = Controllers.get(this);
        sender = new IrSender(this);
        deviceId = getIntent().getStringExtra(EXTRA_ID);
        Device d = device();
        if (d == null || !d.isRemote()) {
            finish();
            return;
        }
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        toolbar.getMenu().add("Properties").setIcon(R.drawable.ic_edit)
                .setOnMenuItemClickListener(item -> openProperties()).setShowAsAction(android.view.MenuItem.SHOW_AS_ACTION_ALWAYS);
        toolbar.getMenu().add("Signal log of the hub").setOnMenuItemClickListener(item -> {
            startActivity(SignalLogActivity.intent(this, device().hubId));
            return true;
        });
        status = findViewById(R.id.irStatus);
        findViewById(R.id.btnBrand).setOnClickListener(v -> openProperties());
        findViewById(R.id.btnLearn).setOnClickListener(v -> startLearning());
        nextSet = findViewById(R.id.btnNextSet);
        nextSet.setOnClickListener(v -> {
            keep("set", (device().ir.optInt("set") + 1) % sender.tvSetCount(device()));
            result(sender.tvKey(device(), "power", "Power"), "Code set " + (device().ir.optInt("set") + 1) + ", Power");
        });
        setUpAc();
        int[] buttons = {R.id.curtainOpen, R.id.curtainStop, R.id.curtainClose};
        String[] actions = {"open", "stop", "close"};
        for (int i = 0; i < buttons.length; i++) {
            String action = actions[i];
            findViewById(buttons[i]).setOnClickListener(v -> result(sender.curtain(device(), action), action));
        }
    }

    private boolean openProperties() {
        startActivity(DeviceEditActivity.intent(this, deviceId));
        return true;
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (device() == null) {
            finish();
            return;
        }
        started = true;
        repo.addListener(this);
        controller.setIrListener(this);
        controller.startUpdates();
        onHomeChanged();
        showLearned();
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (!started) return;
        started = false;
        if (learning != null) {
            if (repo.isOpen() && device() != null) controller.learnIr(repo.getDevice(device().hubId), false);
            endLearning(null);
        }
        repo.removeListener(this);
        controller.setIrListener(null);
        controller.stopUpdates();
    }

    private Device device() {
        return repo.isOpen() ? repo.getDevice(deviceId) : null;
    }

    @Override
    public void onHomeChanged() {
        Device d = device();
        if (d == null) {
            finish();
            return;
        }
        Device hub = repo.getDevice(d.hubId);
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setTitle(d.name);
        toolbar.setSubtitle(hub == null ? "No IR hub" : "via " + hub.name + (d.online ? "" : " (offline)"));
        boolean tv = d.type == DeviceType.TV, ac = d.type == DeviceType.AIR_CONDITIONER, curtain = d.type == DeviceType.CURTAIN;
        Ui.show(findViewById(R.id.btnBrand), (tv || ac || curtain) && !d.hasBrand());
        Ui.show(findViewById(R.id.panelTv), tv && d.hasBrand());
        Ui.show(findViewById(R.id.panelAc), ac && d.hasBrand());
        Ui.show(findViewById(R.id.panelCurtain), curtain && d.hasBrand());
        int sets = tv ? sender.tvSetCount(d) : 0;
        Ui.show(nextSet, sets > 1);
        nextSet.setText("TV does not react? Try the next code set (now " + (d.ir.optInt("set") + 1) + " of " + sets + ")");
        if (tv && d.hasBrand()) showKeys(d);
        if (ac && d.hasBrand()) showAc(d);
    }

    // ------------------------------------------------------------------ TV

    private void showKeys(Device d) {
        String wanted = d.ir.optString("brand") + d.ir.optInt("set");
        if (wanted.equals(shownKeys)) return;
        shownKeys = wanted;
        LinearLayout box = findViewById(R.id.tvKeys);
        box.removeAllViews();
        for (String[][] row : TV_ROWS) {
            LinearLayout line = new LinearLayout(this);
            for (String[] k : row) {
                MaterialButton b = remoteButton(line, k[1], v -> result(sender.tvKey(device(), k[0], k[1]), k[1]));
                boolean has = sender.hasTvKey(d, k[0]);
                b.setEnabled(has);
                b.setAlpha(has ? 1f : 0.3f);
            }
            box.addView(line);
        }
    }

    // ------------------------------------------------------------------ air conditioner

    private void setUpAc() {
        acPower = findViewById(R.id.acPower);
        acSwing = findViewById(R.id.acSwing);
        acTemp = findViewById(R.id.acTempText);
        acMode = findViewById(R.id.acMode);
        acFan = findViewById(R.id.acFan);
        acPower.setOnCheckedChangeListener((b, on) -> {
            if (!binding) sendAc(on);
        });
        findViewById(R.id.acMinus).setOnClickListener(v -> change("temp", IrSender.temperature(device()) - 1));
        findViewById(R.id.acPlus).setOnClickListener(v -> change("temp", IrSender.temperature(device()) + 1));
        acMode.addOnButtonCheckedListener((g, id, checked) -> {
            if (checked && !binding) change("mode", indexOf(MODES, id));
        });
        acFan.addOnButtonCheckedListener((g, id, checked) -> {
            if (checked && !binding) change("fan", indexOf(FANS, id));
        });
        acSwing.setOnCheckedChangeListener((b, on) -> {
            if (!binding) change("swing", on);
        });
    }

    /** While the air conditioner is off, changes are only remembered: sending them would do nothing. */
    private void change(String key, Object value) {
        if ("temp".equals(key)) {
            int brand = device().ir.optInt("acBrand");
            value = Math.max(IrEncoder.minTemp(brand), Math.min(IrEncoder.maxTemp(brand), (Integer) value));
        }
        keep(key, value);
        if (device().on) sendAc(true);
        else status.setText("Saved. It is sent when you switch the power on.");
    }

    private void sendAc(boolean on) {
        Device d = device();
        result(sender.airConditioner(d, on), on ? Device.AC_MODES[d.ir.optInt("mode")] + ", " + IrSender.temperature(d) + " °C" : "Off");
        showAc(d); // back to the old state when nothing was sent
    }

    private void showAc(Device d) {
        binding = true;
        int brand = d.ir.optInt("acBrand");
        acPower.setChecked(d.on);
        acTemp.setText(IrSender.temperature(d) + " °C");
        acMode.check(MODES[Math.min(MODES.length - 1, d.ir.optInt("mode"))]);
        acFan.check(FANS[Math.min(FANS.length - 1, d.ir.optInt("fan"))]);
        acSwing.setChecked(d.ir.optBoolean("swing"));
        Ui.show(acSwing, IrEncoder.hasSwing(brand));
        binding = false;
    }

    // ------------------------------------------------------------------ learning

    private void startLearning() {
        Device hub = repo.getDevice(device().hubId);
        if (hub == null) {
            status.setText("Choose the IR hub in the properties first.");
            return;
        }
        if (!controller.learnIr(hub, true)) {
            status.setText("\"" + hub.name + "\" is offline or has no device ID.");
            return;
        }
        learning = new AlertDialog.Builder(this).setTitle("Learn a button")
                .setMessage("Point the original remote at the hub from 5 to 20 cm and press the key once.")
                .setNegativeButton("Cancel", (dialog, w) -> {
                    controller.learnIr(repo.getDevice(device().hubId), false);
                    endLearning(null);
                }).setCancelable(false).show();
        main.postDelayed(learnTimeout, LEARN_SECONDS * 1000L);
    }

    private void endLearning(String message) {
        main.removeCallbacks(learnTimeout);
        if (learning != null) learning.dismiss();
        learning = null;
        if (message == null) return;
        status.setText(message);
        if (device() != null) controller.learnIr(repo.getDevice(device().hubId), false);
    }

    @Override
    public void onLearned(String hubId, String code) {
        if (learning == null || device() == null || !hubId.equals(device().hubId)) return;
        endLearning("Signal received.");
        Dialogs.prompt(this, "Name this button", "", "For example: Power", name -> {
            try {
                JSONArray list = learned();
                list.put(new JSONObject().put("name", name).put("code", code));
                keep("learned", list);
                showLearned();
                status.setText("Saved. Tap \"" + name + "\" to try it.");
            } catch (JSONException ignored) {
                // strings always fit in a JSON object
            }
        });
    }

    private JSONArray learned() {
        JSONArray a = device().ir.optJSONArray("learned");
        return a == null ? new JSONArray() : a;
    }

    private void showLearned() {
        LinearLayout box = findViewById(R.id.learnedKeys);
        box.removeAllViews();
        JSONArray list = learned();
        LinearLayout line = null;
        for (int i = 0; i < list.length(); i++) {
            if (i % 2 == 0) {
                line = new LinearLayout(this);
                box.addView(line);
            }
            int index = i;
            JSONObject k = list.optJSONObject(i);
            String name = k.optString("name");
            MaterialButton b = remoteButton(line, name, v -> result(sender.send(device(), k.optString("code"), name), name));
            b.setOnLongClickListener(v -> {
                editLearned(index, name);
                return true;
            });
        }
        if (list.length() % 2 == 1) line.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
    }

    private void editLearned(int index, String name) {
        new AlertDialog.Builder(this).setTitle(name).setItems(new String[]{"Rename", "Delete"}, (dialog, which) -> {
            JSONArray list = learned();
            if (which == 1) {
                list.remove(index);
                keep("learned", list.length() == 0 ? null : list);
                showLearned();
            } else {
                Dialogs.prompt(this, "Rename button", name, "Name", text -> {
                    try {
                        list.getJSONObject(index).put("name", text);
                    } catch (JSONException ignored) {
                        return;
                    }
                    keep("learned", list);
                    showLearned();
                });
            }
        }).show();
    }

    // ------------------------------------------------------------------ helpers

    private void result(String error, String what) {
        status.setText(error == null ? "Sent: " + what : error);
    }

    /** Stores one setting of the appliance; null deletes it. */
    private void keep(String key, Object value) {
        Device d = device();
        try {
            d.ir.put(key, value);
        } catch (JSONException e) {
            return; // only for NaN
        }
        repo.updateDevice(d);
    }

    private MaterialButton remoteButton(LinearLayout row, String text, View.OnClickListener onClick) {
        MaterialButton b = (MaterialButton) getLayoutInflater().inflate(R.layout.item_remote_button, row, false);
        b.setText(text);
        b.setOnClickListener(onClick);
        row.addView(b);
        return b;
    }

    private static int indexOf(int[] ids, int id) {
        for (int i = 0; i < ids.length; i++) if (ids[i] == id) return i;
        return 0;
    }
}
