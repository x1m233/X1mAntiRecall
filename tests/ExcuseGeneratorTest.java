import com.x1m.wxantirecall.ExcuseGenerator;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;

public final class ExcuseGeneratorTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        List<String> builtIns = ExcuseGenerator.builtIn();
        check(builtIns.size() >= 20, "built-in count=" + builtIns.size());
        check(builtIns.size() == ExcuseGenerator.builtInCount(), "count helper");
        check(new HashSet<>(builtIns).size() == builtIns.size(), "built-ins unique");
        for (String s : builtIns) {
            check(s != null && !s.isEmpty() && s.length() <= 40, "bad built-in: " + s);
        }
        builtIns.add("mutated");
        check(ExcuseGenerator.builtIn().size() == ExcuseGenerator.builtInCount(), "builtIn returns copy");

        Random random = new Random(42L);
        List<String> pool = Arrays.asList("a", "b", "c");
        String last = null;
        for (int i = 0; i < 500; i++) {
            String picked = ExcuseGenerator.pick(pool, last, random);
            check(pool.contains(picked), "picked from pool");
            if (last != null) check(!picked.equals(last), "consecutive duplicate at " + i);
            last = picked;
        }
        check(ExcuseGenerator.pick(Collections.singletonList("only"), "only", random).equals("only"), "single pool");
        check(ExcuseGenerator.pick(Collections.<String>emptyList(), null, random) != null, "empty pool fallback");
        System.out.println("ExcuseGeneratorTest: ALL PASS");
    }
}
