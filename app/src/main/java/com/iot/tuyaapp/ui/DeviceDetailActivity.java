package com.iot.tuyaapp.ui;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButtonToggleGroup;
import com.iot.tuyaapp.R;
import com.iot.tuyaapp.control.Controllers;
import com.iot.tuyaapp.control.DeviceController;
import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.model.Alarm;
import com.iot.tuyaapp.model.Caps;
import com.iot.tuyaapp.model.Device;
import com.iot.tuyaapp.model.Room;

import java.util.List;
import java.util.Locale;

/** Status and control of one device: power, brightness, light mode, sensors, alarms and settings. */
public class DeviceDetailActivity extends BaseActivity implements HomeRepository.Listener {
    private static final String EXTRA_ID = "device_id";

    public static Intent intent(Context c, String deviceId) {
        return new Intent(c, DeviceDetailActivity.class).putExtra(EXTRA_ID, deviceId);
    }

    private static final int[] CCT_BUTTONS = {R.id.btnWarm, R.id.btnNeutral, R.id.btnCold};

    private HomeRepository repo;
    private DeviceController controller;
    private String deviceId;
    /** True while views are filled from the model, so listeners do not send commands. */
    private boolean binding;

    private ImageView bigIcon;
    private View bigIconBg;
    private TextView deviceName, deviceSub, statusOnline, statusBattery;
    private View cardPower, cardBrightness, cardCct, cardSensor, cardDoor, cardPress, cardGangs, cardCurtain, curtainPosition, cardEnergy, cardAlarm, tempLimits;
    private SwitchCompat switchPower, switchAlarm;
    private TextView powerState, brightnessValue, tempValue, humidityValue, doorState, doorSub, pressInfo, energyValue;
    private SeekBar seekBrightness, seekCurtain;
    private TextView curtainValue;
    private MaterialButtonToggleGroup groupCct;
    private EditText editMin, editMax;
    private LinearLayout deviceAlarms, gangRows;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_device_detail);
        repo = HomeRepository.get(this);
        controller = Controllers.get(this);
        deviceId = getIntent().getStringExtra(EXTRA_ID);
        if (!repo.isOpen() || repo.getDevice(deviceId) == null) {
            finish();
            return;
        }
        findViews();
        setUpListeners();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (repo.isOpen()) {
            repo.addListener(this);
            controller.startUpdates();
            onHomeChanged();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        repo.removeListener(this);
        controller.stopUpdates();
    }

    private Device device() {
        return repo.getDevice(deviceId);
    }

    private void findViews() {
        bigIcon = findViewById(R.id.bigIcon);
        bigIconBg = findViewById(R.id.bigIconBg);
        deviceName = findViewById(R.id.deviceName);
        deviceSub = findViewById(R.id.deviceSub);
        statusOnline = findViewById(R.id.statusOnline);
        statusBattery = findViewById(R.id.statusBattery);
        cardPower = findViewById(R.id.cardPower);
        cardBrightness = findViewById(R.id.cardBrightness);
        cardCct = findViewById(R.id.cardCct);
        cardSensor = findViewById(R.id.cardSensor);
        cardDoor = findViewById(R.id.cardDoor);
        cardPress = findViewById(R.id.cardPress);
        cardGangs = findViewById(R.id.cardGangs);
        gangRows = findViewById(R.id.gangRows);
        cardCurtain = findViewById(R.id.cardCurtain);
        curtainPosition = findViewById(R.id.curtainPosition);
        curtainValue = findViewById(R.id.curtainValue);
        seekCurtain = findViewById(R.id.seekCurtain);
        cardEnergy = findViewById(R.id.cardEnergy);
        cardAlarm = findViewById(R.id.cardAlarm);
        tempLimits = findViewById(R.id.tempLimits);
        switchPower = findViewById(R.id.switchPower);
        switchAlarm = findViewById(R.id.switchAlarm);
        powerState = findViewById(R.id.powerState);
        brightnessValue = findViewById(R.id.brightnessValue);
        tempValue = findViewById(R.id.tempValue);
        humidityValue = findViewById(R.id.humidityValue);
        doorState = findViewById(R.id.doorState);
        doorSub = findViewById(R.id.doorSub);
        pressInfo = findViewById(R.id.pressInfo);
        energyValue = findViewById(R.id.energyValue);
        seekBrightness = findViewById(R.id.seekBrightness);
        groupCct = findViewById(R.id.groupCct);
        editMin = findViewById(R.id.editMin);
        editMax = findViewById(R.id.editMax);
        deviceAlarms = findViewById(R.id.deviceAlarms);
    }

    private void setUpListeners() {
        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        findViewById(R.id.btnRename).setOnClickListener(v -> {
            Device d = device();
            if (d != null) startActivity(DeviceEditActivity.intent(this, d.id));
        });

        switchPower.setOnCheckedChangeListener((b, checked) -> {
            if (!binding) check(controller.setPower(device(), checked));
        });
        seekBrightness.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                if (fromUser) brightnessValue.setText((progress + 1) + "%");
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                check(controller.setBrightness(device(), s.getProgress() + 1));
            }
        });
        groupCct.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (binding || !isChecked) return;
            check(controller.setColorTemp(device(), indexOf(CCT_BUTTONS, checkedId)));
        });

        findViewById(R.id.motorOpen).setOnClickListener(v -> check(controller.moveCurtain(device(), "open")));
        findViewById(R.id.motorStop).setOnClickListener(v -> check(controller.moveCurtain(device(), "stop")));
        findViewById(R.id.motorClose).setOnClickListener(v -> check(controller.moveCurtain(device(), "close")));
        seekCurtain.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int progress, boolean fromUser) {
                if (fromUser) curtainValue.setText(progress + "% open");
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                check(controller.setCurtain(device(), s.getProgress()));
            }
        });

        findViewById(R.id.btnPress).setOnClickListener(v -> check(controller.press(device())));

        switchAlarm.setOnCheckedChangeListener((b, checked) -> {
            Device d = device();
            if (binding || d == null) return;
            d.alarmEnabled = checked;
            repo.updateDevice(d);
        });
        findViewById(R.id.btnSaveLimits).setOnClickListener(v -> saveLimits());

        findViewById(R.id.btnInfo).setOnClickListener(v -> showInfo());
        findViewById(R.id.btnDelete).setOnClickListener(v -> {
            Device d = device();
            if (d != null) RoomActivity.confirmRemove(this, d, this::finish);
        });
    }

    private void saveLimits() {
        Device d = device();
        if (d == null) return;
        try {
            double min = Double.parseDouble(editMin.getText().toString().trim());
            double max = Double.parseDouble(editMax.getText().toString().trim());
            if (min >= max) {
                Toast.makeText(this, "Minimum must be lower than maximum", Toast.LENGTH_SHORT).show();
                return;
            }
            d.tempMin = min;
            d.tempMax = max;
            repo.updateDevice(d);
            Toast.makeText(this, "Alarm limits saved", Toast.LENGTH_SHORT).show();
        } catch (NumberFormatException e) {
            Toast.makeText(this, "Enter numbers, for example 18 and 28", Toast.LENGTH_SHORT).show();
        }
    }

    private void showInfo() {
        Device d = device();
        if (d == null) return;
        Room room = repo.getRoom(d.roomId);
        View v = getLayoutInflater().inflate(R.layout.dialog_device_info, null);
        ((TextView) v.findViewById(R.id.macValue)).setText(d.mac.isEmpty() ? "-" : d.mac);
        ((TextView) v.findViewById(R.id.roomValue)).setText(room == null ? "-" : room.name);
        ((TextView) v.findViewById(R.id.typeValue)).setText(d.type.label);
        ((TextView) v.findViewById(R.id.modelValue)).setText(d.model.isEmpty() ? "-" : d.model);
        ((TextView) v.findViewById(R.id.idValue)).setText((d.link.isEmpty() ? "" : d.link + " · ") + (d.tuyaId.isEmpty() ? "not set" : d.tuyaId));
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Device info").setView(v).setPositiveButton("Close", null).show();
        v.findViewById(R.id.btnLog).setOnClickListener(b -> {
            dialog.dismiss();
            startActivity(SignalLogActivity.intent(this, deviceId));
        });
        v.findViewById(R.id.btnMoveRoom).setOnClickListener(b -> {
            dialog.dismiss();
            moveToRoom();
        });
    }

    private void moveToRoom() {
        List<Room> rooms = repo.getRooms();
        String[] names = new String[rooms.size()];
        for (int i = 0; i < rooms.size(); i++) names[i] = rooms.get(i).name;
        new AlertDialog.Builder(this)
                .setTitle("Move to room")
                .setItems(names, (dialog, which) -> repo.moveDeviceToRoom(deviceId, rooms.get(which).id))
                .show();
    }

    private void check(boolean ok) {
        if (!ok) {
            Toast.makeText(this, "Device is offline. Command not sent.", Toast.LENGTH_SHORT).show();
            onHomeChanged(); // put the controls back to the real state
        }
    }

    private static int indexOf(int[] ids, int id) {
        for (int i = 0; i < ids.length; i++) if (ids[i] == id) return i;
        return 0;
    }

    @Override
    public void onHomeChanged() {
        Device d = device();
        if (d == null) {
            finish();
            return;
        }
        binding = true;
        Room room = repo.getRoom(d.roomId);
        int accent = Ui.color(this, R.attr.colorPrimary);
        int white = ContextCompat.getColor(this, android.R.color.white);

        bigIcon.setImageResource(d.type.icon);
        bigIcon.setImageTintList(ColorStateList.valueOf(d.isActive() ? white : accent));
        bigIconBg.setBackgroundResource(d.isActive() ? R.drawable.bg_circle_accent : R.drawable.bg_circle_surface);
        deviceName.setText(d.name);
        deviceSub.setText((room == null ? "" : room.name + " · ") + d.stateText());
        if (!d.isSetUp()) statusOnline.setText("● No device ID");
        else statusOnline.setText(d.online ? "● Online" : "● Offline");
        statusOnline.setTextColor(ContextCompat.getColor(this, d.online ? R.color.ok : R.color.danger));
        statusBattery.setVisibility(d.has(Caps.BATTERY) ? View.VISIBLE : View.GONE);
        statusBattery.setText("Battery " + d.battery + "%");

        show(cardPower, d.has(Caps.POWER));
        switchPower.setChecked(d.on);
        powerState.setText(d.on ? "On" : "Off");

        show(cardBrightness, d.has(Caps.DIM));
        seekBrightness.setProgress(d.brightness - 1);
        brightnessValue.setText(d.brightness + "%");

        show(cardCct, d.has(Caps.CCT));
        groupCct.check(CCT_BUTTONS[d.colorTemp]);

        show(cardSensor, d.has(Caps.TEMP));
        tempValue.setText(String.format(Locale.US, "%.1f°C", d.temperature));
        humidityValue.setText(String.format(Locale.US, "%.0f%%", d.humidity));

        show(cardDoor, d.has(Caps.DOOR));
        doorState.setText(d.doorOpen ? "Open" : "Closed");
        doorState.setTextColor(d.doorOpen ? ContextCompat.getColor(this, R.color.danger) : Ui.color(this, R.attr.appText));
        doorSub.setText("Updated " + DateUtils.getRelativeTimeSpanString(d.updatedAt));

        show(cardPress, d.has(Caps.PRESS));
        pressInfo.setText(d.lastPressed == 0 ? "Never pressed"
                : "Last press " + DateUtils.getRelativeTimeSpanString(d.lastPressed));

        show(cardCurtain, d.has(Caps.CURTAIN));
        show(curtainPosition, d.has(Caps.POSITION));
        curtainValue.setText(d.openPercent + "% open");
        if (!seekCurtain.isPressed()) seekCurtain.setProgress(d.openPercent);

        show(cardGangs, d.gangs.length > 1);
        fillGangs(d);

        show(cardEnergy, d.has(Caps.ENERGY));
        energyValue.setText(String.format(Locale.US, "%.0f W", d.on ? d.powerW : 0));

        boolean alarmable = d.has(Caps.DOOR) || d.has(Caps.TEMP);
        show(cardAlarm, alarmable);
        switchAlarm.setChecked(d.alarmEnabled);
        show(tempLimits, d.has(Caps.TEMP));
        if (!editMin.hasFocus()) editMin.setText(String.format(Locale.US, "%.1f", d.tempMin));
        if (!editMax.hasFocus()) editMax.setText(String.format(Locale.US, "%.1f", d.tempMax));

        fillAlarms(d);
        binding = false;
    }

    /** One switch per gang; the rows are only rebuilt when their number changes. */
    private void fillGangs(Device d) {
        int n = d.gangs.length > 1 ? d.gangs.length : 0;
        if (gangRows.getChildCount() != n) {
            gangRows.removeAllViews();
            for (int i = 0; i < n; i++) {
                int gang = i;
                SwitchCompat s = new SwitchCompat(this);
                s.setText("Switch " + (i + 1));
                s.setTextColor(Ui.color(this, R.attr.appText));
                s.setMinHeight(Dialogs.dp(this, 48));
                s.setOnCheckedChangeListener((b, checked) -> {
                    if (!binding) check(controller.setGang(device(), gang, checked));
                });
                gangRows.addView(s, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            }
        }
        for (int i = 0; i < n; i++) ((SwitchCompat) gangRows.getChildAt(i)).setChecked(d.gangs[i]);
    }

    private void fillAlarms(Device d) {
        deviceAlarms.removeAllViews();
        List<Alarm> list = repo.getAlarmsOf(d.id);
        if (list.isEmpty()) {
            TextView none = new TextView(this);
            none.setText("No alarms");
            none.setTextColor(Ui.color(this, R.attr.appMuted));
            deviceAlarms.addView(none);
            return;
        }
        LayoutInflater inflater = LayoutInflater.from(this);
        for (int i = 0; i < Math.min(5, list.size()); i++) {
            Alarm a = list.get(i);
            View row = inflater.inflate(R.layout.item_alarm, deviceAlarms, false);
            AlarmsFragment.bindAlarm(row, a, d.name, null, () -> repo.acknowledge(a.id));
            deviceAlarms.addView(row);
        }
    }

    private static void show(View v, boolean visible) {
        v.setVisibility(visible ? View.VISIBLE : View.GONE);
    }
}
