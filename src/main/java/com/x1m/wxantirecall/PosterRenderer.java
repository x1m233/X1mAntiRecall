package com.x1m.wxantirecall;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.time.Instant;
import java.time.ZonedDateTime;

/** Renders and saves locally generated desensitized posters as PNG. */
public final class PosterRenderer {
    private static final int W = 900;
    private static final int H = 1200;
    private static final int ACCENT = Color.rgb(7, 193, 96);
    private static final int BG_TOP = Color.rgb(9, 16, 30);
    private static final int BG_BOTTOM = Color.rgb(20, 48, 66);
    private static final int CARD = Color.rgb(24, 36, 54);
    private static final int CARD_EDGE = Color.rgb(55, 78, 102);
    private static final int WHITE = Color.rgb(240, 245, 250);
    private static final int MUTED = Color.rgb(155, 176, 198);

    private PosterRenderer() {
    }

    public static String maskedSender(String sender, boolean includeRaw) {
        if (includeRaw && sender != null && !sender.trim().isEmpty()) return sender.trim();
        return "\u67d0\u4f4d\u597d\u53cb";
    }

    /** Returns the text to print on a poster. Masked preview is never allowed to contain the full text. */
    public static String posterText(String text, boolean includeRaw) {
        if (text == null || text.isEmpty()) return "\uff08\u975e\u6587\u672c\u6d88\u606f\u6216\u65e0\u6587\u672c\uff09";
        if (includeRaw) {
            return text.length() > 600 ? text.substring(0, 600) + "\u2026" : text;
        }
        int keep = Math.min(20, Math.max(0, text.length() - 1));
        return text.substring(0, keep) + "\u2026";
    }

    private static Bitmap baseCanvas() {
        Bitmap bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setShader(new LinearGradient(0, 0, W, H, BG_TOP, BG_BOTTOM, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, W, H, bg);
        Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        glow.setColor(Color.argb(28, 7, 193, 96));
        c.drawCircle(W - 80, 120, 280, glow);
        c.drawCircle(60, H - 90, 220, glow);
        return bmp;
    }

    private static Paint textPaint(int color, float size, boolean bold) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setTextSize(size);
        p.setTypeface(Typeface.create(Typeface.DEFAULT, bold ? Typeface.BOLD : Typeface.NORMAL));
        return p;
    }

    private static float drawWrapped(Canvas c, String text, Paint p, float x, float y,
                                     float maxWidth, float lineHeight, int maxLines) {
        if (text == null) return y;
        String remaining = text;
        int lines = 0;
        while (!remaining.isEmpty() && lines < maxLines) {
            int count = p.breakText(remaining, true, maxWidth, null);
            if (count <= 0) break;
            if (count < remaining.length() && lines == maxLines - 1) {
                count = Math.max(0, count - 1);
            }
            String line = remaining.substring(0, count);
            if (count < remaining.length()) {
                remaining = remaining.substring(count);
                if (lines == maxLines - 1) line = line + "\u2026";
            } else {
                remaining = "";
            }
            c.drawText(line, x, y, p);
            y += lineHeight;
            lines++;
        }
        return y;
    }

    private static String formatTime(long millis) {
        ZonedDateTime t = Instant.ofEpochMilli(millis).atZone(FunStats.ZONE);
        return String.format("%04d-%02d-%02d %02d:%02d:%02d",
                t.getYear(), t.getMonthValue(), t.getDayOfMonth(), t.getHour(), t.getMinute(), t.getSecond());
    }

    public static Bitmap renderMuseum(RecallRecord r, boolean includeRaw) {
        Bitmap bmp = baseCanvas();
        Canvas c = new Canvas(bmp);
        c.drawText("X1m \u64a4\u56de\u535a\u7269\u9986", 64, 126, textPaint(ACCENT, 54, true));
        c.drawText("\u5df2\u62a2\u6551\u7684\u64a4\u56de\u6d88\u606f \u00b7 \u5c55\u54c1\u5361\u7247", 66, 178,
                textPaint(MUTED, 28, false));
        Paint card = new Paint(Paint.ANTI_ALIAS_FLAG);
        card.setColor(CARD);
        RectF rect = new RectF(56, 230, W - 56, H - 130);
        c.drawRoundRect(rect, 36, 36, card);
        Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(2);
        edge.setColor(CARD_EDGE);
        c.drawRoundRect(rect, 36, 36, edge);

        Paint stamp = textPaint(ACCENT, 26, true);
        c.drawText("\u5df2\u62a2\u6551 \u00b7 \u64a4\u56de\u65e0\u6548", 92, 296, stamp);
        float y = 372;
        Paint label = textPaint(MUTED, 27, false);
        Paint value = textPaint(WHITE, 34, true);
        c.drawText("\u53d1\u9001\u8005", 92, y, label);
        c.drawText(maskedSender(r.sender, includeRaw), 230, y, value);
        y += 66;
        c.drawText("\u6d88\u606f\u7c7b\u578b", 92, y, label);
        c.drawText(RecallRecord.typeLabel(r.type), 230, y, value);
        y += 66;
        c.drawText("\u64a4\u56de\u65f6\u95f4", 92, y, label);
        c.drawText(formatTime(r.time), 230, y, value);
        y += 84;
        Paint divider = new Paint();
        divider.setColor(CARD_EDGE);
        c.drawRect(92, y, W - 92, y + 2, divider);
        y += 64;
        c.drawText(includeRaw ? "\u539f\u6d88\u606f\uff08\u542b\u539f\u6587\uff0c\u8bf7\u8c28\u614e\u5206\u4eab\uff09"
                : "\u539f\u6d88\u606f\uff08\u5df2\u8131\u654f\uff09", 92, y, label);
        y += 64;
        Paint body = textPaint(WHITE, 36, false);
        drawWrapped(c, posterText(r.text, includeRaw), body, 92, y, W - 184, 56, 8);
        c.drawText("X1mAntiRecall \u00b7 \u4ec5\u672c\u5730\u751f\u6210", 64, H - 66,
                textPaint(MUTED, 24, false));
        return bmp;
    }

    public static Bitmap renderKing(String rangeLabel, FunStats.Summary s, boolean includeRaw) {
        Bitmap bmp = baseCanvas();
        Canvas c = new Canvas(bmp);
        c.drawText(rangeLabel + "\u64a4\u56de\u4e4b\u738b", 64, 126, textPaint(ACCENT, 54, true));
        c.drawText("\u64a4\u56de\u699c\u5355 \u00b7 \u7eaf\u672c\u5730\u7edf\u8ba1", 66, 178, textPaint(MUTED, 28, false));
        Paint card = new Paint(Paint.ANTI_ALIAS_FLAG);
        card.setColor(CARD);
        RectF rect = new RectF(56, 230, W - 56, H - 130);
        c.drawRoundRect(rect, 36, 36, card);
        Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(2);
        edge.setColor(CARD_EDGE);
        c.drawRoundRect(rect, 36, 36, edge);
        c.drawText("\uD83D\uDC51 \u51a0\u519b", 92, 310, textPaint(MUTED, 28, false));
        String name = s.topSender() == null ? "\u6682\u65e0" : maskedSender(s.topSender(), includeRaw);
        c.drawText(name, 92, 392, textPaint(WHITE, 62, true));
        int topCount = s.ranking.isEmpty() ? 0 : s.ranking.get(0).count;
        c.drawText("\u64a4\u56de " + topCount + " \u6761", 92, 456, textPaint(ACCENT, 42, true));
        float y = 560;
        Paint label = textPaint(MUTED, 29, false);
        Paint value = textPaint(WHITE, 36, true);
        c.drawText("\u603b\u64a4\u56de\u6761\u6570", 92, y, label);
        c.drawText(String.valueOf(s.total), 360, y, value);
        y += 72;
        c.drawText("\u6d89\u53ca\u4eba\u6570", 92, y, label);
        c.drawText(String.valueOf(s.distinctSenders), 360, y, value);
        y += 72;
        c.drawText("\u64a4\u56de\u6700\u591a\u7684\u4e00\u5929", 92, y, label);
        c.drawText(s.topDay == null ? "\u6682\u65e0" : s.topDay, 360, y, value);
        y += 72;
        c.drawText("\u6700\u6d3b\u8dc3\u65f6\u6bb5", 92, y, label);
        c.drawText(s.busiestHour < 0 ? "\u6682\u65e0"
                : String.format("%02d:00 \u2013 %02d:00", s.busiestHour, (s.busiestHour + 1) % 24), 360, y, value);
        y += 96;
        c.drawRect(92, y, W - 92, y + 2, new Paint() {{ setColor(CARD_EDGE); }});
        y += 72;
        Paint body = textPaint(WHITE, 34, false);
        drawWrapped(c, includeRaw
                ? "\u542b\u6635\u79f0\u6a21\u5f0f\uff1a\u6d77\u62a5\u4f1a\u663e\u793a\u771f\u5b9e\u6635\u79f0\uff0c\u8bf7\u8c28\u614e\u5206\u4eab\u3002"
                : "\u8131\u654f\u6a21\u5f0f\uff1a\u6d77\u62a5\u4e0d\u5305\u542b\u5b8c\u6574\u6635\u79f0\u4e0e\u539f\u6587\u3002", body,
                92, y, W - 184, 56, 3);
        c.drawText("X1mAntiRecall \u00b7 \u4ec5\u672c\u5730\u751f\u6210", 64, H - 66,
                textPaint(MUTED, 24, false));
        return bmp;
    }

    public static Uri saveToGallery(Context context, Bitmap bitmap, String displayName) throws IOException {
        ContentResolver resolver = context.getContentResolver();
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Images.Media.DISPLAY_NAME, displayName);
            values.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
            values.put(MediaStore.Images.Media.RELATIVE_PATH,
                    Environment.DIRECTORY_PICTURES + "/X1mAntiRecall");
            values.put(MediaStore.Images.Media.IS_PENDING, 1);
            Uri uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new IOException("MediaStore insert returned null");
            OutputStream out = resolver.openOutputStream(uri);
            if (out == null) throw new IOException("openOutputStream returned null");
            try {
                if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                    throw new IOException("bitmap compress failed");
                }
            } finally {
                out.close();
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.Images.Media.IS_PENDING, 0);
            resolver.update(uri, done, null, null);
            return uri;
        }
        File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                "X1mAntiRecall");
        if (!dir.exists() && !dir.mkdirs()) throw new IOException("cannot create " + dir);
        File file = new File(dir, displayName);
        try (FileOutputStream out = new FileOutputStream(file)) {
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                throw new IOException("bitmap compress failed");
            }
        }
        return Uri.fromFile(file);
    }
}
