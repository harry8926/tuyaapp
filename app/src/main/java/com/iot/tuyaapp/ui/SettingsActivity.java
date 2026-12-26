package com.iot.tuyaapp.ui;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ContextThemeWrapper;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.iot.tuyaapp.R;
import com.iot.tuyaapp.data.AppLock;
import com.iot.tuyaapp.data.AppSettings;
import com.iot.tuyaapp.data.Session;
import com.iot.tuyaapp.service.HomeService;

/** Font size, colour theme, alarms in the background and app lock. */
public class SettingsActivity extends BaseActivity {
    private static final int[] FONT_BUTTONS = {R.id.font0, R.id.font1, R.id.font2, R.id.font3};
    private static final int THEMES_PER_ROW = 3;

    private ActivityResultLauncher<String> permission;

    public static Intent intent(Context c) {
        return new Intent(c, SettingsActivity.class);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        AppSettings settings = new AppSettings(this);
        ((MaterialToolbar) findViewById(R.id.toolbar)).setNavigationOnClickListener(v -> finish());

        MaterialButtonToggleGroup fonts = findViewById(R.id.fontGroup);
        fonts.check(FONT_BUTTONS[settings.font()]);
        fonts.addOnButtonCheckedListener((group, id, checked) -> {
            if (!checked) return;
            for (int i = 0; i < FONT_BUTTONS.length; i++) {
                if (FONT_BUTTONS[i] == id && i != settings.font()) {
                    settings.setFont(i);
                    recreate();
                }
            }
        });

        permission = registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> showBackground());

        LinearLayout themes = findViewById(R.id.themeRow), row = null;
        for (int i = 0; i < AppSettings.THEME_NAMES.length; i++) {
            if (i % THEMES_PER_ROW == 0) themes.addView(row = new LinearLayout(this));
            row.addView(swatch(settings, i));
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        showBackground();
        AppLock lock = new AppLock(this);
        SwitchMaterial pin = findViewById(R.id.lockSwitch), finger = findViewById(R.id.fingerprintSwitch);
        pin.setChecked(lock.isOn());
        // The switch only moves when the PIN was really set or turned off: see onResume.
        pin.setOnClickListener(v -> {
            pin.setChecked(lock.isOn());
            startActivity(lock.isOn() ? LockActivity.turnOff(this) : LockActivity.choosePin(this));
        });
        Ui.show(finger, lock.isOn() && LockActivity.hasFingerprint(this));
        finger.setChecked(lock.useFingerprint());
        finger.setOnClickListener(v -> lock.setUseFingerprint(finger.isChecked()));
    }

    private void showBackground() {
        AppSettings settings = new AppSettings(this);
        boolean on = settings.background();
        SwitchMaterial background = findViewById(R.id.backgroundSwitch);
        background.setChecked(on);
        background.setOnClickListener(v -> {
            settings.setBackground(background.isChecked());
            HomeService.update(this);
            showBackground();
        });
        View battery = findViewById(R.id.btnBattery), location = findViewById(R.id.btnLocation);
        Ui.show(battery, on && !getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName()));
        battery.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.parse("package:" + getPackageName()))));
        boolean ask = on && !new Session(this).isDemo()
                && checkSelfPermission(Manifest.permission.ACCESS_BACKGROUND_LOCATION) != PackageManager.PERMISSION_GRANTED;
        Ui.show(location, ask);
        Ui.show(findViewById(R.id.locationHint), ask);
        // Android gives the second permission only together with, or after, the first.
        location.setOnClickListener(v -> permission.launch(
                checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                        ? Manifest.permission.ACCESS_BACKGROUND_LOCATION : Manifest.permission.ACCESS_FINE_LOCATION));
    }

    private LinearLayout swatch(AppSettings settings, int theme) {
        boolean selected = settings.theme() == theme;
        String name = AppSettings.THEME_NAMES[theme];
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(0, Dialogs.dp(this, 8), 0, Dialogs.dp(this, 8));
        box.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        ImageView circle = new ImageView(this);
        // The dark themes show their accent colour, White is a white circle with an edge.
        ContextThemeWrapper themed = new ContextThemeWrapper(this, AppSettings.style(theme));
        boolean white = AppSettings.style(theme) == R.style.Theme_SmartHome_White;
        GradientDrawable fill = new GradientDrawable();
        fill.setShape(GradientDrawable.OVAL);
        fill.setColor(Ui.color(themed, white ? R.attr.appBackground : R.attr.colorPrimary));
        if (white) fill.setStroke(Dialogs.dp(this, 2), Ui.color(themed, R.attr.appMuted));
        circle.setBackground(fill);
        if (selected) circle.setImageResource(R.drawable.ic_check);
        circle.setImageTintList(ColorStateList.valueOf(white ? Ui.color(themed, R.attr.colorPrimary) : Color.WHITE));
        int pad = Dialogs.dp(this, 12);
        circle.setPadding(pad, pad, pad, pad);
        box.addView(circle, new LinearLayout.LayoutParams(Dialogs.dp(this, 48), Dialogs.dp(this, 48)));

        TextView label = new TextView(this);
        label.setText(name);
        label.setGravity(Gravity.CENTER);
        label.setMaxLines(1);
        label.setTextSize(13);
        label.setTextColor(selected ? Ui.color(this, R.attr.colorPrimary) : Ui.color(this, R.attr.appText));
        label.setPadding(0, Dialogs.dp(this, 6), 0, 0);
        box.addView(label);

        box.setContentDescription(name + " theme" + (selected ? ", selected" : ""));
        box.setOnClickListener(v -> {
            if (settings.theme() == theme) return;
            settings.setTheme(theme);
            recreate();
        });
        return box;
    }
}
