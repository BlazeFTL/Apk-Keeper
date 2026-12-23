package app.ftl.apkkeeper;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.*;
import java.util.function.IntConsumer;

class Ui {
    static final int WHITE = 0xFFFFFFFF, INK = 0xFF1D1B20, SUB = 0xFF625E6A, LINE = 0xFFE7E3EC;
    static final int RED = 0xFFB3261E, GREEN = 0xFF146C2E, BLUE = 0xFF0B57D0, PINK = 0xFF8C3A5B, GREY = 0xFF5F5B66;
    static final String[] NAMES = {"Plum Peach", "Berry", "Sunset", "Ocean", "Aurora", "Forest", "Violet", "Indigo", "Blue", "Teal", "Green", "Red", "Peach", "Rose", "Graphite"};
    static final int[] C1 = {0xFF6750A4, 0xFF7B1FA2, 0xFFC2185B, 0xFF1565C0, 0xFF4F46E5, 0xFF2E7D32, 0xFF6750A4, 0xFF4F46E5, 0xFF1565C0, 0xFF00796B, 0xFF2E7D32, 0xFFB3261E, 0xFFB85C43, 0xFFB0265E, 0xFF455A64};
    static final int[] C2 = {0xFFD9604F, 0xFFD81B60, 0xFFE65100, 0xFF00897B, 0xFF0891B2, 0xFF00796B, 0xFF6750A4, 0xFF4F46E5, 0xFF1565C0, 0xFF00796B, 0xFF2E7D32, 0xFFB3261E, 0xFFB85C43, 0xFFB0265E, 0xFF455A64};
    static final int[] STYLES = {R.style.T0, R.style.T1, R.style.T2, R.style.T3, R.style.T4, R.style.T5, R.style.T6, R.style.T7, R.style.T8, R.style.T9, R.style.T10, R.style.T11, R.style.T12, R.style.T13, R.style.T14};
    static final int MIXED = 6;
    static int PRI = C1[0], SEC = C2[0];

    static int load(Context c) {
        int i = c.getSharedPreferences("p", 0).getInt("theme", 0);
        if (i < 0 || i >= NAMES.length) i = 0;
        PRI = C1[i];
        SEC = C2[i];
        return i;
    }

    static int alpha(int color, int a) { return color & 0x00FFFFFF | a << 24; }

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
        int p = dp(c, 10);
        v.setPadding(p, p, p, p);
        v.setBackground(ripple(shape(c, WHITE, 22, 0)));
        v.setOnClickListener(l);
        return v;
    }

    /* kind: 0 filled, 1 tonal, 2 outlined, 3 danger */
    static TextView button(Context c, int icon, String label, int kind, View.OnClickListener l) {
        int fg = kind == 0 ? WHITE : kind == 1 ? PRI : kind == 3 ? RED : INK;
        TextView t = text(c, label, 13, fg, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c, 14), dp(c, 8), dp(c, 14), dp(c, 8));
        t.setMinHeight(dp(c, 38));
        Drawable d = kind == 0 ? gradient(c, PRI, SEC, 20)
            : shape(c, kind == 1 ? alpha(PRI, 0x14) : kind == 3 ? alpha(RED, 0x12) : WHITE, 20, kind == 2 ? LINE : 0);
        t.setBackground(ripple(d));
        if (icon != 0) {
            android.text.SpannableString s = new android.text.SpannableString("    " + label);
            Drawable i = c.getDrawable(icon).mutate();
            i.setTint(fg);
            i.setBounds(0, 0, dp(c, 17), dp(c, 17));
            s.setSpan(new android.text.style.ImageSpan(i, android.text.style.ImageSpan.ALIGN_CENTER), 0, 1, 0);
            t.setText(s);
        }
        t.setOnClickListener(l);
        return t;
    }

    static TextView badge(Context c, int icon, String label, int color) {
        TextView t = text(c, label, 11.5f, color, true);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(c, 8), dp(c, 3), dp(c, 9), dp(c, 3));
        t.setBackground(shape(c, alpha(color, 0x12), 10, 0));
        drawable(t, icon, color, 13);
        return t;
    }

    static LinearLayout segments(Context c, String[] labels, int selected, IntConsumer pick) {
        LinearLayout l = new LinearLayout(c);
        l.setPadding(dp(c, 3), dp(c, 3), dp(c, 3), dp(c, 3));
        l.setBackground(shape(c, WHITE, 22, LINE));
        for (int i = 0; i < labels.length; i++) {
            final int k = i;
            TextView t = button(c, 0, labels[i], i == selected ? 0 : 2, v -> pick.accept(k));
            if (i != selected) t.setBackground(ripple(shape(c, WHITE, 20, 0)));
            l.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        return l;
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
        List<String> items = new ArrayList<>();
        if (d != null) items.add("..  (up)");
        for (File f : subs) items.add(d == null ? f.getPath() : f.getName());
        AlertDialog.Builder b = new AlertDialog.Builder(a)
            .setTitle(d == null ? "Storage" : d.getPath())
            .setItems(items.toArray(new String[0]), (x, i) -> {
                if (d == null) pickFolder(a, subs.get(i), done);
                else if (i == 0) pickFolder(a, volumes(a).contains(d) ? null : d.getParentFile(), done);
                else pickFolder(a, subs.get(i - 1), done);
            })
            .setNegativeButton("Cancel", null);
        if (d != null) b.setPositiveButton("Use this folder", (x, w) -> {
            a.getSharedPreferences("p", 0).edit().putString("dir", d.getPath()).apply();
            done.run();
        });
        b.show();
    }
}
