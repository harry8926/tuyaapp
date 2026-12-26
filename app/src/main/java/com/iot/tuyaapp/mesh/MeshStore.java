package com.iot.tuyaapp.mesh;

import android.content.Context;
import android.util.AtomicFile;
import android.util.Log;

import com.iot.tuyaapp.data.Session;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/** Keeps the own keys of the signed-in user in the app's private files. Main thread only. */
public final class MeshStore {
    private static final String TAG = "MeshStore";
    private static MeshStore instance;

    public static MeshStore get(Context context) {
        String user = String.valueOf(new Session(context).currentUser());
        if (instance == null || !instance.user.equals(user)) instance = new MeshStore(context.getApplicationContext(), user);
        return instance;
    }

    private final String user;
    private final AtomicFile file;
    private MeshKeys keys;

    private MeshStore(Context app, String user) {
        this.user = user;
        File f = new File(app.getFilesDir(), "mesh_" + user.replaceAll("[^A-Za-z0-9._-]", "_") + ".keys");
        file = new AtomicFile(f);
        if (!f.exists()) return;
        try {
            keys = MeshKeys.fromBytes(file.readFully());
            keys.saver = this::save;
        } catch (IOException e) {
            Log.e(TAG, "Could not read the keys", e);
            File broken = new File(f.getPath() + ".broken"); // keep it: new keys would overwrite it
            if (!f.renameTo(broken)) Log.e(TAG, "Could not keep the broken file");
        }
    }

    /** Null until keys are created or imported. */
    public MeshKeys keys() {
        return keys;
    }

    public MeshKeys create() {
        set(MeshKeys.create());
        return keys;
    }

    /** Replaces the keys; devices of the old ones cannot be controlled any more. */
    public void set(MeshKeys k) {
        if (keys != null) keys.saver = old -> {
        };
        keys = k;
        keys.saver = this::save;
        save(k);
    }

    public void save() {
        if (keys != null) save(keys);
    }

    private void save(MeshKeys k) {
        FileOutputStream out = null;
        try {
            out = file.startWrite();
            out.write(k.toBytes(false));
            file.finishWrite(out);
        } catch (IOException e) {
            if (out != null) file.failWrite(out);
            Log.e(TAG, "Could not save the keys", e);
        }
    }
}
