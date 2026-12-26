package com.iot.tuyaapp.control;

import android.content.Context;

import com.iot.tuyaapp.data.HomeRepository;
import com.iot.tuyaapp.data.Session;
import com.iot.tuyaapp.demo.DemoController;
import com.iot.tuyaapp.mesh.MeshController;
import com.iot.tuyaapp.tuya.TuyaController;

/** Gives the app the {@link DeviceController} of the current session: Tuya and own keys, only own keys, or demo. */
public final class Controllers {
    private static DeviceController instance;
    private static MeshController own;

    public static synchronized DeviceController get(Context context) {
        if (instance == null) {
            Context app = context.getApplicationContext();
            HomeRepository repo = HomeRepository.get(context);
            Session session = new Session(context);
            if (session.isDemo()) {
                instance = new DemoController(repo);
            } else {
                own = new MeshController(app, repo);
                instance = session.isLocal() ? own : new OwnKeyRouter(new TuyaController(app, repo), own);
            }
        }
        return instance;
    }

    /** For devices paired with the app's own keys; null in the demo. */
    public static synchronized MeshController own(Context context) {
        get(context);
        return own;
    }

    /** Call when signing out. */
    public static synchronized void reset() {
        if (instance != null) instance.close();
        instance = null;
        own = null;
    }

    private Controllers() {
    }
}
