package com.iot.tuyaapp;

import android.app.Application;

import com.iot.tuyaapp.tuya.TuyaSdk;
import com.iot.tuyaapp.ui.LockGuard;

public class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        registerActivityLifecycleCallbacks(new LockGuard(this));
        TuyaSdk.init(this);
    }
}
