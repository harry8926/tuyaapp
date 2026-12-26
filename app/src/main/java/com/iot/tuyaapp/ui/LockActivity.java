package com.iot.tuyaapp.ui;

import android.content.Context;
import android.content.Intent;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;

import com.iot.tuyaapp.R;
import com.iot.tuyaapp.data.AppLock;

/** Asks for the PIN or fingerprint to open the app; the settings use it to choose a PIN and to turn the lock off. */
public class LockActivity extends BaseActivity {
    private static final String EXTRA_MODE = "mode";
    private static final int UNLOCK = 0, CHOOSE = 1, TURN_OFF = 2;

    private AppLock lock;
    private int mode;
    private String first; // CHOOSE: the PIN typed the first time
    private TextView title, message;
    private EditText pin;
    private View ok;
    private CancellationSignal fingerprint;
    private final Runnable countdown = this::showWait;

    static Intent unlock(Context c) {
        return new Intent(c, LockActivity.class).putExtra(EXTRA_MODE, UNLOCK).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
    }

    static Intent choosePin(Context c) {
        return new Intent(c, LockActivity.class).putExtra(EXTRA_MODE, CHOOSE);
    }

    static Intent turnOff(Context c) {
        return new Intent(c, LockActivity.class).putExtra(EXTRA_MODE, TURN_OFF);
    }

    static boolean hasFingerprint(Context c) {
        BiometricManager m = c.getSystemService(BiometricManager.class);
        return m != null && m.canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE); // no screenshots of the PIN
        setContentView(R.layout.activity_lock);
        lock = new AppLock(this);
        mode = getIntent().getIntExtra(EXTRA_MODE, UNLOCK);
        title = findViewById(R.id.lockTitle);
        message = findViewById(R.id.lockMessage);
        pin = findViewById(R.id.lockPin);
        ok = findViewById(R.id.lockOk);
        ok.setOnClickListener(v -> submit());
        pin.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE && action != EditorInfo.IME_NULL) return false; // IME_NULL: Enter of a real keyboard
            submit();
            return true;
        });
        View finger = findViewById(R.id.lockFingerprint);
        Ui.show(finger, canUseFingerprint());
        finger.setOnClickListener(v -> askFingerprint());
        View forgot = findViewById(R.id.lockForgot);
        Ui.show(forgot, mode != CHOOSE);
        forgot.setOnClickListener(v -> Dialogs.confirm(this, "Forgot the PIN?",
                "You will be signed out and the app lock is turned off. Sign in again with your password. A Tuya account needs internet for that.",
                "Sign out", () -> MainActivity.signOut(this)));
        title.setText(mode == CHOOSE ? "Choose a PIN" : "Enter your PIN");
        if (mode == CHOOSE) message.setText(AppLock.MIN_DIGITS + " to " + AppLock.MAX_DIGITS + " digits");
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (mode == UNLOCK && !lock.isLocked()) { // e.g. a second lock screen below this one was already answered
            finish();
            return;
        }
        if (mode != CHOOSE) showWait();
        if (canUseFingerprint()) askFingerprint();
        else pin.requestFocus();
    }

    @Override
    protected void onPause() {
        super.onPause();
        message.removeCallbacks(countdown);
        if (fingerprint != null) fingerprint.cancel();
        fingerprint = null;
    }

    @Override
    public void onBackPressed() {
        if (mode == UNLOCK) moveTaskToBack(true); // leaves the app, still locked
        else super.onBackPressed();
    }

    private void submit() {
        String text = pin.getText().toString();
        if (text.isEmpty()) return;
        pin.setText("");
        if (mode == CHOOSE) {
            choose(text);
        } else if (lock.check(text)) {
            passed();
        } else {
            message.setText("Wrong PIN");
            showWait();
        }
    }

    private void choose(String text) {
        if (first == null && text.length() < AppLock.MIN_DIGITS) {
            message.setText("Use at least " + AppLock.MIN_DIGITS + " digits");
        } else if (first == null) {
            first = text;
            title.setText("Repeat the PIN");
            message.setText("");
        } else if (first.equals(text)) {
            lock.setPin(text);
            finish();
        } else {
            first = null;
            title.setText("Choose a PIN");
            message.setText("The two PINs were different. Try again.");
        }
    }

    private void passed() {
        if (mode == TURN_OFF) lock.clear();
        else lock.unlock();
        finish();
    }

    /** Counts down while a new try is not allowed yet. */
    private void showWait() {
        long ms = lock.waitMs();
        ok.setEnabled(ms == 0);
        message.removeCallbacks(countdown);
        if (ms > 0) {
            message.setText("Too many wrong PINs. Wait " + (ms + 999) / 1000 + " s.");
            message.postDelayed(countdown, 500);
        } else if (message.getText().toString().startsWith("Too many")) {
            message.setText("");
        }
    }

    private boolean canUseFingerprint() {
        return mode == UNLOCK && lock.useFingerprint() && hasFingerprint(this);
    }

    private void askFingerprint() {
        if (fingerprint != null) return;
        CancellationSignal signal = fingerprint = new CancellationSignal();
        new BiometricPrompt.Builder(this).setTitle("Unlock " + getString(R.string.app_name))
                .setNegativeButton("Use PIN", getMainExecutor(), (d, which) -> fingerprint = null)
                .build().authenticate(signal, getMainExecutor(), new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                        passed();
                    }

                    @Override
                    public void onAuthenticationError(int code, CharSequence text) {
                        if (fingerprint == signal) fingerprint = null; // the PIN still works
                    }
                });
    }
}
