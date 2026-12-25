package app.ftl.apkkeeper;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.text.format.DateUtils;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;

/* The hub shows one tile per page; a tile opens this activity again with its page number. */
public class SettingsActivity extends Activity {
    static final int LOOK = 0, BAR = 1, PROGRESS = 2, FOLDER = 3, UPDATE = 4, ABOUT = 5;
    static final String[] TITLES = {"Look & feel", "Bottom bar", "Progress bar", "Backup folder", "Updates", "About", "Settings"};
    static final String[] SUBS = {"Theme accents", "Docked or floating, width, height", "Style, color, size and speed",
        "Where APKs are saved", "Check the repo for new versions", "What this app does", "Theme, bars, folder and updates"};
    static final int[] ICONS = {R.drawable.ic_auto, R.drawable.ic_layers, R.drawable.ic_refresh,
        R.drawable.ic_folder, R.drawable.ic_download, R.drawable.ic_apk, R.drawable.ic_settings};
    static final int[] TINT = {0xFFE2CDF4, 0xFFCFDDF6, 0xFFC7E9F2, 0xFFF5DDCB, 0xFFCFEFD9, 0xFFF4CCDD, 0xFFE6DCF8};
    static final int[] DEEP = {0xFF4A148C, 0xFF0D3C8C, 0xFF07506E, 0xFF7A3408, 0xFF0F5C26, 0xFF880E4F, 0xFF4A148C};
    static final int[] LOBES = {8, 4, 3, 9, 6, 5, 8};

    static final String[][] INFO = {
        {"Find", "Every APK, APKS, APKM and XAPK file on your phone and SD card."},
        {"Compare", "Marks newest and older files, and checks them against installed apps."},
        {"Clean up", "Deletes old versions and identical copies, only after you confirm."},
        {"Organize", "Moves APKs into your backup folder and its app folders."},
        {"Back up", "Lists installed apps with no current backup and saves them."},
        {"Stay updated", "Checks GitHub daily or weekly for a new version."}};
    static final int[] INFO_ICONS = {R.drawable.ic_search, R.drawable.ic_layers, R.drawable.ic_trash,
        R.drawable.ic_move, R.drawable.ic_shield, R.drawable.ic_download};
    static final int[] INFO_TINT = {1, 0, 5, 3, 2, 4};

    boolean welcome;
    int which = -1;
    LinearLayout page, card;

    @Override public void onCreate(Bundle b) {
        setTheme(Ui.STYLES[Ui.load(this)]);
        super.onCreate(b);
        welcome = getIntent().getBooleanExtra("welcome", false);
        which = welcome ? ABOUT : getIntent().getIntExtra("page", -1);
        ScrollView scroll = new ScrollView(this);
        scroll.setId(1);
        scroll.setBackgroundColor(Ui.BG);
        page = column();
        page.setPadding(0, 0, 0, dp(32));
        scroll.addView(page);
        setContentView(scroll);
    }

    @Override protected void onResume() {
        super.onResume();
        Ui.load(this);
        build();
    }

    int dp(int v) { return Ui.dp(this, v); }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    TextView text(String s, float size, int color) { return Ui.text(this, s, size, color, false); }

    void add(LinearLayout l, View v, int side, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(dp(side), dp(top), dp(side), 0);
        l.addView(v, p);
    }

    ImageView bubble(int i, int size) {
        ImageView v = Ui.image(this, ICONS[i], DEEP[i]);
        v.setBackground(new Ui.Blob(Ui.alpha(DEEP[i], 0x26), LOBES[i]));
        int pad = dp(size / 4);
        v.setPadding(pad, pad, pad, pad);
        return v;
    }

    View tile(int i) {
        FrameLayout t = new FrameLayout(this);
        t.setBackground(Ui.shape(this, TINT[i], 30, 0));
        t.setForeground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(Ui.alpha(DEEP[i], 0x30)), null, Ui.shape(this, Ui.WHITE, 30, 0)));
        t.setClipToOutline(true);
        View deco = new View(this);
        deco.setBackground(new Ui.Blob(Ui.alpha(DEEP[i], 0x17), LOBES[i]));
        FrameLayout.LayoutParams dl = new FrameLayout.LayoutParams(dp(120), dp(120), Gravity.BOTTOM | Gravity.END);
        dl.setMargins(0, 0, -dp(30), -dp(36));
        t.addView(deco, dl);
        LinearLayout c = column();
        c.setPadding(dp(18), dp(18), dp(14), dp(18));
        c.addView(bubble(i, 48), dp(48), dp(48));
        add(c, Ui.text(this, TITLES[i], 19, DEEP[i], true), 0, 18);
        add(c, text(SUBS[i], 13, DEEP[i]), 0, 2);
        t.addView(c);
        t.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class).putExtra("page", i)));
        return t;
    }

    void pair(int a, int b) {
        LinearLayout row = new LinearLayout(this);
        for (int i : new int[]{a, b}) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
            p.setMargins(dp(4), 0, dp(4), 0);
            row.addView(tile(i), p);
        }
        add(page, row, 8, 8);
    }

    /* Grouped list card with a section label. */
    void group(String label) {
        TextView t = Ui.text(this, label, 14.5f, DEEP[which], true);
        add(page, t, 28, 20);
        card = column();
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setBackground(Ui.shape(this, Ui.CARD, 26, 0));
        add(page, card, 12, 8);
    }

    void segments(String[] labels, String key, int def) {
        add(card, Ui.segments(this, labels, Updater.prefs(this).getInt(key, def), i -> {
            Updater.prefs(this).edit().putInt(key, i).apply();
            if (key.equals("upd")) {
                Updater.schedule(this);
                if (i > 0 && Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED)
                    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
            }
            build();
        }), 0, 0);
    }

    void slider(String key, int min, int max, int def, IntFunction<String> label, Runnable done) {
        int now = Updater.prefs(this).getInt(key, def);
        TextView t = Ui.text(this, label.apply(now), 15, Ui.INK, true);
        add(card, t, 0, 0);
        SeekBar s = new SeekBar(this);
        s.setMin(min);
        s.setMax(max);
        s.setProgress(now);
        s.setMinHeight(dp(8));
        s.setMaxHeight(dp(8));
        s.setPadding(dp(14), dp(14), dp(14), dp(14));
        s.setProgressTintList(ColorStateList.valueOf(Ui.PRI));
        s.setThumbTintList(ColorStateList.valueOf(Ui.PRI));
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int v, boolean user) {
                t.setText(label.apply(v));
                Updater.prefs(SettingsActivity.this).edit().putInt(key, v).apply();
            }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) { done.run(); }
        });
        add(card, s, 0, 0);
    }

    void header() {
        int i = which < 0 || welcome ? 6 : which;
        int color = TINT[i];
        getWindow().setStatusBarColor(color);
        LinearLayout h = column();
        h.setPadding(dp(16), dp(10), dp(16), dp(20));
        h.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{color, Ui.BG}));
        if (!welcome) h.addView(Ui.iconButton(this, R.drawable.ic_back, v -> finish()), dp(46), dp(46));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(72), dp(72));
        p.topMargin = dp(16);
        ImageView logo = bubble(i, 72);
        if (welcome) {
            logo = new ImageView(this);
            logo.setImageResource(R.mipmap.ic);
        }
        h.addView(logo, p);
        add(h, text(welcome ? "Welcome to APK Keeper" : TITLES[i], welcome ? 28 : 32, Ui.INK), 6, 14);
        add(h, text(welcome ? "Keep APK files tidy and your apps backed up." : SUBS[i], 15, Ui.SUB), 6, 4);
        add(page, h, 0, 0);
    }

    void build() {
        page.removeAllViews();
        header();
        if (which < 0) {
            add(page, tile(LOOK), 12, 0);
            pair(BAR, PROGRESS);
            add(page, tile(FOLDER), 12, 8);
            pair(UPDATE, ABOUT);
        } else if (which == LOOK) {
            group("Mixed accents");
            swatches(0, Ui.MIXED);
            group("Solid colors");
            swatches(Ui.MIXED, Ui.NAMES.length);
        } else if (which == BAR) {
            group("Position");
            segments(new String[]{"Docked", "Floating"}, "bar", 0);
            if (Updater.prefs(this).getInt("bar", 0) == 1) {
                group("Width");
                slider("barw", 50, 96, 80, v -> "Bar width: " + v + "%", () -> {});
            }
            group("Height");
            slider("barh", 52, 88, 66, v -> "Bar height: " + v + " dp", () -> {});
        } else if (which == PROGRESS) {
            group("Preview");
            add(card, new Progress(this), -12, 0);
            group("Style");
            segments(Progress.STYLES, "pstyle", 0);
            group("Color");
            segments(Progress.COLORS, "pcolor", 0);
            group("Speed");
            segments(Progress.SPEEDS, "pspeed", 1);
            group("Size");
            slider("pthick", 2, 14, 6, v -> "Thickness: " + v + " dp", this::build);
        } else if (which == FOLDER) {
            File dir = new File(Updater.prefs(this).getString("dir", Environment.getExternalStorageDirectory() + "/ApkKeeper"));
            group("Current folder");
            add(card, text(dir.getPath(), 15, Ui.INK), 0, 0);
            add(card, Ui.button(this, R.drawable.ic_folder, "Change folder", 0, v -> Ui.pickFolder(this, dir, this::build)), 0, 14);
        } else if (which == UPDATE) {
            group("Check automatically");
            segments(new String[]{"Off", "Daily", "Weekly"}, "upd", 2);
            long last = Updater.prefs(this).getLong("last", 0);
            add(card, text(last == 0 ? "Not checked yet" : "Last checked " + DateUtils.getRelativeTimeSpanString(last), 14, Ui.SUB), 0, 12);
            add(card, Ui.button(this, R.drawable.ic_refresh, "Check now", 0, v -> Updater.check(this, true, this::build)), 0, 12);
        } else {
            if (!welcome) {
                group("APK Keeper " + Updater.version(this) + ", by BlazeFTL");
                add(card, Ui.button(this, R.drawable.ic_link, "Source code on GitHub", 1,
                    v -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(Updater.REPO)))), 0, 0);
            }
            intro();
            if (welcome) add(page, Ui.button(this, 0, "Get started", 0, v -> start()), 12, 16);
        }
    }

    void intro() {
        for (int i = 0; i < INFO.length; i++) {
            int k = INFO_TINT[i];
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(16), dp(16), dp(16), dp(16));
            row.setBackground(Ui.shape(this, TINT[k], 26, 0));
            ImageView icon = Ui.image(this, INFO_ICONS[i], DEEP[k]);
            icon.setBackground(new Ui.Blob(Ui.alpha(DEEP[k], 0x26), LOBES[k]));
            icon.setPadding(dp(12), dp(12), dp(12), dp(12));
            row.addView(icon, dp(48), dp(48));
            LinearLayout texts = column();
            texts.addView(Ui.text(this, INFO[i][0], 17, DEEP[k], true));
            texts.addView(text(INFO[i][1], 13.5f, Ui.INK));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
            p.setMarginStart(dp(14));
            row.addView(texts, p);
            add(page, row, 12, 8);
        }
        add(page, text("All files access is needed to find and move APKs. Your files stay on your phone. The app goes online only to check for updates.", 13, Ui.SUB), 28, 16);
    }

    /* Asks for update notifications, then leaves; the main screen asks for file access. */
    void start() {
        if (Build.VERSION.SDK_INT >= 33 && Updater.freq(this) > 0
            && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 2);
        else finish();
    }

    @Override public void onRequestPermissionsResult(int code, String[] names, int[] results) {
        if (code == 2) finish();
    }

    void swatches(int from, int to) {
        Flow flow = new Flow(this);
        int theme = Ui.load(this);
        for (int i = from; i < to; i++) {
            final int k = i;
            LinearLayout item = column();
            item.setGravity(Gravity.CENTER_HORIZONTAL);
            item.setPadding(0, dp(4), 0, dp(4));
            ImageView dot = Ui.image(this, R.drawable.ic_check, i == theme ? Ui.WHITE : 0);
            dot.setBackground(Ui.gradient(this, Ui.C1[i], Ui.C2[i], 28));
            dot.setPadding(dp(14), dp(14), dp(14), dp(14));
            item.addView(dot, dp(56), dp(56));
            TextView n = Ui.text(this, Ui.NAMES[i], 12, i == theme ? Ui.PRI : Ui.INK, i == theme);
            n.setGravity(Gravity.CENTER);
            item.addView(n, dp(74), -2);
            item.setOnClickListener(v -> {
                Updater.prefs(this).edit().putInt("theme", k).apply();
                recreate();
            });
            flow.addView(item);
        }
        add(card, flow, 0, 0);
    }
}
