package com.x1m.wxantirecall;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Pure-Java local recall statistics. Time ranges use Asia/Shanghai; weeks start on Monday. */
public final class FunStats {
    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    public enum Range {
        WEEK("\u672c\u5468"), MONTH("\u672c\u6708"), YEAR("\u672c\u5e74"), ALL("\u5168\u90e8");

        public final String label;

        Range(String label) {
            this.label = label;
        }
    }

    public static final class Entry {
        public final String sender;
        public final int count;
        public final int topType;
        public final long lastTime;
        public final double ratio;

        Entry(String sender, int count, int topType, long lastTime, double ratio) {
            this.sender = sender;
            this.count = count;
            this.topType = topType;
            this.lastTime = lastTime;
            this.ratio = ratio;
        }
    }

    public static final class Summary {
        public final Range range;
        public final int total;
        public final int distinctSenders;
        public final String topDay;
        public final int topDayCount;
        public final int busiestHour;
        public final int longestText;
        public final List<Entry> ranking;

        Summary(Range range, int total, int distinctSenders, String topDay, int topDayCount,
                int busiestHour, int longestText, List<Entry> ranking) {
            this.range = range;
            this.total = total;
            this.distinctSenders = distinctSenders;
            this.topDay = topDay;
            this.topDayCount = topDayCount;
            this.busiestHour = busiestHour;
            this.longestText = longestText;
            this.ranking = ranking;
        }

        public String topSender() {
            return ranking.isEmpty() ? null : ranking.get(0).sender;
        }
    }

    private static final class Agg {
        int count;
        long lastTime;
        final Map<Integer, Integer> types = new LinkedHashMap<>();
    }

    private FunStats() {
    }

    public static long rangeStart(Range range, long nowMillis) {
        if (range == Range.ALL) return 0L;
        LocalDate today = Instant.ofEpochMilli(nowMillis).atZone(ZONE).toLocalDate();
        LocalDate start;
        switch (range) {
            case WEEK:
                start = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                break;
            case MONTH:
                start = today.withDayOfMonth(1);
                break;
            case YEAR:
                start = today.withDayOfYear(1);
                break;
            default:
                start = LocalDate.of(1970, 1, 1);
        }
        return start.atStartOfDay(ZONE).toInstant().toEpochMilli();
    }

    public static Summary compute(List<RecallRecord> records, long nowMillis, Range range) {
        if (range == null) range = Range.ALL;
        long start = rangeStart(range, nowMillis);
        Map<String, Agg> bySender = new LinkedHashMap<>();
        Map<String, Integer> byDay = new HashMap<>();
        int[] byHour = new int[24];
        int total = 0;
        int longest = 0;
        if (records != null) {
            for (RecallRecord r : records) {
                if (r == null) continue;
                if (r.time < start || r.time > nowMillis) continue;
                String sender = (r.sender == null || r.sender.trim().isEmpty())
                        ? "\u67d0\u4f4d\u597d\u53cb" : r.sender.trim();
                Agg a = bySender.get(sender);
                if (a == null) {
                    a = new Agg();
                    bySender.put(sender, a);
                }
                a.count++;
                if (r.time > a.lastTime) a.lastTime = r.time;
                Integer prev = a.types.get(r.type);
                a.types.put(r.type, prev == null ? 1 : prev + 1);
                total++;
                if (r.text != null && r.text.length() > longest) longest = r.text.length();
                java.time.ZonedDateTime zdt = Instant.ofEpochMilli(r.time).atZone(ZONE);
                byHour[zdt.getHour()]++;
                String day = String.format("%04d-%02d-%02d",
                        zdt.getYear(), zdt.getMonthValue(), zdt.getDayOfMonth());
                Integer dayCount = byDay.get(day);
                byDay.put(day, dayCount == null ? 1 : dayCount + 1);
            }
        }

        List<Entry> ranking = new ArrayList<>();
        for (Map.Entry<String, Agg> e : bySender.entrySet()) {
            String sender = e.getKey();
            Agg a = e.getValue();
            int topType = 0;
            int topTypeCount = -1;
            for (Map.Entry<Integer, Integer> t : a.types.entrySet()) {
                if (t.getValue() > topTypeCount) {
                    topTypeCount = t.getValue();
                    topType = t.getKey();
                }
            }
            ranking.add(new Entry(sender, a.count, topType, a.lastTime,
                    total == 0 ? 0.0 : a.count / (double) total));
        }
        Collections.sort(ranking, new Comparator<Entry>() {
            @Override
            public int compare(Entry x, Entry y) {
                if (x.count != y.count) return Integer.compare(y.count, x.count);
                if (x.lastTime != y.lastTime) return Long.compare(y.lastTime, x.lastTime);
                return x.sender.compareTo(y.sender);
            }
        });

        String topDay = null;
        int topDayCount = 0;
        for (Map.Entry<String, Integer> e : byDay.entrySet()) {
            if (e.getValue() > topDayCount
                    || (e.getValue() == topDayCount && topDay != null
                    && e.getKey().compareTo(topDay) < 0)) {
                topDay = e.getKey();
                topDayCount = e.getValue();
            }
        }
        int busiestHour = -1;
        int busiestCount = 0;
        for (int h = 0; h < 24; h++) {
            if (byHour[h] > busiestCount) {
                busiestCount = byHour[h];
                busiestHour = h;
            }
        }
        return new Summary(range, total, bySender.size(), topDay, topDayCount,
                busiestHour, longest, ranking);
    }
}
