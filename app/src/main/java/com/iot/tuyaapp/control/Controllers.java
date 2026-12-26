package com.iot.tuyaapp.control;

import android.content.Context;

import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.data.Session;
import com.iot.tuyaapp.demo.DemoController;
import com.iot.tuyaapp.tuya.TuyaController;

/** Gives the app the {@link DeviceController} of the current session: Tuya or demo. */
public final class Controllers {
    private static DeviceController instance;

    public static synchronized DeviceController get(Context context) {
        if (instance == null) {
            HomeRepository repo = HomeRepository.get(context);
            instance = new Session(context).isDemo() ? new DemoController(repo)
                    : new TuyaController(context.getApplicationContext(), repo);
        }
        return instance;
    }

    /** Call when signing out. */
    public static synchronized void reset() {
        if (instance != null) instance.close();
        instance = null;
    }

    private Controllers() {
    }
}
