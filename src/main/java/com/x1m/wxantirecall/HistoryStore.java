package com.x1m.wxantirecall;

import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** JSON persistence for recall history inside LSPosed remote preferences. */
public final class HistoryStore {
    public static final String KEY_HISTORY = "history_json";
    public static final int MAX_RECORDS = 500;
    public static final int MAX_TEXT = 500;

    private HistoryStore() {
    }

    public static synchronized List<RecallRecord> load(SharedPreferences prefs) {
        List<RecallRecord> out = new ArrayList<>();
        if (prefs == null) return out;
        String raw;
        try {
            raw = prefs.getString(KEY_HISTORY, null);
        } catch (Throwable ignored) {
            return out;
        }
        if (raw == null || raw.isEmpty()) return out;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                RecallRecord r = new RecallRecord();
                r.id = o.optString("id", "");
                r.talker = o.optString("talker", "");
                r.sender = o.optString("sender", "");
                r.type = o.optInt("type", 0);
                r.text = o.optString("text", "");
                r.time = o.optLong("time", 0L);
                r.localId = o.optLong("localId", 0L);
                r.serverId = o.optLong("serverId", 0L);
                r.noticeOk = o.optBoolean("noticeOk", false);
                r.fav = o.optBoolean("fav", false);
                out.add(r);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static JSONObject toJson(RecallRecord r) throws Exception {
        JSONObject o = new JSONObject();
        o.put("id", r.id);
        o.put("talker", r.talker);
        o.put("sender", r.sender);
        o.put("type", r.type);
        o.put("text", r.text);
        o.put("time", r.time);
        o.put("localId", r.localId);
        o.put("serverId", r.serverId);
        o.put("noticeOk", r.noticeOk);
        o.put("fav", r.fav);
        return o;
    }

    public static synchronized boolean save(SharedPreferences prefs, List<RecallRecord> records) {
        if (prefs == null) return false;
        try {
            JSONArray arr = new JSONArray();
            int limit = Math.min(records.size(), MAX_RECORDS);
            for (int i = 0; i < limit; i++) {
                RecallRecord r = records.get(i);
                if (r.text != null && r.text.length() > MAX_TEXT) {
                    r.text = r.text.substring(0, MAX_TEXT);
                }
                arr.put(toJson(r));
            }
            return prefs.edit().putString(KEY_HISTORY, arr.toString()).commit();
        } catch (Throwable error) {
            return false;
        }
    }

    /** Hook-side append. Newest record goes first; only the latest 500 are kept. */
    public static synchronized boolean append(SharedPreferences prefs, RecallRecord record) {
        if (prefs == null || record == null) return false;
        List<RecallRecord> list = load(prefs);
        list.add(0, record);
        while (list.size() > MAX_RECORDS) {
            list.remove(list.size() - 1);
        }
        return save(prefs, list);
    }
}
