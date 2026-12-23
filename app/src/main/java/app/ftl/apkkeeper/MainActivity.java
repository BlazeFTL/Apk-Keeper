package app.ftl.apkkeeper;

import android.animation.LayoutTransition;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.*;
import android.os.storage.*;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntConsumer;
import java.util.regex.*;
import java.util.zip.*;

public class MainActivity extends Activity {
    static class Apk { File f; String pkg = "?", ver = "?", label, hash; long code, size; boolean sel; }
    static class App { PackageInfo pi; String label; long code, best = -1; boolean sel; }
    static class Head { String key, title; List<Apk> apks; Head(String k, String t, List<Apk> g) { key = k; title = t; apks = g; } }
    final Map<String, Apk> newest = new HashMap<>();
    final Set<String> hasOld = new HashSet<>();
    LinearLayout summary, nav;
    int theme;
    String query = "";

    List<Apk> apks = new ArrayList<>(), shown = new ArrayList<>();
    List<App> apps = new ArrayList<>();
    final List<Object> rows = new ArrayList<>();
    final Map<String, PackageInfo> installed = new HashMap<>();
    final Map<String, Integer> copies = new HashMap<>();
    final Set<String> closed = new HashSet<>();
    final Set<Apk> grouped = new HashSet<>();
    final Map<String, App> byPkg = new HashMap<>();
    final Map<String, Drawable> icons = new HashMap<>();
    final ExecutorService iconPool = Executors.newFixedThreadPool(2);
    SharedPreferences prefs, cache;
    TextView status, count, groupChip, showChip, a1, a2;
    EditText search;
    Progress progress;
    String look = "";
    LinearLayout actions;
    BaseAdapter adapter;
    int tab, mode, filter;
    boolean busy, scanned, asked;
    final String[] MODES = {"Package", "App name", "File name"};
    final String[] SHOW = {"All", "Duplicates", "Older than installed", "Not installed", "Outside folder"};

    int dp(int v) { return Ui.dp(this, v); }

    TextView text(String s, float size, int color) { return Ui.text(this, s, size, color, false); }

    TextView bold(String s, float size, int color) { return Ui.text(this, s, size, color, true); }

    LinearLayout box(boolean vertical) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(vertical ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        if (!vertical) l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    LinearLayout.LayoutParams lp(int w, int h, float weight, int l, int t, int r, int b) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h, weight);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    TextView chip(LinearLayout row, int icon, String label, View.OnClickListener c) {
        TextView t = Ui.button(this, 0, label, 2, c);
        t.setMinHeight(dp(42));
        Ui.drawable(t, icon, Ui.PRI, 19);
        row.addView(t, lp(-2, -2, 0, 3, 2, 3, 2));
        return t;
    }

    void menu(View v, String[] items, IntConsumer pick) {
        PopupMenu m = new PopupMenu(this, v);
        for (int i = 0; i < items.length; i++) m.getMenu().add(0, i, i, items[i]);
        m.setOnMenuItemClickListener(it -> { pick.accept(it.getItemId()); return true; });
        m.show();
    }

    @Override public void onCreate(Bundle b) {
        theme = Ui.load(this);
        setTheme(Ui.STYLES[theme]);
        super.onCreate(b);
        prefs = getSharedPreferences("p", 0);
        look = look();
        cache = getSharedPreferences("c", 0);
        buildUi();
        Updater.schedule(this);
        Updater.onLaunch(this);
    }

    void buildUi() {
        adapter = null;
        LinearLayout root = box(true);
        root.setBackgroundColor(Ui.BG);

        LinearLayout bar = box(false);
        bar.setPadding(dp(16), dp(14), dp(10), dp(10));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic);
        bar.addView(logo, dp(42), dp(42));
        bar.addView(bold("APK Keeper", 25, Ui.INK), lp(0, -2, 1, 10, 0, 0, 0));
        bar.addView(Ui.iconButton(this, R.drawable.ic_refresh, v -> scan()), dp(46), dp(46));
        bar.addView(new View(this), dp(8), 1);
        bar.addView(Ui.iconButton(this, R.drawable.ic_settings, v -> startActivity(new Intent(this, SettingsActivity.class))), dp(46), dp(46));
        root.addView(bar);

        search = new EditText(this);
        search.setHint("Search name, package, version, path");
        search.setTextSize(15);
        search.setTextColor(Ui.INK);
        search.setHintTextColor(Ui.SUB);
        search.setSingleLine();
        search.setText(query);
        search.setBackground(Ui.shape(this, Ui.CARD, 28, 0));
        search.setPadding(dp(18), dp(14), dp(18), dp(14));
        Ui.drawable(search, R.drawable.ic_search, Ui.SUB, 18);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int d) {}
            public void onTextChanged(CharSequence s, int a, int c, int d) {}
            public void afterTextChanged(Editable e) { query = e.toString(); refresh(); }
        });
        root.addView(search, lp(-1, -2, 0, 12, 0, 12, 6));

        LinearLayout chips = box(false);
        chips.setPadding(dp(9), 0, dp(9), 0);
        groupChip = chip(chips, R.drawable.ic_layers, "", v -> menu(v, MODES, i -> { mode = i; refresh(); }));
        showChip = chip(chips, R.drawable.ic_filter, "", v -> menu(v, SHOW, i -> { filter = i; refresh(); }));
        chip(chips, R.drawable.ic_selectall, "Select all", v -> selectAll());
        chip(chips, R.drawable.ic_auto, "Auto-select old", v -> autoSelect());
        chip(chips, R.drawable.ic_collapse, "Collapse", v -> {
            if (closed.isEmpty()) { for (Object o : rows) if (o instanceof Head) closed.add(((Head) o).key); } else closed.clear();
            refresh();
        });
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(chips);
        root.addView(scroll);

        progress = new Progress(this);
        progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        root.addView(progress, -1, -2);
        status = text("", 13, Ui.SUB);
        status.setPadding(dp(18), dp(6), dp(18), dp(2));
        root.addView(status);

        ListView list = new ListView(this);
        list.setDivider(null);
        list.setSelector(new ColorDrawable(0));
        list.setPadding(0, 0, 0, dp(96));
        list.setClipToPadding(false);
        summary = box(true);
        list.addHeaderView(summary, null, false);
        adapter = new BaseAdapter() {
            public int getCount() { return rows.size(); }
            public Object getItem(int i) { return rows.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View old, ViewGroup parent) { return row(rows.get(i)); }
        };
        list.setAdapter(adapter);
        FrameLayout body = new FrameLayout(this);
        body.addView(list, -1, -1);
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));

        actions = box(false);
        actions.setPadding(dp(6), dp(10), dp(10), dp(10));
        actions.addView(Ui.iconButton(this, R.drawable.ic_close, v -> clearSelection()), dp(40), dp(40));
        actions.addView(count = bold("", 14, Ui.INK), lp(0, -2, 1, 4, 0, 0, 0));
        a1 = Ui.button(this, 0, "", 0, v -> { if (tab == 0) move(); else backup(false); });
        a2 = Ui.button(this, 0, "", 3, v -> { if (tab == 0) delete(); else backup(true); });
        actions.addView(a1, lp(-2, -2, 0, 4, 0, 4, 0));
        actions.addView(a2, lp(-2, -2, 0, 4, 0, 0, 0));
        actions.setVisibility(View.GONE);
        dock(body, actions, false);

        nav = box(false);
        nav.setPadding(dp(6), dp(4), dp(6), dp(4));
        dock(body, nav, true);
        setContentView(root);
        refresh();
    }

    void dock(FrameLayout body, LinearLayout bar, boolean sized) {
        boolean floating = prefs.getInt("bar", 0) == 1;
        int screen = getResources().getDisplayMetrics().widthPixels;
        int width = !floating ? -1 : sized ? screen * prefs.getInt("barw", 80) / 100 : screen - dp(20);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(width, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        if (floating) p.bottomMargin = dp(12);
        bar.setBackground(Ui.shape(this, Ui.CARD2, floating ? 36 : 0, 0));
        bar.setElevation(dp(floating ? 10 : 6));
        body.addView(bar, p);
    }

    String look() {
        StringBuilder s = new StringBuilder();
        for (String k : new String[]{"theme", "bar", "barw", "pstyle", "pcolor", "pthick", "pspeed"}) s.append(prefs.getInt(k, -1)).append(',');
        return s.toString();
    }

    void navItem(int t, int icon, String label) {
        boolean on = tab == t;
        LinearLayout item = box(true);
        item.setGravity(Gravity.CENTER);
        item.setPadding(0, dp(7), 0, dp(7));
        ImageView i = Ui.image(this, icon, on ? Ui.PRI : Ui.SUB);
        i.setPadding(dp(18), dp(4), dp(18), dp(4));
        if (on) i.setBackground(Ui.shape(this, Ui.alpha(Ui.PRI, 0x33), 17, 0));
        item.addView(i, dp(66), dp(34));
        TextView l = bold(label, 13, on ? Ui.PRI : Ui.SUB);
        l.setGravity(Gravity.CENTER);
        item.addView(l);
        item.setBackground(Ui.ripple(Ui.shape(this, Ui.CARD2, 30, 0)));
        item.setOnClickListener(v -> show(t));
        nav.addView(item, new LinearLayout.LayoutParams(0, -2, 1));
    }

    void clearSelection() {
        for (Apk a : apks) a.sel = false;
        for (App x : apps) x.sel = false;
        refresh();
    }

    @Override protected void onResume() {
        super.onResume();
        if (!look.equals(look())) {
            look = look();
            theme = Ui.load(this);
            setTheme(Ui.STYLES[theme]);
            buildUi();
        } else refresh();
        if (!Environment.isExternalStorageManager()) {
            status.setText("Allow \"All files access\", or tap Rescan to ask again.");
            if (!asked) ask();
        } else if (!scanned) scan();
    }

    void ask() {
        asked = true;
        startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName())));
    }

    void show(int t) { tab = t; refresh(); }

    List<File> volumes() { return Ui.volumes(this); }

    void say(String s, int done, int max) {
        runOnUiThread(() -> {
            status.setText(s);
            progress.f = max == 0 ? -1 : (float) done / max;
        });
    }

    class Walk extends RecursiveAction {
        final File d; final Queue<File> found; final AtomicInteger n;
        Walk(File d, Queue<File> found, AtomicInteger n) { this.d = d; this.found = found; this.n = n; }
        protected void compute() {
            File[] list = d.listFiles();
            if (list == null) return;
            if (n.incrementAndGet() % 100 == 0) say("Folders " + n.get() + ", APKs " + found.size(), 0, 0);
            List<Walk> sub = new ArrayList<>();
            for (File f : list) {
                String s = f.getName().toLowerCase(Locale.ROOT);
                if (f.isDirectory()) sub.add(new Walk(f, found, n));
                else if (s.endsWith(".apk") || s.endsWith(".apks") || s.endsWith(".apkm") || s.endsWith(".xapk")) found.add(f);
            }
            invokeAll(sub);
        }
    }

    void scan() {
        if (!Environment.isExternalStorageManager()) { ask(); return; }
        if (busy) return;
        busy = true;
        apks = new ArrayList<>();
        apps = new ArrayList<>();
        refresh();
        progress.setVisibility(View.VISIBLE);
        say("Scanning...", 0, 0);
        new Thread(() -> {
            long start = System.currentTimeMillis();
            Queue<File> found = new ConcurrentLinkedQueue<>();
            ForkJoinPool walkers = new ForkJoinPool(8);
            AtomicInteger dirs = new AtomicInteger(), done = new AtomicInteger();
            for (File v : volumes()) walkers.invoke(new Walk(v, found, dirs));
            walkers.shutdown();
            ExecutorService pool = Executors.newFixedThreadPool(Runtime.getRuntime().availableProcessors());
            List<Apk> result = Collections.synchronizedList(new ArrayList<>());
            for (File f : found) pool.execute(() -> {
                result.add(parse(f));
                say("Reading " + done.incrementAndGet() + "/" + found.size(), done.get(), found.size());
            });
            await(pool);
            Map<Long, List<Apk>> sizes = new HashMap<>();
            for (Apk a : result) sizes.computeIfAbsent(a.size, k -> new ArrayList<>()).add(a);
            say("Comparing identical sizes...", 0, 0);
            ExecutorService hashers = Executors.newFixedThreadPool(4);
            for (List<Apk> g : sizes.values()) if (g.size() > 1) for (Apk a : g) hashers.execute(() -> a.hash = hash(a.f));
            await(hashers);
            PackageManager pm = getPackageManager();
            Map<String, Long> best = new HashMap<>();
            for (Apk a : result) best.merge(a.pkg, a.code, Math::max);
            List<App> found2 = new ArrayList<>();
            Map<String, PackageInfo> inst = new HashMap<>();
            for (PackageInfo p : pm.getInstalledPackages(0)) {
                inst.put(p.packageName, p);
                int fl = p.applicationInfo.flags;
                if ((fl & ApplicationInfo.FLAG_SYSTEM) != 0 && (fl & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0) continue;
                App x = new App();
                x.pi = p;
                x.code = p.getLongVersionCode();
                x.label = p.applicationInfo.loadLabel(pm).toString();
                x.best = best.getOrDefault(p.packageName, -1L);
                found2.add(x);
            }
            found2.sort(Comparator.comparing(x -> x.label.toLowerCase(Locale.ROOT)));
            long secs = (System.currentTimeMillis() - start) / 1000;
            runOnUiThread(() -> {
                apks = result;
                apps = found2;
                installed.clear();
                installed.putAll(inst);
                copies.clear();
                for (Apk a : apks) if (a.hash != null) copies.merge(a.hash, 1, Integer::sum);
                busy = false;
                scanned = true;
                progress.setVisibility(View.GONE);
                refresh();
                status.append("\nScan took " + secs + "s.");
            });
        }).start();
    }

    static void await(ExecutorService e) {
        e.shutdown();
        try { e.awaitTermination(1, TimeUnit.HOURS); } catch (InterruptedException x) { throw new RuntimeException(x); }
    }

    Apk parse(File f) {
        Apk a = new Apk();
        a.f = f;
        a.size = f.length();
        a.label = f.getName();
        String key = f.getPath() + "|" + a.size + "|" + f.lastModified();
        String c = cache.getString(key, null);
        if (c != null) {
            String[] s = c.split("\t", 4);
            a.pkg = s[0]; a.code = Long.parseLong(s[1]); a.ver = s[2]; a.label = s[3];
            return a;
        }
        File tmp = null;
        try {
            String path = f.getPath();
            if (!path.toLowerCase(Locale.ROOT).endsWith(".apk")) {
                tmp = File.createTempFile("base", ".apk", getCacheDir());
                try (ZipFile z = new ZipFile(f)) {
                    ZipEntry best = z.getEntry("base.apk");
                    if (best == null) for (ZipEntry e : Collections.list(z.entries())) {
                        String n = e.getName();
                        if (n.endsWith(".apk") && !n.startsWith("config") && !n.startsWith("split_") && (best == null || e.getSize() > best.getSize())) best = e;
                    }
                    try (InputStream in = z.getInputStream(best)) { Files.copy(in, tmp.toPath(), StandardCopyOption.REPLACE_EXISTING); }
                }
                path = tmp.getPath();
            }
            PackageManager pm = getPackageManager();
            PackageInfo p = pm.getPackageArchiveInfo(path, 0);
            if (p != null) {
                p.applicationInfo.sourceDir = p.applicationInfo.publicSourceDir = path;
                a.pkg = p.packageName;
                a.code = p.getLongVersionCode();
                a.ver = String.valueOf(p.versionName).replace('\t', ' ');
                a.label = p.applicationInfo.loadLabel(pm).toString().replace('\t', ' ');
                cache.edit().putString(key, a.pkg + "\t" + a.code + "\t" + a.ver + "\t" + a.label).apply();
            }
        } catch (Exception ignored) {
        } finally {
            if (tmp != null) tmp.delete();
        }
        return a;
    }

    String hash(File f) {
        String key = "h|" + f.getPath() + "|" + f.length() + "|" + f.lastModified();
        String c = cache.getString(key, null);
        if (c != null) return c;
        try (InputStream in = new FileInputStream(f)) {
            MessageDigest m = MessageDigest.getInstance("SHA-256");
            byte[] b = new byte[1 << 18];
            for (int n; (n = in.read(b)) > 0; ) m.update(b, 0, n);
            String h = Base64.getEncoder().encodeToString(m.digest());
            cache.edit().putString(key, h).apply();
            return h;
        } catch (Exception e) { return null; }
    }

    String group(Apk a) {
        if (mode == 0) return a.pkg.equals("?") ? a.f.getName() : a.pkg;
        String raw = (mode == 1 ? a.label : a.f.getName().replaceAll("\\.[^.]+$", "")).toLowerCase(Locale.ROOT);
        String s = raw.replaceAll("(?<![a-z])(v?\\d+([._-]\\d+)*|modded|mod|clone|copy|premium|pro|vip|arm64|arm|universal)(?![a-z])", "").replaceAll("[^\\p{L}]", "");
        return s.isEmpty() ? raw : s;
    }

    boolean inside(File f) { return f.getPath().startsWith(dir().getPath() + "/"); }

    void refresh() {
        if (adapter == null) return;
        rows.clear();
        shown.clear();
        copies.clear();
        grouped.clear();
        byPkg.clear();
        for (App x : apps) byPkg.put(x.pi.packageName, x);
        String q = search.getText().toString().toLowerCase(Locale.ROOT);
        if (tab == 0) {
            for (Apk a : apks) if (a.hash != null) copies.merge(a.hash, 1, Integer::sum);
            Map<String, Integer> perPkg = new HashMap<>();
            for (Apk a : apks) perPkg.merge(a.pkg, 1, Integer::sum);
            Map<String, List<Apk>> groups = new HashMap<>();
            for (Apk a : apks) {
                boolean in = inside(a.f);
                Integer s = vs(a);
                /* Hide a sole copy already in the folder or a subfolder, unless the installed version is newer. */
                if (perPkg.get(a.pkg) == 1 && in && (s == null || s >= 0)) continue;
                if (filter == 2 && (s == null || s >= 0) || filter == 3 && s != null || filter == 4 && in) continue;
                if (!(a.f.getPath() + " " + a.pkg + " " + a.label + " " + a.ver).toLowerCase(Locale.ROOT).contains(q)) continue;
                groups.computeIfAbsent(group(a), k -> new ArrayList<>()).add(a);
            }
            for (List<Apk> g : groups.values()) g.sort((x, y) -> rank(y, x));
            List<String> keys = new ArrayList<>(groups.keySet());
            keys.sort(Comparator.comparing((String k) -> groups.get(k).get(0).label.toLowerCase(Locale.ROOT)).thenComparing(k -> k));
            for (String k : keys) {
                List<Apk> g = groups.get(k);
                if (filter == 1 && g.size() < 2) continue;
                shown.addAll(g);
                if (g.size() > 1) {
                    rows.add(new Head(k, g.get(0).label, g));
                    grouped.addAll(g);
                } else rows.addAll(g);
            }
        } else {
            for (App x : apps) {
                x.best = -1;
                boolean ok = false;
                for (Apk a : apks) if (a.pkg.equals(x.pi.packageName) && inside(a.f)) {
                    x.best = a.code;
                    ok |= cmp(a.ver, a.code, x.pi.versionName, x.code) >= 0;
                }
                if (!ok && (x.label + " " + x.pi.packageName).toLowerCase(Locale.ROOT).contains(q)) rows.add(x);
                else x.sel = false;
            }
        }
        newest.clear();
        hasOld.clear();
        for (Apk a : apks) if (!a.pkg.equals("?")) newest.merge(a.pkg, a, (x, y) -> rank(x, y) >= 0 ? x : y);
        for (Apk a : apks) if (older(a)) hasOld.add(a.pkg);
        nav.removeAllViews();
        navItem(0, R.drawable.ic_apk, "APK files");
        navItem(1, R.drawable.ic_shield, "Not backed up");
        groupChip.setText("Group: " + MODES[mode]);
        showChip.setText("Show: " + SHOW[filter]);
        groupChip.setVisibility(tab == 0 ? View.VISIBLE : View.GONE);
        showChip.setVisibility(tab == 0 ? View.VISIBLE : View.GONE);
        status.setText(tab == 0 ? shown.size() + " of " + apks.size() + " APKs shown" : rows.size() + " apps need backup");
        summarize();
        adapter.notifyDataSetChanged();
        bottom();
    }

    boolean older(Apk a) {
        Apk n = newest.get(a.pkg);
        return n != null && cmp(a.ver, a.code, n.ver, n.code) < 0;
    }

    String size(long bytes) { return android.text.format.Formatter.formatShortFileSize(this, bytes); }

    void stat(LinearLayout row, String value, String label, int color) {
        if (row.getChildCount() > 0) {
            View line = new View(this);
            line.setBackgroundColor(Ui.LINE);
            row.addView(line, dp(1), dp(32));
        }
        LinearLayout c = box(true);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView v = bold(value, 18, color);
        v.setSingleLine();
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setGravity(Gravity.CENTER);
        c.addView(v);
        TextView l = text(label, 12.5f, Ui.SUB);
        l.setGravity(Gravity.CENTER);
        c.addView(l);
        row.addView(c, new LinearLayout.LayoutParams(0, -2, 1));
    }

    void summarize() {
        summary.removeAllViews();
        LinearLayout card = box(true), stats = box(false), folder = box(false);
        card.setPadding(dp(14), dp(16), dp(14), dp(14));
        card.setBackground(Ui.gradient(this, Ui.alpha(Ui.PRI, 0x2B), Ui.alpha(Ui.SEC, 0x1C), 28));
        long total = 0, waste = 0;
        List<Apk> old = new ArrayList<>();
        for (Apk a : apks) {
            total += a.size;
            if (older(a)) { old.add(a); waste += a.size; }
        }
        stat(stats, String.valueOf(apks.size()), "APK files", Ui.PRI);
        stat(stats, size(total), "Total size", Ui.INK);
        stat(stats, String.valueOf(old.size()), "Old versions", old.isEmpty() ? Ui.INK : Ui.RED);
        card.addView(stats);
        TextView path = text(shortPath(dir()), 14.5f, Ui.INK);
        path.setSingleLine();
        path.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        Ui.drawable(path, R.drawable.ic_folder, Ui.PRI, 18);
        folder.addView(path, new LinearLayout.LayoutParams(0, -2, 1));
        folder.addView(Ui.button(this, 0, "Change", 1, v -> Ui.pickFolder(this, dir(), () -> {
            /* Show what can be moved in. */
            tab = 0;
            filter = 4;
            refresh();
        })));
        card.addView(folder, lp(-1, -2, 0, 0, 14, 0, 0));
        if (!old.isEmpty() && !busy)
            card.addView(Ui.button(this, R.drawable.ic_trash, "Delete old versions (frees " + size(waste) + ")", 3, v -> deleteOld(old)), lp(-1, -2, 0, 0, 8, 0, 0));
        summary.addView(card, lp(-1, -2, 0, 12, 4, 12, 6));
        if (rows.isEmpty() && !busy) {
            TextView e = text(!scanned ? "Allow file access, then tap refresh to scan." : tab == 0 ? "No APKs match. Try another search or filter." : "Every app is backed up.", 14, Ui.SUB);
            e.setGravity(Gravity.CENTER);
            e.setPadding(dp(24), dp(40), dp(24), dp(40));
            summary.addView(e);
        }
    }

    void deleteOld(List<Apk> old) {
        if (busy || old.isEmpty()) return;
        String[] items = new String[old.size()];
        boolean[] on = new boolean[items.length];
        List<Apk> list = new ArrayList<>(old);
        for (int i = 0; i < items.length; i++) {
            Apk a = list.get(i);
            on[i] = true;
            items[i] = a.label + " " + a.ver + " (newer: " + newest.get(a.pkg).ver + "), " + size(a.size) + "\n" + shortPath(a.f);
        }
        new AlertDialog.Builder(this).setTitle("Delete old versions? This can't be undone.")
            .setMultiChoiceItems(items, on, (dlg, i, checked) -> on[i] = checked)
            .setPositiveButton("Delete ticked", (dlg, w) -> {
                List<Job> jobs = new ArrayList<>();
                for (int i = 0; i < on.length; i++) if (on[i]) { Apk a = list.get(i); jobs.add(() -> remove(a)); }
                if (!jobs.isEmpty()) work(jobs);
            })
            .setNegativeButton("Cancel", null).show();
    }

    void bottom() {
        int n = tab == 0 ? picked().size() : pickedApps().size();
        count.setText(n + " selected");
        a1.setText(tab == 0 ? "Move to folder" : "Back up");
        a2.setText(tab == 0 ? "Delete" : "Swap");
        Ui.drawable(a1, tab == 0 ? R.drawable.ic_move : R.drawable.ic_save, Ui.WHITE, 16);
        Ui.drawable(a2, tab == 0 ? R.drawable.ic_trash : R.drawable.ic_swap, Ui.RED, 16);
        actions.setVisibility(n > 0 && !busy ? View.VISIBLE : View.GONE);
        nav.setVisibility(n > 0 && !busy ? View.GONE : View.VISIBLE);
    }

    /* Version name first, version code second. Placeholder codes set by mods are ignored on equal names. */
    static String[] nums(String v) {
        for (String re : new String[]{"\\d+(\\.\\d+)+", "\\d+"}) {
            Matcher m = Pattern.compile(re).matcher(String.valueOf(v));
            if (m.find()) return m.group().split("\\.");
        }
        return new String[0];
    }

    static boolean fake(long c) { return c == 999999999L || c == Integer.MAX_VALUE; }

    static int cmp(String v1, long c1, String v2, long c2) {
        String[] x = nums(v1), y = nums(v2);
        if (x.length > 0 && y.length > 0) {
            for (int i = 0; i < Math.max(x.length, y.length); i++) {
                String p = i < x.length ? x[i].replaceFirst("^0+(?=\\d)", "") : "0";
                String q = i < y.length ? y[i].replaceFirst("^0+(?=\\d)", "") : "0";
                if (!p.equals(q)) return p.length() != q.length() ? Integer.compare(p.length(), q.length()) : Integer.signum(p.compareTo(q));
            }
            if (fake(c1) || fake(c2)) return 0;
        }
        return Long.compare(c1, c2);
    }

    static int rank(Apk x, Apk y) {
        int d = cmp(x.ver, x.code, y.ver, y.code);
        return d != 0 ? d : Long.compare(x.code, y.code);
    }

    /* File versus installed app; null if not installed. */
    Integer vs(Apk a) {
        PackageInfo p = installed.get(a.pkg);
        return p == null ? null : cmp(a.ver, a.code, p.versionName, p.getLongVersionCode());
    }

    /* Subfolder of the selected folder where this app is already sorted. */
    File home(String pkg) {
        Apk best = null;
        if (!pkg.equals("?")) for (Apk a : apks)
            if (a.pkg.equals(pkg) && inside(a.f) && !a.f.getParentFile().equals(dir()) && (best == null || rank(a, best) > 0)) best = a;
        return best == null ? null : best.f.getParentFile();
    }

    Apk current(String pkg) {
        for (Apk a : apks) if (a.pkg.equals(pkg) && inside(a.f) && Integer.valueOf(0).equals(vs(a))) return a;
        return null;
    }

    static String shortPath(File f) {
        return f.getPath().replaceFirst("^/storage/emulated/0", "Phone").replaceFirst("^/storage/[^/]+", "SD card");
    }

    void line(LinearLayout col, int icon, String value) {
        TextView t = text(value, 13.5f, Ui.SUB);
        Ui.drawable(t, icon, Ui.PRI, 17);
        col.addView(t, lp(-1, -2, 0, 0, 6, 0, 0));
    }

    void action(LinearLayout card, int icon, String label, int kind, View.OnClickListener c) {
        card.addView(Ui.button(this, icon, label, kind, c), lp(-1, -2, 0, 0, 8, 0, 0));
    }

    View row(Object o) {
        if (o instanceof Head) return group((Head) o);
        Apk a = o instanceof Apk ? (Apk) o : null;
        App x = a == null ? (App) o : null;
        boolean on = a != null ? a.sel : x.sel, child = a != null && grouped.contains(a), old = a != null && older(a);
        int edge = old ? Ui.alpha(Ui.RED, 0x99) : 0;
        LinearLayout card = box(true), top = box(false), titles = box(true);
        Flow badges = new Flow(this);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.setBackground(cardBg(on, edge, child));
        ImageView icon = new ImageView(this);
        top.addView(icon, dp(52), dp(52));
        TextView name = bold(a == null ? x.label : child ? a.f.getName() : a.label, child ? 14.5f : 17, Ui.INK);
        titles.addView(name);
        String sub = a == null ? x.pi.packageName : child ? "" : a.pkg;
        if (!sub.isEmpty()) titles.addView(text(sub, 13, Ui.SUB));
        top.addView(titles, lp(0, -2, 1, 11, 0, 4, 0));
        CheckBox check = new CheckBox(this);
        check.setChecked(on);
        check.setClickable(false);
        check.setFocusable(false);
        check.setButtonTintList(new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{Ui.PRI, Ui.SUB}));
        check.setScaleX(1.2f);
        check.setScaleY(1.2f);
        top.addView(check);
        card.addView(top);
        if (a != null) {
            LinearLayout strip = box(false);
            stat(strip, Ui.ver(a.ver), "Version", old ? Ui.RED : Ui.PRI);
            stat(strip, size(a.size), "Size", Ui.INK);
            stat(strip, fake(a.code) ? "Faked" : String.valueOf(a.code), "Code", Ui.INK);
            card.addView(strip, lp(-1, -2, 0, 0, 12, 0, 0));
        }
        card.addView(badges, lp(-1, -2, 0, 0, 10, 0, 2));
        if (a != null) {
            Integer s = vs(a);
            PackageInfo inst = installed.get(a.pkg);
            if (old) badges.addView(Ui.badge(this, R.drawable.ic_clock, "Older file", Ui.RED));
            else if (hasOld.contains(a.pkg)) badges.addView(Ui.badge(this, R.drawable.ic_up, "Newest file", Ui.GREEN));
            if (s == null) badges.addView(Ui.badge(this, R.drawable.ic_phone, "Not installed", Ui.GREY));
            else if (s < 0) badges.addView(Ui.badge(this, R.drawable.ic_phone, "Installed " + Ui.ver(inst.versionName), Ui.RED));
            else if (s > 0) badges.addView(Ui.badge(this, R.drawable.ic_phone, "Above installed " + Ui.ver(inst.versionName), Ui.BLUE));
            else badges.addView(Ui.badge(this, R.drawable.ic_check, "Installed", Ui.GREEN));
            if (a.hash != null && copies.getOrDefault(a.hash, 0) > 1) badges.addView(Ui.badge(this, R.drawable.ic_copy, "Identical copy", Ui.PINK));
            line(card, R.drawable.ic_clock, java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(new Date(a.f.lastModified())));
            line(card, R.drawable.ic_folder, shortPath(a.f.getParentFile()));
            if (!child) line(card, R.drawable.ic_save, a.f.getName());
            App app = byPkg.get(a.pkg);
            File home = home(a.pkg);
            if (old) action(card, R.drawable.ic_trash, "Delete this old version", 3, v -> deleteOld(Collections.singletonList(a)));
            if (s != null && s < 0) {
                Apk cur = current(a.pkg);
                if (cur == null && app != null) action(card, R.drawable.ic_save, "Back up installed " + Ui.ver(app.pi.versionName), 1, v -> update(app, a));
                else if (cur != null && !old) action(card, R.drawable.ic_trash, "Delete old copies", 3, v -> cleanup(cur));
            } else if (!old && home != null && !inside(a.f)) action(card, R.drawable.ic_move, "Move to " + shortPath(home), 1, v -> moveTo(a, home));
            boolean has = inst != null;
            icon(icon, has ? a.pkg : a.f.getPath(), a.pkg, has ? null : a.f);
        } else {
            badges.addView(Ui.badge(this, R.drawable.ic_shield, x.best < 0 ? "Not in folder" : "Folder copy is older", Ui.RED));
            line(card, R.drawable.ic_phone, "Installed " + x.pi.versionName + ", code " + x.code);
            File home = home(x.pi.packageName);
            line(card, R.drawable.ic_folder, "Save to " + shortPath(home != null ? home : dir()));
            icon(icon, x.pi.packageName, x.pi.packageName, null);
        }
        card.setOnClickListener(v -> {
            boolean now = !check.isChecked();
            if (a != null) a.sel = now; else x.sel = now;
            check.setChecked(now);
            card.setBackground(cardBg(now, edge, child));
            bottom();
        });
        LinearLayout wrap = box(true);
        wrap.addView(card, child ? lp(-1, -2, 0, 0, 8, 0, 0) : lp(-1, -2, 0, 12, 5, 12, 5));
        return wrap;
    }

    Drawable cardBg(boolean on, int edge, boolean child) {
        GradientDrawable g = Ui.shape(this, child ? Ui.BG : Ui.CARD, child ? 20 : 28, edge);
        if (on) {
            g.setColor(child ? 0xFFF0E7FF : 0xFFE4D9F7);
            g.setStroke(dp(2), Ui.PRI);
        }
        return Ui.ripple(g);
    }

    View group(Head h) {
        boolean shut = closed.contains(h.key);
        List<Apk> old = new ArrayList<>();
        for (Apk a : h.apks) if (older(a)) old.add(a);
        LinearLayout frame = box(true), head = box(false), titles = box(true);
        frame.setPadding(dp(8), dp(8), dp(8), dp(8));
        frame.setBackground(Ui.shape(this, Ui.CARD2, 28, 0));
        head.setPadding(dp(6), dp(4), dp(4), dp(4));
        head.addView(Ui.image(this, shut ? R.drawable.ic_right : R.drawable.ic_down, Ui.PRI), dp(22), dp(22));
        titles.addView(bold(h.title, 17, Ui.INK));
        if (mode == 0) titles.addView(text(h.key, 13, Ui.SUB));
        Apk n = newest.get(h.apks.get(0).pkg);
        titles.addView(text(h.apks.size() + " files" + (mode == 0 && n != null ? ", newest " + Ui.ver(n.ver) : ""), 13.5f, Ui.PRI));
        head.addView(titles, lp(0, -2, 1, 8, 0, 4, 0));
        if (!old.isEmpty()) head.addView(Ui.button(this, R.drawable.ic_trash, "Delete " + old.size() + " old", 3, v -> deleteOld(old)));
        head.setBackground(Ui.ripple(Ui.shape(this, Ui.CARD2, 20, 0)));
        head.setOnClickListener(v -> { if (!closed.remove(h.key)) closed.add(h.key); refresh(); });
        frame.addView(head);
        if (!shut) for (Apk k : h.apks) frame.addView(row(k));
        LinearLayout outer = box(true);
        outer.addView(frame, lp(-1, -2, 0, 12, 5, 12, 5));
        return outer;
    }

    void update(App app, Apk old) {
        if (busy) return;
        File home = home(app.pi.packageName);
        List<File> to = new ArrayList<>();
        List<String> items = new ArrayList<>();
        for (File f : new File[]{home, dir(), old.f.getParentFile()}) {
            if (f == null || to.contains(f)) continue;
            to.add(f);
            items.add((f.equals(home) ? "Its category folder" : f.equals(dir()) ? "Selected folder" : "Next to old file") + "\n" + shortPath(f));
        }
        new AlertDialog.Builder(this).setTitle("Back up " + app.label + " " + app.pi.versionName)
            .setItems(items.toArray(new String[0]), (dlg, w) -> backupTo(app, to.get(w)))
            .setNegativeButton("Cancel", null).show();
    }

    void backupTo(App app, File d) {
        for (Apk a : apks) if (a.pkg.equals(app.pi.packageName) && d.equals(a.f.getParentFile()) && Integer.valueOf(0).equals(vs(a))) {
            cleanup(a);
            return;
        }
        work(Collections.<Job>singletonList(() -> {
            Apk n = parse(save(app, d));
            runOnUiThread(() -> { apks.add(n); cleanup(n); });
        }));
    }

    void shift(Apk a, File d) throws IOException {
        Files.createDirectories(d.toPath());
        File from = a.f, to = free(d, from.getName());
        Files.move(from.toPath(), to.toPath());
        to.setLastModified(System.currentTimeMillis());
        seen(from, to);
        runOnUiThread(() -> { a.f = to; a.sel = false; });
    }

    void moveTo(Apk a, File d) {
        if (busy) return;
        confirm("Move file?", "To " + shortPath(d), () -> work(Collections.<Job>singletonList(() -> {
            shift(a, d);
            runOnUiThread(() -> cleanup(a));
        })));
    }

    /* Offers to delete the other files of the same package. Older ones start ticked. */
    void cleanup(Apk keep) { cleanup(Collections.singletonList(keep)); }

    void cleanup(List<Apk> keeps) {
        List<Apk> others = new ArrayList<>(), best = new ArrayList<>();
        for (Apk a : apks) {
            if (a.pkg.equals("?") || keeps.contains(a)) continue;
            Apk keep = null;
            for (Apk k : keeps) if (k.pkg.equals(a.pkg) && (keep == null || rank(k, keep) > 0)) keep = k;
            if (keep != null) { others.add(a); best.add(keep); }
        }
        if (others.isEmpty()) return;
        String[] items = new String[others.size()];
        boolean[] on = new boolean[items.length];
        for (int i = 0; i < items.length; i++) {
            Apk a = others.get(i), keep = best.get(i);
            int c = cmp(a.ver, a.code, keep.ver, keep.code);
            on[i] = c < 0 || c == 0 && a.size == keep.size;
            items[i] = a.label + " " + a.ver + ", " + android.text.format.Formatter.formatShortFileSize(this, a.size) + "\n" + shortPath(a.f);
        }
        new AlertDialog.Builder(this).setTitle("Permanently delete other copies?")
            .setMultiChoiceItems(items, on, (dlg, i, checked) -> on[i] = checked)
            .setPositiveButton("Delete ticked", (dlg, w) -> {
                List<Job> jobs = new ArrayList<>();
                for (int i = 0; i < on.length; i++) if (on[i]) { Apk a = others.get(i); jobs.add(() -> remove(a)); }
                if (!jobs.isEmpty()) work(jobs);
            })
            .setNegativeButton("Keep all", null).show();
    }

    void icon(ImageView v, String key, String pkg, File f) {
        v.setTag(key);
        Drawable d = icons.get(key);
        if (d != null) { v.setImageDrawable(d); return; }
        v.setImageResource(android.R.drawable.sym_def_app_icon);
        iconPool.execute(() -> {
            try {
                PackageManager pm = getPackageManager();
                Drawable r;
                if (f != null && f.getName().endsWith(".apk")) {
                    ApplicationInfo ai = pm.getPackageArchiveInfo(f.getPath(), 0).applicationInfo;
                    ai.sourceDir = ai.publicSourceDir = f.getPath();
                    r = ai.loadIcon(pm);
                } else r = pm.getApplicationIcon(pkg);
                runOnUiThread(() -> { icons.put(key, r); if (key.equals(v.getTag())) v.setImageDrawable(r); });
            } catch (Exception ignored) {}
        });
    }

    void selectAll() {
        boolean on = tab == 0 ? picked().size() < shown.size() : pickedApps().size() < rows.size();
        if (tab == 0) for (Apk a : shown) a.sel = on;
        else for (Object o : rows) ((App) o).sel = on;
        refresh();
    }

    /* Ticks only older versions and byte-identical extras, per package. Folder copies are kept first. */
    void autoSelect() {
        if (tab != 0) { show(0); }
        Map<String, Apk> max = new HashMap<>();
        for (Apk a : apks) max.merge(a.pkg, a, (x, y) -> rank(x, y) >= 0 ? x : y);
        Set<String> seen = new HashSet<>();
        List<Apk> sorted = new ArrayList<>(apks);
        sorted.sort((x, y) -> inside(x.f) != inside(y.f) ? (inside(x.f) ? -1 : 1) : Long.compare(y.f.lastModified(), x.f.lastModified()));
        for (Apk a : sorted) {
            boolean extra = a.hash != null && !seen.add(a.hash);
            a.sel = !a.pkg.equals("?") && (cmp(a.ver, a.code, max.get(a.pkg).ver, max.get(a.pkg).code) < 0 || extra);
        }
        refresh();
    }

    List<Apk> picked() {
        List<Apk> r = new ArrayList<>();
        for (Apk a : shown) if (a.sel) r.add(a);
        return r;
    }

    List<App> pickedApps() {
        List<App> r = new ArrayList<>();
        for (Object o : rows) if (o instanceof App && ((App) o).sel) r.add((App) o);
        return r;
    }

    void confirm(String title, String message, Runnable yes) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(message)
            .setPositiveButton("OK", (d, w) -> yes.run()).setNegativeButton("Cancel", null).show();
    }

    interface Job { void run() throws Exception; }

    /* Jobs update the list in place, so no rescan is needed. */
    void work(List<Job> jobs) { work(jobs, null); }

    void work(List<Job> jobs, Runnable then) {
        busy = true;
        progress.setVisibility(View.VISIBLE);
        bottom();
        new Thread(() -> {
            int fail = 0, n = 0;
            for (Job j : jobs) {
                say("Working " + (n + 1) + "/" + jobs.size(), ++n, jobs.size());
                try { j.run(); } catch (Exception e) { fail++; }
            }
            String msg = (jobs.size() - fail) + " done, " + fail + " failed";
            runOnUiThread(() -> {
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                busy = false;
                progress.setVisibility(View.GONE);
                for (App x : apps) x.sel = false;
                refresh();
                if (then != null) then.run();
            });
        }).start();
    }

    static String names(List<File> files) {
        StringBuilder s = new StringBuilder();
        for (File f : files) s.append(f.getPath()).append("\n\n");
        return s.toString();
    }

    void seen(File... files) {
        for (File f : files) MediaScannerConnection.scanFile(this, new String[]{f.getPath()}, null, null);
    }

    void remove(Apk a) throws IOException {
        Files.delete(a.f.toPath());
        seen(a.f);
        runOnUiThread(() -> apks.remove(a));
    }

    void delete() {
        List<File> files = new ArrayList<>();
        List<Job> jobs = new ArrayList<>();
        for (Apk a : picked()) { files.add(a.f); jobs.add(() -> remove(a)); }
        if (busy || jobs.isEmpty()) return;
        confirm("Permanently delete " + jobs.size() + " files?", names(files), () -> work(jobs));
    }

    File dir() { return new File(prefs.getString("dir", Environment.getExternalStorageDirectory() + "/ApkKeeper")); }

    static File free(File d, String name) {
        File f = new File(d, name);
        for (int i = 1; f.exists(); i++) f = new File(d, name.replaceAll("(\\.[^.]+)$", "_" + i + "$1"));
        return f;
    }

    void move() {
        File d = dir();
        List<Job> jobs = new ArrayList<>();
        List<Apk> moving = new ArrayList<>();
        for (Apk a : picked()) if (!inside(a.f)) { moving.add(a); jobs.add(() -> shift(a, d)); }
        if (busy) return;
        if (jobs.isEmpty()) { Toast.makeText(this, "Already in the folder", Toast.LENGTH_SHORT).show(); return; }
        confirm("Move " + jobs.size() + " files?", "To " + d, () -> work(jobs, () -> {
            moving.removeIf(a -> !inside(a.f));
            cleanup(moving);
        }));
    }

    File save(App x, File d) throws IOException {
        ApplicationInfo ai = x.pi.applicationInfo;
        String[] splits = ai.splitSourceDirs;
        String name = (x.label + "_" + x.pi.versionName).replaceAll("[\\\\/:*?\"<>|]", "-");
        Files.createDirectories(d.toPath());
        File out = free(d, name + (splits == null ? ".apk" : ".apks"));
        File part = new File(out.getPath() + ".part");
        if (splits == null) Files.copy(new File(ai.sourceDir).toPath(), part.toPath(), StandardCopyOption.REPLACE_EXISTING);
        else try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(part))) {
            z.setLevel(0);
            List<String> all = new ArrayList<>(Arrays.asList(splits));
            all.add(0, ai.sourceDir);
            for (String s : all) {
                z.putNextEntry(new ZipEntry(new File(s).getName()));
                Files.copy(new File(s).toPath(), z);
                z.closeEntry();
            }
        }
        if (!part.renameTo(out)) throw new IOException("rename failed");
        seen(out);
        return out;
    }

    void backup(boolean swap) {
        File d = dir();
        List<Job> jobs = new ArrayList<>();
        List<File> old = new ArrayList<>();
        for (App x : pickedApps()) {
            List<Apk> mine = new ArrayList<>();
            if (swap) for (Apk a : apks) if (a.pkg.equals(x.pi.packageName) && cmp(a.ver, a.code, x.pi.versionName, x.code) < 0) { mine.add(a); old.add(a.f); }
            File h = home(x.pi.packageName), to = h != null ? h : d;
            jobs.add(() -> {
                Apk n = parse(save(x, to));
                runOnUiThread(() -> apks.add(n));
                for (Apk a : mine) remove(a);
            });
        }
        if (busy || jobs.isEmpty()) return;
        String msg = "Save to " + d + "\n(apps already in a subfolder are saved there)" + (old.isEmpty() ? "" : "\n\nThese older files will be permanently deleted:\n\n" + names(old));
        confirm((swap ? "Swap " : "Back up ") + jobs.size() + " apps?", msg, () -> work(jobs));
    }
}
