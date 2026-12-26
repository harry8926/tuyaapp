package com.iot.tuyaapp.ui;

import android.content.Intent;
import android.os.Bundle;
import android.telephony.TelephonyManager;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.google.android.material.switchmaterial.SwitchMaterial;
import com.iot.tuyaapp.R;
import com.iot.tuyaapp.data.LocalAccounts;
import com.iot.tuyaapp.data.Session;
import com.iot.tuyaapp.tuya.AccountName;
import com.iot.tuyaapp.tuya.TuyaAccount;
import com.iot.tuyaapp.tuya.TuyaSdk;

import java.util.Locale;

/**
 * Sign in or create an account, or start the demo. Accounts exist only on this phone and need no internet and no Tuya
 * keys. When the app was built with Tuya keys, a switch offers accounts in Tuya's cloud too.
 */
public class LoginActivity extends BaseActivity {
    /** Shown when the screen opens, e.g. that the login expired. */
    public static final String EXTRA_MESSAGE = "message";
    private static final String STATE_MODE = "mode";

    private enum Mode {SIGN_IN, REGISTER}

    private Session session;
    private TuyaAccount account;
    private Mode mode = Mode.SIGN_IN;

    private EditText name, password;
    private TextView title, message, submit, switchMode;
    private SwitchMaterial useTuya;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        session = new Session(this);
        if (session.isDemo() || session.isLocal() || (session.currentUser() != null && TuyaAccount.isSignedIn())) {
            openMain();
            return;
        }
        account = new TuyaAccount(session);
        setContentView(R.layout.activity_login);
        title = findViewById(R.id.loginTitle);
        name = findViewById(R.id.inputAccount);
        password = findViewById(R.id.inputPassword);
        message = findViewById(R.id.loginError);
        submit = findViewById(R.id.btnSubmit);
        switchMode = findViewById(R.id.btnSwitchMode);

        useTuya = findViewById(R.id.switchTuya);
        Ui.show(useTuya, TuyaSdk.isReady());
        useTuya.setOnCheckedChangeListener((b, checked) -> setMode(mode));

        submit.setOnClickListener(v -> submit());
        switchMode.setOnClickListener(v -> setMode(mode == Mode.SIGN_IN ? Mode.REGISTER : Mode.SIGN_IN));
        findViewById(R.id.btnDemo).setOnClickListener(v -> {
            session.startDemo();
            openMain();
        });
        setMode(savedInstanceState == null ? Mode.SIGN_IN : Mode.valueOf(savedInstanceState.getString(STATE_MODE)));

        if (getIntent().hasExtra(EXTRA_MESSAGE)) { // from Tuya's cloud
            useTuya.setChecked(true);
            show(getIntent().getStringExtra(EXTRA_MESSAGE), true);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(STATE_MODE, mode.name());
    }

    private void setMode(Mode m) {
        mode = m;
        boolean register = m == Mode.REGISTER;
        title.setText(register ? "Create account" : "Welcome back");
        submit.setText(register ? "Create account" : "Sign in");
        password.setHint(register ? useTuya.isChecked() ? "New password, 6-20 characters" : "New password, " + LocalAccounts.MIN_PASSWORD + "+ characters" : "Password");
        switchMode.setText(register ? "I already have an account" : "New here? Create an account");
        if (register) show(useTuya.isChecked() ? "Keep your password safe. It cannot be reset."
                : "The account exists only on this phone. Keep your password safe: it cannot be reset, and it also opens your key backup.", false);
        else message.setVisibility(View.GONE);
    }

    /** Tuya stores an account in the region of its country, so signing in needs the same calling code as creating it. It is not asked: the app keeps it, or takes it from the phone. */
    private String phoneCountry() {
        if (!session.countryCode().isEmpty()) return session.countryCode();
        TelephonyManager phone = (TelephonyManager) getSystemService(TELEPHONY_SERVICE);
        return AccountName.callingCode(phone == null ? null : phone.getSimCountryIso(), Locale.getDefault().getCountry());
    }

    private void submit() {
        if (isMissing(name, "your user name")) return;
        if (!AccountName.isUserName(text(name))) {
            show(AccountName.RULE, true);
            name.requestFocus();
            return;
        }
        if (isMissing(password, "a password")) return;
        if (!useTuya.isChecked()) {
            submitLocal(AccountName.userName(text(name)), password.getText().toString(), mode == Mode.REGISTER);
            return;
        }
        String country = phoneCountry();
        if (country.isEmpty()) {
            show("The country of this phone is unknown. Set a region in the phone's language settings.", true);
            return;
        }
        busy(true);
        String pass = password.getText().toString();
        if (mode == Mode.REGISTER) account.register(country, text(name), pass, this::signedIn);
        else account.signIn(country, text(name), pass, this::signedIn);
    }

    private void submitLocal(String user, String pass, boolean register) {
        busy(true);
        LocalAccounts accounts = new LocalAccounts(this);
        new Thread(() -> {
            String error = register ? accounts.create(user, pass) : accounts.check(user, pass);
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                if (error == null) session.startLocal(user);
                signedIn(error);
            });
        }).start();
    }

    private void signedIn(String error) {
        busy(false);
        if (error != null) show(error, true);
        else if (!isDestroyed()) openMain();
    }

    private static String text(EditText e) {
        return e.getText().toString().trim();
    }

    private boolean isMissing(EditText e, String what) {
        if (!text(e).isEmpty()) return false;
        show("Enter " + what + ".", true);
        e.requestFocus();
        return true;
    }

    private void busy(boolean on) {
        submit.setEnabled(!on);
        if (on) show("Please wait…", false);
    }

    private void show(String text, boolean error) {
        message.setText(text);
        message.setTextColor(error ? ContextCompat.getColor(this, R.color.danger) : Ui.color(this, R.attr.appMuted));
        message.setVisibility(View.VISIBLE);
    }

    private void openMain() {
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }
}
