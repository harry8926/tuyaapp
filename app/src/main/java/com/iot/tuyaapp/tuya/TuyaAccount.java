package com.iot.tuyaapp.tuya;

import com.iot.tuyaapp.data.Session;
import com.thingclips.smart.android.user.api.ILoginCallback;
import com.thingclips.smart.android.user.api.ILogoutCallback;
import com.thingclips.smart.android.user.api.IRegisterCallback;
import com.thingclips.smart.android.user.api.IResetPasswordCallback;
import com.thingclips.smart.android.user.bean.User;
import com.thingclips.smart.home.sdk.ThingHomeSdk;
import com.thingclips.smart.sdk.api.IResultCallback;

/** Sign in, sign up and password reset with Tuya's cloud. An account name with "@" is an e-mail address, else a phone number. */
public final class TuyaAccount {
    public static final int CODE_REGISTER = 1;
    public static final int CODE_RESET_PASSWORD = 3;

    public interface Callback {
        /** @param error a message for the user, or null when it worked */
        void onDone(String error);
    }

    private final Session session;

    public TuyaAccount(Session session) {
        this.session = session;
    }

    public static boolean isEmail(String account) {
        return account.contains("@");
    }

    public static boolean isSignedIn() {
        return TuyaSdk.isReady() && ThingHomeSdk.getUserInstance().isLogin();
    }

    public void signIn(String country, String account, String password, Callback cb) {
        ILoginCallback result = new ILoginCallback() {
            @Override
            public void onSuccess(User user) {
                TuyaSdk.onMain(() -> signedIn(user, country, account, cb));
            }

            @Override
            public void onError(String code, String error) {
                fail(cb, code, error);
            }
        };
        if (isEmail(account)) ThingHomeSdk.getUserInstance().loginWithEmail(country, account, password, result);
        else ThingHomeSdk.getUserInstance().loginWithPhonePassword(country, account, password, result);
    }

    public void register(String country, String account, String password, String code, Callback cb) {
        IRegisterCallback result = new IRegisterCallback() {
            @Override
            public void onSuccess(User user) {
                TuyaSdk.onMain(() -> signedIn(user, country, account, cb));
            }

            @Override
            public void onError(String errorCode, String error) {
                fail(cb, errorCode, error);
            }
        };
        if (isEmail(account)) ThingHomeSdk.getUserInstance().registerAccountWithEmail(country, account, password, code, result);
        else ThingHomeSdk.getUserInstance().registerAccountWithPhone(country, account, password, code, result);
    }

    public void resetPassword(String country, String account, String code, String newPassword, Callback cb) {
        IResetPasswordCallback result = new IResetPasswordCallback() {
            @Override
            public void onSuccess() {
                TuyaSdk.onMain(() -> cb.onDone(null));
            }

            @Override
            public void onError(String errorCode, String error) {
                fail(cb, errorCode, error);
            }
        };
        if (isEmail(account)) ThingHomeSdk.getUserInstance().resetEmailPassword(country, account, code, newPassword, result);
        else ThingHomeSdk.getUserInstance().resetPhonePassword(country, account, code, newPassword, result);
    }

    /** Tuya sends a verification code by e-mail or SMS. */
    public void sendCode(String country, String account, int purpose, Callback cb) {
        ThingHomeSdk.getUserInstance().sendVerifyCodeWithUserName(account, "", country, purpose, new IResultCallback() {
            @Override
            public void onSuccess() {
                TuyaSdk.onMain(() -> cb.onDone(null));
            }

            @Override
            public void onError(String code, String error) {
                fail(cb, code, error);
            }
        });
    }

    /** Tells Tuya; the app itself signs out in any case, also without internet. */
    public static void signOut() {
        if (!isSignedIn()) return;
        ThingHomeSdk.getUserInstance().logout(new ILogoutCallback() {
            @Override
            public void onSuccess() {
            }

            @Override
            public void onError(String code, String error) {
            }
        });
    }

    private void signedIn(User user, String country, String account, Callback cb) {
        String nick = user.getNickName();
        String name = nick == null || nick.trim().isEmpty() ? account.split("@")[0] : nick.trim();
        session.startTuya(user.getUid(), name);
        session.setCountryCode(country);
        cb.onDone(null);
    }

    private static void fail(Callback cb, String code, String error) {
        TuyaSdk.onMain(() -> cb.onDone(TuyaSdk.text(code, error)));
    }
}
