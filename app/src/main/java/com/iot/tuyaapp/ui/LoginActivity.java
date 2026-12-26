package com.iot.tuyaapp.ui;

import android.content.Intent;
import android.os.Bundle;
import android.telephony.TelephonyManager;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.iot.tuyaapp.R;
import com.iot.tuyaapp.data.Session;
import com.iot.tuyaapp.tuya.AccountName;
import com.iot.tuyaapp.tuya.TuyaAccount;
import com.iot.tuyaapp.tuya.TuyaSdk;

import java.util.Locale;

/** Sign in with a Tuya account of this app, register one, or start the demo. */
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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        session = new Session(this);
        if (session.isDemo() || (session.currentUser() != null && TuyaAccount.isSignedIn())) {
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

        submit.setOnClickListener(v -> submit());
        switchMode.setOnClickListener(v -> setMode(mode == Mode.SIGN_IN ? Mode.REGISTER : Mode.SIGN_IN));
        findViewById(R.id.btnDemo).setOnClickListener(v -> {
            session.startDemo();
            openMain();
        });
        setMode(savedInstanceState == null ? Mode.SIGN_IN : Mode.valueOf(savedInstanceState.getString(STATE_MODE)));

        if (!TuyaSdk.isReady()) {
            submit.setEnabled(false);
            show(TuyaSdk.problem(), false);
        } else if (getIntent().hasExtra(EXTRA_MESSAGE)) {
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
        password.setHint(register ? "New password, 6-20 characters" : "Password");
        switchMode.setText(register ? "I already have an account" : "New here? Create an account");
        if (!TuyaSdk.isReady()) return;
        if (register) show("Keep your password safe. It cannot be reset.", false);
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
