import com.x1m.wxantirecall.LocatorCodec;

public final class LocatorCodecTest {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void roundtrip(String visible, String talker, long id) {
        String encoded = LocatorCodec.encode(visible, talker, id);
        check(encoded.startsWith(visible), "visible prefix");
        check(encoded.length() > visible.length(), "marker appended");
        for (int i = visible.length(); i < encoded.length(); i++) {
            char c = encoded.charAt(i);
            check(c == '\u200B' || c == '\u200C', "marker only zero-width chars at " + i);
        }
        LocatorCodec.Decoded d = LocatorCodec.decode(encoded);
        check(d != null, "decode non-null");
        check(d.visible.equals(visible), "visible mismatch: [" + d.visible + "]");
        check(d.talker.equals(talker), "talker mismatch: [" + d.talker + "]");
        check(d.localId == id, "id mismatch: " + d.localId);
        // Simulate a SpannableString conversion through toString().
        LocatorCodec.Decoded d2 = LocatorCodec.decode(new StringBuilder(encoded).toString());
        check(d2 != null && d2.localId == id && d2.talker.equals(talker) && d2.visible.equals(visible),
                "roundtrip through String copy");
    }

    public static void main(String[] args) {
        roundtrip("\u5f20\u4e09\u5c1d\u8bd5\u64a4\u56de\u4e00\u6761\u6d88\u606f", "wxid_abc123", 136350L);
        roundtrip("\u67d0\u4f4d\u597d\u53cb\u5c1d\u8bd5\u64a4\u56de\u4e00\u6761\u6d88\u606f\uff08\u7406\u7531\uff1a\u624b\u6ed1\u4e86\uff09",
                "123456789@chatroom", 9007199254740993L);
        roundtrip("plain ASCII notice", "gh_0123456789ab", 1L);
        roundtrip("\u7a7a\u767d\u548c emoji \ud83d\ude00", "wxid_\u4e2d\u6587\u6635\u79f0", Long.MAX_VALUE);

        check(LocatorCodec.decode(null) == null, "null");
        check(LocatorCodec.decode("") == null, "empty");
        check(LocatorCodec.decode("no marker here") == null, "no marker");
        String good = LocatorCodec.encode("hello", "wxid_x", 42L);
        check(LocatorCodec.decode(good.substring(0, good.length() - 8)) == null, "truncated marker");
        int markerStart = "hello".length();
        char flipped = good.charAt(markerStart) == '\u200B' ? '\u200C' : '\u200B';
        String tampered = good.substring(0, markerStart) + flipped + good.substring(markerStart + 1);
        check(LocatorCodec.decode(tampered) == null, "tampered magic rejected");
        check(LocatorCodec.decode(LocatorCodec.encode("x", "wxid_x", 0L)) == null, "zero id invalid");
        check(LocatorCodec.encode("hello", "wxid_x", 42L).length() == "hello".length() + (4 + 2 + 6 + 8) * 8,
                "encoded length");
        System.out.println("LocatorCodecTest: ALL PASS");
    }
}
