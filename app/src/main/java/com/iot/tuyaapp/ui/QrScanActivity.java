package com.iot.tuyaapp.ui;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.Camera;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;

import com.google.android.material.appbar.MaterialToolbar;
import com.iot.tuyaapp.R;
import com.iot.tuyaapp.mesh.KeyBackup;
import com.iot.tuyaapp.util.QrCodes;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Reads the QR codes of a key backup with the camera; the result is the encrypted backup. */
@SuppressWarnings("deprecation") // the old camera API is enough here and needs no further library
public class QrScanActivity extends BaseActivity implements SurfaceHolder.Callback {
    static final String EXTRA_BACKUP = "backup";
    private static final int MAX_WIDTH = 1920;

    static Intent intent(Context c) {
        return new Intent(c, QrScanActivity.class);
    }

    private final KeyBackup.Collector codes = new KeyBackup.Collector();
    private final ExecutorService reader = Executors.newSingleThreadExecutor();
    private ActivityResultLauncher<String> permission;
    private FrameLayout frame;
    private TextView text;
    private SurfaceView surface;
    private Camera camera;
    private Camera.Size size;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_qr_scan);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ((MaterialToolbar) findViewById(R.id.toolbar)).setNavigationOnClickListener(v -> finish());
        frame = findViewById(R.id.scanFrame);
        text = findViewById(R.id.scanText);
        permission = registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
            if (granted) addPreview();
            else text.setText("The app may not use the camera. Allow it in Android's settings, or read the QR code from a picture.");
        });
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) addPreview();
        else if (savedInstanceState == null) permission.launch(Manifest.permission.CAMERA);
    }

    private void addPreview() {
        if (surface != null) return;
        surface = new SurfaceView(this);
        surface.getHolder().addCallback(this);
        frame.addView(surface, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER));
    }

    @Override
    public void surfaceCreated(@NonNull SurfaceHolder holder) {
        try {
            camera = Camera.open();
            if (camera == null) throw new IOException("No camera on the back");
            Camera.Parameters p = camera.getParameters();
            size = bestSize(p.getSupportedPreviewSizes());
            p.setPreviewSize(size.width, size.height);
            List<String> focus = p.getSupportedFocusModes();
            if (focus != null && focus.contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) {
                p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            }
            camera.setParameters(p);
            Camera.CameraInfo info = new Camera.CameraInfo();
            Camera.getCameraInfo(0, info);
            camera.setDisplayOrientation(info.orientation); // this screen is always upright
            camera.setPreviewDisplay(holder);
            fit();
            camera.startPreview();
            camera.setOneShotPreviewCallback(this::onPicture);
        } catch (IOException | RuntimeException e) {
            Log.w("QrScan", "Camera", e);
            closeCamera();
            text.setText("The camera cannot be used. Read the QR code from a picture instead.");
        }
    }

    /** The largest one that is not slow to search. */
    private static Camera.Size bestSize(List<Camera.Size> sizes) {
        Camera.Size best = null;
        for (Camera.Size s : sizes) {
            if (s.width <= MAX_WIDTH && (best == null || s.width * s.height > best.width * best.height)) best = s;
        }
        return best == null ? sizes.get(0) : best;
    }

    /** Fills the frame without distorting the picture; what does not fit is cut off. */
    private void fit() {
        float scale = Math.max(frame.getWidth() / (float) size.height, frame.getHeight() / (float) size.width);
        FrameLayout.LayoutParams l = new FrameLayout.LayoutParams(Math.round(size.height * scale), Math.round(size.width * scale), Gravity.CENTER);
        surface.post(() -> surface.setLayoutParams(l));
    }

    private void onPicture(byte[] nv21, Camera from) {
        int width = size.width, height = size.height;
        reader.execute(() -> {
            String code = QrCodes.read(nv21, width, height);
            runOnUiThread(() -> {
                if (camera != from || isFinishing()) return;
                if (code != null && onCode(code)) return;
                camera.setOneShotPreviewCallback(this::onPicture);
            });
        });
    }

    /** @return true when all codes are there */
    private boolean onCode(String code) {
        if (!codes.add(code)) {
            text.setText("This QR code does not contain mesh keys.");
            return false;
        }
        byte[] backup = codes.result();
        if (backup == null) {
            text.setText("Read " + codes.found() + " of " + codes.count() + " codes. Tap Next on the other phone.");
            return false;
        }
        setResult(RESULT_OK, new Intent().putExtra(EXTRA_BACKUP, backup));
        finish();
        return true;
    }

    @Override
    public void surfaceChanged(@NonNull SurfaceHolder holder, int format, int width, int height) {
    }

    @Override
    public void surfaceDestroyed(@NonNull SurfaceHolder holder) {
        closeCamera();
    }

    private void closeCamera() {
        if (camera == null) return;
        camera.setOneShotPreviewCallback(null);
        camera.stopPreview();
        camera.release();
        camera = null;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        reader.shutdown();
    }
}
