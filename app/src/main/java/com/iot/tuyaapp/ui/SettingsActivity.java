package com.iot.tuyaapp.ui;

import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.ContextThemeWrapper;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.iot.tuyaapp.R;
import com.iot.tuyaapp.data.AppSettings;

/** Font size and colour theme. */
public class SettingsActivity extends BaseActivity {
    private static final int[] FONT_BUTTONS = {R.id.font0, R.id.font1, R.id.font2, R.id.font3};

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

        LinearLayout row = findViewById(R.id.themeRow);
        for (int i = 0; i < AppSettings.THEME_NAMES.length; i++) row.addView(swatch(settings, i));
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
        circle.setBackgroundResource(R.drawable.bg_circle_white);
        circle.setBackgroundTintList(ColorStateList.valueOf(
                Ui.color(new ContextThemeWrapper(this, AppSettings.style(theme)), R.attr.colorPrimary)));
        if (selected) circle.setImageResource(R.drawable.ic_check);
        int pad = Dialogs.dp(this, 12);
        circle.setPadding(pad, pad, pad, pad);
        box.addView(circle, new LinearLayout.LayoutParams(Dialogs.dp(this, 48), Dialogs.dp(this, 48)));

        TextView label = new TextView(this);
        label.setText(name);
        label.setGravity(Gravity.CENTER);
        label.setMaxLines(1);
        label.setTextSize(13);
        label.setTextColor(selected ? Ui.color(this, R.attr.colorPrimary) : getColor(android.R.color.white));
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
