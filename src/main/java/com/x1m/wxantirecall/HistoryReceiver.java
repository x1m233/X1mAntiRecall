package com.x1m.wxantirecall;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

/**
 * Receives recall records from the hooked WeChat process and stores them in the module
 * app's own private SharedPreferences.
 *
 * <p>The hooked process only gets a read-only {@link SharedPreferences} from
 * XposedModule#getRemotePreferences() in LSPosed API 102 (its edit() throws
 * UnsupportedOperationException), so history writes have to happen in the module process.
 * The hook sends an explicit broadcast here; the UI reads the same local file.</p>
 */
public final class HistoryReceiver extends BroadcastReceiver {
    private static final String TAG = "X1mAntiRecallUI";
    public static final String ACTION_APPEND = "com.x1m.wxantirecall.action.APPEND_HISTORY";
    public static final String LOCAL_PREFS = "x1m_history_local";

    public static final String EXTRA_ID = "id";
    public static final String EXTRA_TALKER = "talker";
    public static final String EXTRA_SENDER = "sender";
    public static final String EXTRA_TYPE = "type";
    public static final String EXTRA_TEXT = "text";
    public static final String EXTRA_TIME = "time";
    public static final String EXTRA_LOCAL_ID = "localId";
    public static final String EXTRA_SERVER_ID = "serverId";
    public static final String EXTRA_NOTICE_OK = "noticeOk";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION_APPEND.equals(intent.getAction())) return;
        try {
            int sentUid = Build.VERSION.SDK_INT >= 34 ? getSentFromUid() : -1;
            boolean trusted = sentUid < 0;
            if (sentUid >= 0) {
                try {
                    int wxUid = context.getPackageManager().getPackageUid("com.tencent.mm", 0);
                    trusted = sentUid == wxUid;
                } catch (PackageManager.NameNotFoundException ignored) {
                    trusted = false;
                }
            }
            if (!trusted) {
                Log.w(TAG, "HISTORY REJECTED untrusted sender uid=" + sentUid);
                return;
            }

            RecallRecord record = new RecallRecord();
            record.id = safe(intent.getStringExtra(EXTRA_ID));
            record.talker = safe(intent.getStringExtra(EXTRA_TALKER));
            record.sender = safe(intent.getStringExtra(EXTRA_SENDER));
            record.type = intent.getIntExtra(EXTRA_TYPE, 0);
            record.text = safe(intent.getStringExtra(EXTRA_TEXT));
            record.time = intent.getLongExtra(EXTRA_TIME, 0L);
            record.localId = intent.getLongExtra(EXTRA_LOCAL_ID, 0L);
            record.serverId = intent.getLongExtra(EXTRA_SERVER_ID, 0L);
            record.noticeOk = intent.getBooleanExtra(EXTRA_NOTICE_OK, false);
            if (record.id.isEmpty() || record.localId <= 0 || record.serverId == 0L) {
                Log.w(TAG, "HISTORY REJECTED malformed record id=" + record.id);
                return;
            }

            SharedPreferences prefs = context.getSharedPreferences(LOCAL_PREFS, Context.MODE_PRIVATE);
            boolean ok = HistoryStore.append(prefs, record);
            Log.i(TAG, "HISTORY " + (ok ? "STORED" : "STORE_FAILED") + " fromUid=" + sentUid
                    + " id=" + record.id + " type=" + record.type + " senderLen=" + record.sender.length()
                    + " textLen=" + record.text.length() + " noticeOk=" + record.noticeOk);
        } catch (Throwable error) {
            Log.e(TAG, "HISTORY RECEIVE_FAILED", error);
        }
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
