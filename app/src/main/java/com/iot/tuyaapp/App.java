package com.iot.tuyaapp;

import android.app.Application;

import com.iot.tuyaapp.tuya.TuyaSdk;

public class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        TuyaSdk.init(this);
    }
}
