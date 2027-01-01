package com.x1m.wxantirecall;

import android.content.SharedPreferences;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** Constants and pure helpers shared by the hook process and the module UI process. */
public final class RecallConfig {
    public static final String GROUP_CONFIG = "x1m_recall_cfg";
    public static final String GROUP_HISTORY = "x1m_recall_history";

    public static final String KEY_NOTICE_ENABLED = "notice_enabled";
    public static final String KEY_TEMPLATE = "notice_template";
    public static final String KEY_REASON_ENABLED = "reason_enabled";
    public static final String KEY_REASONS = "reasons_json";
    public static final String KEY_LAST_REASON = "last_reason";

    public static final String DEFAULT_TEMPLATE = "{name}\u5c1d\u8bd5\u64a4\u56de\u4e00\u6761\u6d88\u606f";
    public static final String CLICK_TEXT = "\u4e00\u6761\u6d88\u606f";
    public static final int MAX_TEMPLATE_LEN = 200;
    public static final int MAX_REASON_LEN = 40;
    public static final int MAX_REASONS = 100;
    public static final String LOCATOR_PREFIX = "x1m-antirecall://locate?localId=";

    private RecallConfig() {
    }

    public static boolean isNoticeEnabled(SharedPreferences prefs) {
        return prefs == null || prefs.getBoolean(KEY_NOTICE_ENABLED, true);
    }

    public static String readTemplate(SharedPreferences prefs) {
        String value = prefs == null ? null : prefs.getString(KEY_TEMPLATE, null);
        if (value == null || value.trim().isEmpty()) return DEFAULT_TEMPLATE;
        return value.trim();
    }

    public static boolean isReasonEnabled(SharedPreferences prefs) {
        return prefs != null && prefs.getBoolean(KEY_REASON_ENABLED, false);
    }

    public static List<String> readReasons(SharedPreferences prefs) {
        List<String> list = new ArrayList<>();
        String raw = prefs == null ? null : prefs.getString(KEY_REASONS, null);
        if (raw != null) {
            try {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    String s = arr.optString(i, "").trim();
                    if (!s.isEmpty() && s.length() <= MAX_REASON_LEN && !list.contains(s)) {
                        list.add(s);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        if (list.isEmpty()) return ExcuseGenerator.builtIn();
        return list;
    }

    public static boolean writeReasons(SharedPreferences prefs, List<String> reasons) {
        if (prefs == null) return false;
        JSONArray arr = new JSONArray();
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (String r : reasons) {
            if (r != null) {
                String s = r.trim();
                if (!s.isEmpty()) unique.add(s);
            }
        }
        for (String s : unique) arr.put(s);
        return prefs.edit().putString(KEY_REASONS, arr.toString()).commit();
    }

    public static String readLastReason(SharedPreferences prefs) {
        return prefs == null ? null : prefs.getString(KEY_LAST_REASON, null);
    }

    /** Extract the sender display name from WeChat's local recall replacement text. */
    public static String extractName(String nativeReplacement) {
        if (nativeReplacement == null) return "\u5bf9\u65b9";
        String[] phrases = {
                "\u64a4\u56de\u4e86\u4e00\u6761\u6d88\u606f",
                "\u64a4\u56de\u4e00\u6761\u6d88\u606f",
                "\u64a4\u56de"
        };
        for (String phrase : phrases) {
            int idx = nativeReplacement.indexOf(phrase);
            if (idx > 0) {
                String name = nativeReplacement.substring(0, idx).trim();
                if (!name.isEmpty()) return name;
            }
        }
        return "\u5bf9\u65b9";
    }

    public static String renderNotice(String name, String template, boolean reasonEnabled,
                                      String reason) {
        String t = (template == null || template.trim().isEmpty()) ? DEFAULT_TEMPLATE : template.trim();
        String nm = (name == null || name.trim().isEmpty()) ? "\u5bf9\u65b9" : name.trim();
        String base = t.replace("{name}", nm);
        boolean hasReason = reasonEnabled && reason != null && !reason.trim().isEmpty();
        if (hasReason) {
            String r = reason.trim();
            if (base.contains("{reason}")) {
                base = base.replace("{reason}", r);
            } else {
                String suffix = "\uff08\u7406\u7531\uff1a" + r + "\uff09";
                int maxBase = MAX_TEMPLATE_LEN - suffix.length();
                if (maxBase < 1) {
                    suffix = suffix.substring(0, MAX_TEMPLATE_LEN);
                    base = "";
                } else if (base.length() > maxBase) {
                    base = base.substring(0, maxBase);
                }
                base = base + suffix;
            }
        } else {
            base = base.replace("{reason}", "");
        }
        base = base.trim();
        if (base.length() > MAX_TEMPLATE_LEN) base = base.substring(0, MAX_TEMPLATE_LEN);
        return base;
    }
}
