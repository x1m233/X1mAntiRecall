package io.github.libxposed.service;

import android.content.SharedPreferences;
import android.os.RemoteException;

/**
 * Package-local bridge into libxposed-service: requests a fresh snapshot of a remote
 * preference group instead of using XposedService's cached (potentially stale) instance.
 * Needed because the hooked WeChat process writes recall history while the module UI reads it.
 */
public final class RemotePrefsRefresher {
    private RemotePrefsRefresher() {
    }

    public static SharedPreferences fresh(XposedService service, String group) throws RemoteException {
        return RemotePreferences.newInstance(service, group);
    }
}
