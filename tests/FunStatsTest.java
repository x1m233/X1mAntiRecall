import com.x1m.wxantirecall.FunStats;
import com.x1m.wxantirecall.RecallRecord;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

/** Plain-JDK tests for FunStats. Run with tools\run-tests.ps1. */
public final class FunStatsTest {
    private static long at(int y, int mo, int d, int h, int mi) {
        return ZonedDateTime.of(y, mo, d, h, mi, 0, 0, FunStats.ZONE).toInstant().toEpochMilli();
    }

    private static RecallRecord rec(String sender, int type, String text, long time) {
        RecallRecord r = new RecallRecord();
        r.sender = sender;
        r.type = type;
        r.text = text;
        r.time = time;
        return r;
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        long now = at(2027, 1, 6, 15, 30);
        List<RecallRecord> records = new ArrayList<>();
        records.add(rec("A", 1, "old year message", at(2026, 12, 31, 23, 59)));
        records.add(rec("A", 1, "new year", at(2027, 1, 1, 0, 0)));
        records.add(rec("B", 3, "", at(2027, 1, 4, 0, 0)));
        records.add(rec("B", 3, "", at(2027, 1, 5, 20, 0)));
        records.add(rec("C", 34, "", at(2027, 1, 5, 20, 30)));
        records.add(rec("A", 1, "longest message here", at(2027, 1, 6, 9, 0)));
        records.add(rec("A", 1, "future", at(2027, 1, 7, 0, 0)));

        FunStats.Summary week = FunStats.compute(records, now, FunStats.Range.WEEK);
        check(week.total == 4, "week total=" + week.total);
        check(week.ranking.get(0).sender.equals("B") && week.ranking.get(0).count == 2, "week top B");
        check(week.ranking.get(0).topType == 3, "B top type image");
        check(week.distinctSenders == 3, "week distinct");
        check("2027-01-05".equals(week.topDay) && week.topDayCount == 2, "week top day");
        check(week.busiestHour == 20, "week busiest hour=" + week.busiestHour);
        check(week.longestText == "longest message here".length(), "week longest");

        FunStats.Summary month = FunStats.compute(records, now, FunStats.Range.MONTH);
        check(month.total == 5, "month total=" + month.total);
        check(month.ranking.get(0).sender.equals("A"), "month tie broken by more recent revoke");
        check(month.ranking.get(0).count == 2 && month.ranking.get(1).count == 2, "month tie counts");
        check(month.ranking.get(1).sender.equals("B"), "month second B");
        check(Math.abs(month.ranking.get(0).ratio - 0.4) < 1e-9, "month ratio");

        FunStats.Summary year = FunStats.compute(records, now, FunStats.Range.YEAR);
        check(year.total == 5, "year total=" + year.total);
        FunStats.Summary all = FunStats.compute(records, now, FunStats.Range.ALL);
        check(all.total == 6, "all total=" + all.total);
        check(all.ranking.get(0).sender.equals("A") && all.ranking.get(0).count == 3, "all top A");

        FunStats.Summary empty = FunStats.compute(new ArrayList<>(), now, FunStats.Range.MONTH);
        check(empty.total == 0 && empty.ranking.isEmpty() && empty.busiestHour == -1
                && empty.topDay == null && empty.topSender() == null, "empty summary");

        // Boundary: Monday 00:00 belongs to the new week; Sunday 23:59:59.999 does not.
        long monday = at(2027, 1, 4, 0, 0);
        check(FunStats.rangeStart(FunStats.Range.WEEK, monday) == monday, "monday boundary");
        long sundayEnd = at(2027, 1, 3, 23, 59);
        check(FunStats.rangeStart(FunStats.Range.WEEK, sundayEnd) == at(2026, 12, 28, 0, 0), "sunday belongs to previous week");
        check(FunStats.rangeStart(FunStats.Range.MONTH, monday) == at(2027, 1, 1, 0, 0), "month boundary");
        check(FunStats.rangeStart(FunStats.Range.YEAR, monday) == at(2027, 1, 1, 0, 0), "year boundary");

        // Unknown sender fallback and single-record summary.
        List<RecallRecord> one = new ArrayList<>();
        one.add(rec("", 1, "hello", at(2027, 1, 2, 10, 0)));
        FunStats.Summary s1 = FunStats.compute(one, now, FunStats.Range.MONTH);
        check(s1.total == 1 && s1.topSender().equals("\u67d0\u4f4d\u597d\u53cb"), "unknown sender fallback");
        check(Math.abs(s1.ranking.get(0).ratio - 1.0) < 1e-9, "single ratio");

        System.out.println("FunStatsTest: ALL PASS");
    }
}
