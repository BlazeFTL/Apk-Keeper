package app.ftl.apkkeeper;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.*;
import java.util.function.IntConsumer;

class Ui {
    static final int WHITE = 0xFFFFFFFF, INK = 0xFF15131A, SUB = 0xFF46424F, LINE = 0xFFBDB6C9;
    static final int BG = 0xFFFDF8FF, CARD = 0xFFEFEAF5, CARD2 = 0xFFE3DDEC;
    static final int RED = 0xFFB3261E, GREEN = 0xFF146C2E, BLUE = 0xFF0B57D0, PINK = 0xFF8C3A5B, GREY = 0xFF5F5B66;
    static final String[] NAMES = {"Plum Peach", "Berry", "Sunset", "Ocean", "Aurora", "Forest", "Violet", "Indigo", "Blue", "Teal", "Green", "Red", "Peach", "Rose", "Graphite"};
    static final int[] C1 = {0xFF6750A4, 0xFF7B1FA2, 0xFFC2185B, 0xFF1565C0, 0xFF4F46E5, 0xFF2E7D32, 0xFF6750A4, 0xFF4F46E5, 0xFF1565C0, 0xFF00796B, 0xFF2E7D32, 0xFFB3261E, 0xFFB85C43, 0xFFB0265E, 0xFF455A64};
    static final int[] C2 = {0xFFD9604F, 0xFFD81B60, 0xFFE65100, 0xFF00897B, 0xFF0891B2, 0xFF00796B, 0xFF6750A4, 0xFF4F46E5, 0xFF1565C0, 0xFF00796B, 0xFF2E7D32, 0xFFB3261E, 0xFFB85C43, 0xFFB0265E, 0xFF455A64};
    static final int[] STYLES = {R.style.T0, R.style.T1, R.style.T2, R.style.T3, R.style.T4, R.style.T5, R.style.T6, R.style.T7, R.style.T8, R.style.T9, R.style.T10, R.style.T11, R.style.T12, R.style.T13, R.style.T14};
    static final int MIXED = 6;
    /* {card, text}: one pair per app or group, in list order. */
    static final int[][] PAL = {
        {0xFFEBDDF8, 0xFF4A148C}, {0xFFF8E2D0, 0xFF7A3408}, {0xFFD3EFEA, 0xFF00574B}, {0xFFF9DBE7, 0xFF880E4F}, {0xFFDCE7FB, 0xFF0D3C8C},
        {0xFFF9EBC0, 0xFF6A4B00}, {0xFFDDF2E0, 0xFF0F5C26}, {0xFFFCE0DE, 0xFF8C1D18}, {0xFFE0E3FC, 0xFF283593}, {0xFFD5EEF9, 0xFF07506E}};
    static int PRI = C1[0], SEC = C2[0];

    static int load(Context c) {
        int i = c.getSharedPreferences("p", 0).getInt("theme", 0);
        if (i < 0 || i >= NAMES.length) i = 0;
        PRI = C1[i];
        SEC = C2[i];
        return i;
    }

    static int alpha(int color, int a) { return color & 0x00FFFFFF | a << 24; }

    /* Same hue, mostly white. */
    static int light(int c) {
        int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
        return 0xFF000000 | r + (255 - r) * 6 / 10 << 16 | g + (255 - g) * 6 / 10 << 8 | b + (255 - b) * 6 / 10;
    }

    static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    static GradientDrawable shape(Context c, int fill, float radius, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(c, radius));
        if (stroke != 0) g.setStroke(dp(c, 1), stroke);
        return g;
    }

    static GradientDrawable gradient(Context c, int a, int b, float radius) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{a, b});
        g.setCornerRadius(dp(c, radius));
        return g;
    }

    static Drawable ripple(Drawable d) { return new RippleDrawable(ColorStateList.valueOf(alpha(PRI, 0x30)), d, null); }

    static TextView text(Context c, String s, float size, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    static void drawable(TextView t, int res, int color, int size) {
        Context c = t.getContext();
        Drawable d = c.getDrawable(res).mutate();
        d.setTint(color);
        d.setBounds(0, 0, dp(c, size), dp(c, size));
        t.setCompoundDrawablesRelative(d, null, null, null);
        t.setCompoundDrawablePadding(dp(c, 6));
    }

    static ImageView image(Context c, int res, int color) {
        ImageView v = new ImageView(c);
        v.setImageResource(res);
        v.setImageTintList(ColorStateList.valueOf(color));
        return v;
    }

    static ImageView iconButton(Context c, int res, View.OnClickListener l) {
        ImageView v = image(c, res, INK);
        int p = dp(c, 11);
        v.setPadding(p, p, p, p);
        v.setBackground(ripple(shape(c, CARD, 24, 0)));
        v.setOnClickListener(l);
        return v;
    }

    /* kind: 0 filled, 1 tonal, 2 neutral, 3 danger */
    static TextView button(Context c, int icon, String label, int kind, View.OnClickListener l) {
        int fg = kind == 0 ? WHITE : kind == 1 ? PRI : kind == 3 ? 0xFF8C1D18 : INK;
        TextView t = text(c, label, 14, fg, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 16), dp(c, 9), dp(c, 16), dp(c, 9));
        t.setMinHeight(dp(c, 46));
        Drawable d = kind == 0 ? gradient(c, PRI, SEC, 26)
            : shape(c, kind == 1 ? alpha(PRI, 0x2B) : kind == 3 ? 0xFFFFD9D5 : CARD2, 26, 0);
        t.setBackground(ripple(d));
        if (icon != 0) label(t, icon, label, fg);
        t.setOnClickListener(l);
        return t;
    }

    /* Icon and text stay together in the middle, however wide the button is. */
    static void label(TextView t, int icon, String label, int color) {
        Context c = t.getContext();
        android.text.SpannableString s = new android.text.SpannableString("   " + label);
        Drawable i = c.getDrawable(icon).mutate();
        i.setTint(color);
        i.setBounds(0, 0, dp(c, 17), dp(c, 17));
        s.setSpan(new CenterIcon(i), 0, 1, 0);
        t.setText(s);
    }

    static TextView badge(Context c, int icon, String label, int color) {
        TextView t = text(c, label, 13, WHITE, true);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(c, 10), dp(c, 5), dp(c, 12), dp(c, 5));
        t.setBackground(shape(c, color, 16, 0));
        drawable(t, icon, WHITE, 15);
        return t;
    }

    static class CenterIcon extends android.text.style.ImageSpan {
        CenterIcon(Drawable d) { super(d); }
        @Override public int getSize(Paint p, CharSequence s, int start, int end, Paint.FontMetricsInt fm) {
            return getDrawable().getBounds().width();
        }
        @Override public void draw(Canvas c, CharSequence s, int start, int end, float x, int top, int y, int bottom, Paint p) {
            Paint.FontMetricsInt f = p.getFontMetricsInt();
            Drawable d = getDrawable();
            c.save();
            c.translate(x, y + (f.ascent + f.descent - d.getBounds().height()) / 2f);
            d.draw(c);
            c.restore();
        }
    }

    static LinearLayout segments(Context c, String[] labels, int selected, IntConsumer pick) {
        LinearLayout l = new LinearLayout(c);
        l.setPadding(dp(c, 3), dp(c, 3), dp(c, 3), dp(c, 3));
        l.setBackground(shape(c, CARD2, 28, 0));
        for (int i = 0; i < labels.length; i++) {
            final int k = i;
            TextView t = button(c, 0, labels[i], i == selected ? 0 : 2, v -> pick.accept(k));
            if (i != selected) t.setBackground(ripple(shape(c, CARD2, 26, 0)));
            l.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        return l;
    }

    static String ver(String v) { return v == null ? "?" : v.matches("\\d.*") ? "v" + v : v; }

    /* Scalloped circle used for icon bubbles and tile decoration. */
    static class Blob extends Drawable {
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path = new Path();
        final int lobes;
        Blob(int color, int lobes) { p.setColor(color); this.lobes = lobes; }
        @Override public void draw(Canvas c) {
            float x = getBounds().exactCenterX(), y = getBounds().exactCenterY(), r = getBounds().width() / 2f;
            path.reset();
            for (int i = 0; i <= 120; i++) {
                double a = i * Math.PI / 60;
                float k = r * (.92f + .08f * (float) Math.cos(a * lobes));
                float px = x + k * (float) Math.cos(a), py = y + k * (float) Math.sin(a);
                if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
            }
            c.drawPath(path, p);
        }
        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /* Corner art; each app or group gets one of these designs. */
    static class Deco extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int color, style;
        Deco(int color, int art) { this.color = color; style = art % 7; }

        private void petals(Canvas c, float m, int lobes, float amp) {
            Path path = new Path();
            for (int i = 0; i <= 120; i++) {
                double a = i * Math.PI / 60;
                float k = m * (1 - amp + amp * (float) Math.cos(a * lobes));
                float x = m + k * (float) Math.cos(a), y = m + k * (float) Math.sin(a);
                if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
            }
            c.drawPath(path, p);
        }

        @Override public void draw(Canvas c) {
            float w = getBounds().width(), m = w / 2;
            c.save();
            c.translate(getBounds().left, getBounds().top);
            p.setColor(alpha(color, style == 0 || style == 3 || style == 4 || style == 5 ? 0x1A : 0x26));
            p.setStyle(Paint.Style.FILL);
            p.setStrokeWidth(w * .065f);
            p.setStrokeCap(Paint.Cap.ROUND);
            if (style == 0) petals(c, m, 8, .08f);
            else if (style == 1) {
                p.setStyle(Paint.Style.STROKE);
                for (float r : new float[]{.45f, .29f, .13f}) c.drawCircle(m, m, w * r, p);
            } else if (style == 2) {
                for (int i = 0; i < 5; i++) for (int j = 0; j < 5; j++)
                    if (i + j >= 3) c.drawCircle(w * (.1f + .18f * i), w * (.1f + .18f * j), w * .045f, p);
            } else if (style == 3) {
                c.drawCircle(w * .62f, w * .6f, w * .34f, p);
                c.drawCircle(w * .24f, w * .68f, w * .19f, p);
                c.drawCircle(w * .54f, w * .2f, w * .14f, p);
            } else if (style == 4) petals(c, m, 5, .16f);
            else if (style == 5) {
                c.rotate(45, m, m);
                c.drawRoundRect(w * .18f, w * .18f, w * .82f, w * .82f, w * .14f, w * .14f, p);
                c.drawRoundRect(w * .34f, w * .34f, w * .66f, w * .66f, w * .08f, w * .08f, p);
            } else {
                p.setStyle(Paint.Style.STROKE);
                for (int n = 0; n < 4; n++) {
                    Path path = new Path();
                    float y = w * (.22f + .18f * n);
                    for (int i = 0; i <= 40; i++) {
                        float x = w * (.06f + .022f * i), at = y + w * .055f * (float) Math.sin(i * Math.PI / 10);
                        if (i == 0) path.moveTo(x, at); else path.lineTo(x, at);
                    }
                    c.drawPath(path, p);
                }
            }
            c.restore();
        }
        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    static List<File> volumes(Context c) {
        List<File> r = new ArrayList<>();
        for (StorageVolume v : c.getSystemService(StorageManager.class).getStorageVolumes())
            if (v.getDirectory() != null) r.add(v.getDirectory());
        return r;
    }

    /* Folder browser; null lists the storage volumes. */
    static void pickFolder(Activity a, File d, Runnable done) {
        List<File> subs = new ArrayList<>();
        if (d == null) subs.addAll(volumes(a));
        else {
            File[] l = d.listFiles(File::isDirectory);
            if (l != null) { Arrays.sort(l); subs.addAll(Arrays.asList(l)); }
        }
        Sheet s = new Sheet(a, R.drawable.ic_folder, "Choose folder").message(d == null ? "Storage" : d.getPath());
        int n = 0;
        if (d != null) s.item(n++, R.drawable.ic_up, "Up one level", null, () -> pickFolder(a, volumes(a).contains(d) ? null : d.getParentFile(), done));
        for (File f : subs) s.item(n++, R.drawable.ic_folder, d == null ? f.getPath() : f.getName(), null, () -> pickFolder(a, f, done));
        s.button("Cancel", Sheet.PLAIN, null);
        if (d != null) s.button("Use this folder", Sheet.MAIN, () -> {
            a.getSharedPreferences("p", 0).edit().putString("dir", d.getPath()).apply();
            done.run();
        });
        s.open();
    }
}
