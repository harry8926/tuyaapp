package com.iot.tuyaapp.tuya;

import com.iot.tuyaapp.data.Session;
import com.thingclips.smart.android.user.api.ILoginCallback;
import com.thingclips.smart.android.user.api.ILogoutCallback;
import com.thingclips.smart.android.user.api.IRegisterCallback;
import com.thingclips.smart.android.user.bean.User;
import com.thingclips.smart.home.sdk.ThingHomeSdk;

/** Signs in and creates accounts in Tuya's cloud, with a user name (Tuya: "UID") and a password. */
public final class TuyaAccount {
    public interface Callback {
        /** @param error a message for the user, or null when it worked */
        void onDone(String error);
    }

    private final Session session;

    public TuyaAccount(Session session) {
        this.session = session;
    }

    public static boolean isSignedIn() {
        return TuyaSdk.isReady() && ThingHomeSdk.getUserInstance().isLogin();
    }

    public void signIn(String country, String userName, String password, Callback cb) {
        String name = AccountName.userName(userName);
        ILoginCallback result = new ILoginCallback() {
            @Override
            public void onSuccess(User user) {
                TuyaSdk.onMain(() -> signedIn(user, country, name, cb));
            }

            @Override
            public void onError(String code, String error) {
                fail(cb, code, error);
            }
        };
        ThingHomeSdk.getUserInstance().loginWithUid(country, name, password, result);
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
        String name = nick == null || nick.trim().isEmpty() ? account : nick.trim();
        session.startTuya(user.getUid(), name);
        session.setCountryCode(country);
        cb.onDone(null);
    }

    private static void fail(Callback cb, String code, String error) {
        TuyaSdk.onMain(() -> cb.onDone(TuyaSdk.text(code, error)));
    }
}
