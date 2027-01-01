package com.x1m.wxantirecall;

import android.app.Application;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import io.github.libxposed.service.RemotePrefsRefresher;
import io.github.libxposed.service.XposedService;
import io.github.libxposed.service.XposedServiceHelper;

/** UI-process bridge to the LSPosed service for reading/writing remote preferences. */
public final class ModuleApp extends Application implements XposedServiceHelper.OnServiceListener {
    private static final String TAG = "X1mAntiRecallUI";
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile XposedService service;
    private volatile MainActivity activity;

    @Override
    public void onCreate() {
        super.onCreate();
        try {
            XposedServiceHelper.registerListener(this);
        } catch (Throwable error) {
            Log.e(TAG, "SERVICE_REGISTER_FAILED", error);
        }
    }

    @Override
    public void onServiceBind(XposedService newService) {
        service = newService;
        main.post(() -> {
            MainActivity a = activity;
            if (a != null) a.onServiceChanged();
        });
    }

    @Override
    public void onServiceDied(XposedService oldService) {
        if (service == oldService) service = null;
        main.post(() -> {
            MainActivity a = activity;
            if (a != null) a.onServiceChanged();
        });
    }

    void setActivity(MainActivity newActivity) {
        activity = newActivity;
    }

    void clearActivity(MainActivity oldActivity) {
        if (activity == oldActivity) activity = null;
    }

    boolean isConnected() {
        return service != null;
    }

    String statusText() {
        return service != null
                ? "\u5df2\u8fde\u63a5 LSPosed \u670d\u52a1 \u00b7 \u914d\u7f6e\u4e0e\u5386\u53f2\u5b9e\u65f6\u540c\u6b65"
                : "\u672a\u8fde\u63a5 LSPosed \u670d\u52a1\uff1a\u8bf7\u4ece LSPosed \u7ba1\u7406\u5668\u6253\u5f00\u672c\u6a21\u5757";
    }

    SharedPreferences freshPrefs(String group) throws Exception {
        XposedService s = service;
        if (s == null) return null;
        return RemotePrefsRefresher.fresh(s, group);
    }
}
