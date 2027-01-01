package com.x1m.wxantirecall;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** X1m Recall Center: settings, recall museum and local leaderboard. */
public final class MainActivity extends Activity {
    private static final int TAB_SETTINGS = 0;
    private static final int TAB_MUSEUM = 1;
    private static final int TAB_RANK = 2;

    private static final int BG = 0xFF0B1220;
    private static final int CARD = 0xFF162234;
    private static final int CARD_EDGE = 0xFF2A3B50;
    private static final int WHITE = 0xFFF1F5F9;
    private static final int MUTED = 0xFF9FB3C8;
    private static final int ACCENT = 0xFF07C160;
    private static final int DANGER = 0xFFFF7A7A;
    private static final String[] RANGE_LABELS = {"\u672c\u5468", "\u672c\u6708", "\u672c\u5e74", "\u5168\u90e8"};
    private static final FunStats.Range[] RANGES = {
            FunStats.Range.WEEK, FunStats.Range.MONTH, FunStats.Range.YEAR, FunStats.Range.ALL
    };

    private ModuleApp app;
    private LinearLayout content;
    private TextView statusView;
    private Button tabSettings, tabMuseum, tabRank;
    private int currentTab = TAB_SETTINGS;

    private List<RecallRecord> allHistory = new ArrayList<>();
    private List<RecallRecord> filteredHistory = new ArrayList<>();
    private String filterSender = null;
    private Integer filterType = null;
    private String filterSearch = "";
    private boolean includeRawMuseum = false;
    private boolean includeRawRank = false;
    private int rankRangeIndex = 1;
    private MuseumAdapter museumAdapter;
    private TextView museumSummary;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        app = (ModuleApp) getApplication();
        app.setActivity(this);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        buildRoot();
        updateStatus();
        showTab(TAB_SETTINGS);
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatus();
        if (app.isConnected()) renderCurrentTab();
    }

    @Override
    protected void onDestroy() {
        app.clearActivity(this);
        super.onDestroy();
    }

    void onServiceChanged() {
        updateStatus();
        renderCurrentTab();
    }

    private void buildRoot() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setFitsSystemWindows(true);

        TextView title = tv("X1m \u64a4\u56de\u4e2d\u5fc3", 26, ACCENT, true);
        title.setPadding(dp(18), dp(14), dp(18), 0);
        root.addView(title);
        statusView = tv("", 13, MUTED, false);
        statusView.setPadding(dp(18), dp(2), dp(18), dp(8));
        root.addView(statusView);

        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setPadding(dp(10), 0, dp(10), dp(8));
        tabSettings = tabButton("\u8bbe\u7f6e");
        tabMuseum = tabButton("\u535a\u7269\u9986");
        tabRank = tabButton("\u6392\u884c\u699c");
        tabs.addView(tabSettings, new LinearLayout.LayoutParams(0, dp(42), 1f));
        tabs.addView(tabMuseum, new LinearLayout.LayoutParams(0, dp(42), 1f));
        tabs.addView(tabRank, new LinearLayout.LayoutParams(0, dp(42), 1f));
        root.addView(tabs);

        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView footer = tv("v1.3.1 \u00b7 \u4ec5\u672c\u5730 \u00b7 \u65e0\u7f51\u7edc\u6743\u9650 \u00b7 \u5fae\u4fe1 8.0.80 (3220) / 8.0.81 (3240)", 12, MUTED, false);
        footer.setGravity(Gravity.CENTER);
        footer.setPadding(0, dp(4), 0, dp(8));
        root.addView(footer);
        setContentView(root);
    }

    private Button tabButton(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setPadding(0, 0, 0, 0);
        b.setOnClickListener(v -> showTab(v == tabSettings ? TAB_SETTINGS : v == tabMuseum ? TAB_MUSEUM : TAB_RANK));
        return b;
    }

    private void updateStatus() {
        if (statusView != null && app != null) statusView.setText(app.statusText());
    }

    private void showTab(int tab) {
        currentTab = tab;
        styleTab(tabSettings, tab == TAB_SETTINGS);
        styleTab(tabMuseum, tab == TAB_MUSEUM);
        styleTab(tabRank, tab == TAB_RANK);
        renderCurrentTab();
    }

    private void styleTab(Button b, boolean active) {
        b.setTextColor(active ? 0xFF062014 : WHITE);
        b.setBackground(round(active ? ACCENT : 0xFF1A2A3D, 12, 0));
    }

    private void renderCurrentTab() {
        if (content == null) return;
        content.removeAllViews();
        if (currentTab == TAB_SETTINGS) showSettings();
        else if (currentTab == TAB_MUSEUM) showMuseum();
        else showLeaderboard();
    }

    // --------------------------------------------------------------------- settings

    private void showSettings() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(4), dp(14), dp(18));
        scroll.addView(box);
        content.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        SharedPreferences cfg = configPrefs(false);

        LinearLayout noticeCard = card();
        noticeCard.addView(tv("\u64a4\u56de\u63d0\u793a", 18, ACCENT, true));
        Switch noticeSwitch = new Switch(this);
        noticeSwitch.setText("\u63d2\u5165\u672c\u5730\u63d0\u793a\uff08\u5173\u95ed\u540e\u4ecd\u4fdd\u7559\u539f\u6d88\u606f\uff09");
        noticeSwitch.setTextColor(WHITE);
        noticeSwitch.setTextSize(15);
        noticeSwitch.setChecked(RecallConfig.isNoticeEnabled(cfg));
        noticeSwitch.setOnCheckedChangeListener((v, checked) -> {
            if (putBool(RecallConfig.KEY_NOTICE_ENABLED, checked)) {
                toast(checked ? "\u63d0\u793a\u5df2\u5f00\u542f" : "\u63d0\u793a\u5df2\u5173\u95ed\uff08\u4ecd\u4fdd\u7559\u539f\u6d88\u606f\uff09");
            }
        });
        noticeCard.addView(noticeSwitch);
        noticeCard.addView(tv("\u6a21\u677f\u5360\u4f4d\u7b26\uff1a{name} = \u53d1\u9001\u8005\u6635\u79f0\uff1b{reason} = \u64a4\u56de\u7406\u7531\uff08\u9700\u5f00\u542f\u7406\u7531\u751f\u6210\u5668\uff09\u3002\u6a21\u677f\u7ed3\u5c3e\u5305\u542b\u201c\u4e00\u6761\u6d88\u606f\u201d\u65f6\u81ea\u52a8\u53d8\u4e3a\u53ef\u70b9\u51fb\u5b9a\u4f4d\u3002", 13, MUTED, false));
        EditText template = editText(RecallConfig.readTemplate(cfg), "\u63d0\u793a\u6a21\u677f\uff0c\u6700\u591a 200 \u5b57\u7b26");
        template.setMaxLines(4);
        noticeCard.addView(template, marginTop(dp(8)));
        LinearLayout row = horizontal();
        Button saveTemplate = actionButton("\u4fdd\u5b58\u6a21\u677f", true);
        Button resetTemplate = actionButton("\u6062\u590d\u9ed8\u8ba4", false);
        saveTemplate.setOnClickListener(v -> {
            String t = template.getText().toString().trim();
            if (t.isEmpty()) {
                toast("\u6a21\u677f\u4e0d\u80fd\u4e3a\u7a7a");
                return;
            }
            if (t.length() > RecallConfig.MAX_TEMPLATE_LEN) {
                toast("\u6a21\u677f\u4e0d\u80fd\u8d85\u8fc7 " + RecallConfig.MAX_TEMPLATE_LEN + " \u5b57\u7b26");
                return;
            }
            if (putString(RecallConfig.KEY_TEMPLATE, t)) {
                template.setText(t);
                toast("\u6a21\u677f\u5df2\u4fdd\u5b58\uff1b\u65b0\u64a4\u56de\u751f\u6548\uff08\u82e5\u672a\u751f\u6548\u8bf7\u91cd\u542f\u5fae\u4fe1\uff09");
            }
        });
        resetTemplate.setOnClickListener(v -> {
            if (putString(RecallConfig.KEY_TEMPLATE, RecallConfig.DEFAULT_TEMPLATE)) {
                template.setText(RecallConfig.DEFAULT_TEMPLATE);
                toast("\u5df2\u6062\u590d\u9ed8\u8ba4\u6a21\u677f");
            }
        });
        row.addView(saveTemplate, weight());
        row.addView(resetTemplate, weight());
        noticeCard.addView(row, marginTop(dp(8)));
        box.addView(noticeCard);

        SharedPreferences cfg2 = configPrefs(false);
        LinearLayout reasonCard = card();
        reasonCard.addView(tv("\u64a4\u56de\u7406\u7531\u751f\u6210\u5668", 18, ACCENT, true));
        Switch reasonSwitch = new Switch(this);
        reasonSwitch.setText("\u5728\u63d0\u793a\u4e2d\u968f\u673a\u9644\u52a0\u4e00\u4e2a\u7406\u7531\uff08\u9ed8\u8ba4\u5173\uff09");
        reasonSwitch.setTextColor(WHITE);
        reasonSwitch.setTextSize(15);
        reasonSwitch.setChecked(RecallConfig.isReasonEnabled(cfg2));
        reasonSwitch.setOnCheckedChangeListener((v, checked) -> {
            if (putBool(RecallConfig.KEY_REASON_ENABLED, checked)) {
                toast(checked ? "\u7406\u7531\u751f\u6210\u5668\u5df2\u5f00\u542f" : "\u7406\u7531\u751f\u6210\u5668\u5df2\u5173\u95ed");
            }
        });
        reasonCard.addView(reasonSwitch);
        List<String> reasons = new ArrayList<>(RecallConfig.readReasons(cfg2));
        reasonCard.addView(tv("\u7406\u7531\u6c60\uff1a" + reasons.size() + " / " + RecallConfig.MAX_REASONS
                + " \u6761\uff0c\u6bcf\u6761 \u2264 " + RecallConfig.MAX_REASON_LEN + " \u5b57\u7b26\u3002\u8fde\u7eed\u4e24\u6b21\u4e0d\u4f1a\u62bd\u5230\u540c\u4e00\u6761\u3002", 13, MUTED, false));
        LinearLayout addRow = horizontal();
        EditText newReason = editText("", "\u65b0\u589e\u7406\u7531\uff0c\u4f8b\u5982\uff1a\u88ab\u9c7c\u5403\u4e86");
        Button addReason = actionButton("\u6dfb\u52a0", true);
        addReason.setOnClickListener(v -> {
            String s = newReason.getText().toString().trim();
            if (s.isEmpty()) {
                toast("\u7406\u7531\u4e0d\u80fd\u4e3a\u7a7a");
                return;
            }
            if (s.length() > RecallConfig.MAX_REASON_LEN) {
                toast("\u7406\u7531\u4e0d\u80fd\u8d85\u8fc7 " + RecallConfig.MAX_REASON_LEN + " \u5b57\u7b26");
                return;
            }
            if (reasons.contains(s)) {
                toast("\u8fd9\u6761\u7406\u7531\u5df2\u7ecf\u5b58\u5728");
                return;
            }
            if (reasons.size() >= RecallConfig.MAX_REASONS) {
                toast("\u7406\u7531\u6c60\u5df2\u6ee1\uff08\u4e0a\u9650 " + RecallConfig.MAX_REASONS + " \u6761\uff09");
                return;
            }
            reasons.add(s);
            if (writeReasons(reasons)) {
                toast("\u7406\u7531\u5df2\u6dfb\u52a0");
                showSettings();
            }
        });
        addRow.addView(newReason, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        addRow.addView(addReason, new LinearLayout.LayoutParams(dp(76), dp(42)));
        reasonCard.addView(addRow, marginTop(dp(8)));
        Button restoreReasons = actionButton("\u6062\u590d\u5185\u7f6e\u9ed8\u8ba4\u7406\u7531", false);
        restoreReasons.setOnClickListener(v -> {
            if (RecallConfig.writeReasons(configPrefs(true), ExcuseGenerator.builtIn())) {
                toast("\u5df2\u6062\u590d " + ExcuseGenerator.builtInCount() + " \u6761\u5185\u7f6e\u7406\u7531");
                showSettings();
            }
        });
        reasonCard.addView(restoreReasons, marginTop(dp(8)));
        for (int i = 0; i < reasons.size(); i++) {
            final int index = i;
            final String reason = reasons.get(i);
            LinearLayout line = horizontal();
            TextView rt = tv(reason, 15, WHITE, false);
            line.addView(rt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            Button del = actionButton("\u5220\u9664", false);
            del.setTextSize(13);
            del.setOnClickListener(v -> {
                List<String> updated = new ArrayList<>(RecallConfig.readReasons(configPrefs(true)));
                if (index >= 0 && index < updated.size()) {
                    updated.remove(index);
                    if (RecallConfig.writeReasons(configPrefs(true), updated)) {
                        toast("\u5df2\u5220\u9664");
                        showSettings();
                    }
                }
            });
            line.addView(del, new LinearLayout.LayoutParams(dp(68), dp(36)));
            LinearLayout.LayoutParams lp = marginTop(dp(6));
            reasonCard.addView(line, lp);
        }
        box.addView(reasonCard);

        LinearLayout infoCard = card();
        infoCard.addView(tv("\u8bf4\u660e", 16, ACCENT, true));
        infoCard.addView(tv("\u2022 \u63d0\u793a\u3001\u7406\u7531\u4e0e\u5386\u53f2\u5747\u4ec5\u4fdd\u5b58\u5728\u672c\u673a\u7684 LSPosed \u8fdc\u7a0b\u914d\u7f6e\u4e2d\uff0c\u4e0d\u4e0a\u7f51\u3002\n\u2022 \u4fee\u6539\u540e\u82e5\u672a\u7acb\u5373\u751f\u6548\uff0c\u5f3a\u5236\u505c\u6b62\u5e76\u91cd\u5f00\u5fae\u4fe1\u3002\n\u2022 \u5347\u7ea7 / \u65b0 Tinker \u8865\u4e01\u540e\u82e5 Hook \u5931\u6548\uff0c\u53ef\u5728 LSPosed \u65e5\u5fd7\u770b X1mAntiRecall \u6807\u7b7e\u3002", 14, MUTED, false));
        box.addView(infoCard);
    }

    // --------------------------------------------------------------------- museum

    private void showMuseum() {
        reloadHistory();
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        content.addView(page, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding(dp(12), dp(2), dp(12), dp(6));
        museumSummary = tv("", 14, MUTED, false);
        top.addView(museumSummary);

        List<String> senders = new ArrayList<>();
        senders.add("\u5168\u90e8\u53d1\u9001\u8005");
        List<Integer> types = new ArrayList<>();
        for (RecallRecord r : allHistory) {
            if (!senders.contains(r.sender)) senders.add(r.sender);
        }
        Collections.sort(senders.subList(1, senders.size()));
        List<String> typeLabels = new ArrayList<>();
        typeLabels.add("\u5168\u90e8\u7c7b\u578b");
        List<Integer> typeValues = new ArrayList<>();
        List<Integer> seenTypes = new ArrayList<>();
        for (RecallRecord r : allHistory) {
            if (!seenTypes.contains(r.type)) {
                seenTypes.add(r.type);
                typeValues.add(r.type);
                typeLabels.add(RecallRecord.typeLabel(r.type));
            }
        }
        LinearLayout filters = horizontal();
        Spinner senderSpinner = spinner(senders);
        Spinner typeSpinner = spinner(typeLabels);
        filters.addView(senderSpinner, new LinearLayout.LayoutParams(0, dp(44), 1f));
        filters.addView(typeSpinner, new LinearLayout.LayoutParams(0, dp(44), 1f));
        top.addView(filters);
        if (filterSender != null && senders.contains(filterSender)) senderSpinner.setSelection(senders.indexOf(filterSender));
        else filterSender = null;
        int typeIdx = filterType == null ? 0 : typeValues.indexOf(filterType) + 1;
        if (typeIdx > 0) typeSpinner.setSelection(typeIdx);
        else filterType = null;
        senderSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                filterSender = pos == 0 ? null : senders.get(pos);
                applyFilters();
            }
            @Override public void onNothingSelected(AdapterView<?> p) { }
        });
        typeSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                filterType = pos == 0 ? null : typeValues.get(pos - 1);
                applyFilters();
            }
            @Override public void onNothingSelected(AdapterView<?> p) { }
        });
        EditText search = editText(filterSearch, "\u641c\u7d22\u539f\u6587 / \u53d1\u9001\u8005\u2026");
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                filterSearch = s.toString().trim().toLowerCase(Locale.ROOT);
                applyFilters();
            }
        });
        top.addView(search, marginTop(dp(2)));
        CheckBox rawCheck = new CheckBox(this);
        rawCheck.setText("\u6d77\u62a5\u5305\u542b\u539f\u6587/\u6635\u79f0\uff08\u53ef\u80fd\u6cc4\u9732\u9690\u79c1\uff0c\u9ed8\u8ba4\u5173\uff09");
        rawCheck.setTextColor(DANGER);
        rawCheck.setTextSize(13);
        rawCheck.setChecked(includeRawMuseum);
        rawCheck.setOnCheckedChangeListener((v, checked) -> includeRawMuseum = checked);
        top.addView(rawCheck);
        page.addView(top);

        TextView empty = tv("\u535a\u7269\u9986\u8fd8\u6ca1\u6709\u5c55\u54c1\u3002\u8ba9\u670b\u53cb\u64a4\u56de\u4e00\u6761\u8bd5\u8bd5\u3002", 16, MUTED, false);
        empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(24), dp(50), dp(24), dp(24));
        page.addView(empty);

        ListView list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(dp(4));
        list.setPadding(dp(8), 0, dp(8), dp(8));
        list.setClipToPadding(false);
        museumAdapter = new MuseumAdapter();
        list.setAdapter(museumAdapter);
        page.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        museumEmptyView = empty;
        applyFilters();
    }

    private TextView museumEmptyView;

    private void reloadHistory() {
        SharedPreferences hp = historyPrefs(false);
        allHistory = HistoryStore.load(hp);
    }

    private void applyFilters() {
        if (museumAdapter == null) return;
        filteredHistory = new ArrayList<>();
        for (RecallRecord r : allHistory) {
            if (filterSender != null && !filterSender.equals(r.sender)) continue;
            if (filterType != null && r.type != filterType) continue;
            if (!filterSearch.isEmpty()) {
                String s = (r.sender == null ? "" : r.sender).toLowerCase(Locale.ROOT);
                String t = (r.text == null ? "" : r.text).toLowerCase(Locale.ROOT);
                if (!s.contains(filterSearch) && !t.contains(filterSearch)) continue;
            }
            filteredHistory.add(r);
        }
        museumAdapter.notifyDataSetChanged();
        if (museumSummary != null) {
            museumSummary.setText("\u5171 " + allHistory.size() + " \u4ef6\u5c55\u54c1 \u00b7 \u5f53\u524d\u663e\u793a "
                    + filteredHistory.size() + " \u4ef6\uff08\u6700\u591a\u4fdd\u7559 " + HistoryStore.MAX_RECORDS + " \u6761\uff09");
        }
        if (museumEmptyView != null) {
            museumEmptyView.setVisibility(filteredHistory.isEmpty() ? View.VISIBLE : View.GONE);
        }
    }

    private final class MuseumAdapter extends BaseAdapter {
        @Override public int getCount() { return filteredHistory.size(); }
        @Override public Object getItem(int position) { return filteredHistory.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            final RecallRecord r = filteredHistory.get(position);
            LinearLayout card = card();
            card.setPadding(dp(14), dp(12), dp(14), dp(10));
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.setMargins(dp(4), dp(4), dp(4), dp(2));
            card.setLayoutParams(clp);
            card.addView(tv((r.fav ? "\u2605 " : "") + r.sender + "  \u00b7  " + RecallRecord.typeLabel(r.type), 17, ACCENT, true));
            card.addView(tv(formatTime(r.time) + "   \u00b7   " + (r.noticeOk ? "\u63d0\u793a\u5df2\u63d2\u5165" : "\u65e0\u63d0\u793a / \u4ec5\u4fdd\u7559\u539f\u6d88\u606f"), 12, MUTED, false));
            String bodyText;
            if (r.type == 1) bodyText = (r.text == null || r.text.isEmpty()) ? "\uff08\u7a7a\u6587\u672c\uff09" : r.text;
            else bodyText = "[" + RecallRecord.typeLabel(r.type) + " \u6d88\u606f] \u539f\u6d88\u606f\u5df2\u4fdd\u7559\uff08\u5c55\u9986\u4ec5\u4fdd\u5b58\u7c7b\u578b\u5360\u4f4d\uff09";
            TextView body = tv(bodyText, 16, WHITE, false);
            body.setPadding(0, dp(6), 0, dp(4));
            card.addView(body);
            LinearLayout actions = horizontal();
            Button copy = actionButton("\u590d\u5236", false);
            copy.setEnabled(r.type == 1 && r.text != null && !r.text.isEmpty());
            copy.setAlpha(copy.isEnabled() ? 1f : 0.4f);
            copy.setOnClickListener(v -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("recall", r.text));
                toast("\u5df2\u590d\u5236\u539f\u6587");
            });
            Button fav = actionButton(r.fav ? "\u53d6\u6d88\u6536\u85cf" : "\u6536\u85cf", false);
            fav.setOnClickListener(v -> updateFavorite(r.id));
            Button del = actionButton("\u5220\u9664", false);
            del.setTextColor(DANGER);
            del.setOnClickListener(v -> deleteRecord(r.id));
            Button poster = actionButton("\u751f\u6210\u6d77\u62a5", true);
            poster.setOnClickListener(v -> generateMuseumPoster(r, includeRawMuseum));
            actions.addView(copy, weight());
            actions.addView(fav, weight());
            actions.addView(del, weight());
            actions.addView(poster, weight());
            card.addView(actions, marginTop(dp(4)));
            return card;
        }
    }

    private void updateFavorite(String id) {
        SharedPreferences hp = historyPrefs(true);
        if (hp == null) return;
        List<RecallRecord> list = HistoryStore.load(hp);
        for (RecallRecord r : list) {
            if (id.equals(r.id)) {
                r.fav = !r.fav;
                break;
            }
        }
        if (HistoryStore.save(hp, list)) {
            toast("\u6536\u85cf\u72b6\u6001\u5df2\u66f4\u65b0");
            refreshMuseumPreservingFilters();
        } else {
            toast("\u4fdd\u5b58\u5931\u8d25");
        }
    }

    private void deleteRecord(String id) {
        SharedPreferences hp = historyPrefs(true);
        if (hp == null) return;
        List<RecallRecord> list = HistoryStore.load(hp);
        RecallRecord removed = null;
        for (int i = 0; i < list.size(); i++) {
            if (id.equals(list.get(i).id)) {
                removed = list.remove(i);
                break;
            }
        }
        if (removed == null) return;
        if (HistoryStore.save(hp, list)) {
            toast("\u5c55\u54c1\u5df2\u5220\u9664");
            refreshMuseumPreservingFilters();
        } else {
            toast("\u5220\u9664\u5931\u8d25\uff1a\u672a\u8fde\u63a5 LSPosed \u670d\u52a1");
        }
    }

    private void refreshMuseumPreservingFilters() {
        if (currentTab != TAB_MUSEUM) return;
        reloadHistory();
        // The stored record objects were replaced; refresh the visible list directly.
        SharedPreferences hp = historyPrefs(false);
        allHistory = HistoryStore.load(hp);
        applyFilters();
    }

    private void generateMuseumPoster(final RecallRecord r, final boolean includeRaw) {
        Runnable action = () -> {
            try {
                android.graphics.Bitmap bmp = PosterRenderer.renderMuseum(r, includeRaw);
                String name = "x1m_museum_" + Instant.now().toEpochMilli() + ".png";
                android.net.Uri uri = PosterRenderer.saveToGallery(this, bmp, name);
                toast("\u6d77\u62a5\u5df2\u4fdd\u5b58\u5230\u76f8\u518c Pictures/X1mAntiRecall/" + name);
            } catch (Throwable error) {
                toast("\u4fdd\u5b58\u6d77\u62a5\u5931\u8d25\uff1a" + error.getClass().getSimpleName());
            }
        };
        confirmRawIfNeeded(includeRaw, action);
    }

    private void confirmRawIfNeeded(boolean includeRaw, Runnable action) {
        if (!includeRaw) {
            action.run();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("\u786e\u8ba4\u5305\u542b\u539f\u6587/\u6635\u79f0")
                .setMessage("\u6d77\u62a5\u5c06\u5305\u542b\u5b8c\u6574\u6635\u79f0\u4e0e\u539f\u59cb\u5185\u5bb9\uff0c\u5206\u4eab\u524d\u8bf7\u786e\u8ba4\u5bf9\u65b9\u540c\u610f\u3002")
                .setNegativeButton("\u53d6\u6d88", null)
                .setPositiveButton("\u7ee7\u7eed\u751f\u6210", (d, w) -> action.run())
                .show();
    }

    // --------------------------------------------------------------------- leaderboard

    private void showLeaderboard() {
        reloadHistory();
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(12), dp(2), dp(12), dp(6));
        content.addView(page, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout controls = horizontal();
        Spinner rangeSpinner = spinner(java.util.Arrays.asList(RANGE_LABELS));
        rangeSpinner.setSelection(rankRangeIndex);
        controls.addView(rangeSpinner, new LinearLayout.LayoutParams(0, dp(44), 1f));
        Button refresh = actionButton("\u5237\u65b0", false);
        refresh.setOnClickListener(v -> showLeaderboard());
        controls.addView(refresh, new LinearLayout.LayoutParams(dp(76), dp(44)));
        page.addView(controls);

        CheckBox rawCheck = new CheckBox(this);
        rawCheck.setText("\u6d77\u62a5\u663e\u793a\u771f\u5b9e\u6635\u79f0\uff08\u53ef\u80fd\u6cc4\u9732\u9690\u79c1\uff0c\u9ed8\u8ba4\u5173\uff09");
        rawCheck.setTextColor(DANGER);
        rawCheck.setTextSize(13);
        rawCheck.setChecked(includeRawRank);
        rawCheck.setOnCheckedChangeListener((v, checked) -> includeRawRank = checked);
        page.addView(rawCheck);

        ScrollView scroll = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(box);
        page.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        final FunStats.Summary summary = FunStats.compute(allHistory, System.currentTimeMillis(), RANGES[rankRangeIndex]);
        LinearLayout sumCard = card();
        sumCard.addView(tv(RANGES[rankRangeIndex].label + "\u64a4\u56de\u6982\u51b5", 18, ACCENT, true));
        sumCard.addView(tv("\u603b\u64a4\u56de\u6761\u6570\uff1a" + summary.total, 16, WHITE, false));
        sumCard.addView(tv("\u6d89\u53ca\u4eba\u6570\uff1a" + summary.distinctSenders, 16, WHITE, false));
        sumCard.addView(tv("\u64a4\u56de\u6700\u591a\u7684\u4e00\u5929\uff1a" + (summary.topDay == null ? "\u6682\u65e0" : summary.topDay + "\uff08" + summary.topDayCount + " \u6761\uff09"), 16, WHITE, false));
        sumCard.addView(tv("\u6700\u6d3b\u8dc3\u65f6\u6bb5\uff1a" + (summary.busiestHour < 0 ? "\u6682\u65e0"
                : String.format(Locale.ROOT, "%02d:00 \u2013 %02d:00", summary.busiestHour, (summary.busiestHour + 1) % 24)), 16, WHITE, false));
        sumCard.addView(tv("\u6700\u957f\u88ab\u64a4\u56de\u6587\u672c\uff1a" + summary.longestText + " \u5b57", 16, WHITE, false));
        Button kingPoster = actionButton("\u751f\u6210\u201c\u64a4\u56de\u4e4b\u738b\u201d\u6d77\u62a5", true);
        kingPoster.setOnClickListener(v -> {
            if (summary.total == 0) {
                toast("\u5f53\u524d\u8303\u56f4\u6682\u65e0\u6570\u636e\uff0c\u5148\u8ba9\u670b\u53cb\u64a4\u56de\u51e0\u6761");
                return;
            }
            confirmRawIfNeeded(includeRawRank, () -> {
                try {
                    android.graphics.Bitmap bmp = PosterRenderer.renderKing(RANGES[rankRangeIndex].label, summary, includeRawRank);
                    String name = "x1m_recall_king_" + Instant.now().toEpochMilli() + ".png";
                    PosterRenderer.saveToGallery(this, bmp, name);
                    toast("\u6d77\u62a5\u5df2\u4fdd\u5b58\u5230\u76f8\u518c Pictures/X1mAntiRecall/" + name);
                } catch (Throwable error) {
                    toast("\u4fdd\u5b58\u6d77\u62a5\u5931\u8d25\uff1a" + error.getClass().getSimpleName());
                }
            });
        });
        sumCard.addView(kingPoster, marginTop(dp(8)));
        box.addView(sumCard);

        LinearLayout rankCard = card();
        rankCard.addView(tv("\u64a4\u56de\u699c Top 10", 18, ACCENT, true));
        if (summary.ranking.isEmpty()) {
            rankCard.addView(tv("\u6682\u65e0\u6570\u636e", 15, MUTED, false));
        } else {
            int max = Math.min(10, summary.ranking.size());
            for (int i = 0; i < max; i++) {
                FunStats.Entry e = summary.ranking.get(i);
                String line = String.format(Locale.ROOT, "#%d  %s  \u00b7  %s  \u00b7  %d \u6761  \u00b7  %.1f%%",
                        i + 1, e.sender, RecallRecord.typeLabel(e.topType), e.count, e.ratio * 100.0);
                rankCard.addView(tv(line, 15, WHITE, i == 0));
                ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
                bar.setMax(1000);
                bar.setProgress((int) Math.round(e.ratio * 1000.0));
                rankCard.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(12)));
            }
        }
        box.addView(rankCard);

        rangeSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                if (pos != rankRangeIndex) {
                    rankRangeIndex = pos;
                    showLeaderboard();
                }
            }
            @Override public void onNothingSelected(AdapterView<?> p) { }
        });
    }

    // --------------------------------------------------------------------- helpers

    private SharedPreferences configPrefs(boolean toastOnFail) {
        try {
            SharedPreferences p = app.freshPrefs(RecallConfig.GROUP_CONFIG);
            if (p == null) {
                if (toastOnFail) toast("\u672a\u8fde\u63a5 LSPosed \u670d\u52a1\uff0c\u8bf7\u4ece LSPosed \u7ba1\u7406\u5668\u6253\u5f00\u672c\u6a21\u5757");
                return null;
            }
            return p;
        } catch (Throwable error) {
            if (toastOnFail) toast("\u8bfb\u53d6 LSPosed \u914d\u7f6e\u5931\u8d25\uff1a" + error.getClass().getSimpleName());
            return null;
        }
    }

    private SharedPreferences historyPrefs(boolean toastOnFail) {
        try {
            SharedPreferences p = app.freshPrefs(RecallConfig.GROUP_HISTORY);
            if (p == null) {
                if (toastOnFail) toast("\u672a\u8fde\u63a5 LSPosed \u670d\u52a1\uff0c\u8bf7\u4ece LSPosed \u7ba1\u7406\u5668\u6253\u5f00\u672c\u6a21\u5757");
                return null;
            }
            return p;
        } catch (Throwable error) {
            if (toastOnFail) toast("\u8bfb\u53d6\u64a4\u56de\u5386\u53f2\u5931\u8d25\uff1a" + error.getClass().getSimpleName());
            return null;
        }
    }

    private boolean putBool(String key, boolean value) {
        SharedPreferences p = configPrefs(true);
        if (p == null) return false;
        boolean ok = p.edit().putBoolean(key, value).commit();
        if (!ok) toast("\u4fdd\u5b58\u5931\u8d25\uff1a\u6846\u67b6\u672a\u786e\u8ba4");
        return ok;
    }

    private boolean putString(String key, String value) {
        SharedPreferences p = configPrefs(true);
        if (p == null) return false;
        boolean ok = p.edit().putString(key, value).commit();
        if (!ok) toast("\u4fdd\u5b58\u5931\u8d25\uff1a\u6846\u67b6\u672a\u786e\u8ba4");
        return ok;
    }

    private boolean writeReasons(List<String> reasons) {
        SharedPreferences p = configPrefs(true);
        if (p == null) return false;
        boolean ok = RecallConfig.writeReasons(p, reasons);
        if (!ok) toast("\u4fdd\u5b58\u7406\u7531\u5931\u8d25\uff1a\u6846\u67b6\u672a\u786e\u8ba4");
        return ok;
    }

    private static String formatTime(long millis) {
        ZonedDateTime t = Instant.ofEpochMilli(millis).atZone(FunStats.ZONE);
        return String.format(Locale.ROOT, "%04d-%02d-%02d %02d:%02d:%02d",
                t.getYear(), t.getMonthValue(), t.getDayOfMonth(), t.getHour(), t.getMinute(), t.getSecond());
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private TextView tv(String text, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private EditText editText(String text, String hint) {
        EditText e = new EditText(this);
        e.setText(text);
        e.setHint(hint);
        e.setTextColor(WHITE);
        e.setHintTextColor(0xFF7890A8);
        e.setTextSize(15);
        e.setSingleLine(true);
        return e;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(14), dp(12), dp(14), dp(12));
        c.setBackground(round(CARD, 16, CARD_EDGE));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(6), 0, dp(4));
        c.setLayoutParams(lp);
        return c;
    }

    private LinearLayout horizontal() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private GradientDrawable round(int color, int radiusDp, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) g.setStroke(dp(1), strokeColor);
        return g;
    }

    private Button actionButton(String text, boolean primary) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setPadding(dp(4), 0, dp(4), 0);
        b.setTextColor(primary ? 0xFF062014 : WHITE);
        b.setBackground(round(primary ? ACCENT : 0xFF24364D, 10, 0));
        return b;
    }

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(40), 1f);
        lp.setMargins(dp(3), 0, dp(3), 0);
        return lp;
    }

    private LinearLayout.LayoutParams marginTop(int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = top;
        return lp;
    }

    private Spinner spinner(List<String> values) {
        Spinner s = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, values) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView t = (TextView) super.getView(position, convertView, parent);
                t.setTextColor(WHITE);
                t.setTextSize(15);
                return t;
            }

            @Override
            public View getDropDownView(int position, View convertView, ViewGroup parent) {
                TextView t = (TextView) super.getDropDownView(position, convertView, parent);
                t.setTextColor(0xFF101820);
                t.setPadding(dp(14), dp(10), dp(14), dp(10));
                return t;
            }
        };
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        s.setAdapter(adapter);
        s.setBackground(round(0xFF1A2A3D, 10, CARD_EDGE));
        s.setPadding(dp(8), 0, dp(4), 0);
        return s;
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }
}
