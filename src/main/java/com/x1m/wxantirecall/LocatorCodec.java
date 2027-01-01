package com.x1m.wxantirecall;

import java.nio.charset.StandardCharsets;

/**
 * Invisible locator suffix for the renderer-independent 8.0.81 path.
 * Payload = "X1M8" + uint16 talker byte length + UTF-8 talker + int64 localId,
 * each byte serialized as 8 zero-width characters (U+200B = 0, U+200C = 1).
 */
public final class LocatorCodec {
    private static final char ZW_ZERO = '\u200B';
    private static final char ZW_ONE = '\u200C';
    private static final byte[] MAGIC = {'X', '1', 'M', '8'};

    private LocatorCodec() {
    }

    public static final class Decoded {
        public final String visible;
        public final String talker;
        public final long localId;

        Decoded(String visible, String talker, long localId) {
            this.visible = visible;
            this.talker = talker;
            this.localId = localId;
        }
    }

    public static String encode(String visible, String talker, long localId) {
        if (visible == null) visible = "";
        byte[] tb = (talker == null ? "" : talker).getBytes(StandardCharsets.UTF_8);
        if (tb.length > 65535) return visible;
        byte[] payload = new byte[4 + 2 + tb.length + 8];
        System.arraycopy(MAGIC, 0, payload, 0, 4);
        payload[4] = (byte) (tb.length >>> 8);
        payload[5] = (byte) tb.length;
        System.arraycopy(tb, 0, payload, 6, tb.length);
        int off = 6 + tb.length;
        for (int i = 0; i < 8; i++) payload[off + i] = (byte) (localId >>> (8 * (7 - i)));
        StringBuilder sb = new StringBuilder(visible.length() + payload.length * 8);
        sb.append(visible);
        for (byte value : payload) {
            for (int bit = 7; bit >= 0; bit--) {
                sb.append(((value >> bit) & 1) == 0 ? ZW_ZERO : ZW_ONE);
            }
        }
        return sb.toString();
    }

    public static Decoded decode(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        int start = 0;
        while (start < raw.length()) {
            char ch = raw.charAt(start);
            if (ch == ZW_ZERO || ch == ZW_ONE) break;
            start++;
        }
        if (start == raw.length()) return null;
        int end = start;
        while (end < raw.length() && (raw.charAt(end) == ZW_ZERO || raw.charAt(end) == ZW_ONE)) end++;
        int bits = end - start;
        if (bits < (4 + 2 + 8) * 8 || bits % 8 != 0) return null;
        int nbytes = bits / 8;
        byte[] payload = new byte[nbytes];
        for (int i = 0; i < nbytes; i++) {
            int value = 0;
            for (int k = 0; k < 8; k++) {
                value = (value << 1) | (raw.charAt(start + i * 8 + k) == ZW_ONE ? 1 : 0);
            }
            payload[i] = (byte) value;
        }
        for (int i = 0; i < 4; i++) if (payload[i] != MAGIC[i]) return null;
        int len = ((payload[4] & 0xff) << 8) | (payload[5] & 0xff);
        if (nbytes != 6 + len + 8) return null;
        String talker = new String(payload, 6, len, StandardCharsets.UTF_8);
        int off = 6 + len;
        long localId = 0L;
        for (int i = 0; i < 8; i++) localId = (localId << 8) | (payload[off + i] & 0xffL);
        if (localId <= 0) return null;
        return new Decoded(raw.substring(0, start), talker, localId);
    }
}
