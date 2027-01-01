package com.x1m.wxantirecall;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** Local, offline excuse/reason pool used by the optional fun notice mode. */
public final class ExcuseGenerator {
    private static final List<String> BUILT_INS = Collections.unmodifiableList(Arrays.asList(
            "\u624b\u6ed1\u4e86",
            "\u53d1\u9519\u7fa4\u4e86",
            "\u732b\u8e29\u5230\u5c4f\u5e55\u4e86",
            "\u88ab\u8001\u677f\u770b\u4e86\u4e00\u773c",
            "\u8fd9\u53e5\u8bdd\u592a\u771f\u8bda\uff0c\u64a4\u56de\u4fdd\u547d",
            "\u7f51\u6291\u4e91\u7a81\u7136\u53d1\u4f5c",
            "\u6253\u9519\u5b57\u4e86\uff0c\u592a\u4e22\u4eba",
            "\u672c\u6765\u60f3\u53d1\u7ed9\u522b\u4eba\u7684",
            "\u7a81\u7136\u793e\u6050\u53d1\u4f5c",
            "\u89c9\u5f97\u4e0d\u591f\u793c\u8c8c",
            "\u521a\u624d\u90a3\u662f\u6211\u8868\u5f1f\u62ff\u6211\u624b\u673a\u53d1\u7684",
            "\u8f93\u5165\u6cd5\u5148\u52a8\u7684\u624b",
            "\u624b\u673a\u81ea\u5df1\u66ff\u6211\u5bb3\u7f9e\u4e86",
            "\u6c14\u6c1b\u4e0d\u592a\u5bf9\uff0c\u5148\u64a4\u4e3a\u656c",
            "\u8bf4\u4e86\u53e5\u5927\u5b9e\u8bdd\uff0c\u6015\u4f60\u53d7\u4e0d\u4e86",
            "\u5176\u5b9e\u662f\u6015\u4f60\u56de\u5f97\u592a\u5feb",
            "\u624b\u6296\u5f97\u50cf\u521a\u8dd1\u5b8c 800 \u7c73",
            "\u8fd9\u53e5\u8bdd\u4e0d\u591f\u5e05\uff0c\u91cd\u65b0\u7ec4\u7ec7\u8bed\u8a00",
            "\u60f3\u4e86\u60f3\u8fd8\u662f\u4fdd\u6301\u795e\u79d8",
            "\u6015\u88ab\u4f60\u622a\u56fe\u5f53\u628a\u67c4",
            "\u6df1\u591cemo\u7ed3\u675f\uff0c\u6062\u590d\u6b63\u5e38",
            "\u521a\u88ab\u81ea\u5df1\u5c2c\u5230\u811a\u8dbe\u62a0\u5730",
            "\u7a81\u7136\u60f3\u8d77\u4f60\u8fd8\u6ca1\u8bf7\u6211\u5403\u996d",
            "\u64a4\u56de\u662f\u4e3a\u4e86\u7ed9\u4f60\u7559\u70b9\u60f3\u8c61\u7a7a\u95f4"
    ));

    private static final Random RANDOM = new Random();

    private ExcuseGenerator() {
    }

    public static List<String> builtIn() {
        return new ArrayList<>(BUILT_INS);
    }

    public static int builtInCount() {
        return BUILT_INS.size();
    }

    /** Pick a random entry, avoiding the previous one whenever the pool has more than one entry. */
    public static String pick(List<String> pool, String lastReason) {
        return pick(pool, lastReason, RANDOM);
    }

    public static String pick(List<String> pool, String lastReason, Random random) {
        if (pool == null || pool.isEmpty()) {
            List<String> fallback = builtIn();
            return pick(fallback, lastReason, random);
        }
        if (pool.size() == 1) return pool.get(0);
        String candidate;
        int attempts = 0;
        do {
            candidate = pool.get(random.nextInt(pool.size()));
            attempts++;
        } while (candidate.equals(lastReason) && attempts < 20);
        if (candidate.equals(lastReason)) {
            int idx = pool.indexOf(lastReason);
            candidate = pool.get((idx + 1) % pool.size());
        }
        return candidate;
    }
}
