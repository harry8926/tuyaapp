package com.iot.tuyaapp.tuya;

import com.iot.tuyaapp.data.Session;
import com.thingclips.smart.android.user.api.ILoginCallback;
import com.thingclips.smart.android.user.api.ILogoutCallback;
import com.thingclips.smart.android.user.api.IRegisterCallback;
import com.thingclips.smart.android.user.api.IResetPasswordCallback;
import com.thingclips.smart.android.user.bean.User;
import com.thingclips.smart.home.sdk.ThingHomeSdk;
import com.thingclips.smart.sdk.api.IResultCallback;

/**
 * Sign in, sign up and password reset with Tuya's cloud. New accounts have a user name (Tuya: "UID"). Signing in and
 * resetting the password also work for accounts with an e-mail address or phone number.
 */
public final class TuyaAccount {
    private static final int CODE_RESET_PASSWORD = 3;

    public interface Callback {
        /** @param error a message for the user, or null when it worked */
        void onDone(String error);
    }

    private final Session session;

    public TuyaAccount(Session session) {
        this.session = session;
    }

    private static boolean isEmail(String account) {
        return AccountName.kindOf(account) == AccountName.Kind.EMAIL;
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
        switch (AccountName.kindOf(account)) {
            case EMAIL:
                ThingHomeSdk.getUserInstance().loginWithEmail(country, account, password, result);
                break;
            case PHONE:
                ThingHomeSdk.getUserInstance().loginWithPhonePassword(country, account, password, result);
                break;
            default:
                ThingHomeSdk.getUserInstance().loginWithUid(country, AccountName.userName(account), password, result);
        }
    }

    /** Needs no verification code. Tuya cannot reset the password of such an account by e-mail or SMS. */
    public void register(String country, String userName, String password, Callback cb) {
        String name = AccountName.userName(userName);
        IRegisterCallback result = new IRegisterCallback() {
            @Override
            public void onSuccess(User user) {
                TuyaSdk.onMain(() -> signedIn(user, country, name, cb));
            }

            @Override
            public void onError(String errorCode, String error) {
                fail(cb, errorCode, error);
            }
        };
        ThingHomeSdk.getUserInstance().registerAccountWithUid(country, name, password, result);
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
    public void sendCode(String country, String account, Callback cb) {
        ThingHomeSdk.getUserInstance().sendVerifyCodeWithUserName(account, "", country, CODE_RESET_PASSWORD, new IResultCallback() {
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
