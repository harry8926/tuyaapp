package com.iot.tuyaapp.ui;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Bundle;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.iot.tuyaapp.data.AppSettings;

/** Applies the font size and colour theme of the settings to every screen. */
public abstract class BaseActivity extends AppCompatActivity {
    private int font, theme;

    @Override
    protected void attachBaseContext(Context base) {
        font = new AppSettings(base).font();
        Configuration c = new Configuration();
        // On top of the font size chosen in Android's own settings.
        c.fontScale = base.getResources().getConfiguration().fontScale * AppSettings.FONT_SCALES[font];
        super.attachBaseContext(base.createConfigurationContext(c));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        theme = new AppSettings(this).theme();
        setTheme(AppSettings.style(theme));
        super.onCreate(savedInstanceState);
    }

    @Override
    protected void onResume() {
        super.onResume();
        AppSettings s = new AppSettings(this);
        if (s.font() != font || s.theme() != theme) getWindow().getDecorView().post(this::recreate); // changed meanwhile
    }
}
