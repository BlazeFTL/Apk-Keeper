package app.ftl.apkkeeper;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.text.format.DateUtils;
import android.view.*;
import android.widget.*;
import java.io.File;

public class SettingsActivity extends Activity {
    int theme;
    LinearLayout page;

    @Override public void onCreate(Bundle b) {
        theme = Ui.load(this);
        setTheme(Ui.STYLES[theme]);
        super.onCreate(b);
        ScrollView scroll = new ScrollView(this);
        scroll.setId(1);
        scroll.setBackgroundColor(Ui.WHITE);
        page = column();
        page.setPadding(dp(12), dp(8), dp(12), dp(24));
        scroll.addView(page);
        setContentView(scroll);
        build();
    }

    int dp(int v) { return Ui.dp(this, v); }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    TextView text(String s, float size, int color) { return Ui.text(this, s, size, color, false); }

    void gap(LinearLayout l, View v, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(top);
        l.addView(v, p);
    }

    LinearLayout section(int icon, String title) {
        LinearLayout card = column();
        card.setPadding(dp(14), dp(12), dp(14), dp(14));
        card.setBackground(Ui.shape(this, Ui.WHITE, 20, Ui.LINE));
        TextView t = Ui.text(this, title, 16, Ui.INK, true);
        Ui.drawable(t, icon, Ui.PRI, 20);
        card.addView(t);
        gap(page, card, 10);
        return card;
    }

    void build() {
        page.removeAllViews();
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.addView(Ui.iconButton(this, R.drawable.ic_back, v -> finish()), dp(42), dp(42));
        TextView title = Ui.text(this, "Settings", 21, Ui.INK, true);
        title.setPadding(dp(8), 0, 0, 0);
        bar.addView(title);
        page.addView(bar);

        LinearLayout look = section(R.drawable.ic_auto, "Theme");
        swatches(look, "Mixed accents", 0, Ui.MIXED);
        swatches(look, "Solid colors", Ui.MIXED, Ui.NAMES.length);

        LinearLayout folder = section(R.drawable.ic_folder, "Backup folder");
        File dir = new File(Updater.prefs(this).getString("dir", Environment.getExternalStorageDirectory() + "/ApkKeeper"));
        gap(folder, text(dir.getPath(), 13, Ui.SUB), 8);
        gap(folder, Ui.button(this, R.drawable.ic_folder, "Change folder", 1, v -> Ui.pickFolder(this, dir, this::build)), 8);

        LinearLayout upd = section(R.drawable.ic_download, "Update check");
        gap(upd, Ui.segments(this, new String[]{"Off", "Daily", "Weekly"}, Updater.freq(this), i -> {
            Updater.prefs(this).edit().putInt("upd", i).apply();
            Updater.schedule(this);
            if (i > 0 && Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
            build();
        }), 8);
        long last = Updater.prefs(this).getLong("last", 0);
        gap(upd, text(last == 0 ? "Not checked yet" : "Last checked " + DateUtils.getRelativeTimeSpanString(last), 12, Ui.SUB), 8);
        gap(upd, Ui.button(this, R.drawable.ic_refresh, "Check now", 0, v -> Updater.check(this, true, this::build)), 8);

        LinearLayout does = section(R.drawable.ic_apk, "What this app does");
        feature(does, R.drawable.ic_search, "Finds every APK, APKS, APKM and XAPK file on your phone and SD card.");
        feature(does, R.drawable.ic_up, "Marks the newest and older versions of each app, and compares them with the installed one.");
        feature(does, R.drawable.ic_trash, "Deletes old versions and identical copies after you confirm.");
        feature(does, R.drawable.ic_move, "Moves APKs into your backup folder and its app folders.");
        feature(does, R.drawable.ic_shield, "Lists installed apps with no current backup, and backs them up.");

        LinearLayout about = section(R.drawable.ic_phone, "About");
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic);
        head.addView(logo, dp(52), dp(52));
        LinearLayout names = column();
        names.setPadding(dp(12), 0, 0, 0);
        names.addView(Ui.text(this, "APK Keeper", 17, Ui.INK, true));
        names.addView(text("Version " + Updater.version(this) + ", by BlazeFTL", 12.5f, Ui.SUB));
        head.addView(names);
        gap(about, head, 10);
        gap(about, Ui.button(this, R.drawable.ic_link, "Source code on GitHub", 2,
            v -> startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(Updater.REPO)))), 12);
    }

    void feature(LinearLayout card, int icon, String s) {
        TextView t = text(s, 13, Ui.INK);
        Ui.drawable(t, icon, Ui.PRI, 18);
        gap(card, t, 10);
    }

    void swatches(LinearLayout card, String label, int from, int to) {
        gap(card, text(label, 12, Ui.SUB), 10);
        Flow flow = new Flow(this);
        for (int i = from; i < to; i++) {
            final int k = i;
            LinearLayout item = column();
            item.setGravity(Gravity.CENTER_HORIZONTAL);
            ImageView dot = Ui.image(this, R.drawable.ic_check, i == theme ? Ui.WHITE : 0);
            GradientDrawable g = Ui.gradient(this, Ui.C1[i], Ui.C2[i], 22);
            dot.setBackground(g);
            dot.setPadding(dp(11), dp(11), dp(11), dp(11));
            item.addView(dot, dp(44), dp(44));
            TextView n = text(Ui.NAMES[i], 10.5f, i == theme ? Ui.INK : Ui.SUB);
            n.setGravity(Gravity.CENTER);
            n.setSingleLine();
            item.addView(n, dp(60), -2);
            item.setOnClickListener(v -> {
                Updater.prefs(this).edit().putInt("theme", k).apply();
                recreate();
            });
            flow.addView(item);
        }
        gap(card, flow, 6);
    }
}
