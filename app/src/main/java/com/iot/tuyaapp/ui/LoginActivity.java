package com.iot.tuyaapp.ui;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.iot.tuyaapp.R;
import com.iot.tuyaapp.data.Session;
import com.iot.tuyaapp.tuya.TuyaAccount;
import com.iot.tuyaapp.tuya.TuyaSdk;

/** Sign in with a Tuya account of this app, register one, reset its password, or start the demo. */
public class LoginActivity extends BaseActivity {
    /** Shown when the screen opens, e.g. that the login expired. */
    public static final String EXTRA_MESSAGE = "message";
    private static final String STATE_MODE = "mode";

    private enum Mode {SIGN_IN, REGISTER, RESET}

    private Session session;
    private TuyaAccount account;
    private Mode mode = Mode.SIGN_IN;

    private EditText country, name, password, code;
    private View codeRow, forgot, sendCode;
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
        country = findViewById(R.id.inputCountry);
        name = findViewById(R.id.inputAccount);
        password = findViewById(R.id.inputPassword);
        codeRow = findViewById(R.id.rowCode);
        code = findViewById(R.id.inputCode);
        sendCode = findViewById(R.id.btnSendCode);
        message = findViewById(R.id.loginError);
        submit = findViewById(R.id.btnSubmit);
        switchMode = findViewById(R.id.btnSwitchMode);
        forgot = findViewById(R.id.btnForgot);
        country.setText(session.countryCode());

        submit.setOnClickListener(v -> submit());
        sendCode.setOnClickListener(v -> sendCode());
        switchMode.setOnClickListener(v -> setMode(mode == Mode.SIGN_IN ? Mode.REGISTER : Mode.SIGN_IN));
        forgot.setOnClickListener(v -> setMode(Mode.RESET));
        findViewById(R.id.btnDemo).setOnClickListener(v -> {
            session.startDemo();
            openMain();
        });
        setMode(savedInstanceState == null ? Mode.SIGN_IN : Mode.valueOf(savedInstanceState.getString(STATE_MODE)));

        if (!TuyaSdk.isReady()) {
            submit.setEnabled(false);
            sendCode.setEnabled(false);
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
        title.setText(m == Mode.REGISTER ? "Create account" : m == Mode.RESET ? "Reset password" : "Welcome back");
        submit.setText(m == Mode.REGISTER ? "Create account" : m == Mode.RESET ? "Set new password" : "Sign in");
        password.setHint(m == Mode.SIGN_IN ? "Password" : "New password (6 to 20 characters)");
        switchMode.setText(m == Mode.SIGN_IN ? "New here? Create an account" : "I already have an account");
        codeRow.setVisibility(m == Mode.SIGN_IN ? View.GONE : View.VISIBLE);
        forgot.setVisibility(m == Mode.SIGN_IN ? View.VISIBLE : View.GONE);
        if (TuyaSdk.isReady()) message.setVisibility(View.GONE);
    }

    private void sendCode() {
        if (isMissing(country, "the country calling code") || isMissing(name, "your e-mail or phone number")) return;
        busy(true);
        account.sendCode(text(country), text(name),
                mode == Mode.RESET ? TuyaAccount.CODE_RESET_PASSWORD : TuyaAccount.CODE_REGISTER, error -> {
                    busy(false);
                    if (error != null) show(error, true);
                    else show("The code was sent to " + text(name) + ".", false);
                });
    }

    private void submit() {
        if (isMissing(country, "the country calling code") || isMissing(name, "your e-mail or phone number")
                || isMissing(password, "a password") || (mode != Mode.SIGN_IN && isMissing(code, "the verification code"))) return;
        busy(true);
        String pass = password.getText().toString();
        if (mode == Mode.RESET) {
            account.resetPassword(text(country), text(name), text(code), pass, error -> {
                busy(false);
                if (error != null) {
                    show(error, true);
                } else {
                    setMode(Mode.SIGN_IN);
                    show("Password changed. You can sign in now.", false);
                }
            });
            return;
        }
        TuyaAccount.Callback done = error -> {
            busy(false);
            if (error != null) show(error, true);
            else if (!isDestroyed()) openMain();
        };
        if (mode == Mode.REGISTER) account.register(text(country), text(name), pass, text(code), done);
        else account.signIn(text(country), text(name), pass, done);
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
        sendCode.setEnabled(!on);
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
