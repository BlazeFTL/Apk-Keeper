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
    static class Apk { File f; String pkg = "?", ver = "?", label, hash; long code, size, date; boolean sel; }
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
    TextView status, count, a1, a2;
    EditText search;
    Progress progress;
    String look = "";
    LinearLayout actions;
    BaseAdapter adapter;
    int tab, mode, filter;
    boolean busy, scanned, asked, picking;
    final String[] MODES = {"Package", "App name", "File name"};
    final String[] SHOW = {"All", "Duplicates", "Older than installed", "Not installed", "Outside folder"};

    /* {card background, text color}: green, blue, red, purple, peach */
    static final int[][] TONE = {{0xFFDDF2E0, 0xFF0F5C26}, {0xFFDCE7FB, 0xFF0D3C8C}, {0xFFFCE0DE, 0xFF8C1D18}, {0xFFEBDDF8, 0xFF4A148C}, {0xFFF8E2D0, 0xFF7A3408}};
    static final int HEAD = 0xFFE6DCF8;
    static final int DEL = 0xFFB3261E, BACKUP = 0xFF1D4ED8, MOVE = 0xFF0F766E;
    final Map<Object, Integer> paint = new IdentityHashMap<>();
    final Set<Object> ends = new HashSet<>();
    final Map<Object, View> views = new IdentityHashMap<>();
    ListView listView;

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

    static final int PAGE = 0xFFF6F5FA;

    void tool(LinearLayout bar, int icon, View.OnClickListener c) {
        ImageView v = Ui.iconButton(this, icon, c);
        v.setBackground(Ui.ripple(Ui.shape(this, 0, 22, 0)));
        bar.addView(v, dp(44), dp(44));
    }

    void options() {
        Sheet s = new Sheet(this, R.drawable.ic_filter, "Options");
        if (tab == 0) {
            s.item(0, R.drawable.ic_layers, "Group by", MODES[mode], () -> menu("Group by", R.drawable.ic_layers, MODES, mode, i -> { mode = i; refresh(); }));
            s.item(0, R.drawable.ic_filter, "Show", SHOW[filter], () -> menu("Show", R.drawable.ic_filter, SHOW, filter, i -> { filter = i; refresh(); }));
        }
        s.item(0, R.drawable.ic_selectall, "Select all", null, this::selectAll);
        s.item(0, R.drawable.ic_auto, "Auto-select old", null, this::autoSelect);
        s.item(0, R.drawable.ic_collapse, "Collapse or expand groups", null, () -> {
            if (closed.isEmpty()) { for (Object o : rows) if (o instanceof Head) closed.add(((Head) o).key); } else closed.clear();
            refresh();
        });
        s.item(0, R.drawable.ic_folder, "Backup folder", shortPath(dir()), () -> Ui.pickFolder(this, dir(), () -> {
            tab = 0;
            filter = 4;
            refresh();
        }));
        s.button("Close", Sheet.PLAIN, null).open();
    }

    void menu(String title, int icon, String[] items, int now, IntConsumer pick) {
        Sheet s = new Sheet(this, icon, title);
        for (int i = 0; i < items.length; i++) {
            int k = i;
            s.choice(i, items[i], i == now, () -> pick.accept(k));
        }
        s.button("Cancel", Sheet.PLAIN, null).open();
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

        getWindow().setStatusBarColor(PAGE);
        root.setBackgroundColor(PAGE);
        LinearLayout bar = box(false);
        bar.setPadding(dp(20), dp(8), dp(8), dp(4));
        bar.addView(bold("APK Keeper", 21, Ui.INK), lp(0, -2, 1, 0, 0, 0, 0));
        search = new EditText(this);
        tool(bar, R.drawable.ic_search, v -> {
            boolean open = search.getVisibility() != View.VISIBLE;
            search.setVisibility(open ? View.VISIBLE : View.GONE);
            if (open) {
                search.requestFocus();
                getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(search, 0);
            } else search.setText("");
        });
        tool(bar, R.drawable.ic_filter, v -> options());
        tool(bar, R.drawable.ic_refresh, v -> scan());
        tool(bar, R.drawable.ic_settings, v -> startActivity(new Intent(this, SettingsActivity.class)));
        root.addView(bar);
        search.setHint("Name, package, version, path");
        search.setTextSize(15);
        search.setTextColor(Ui.INK);
        search.setHintTextColor(Ui.SUB);
        search.setSingleLine();
        search.setText(query);
        search.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
        search.setBackground(Ui.shape(this, Ui.WHITE, 24, 0));
        search.setPadding(dp(18), dp(12), dp(18), dp(12));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int d) {}
            public void onTextChanged(CharSequence s, int a, int c, int d) {}
            public void afterTextChanged(Editable e) { query = e.toString(); refresh(); }
        });
        root.addView(search, lp(-1, -2, 0, 12, 4, 12, 4));

        progress = new Progress(this);
        progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        root.addView(progress, -1, -2);
        status = text("", 13, Ui.SUB);
        status.setPadding(dp(18), dp(6), dp(18), dp(2));
        root.addView(status);

        ListView list = listView = new ListView(this);
        views.clear();
        list.setDivider(null);
        list.setSelector(new ColorDrawable(0));
        list.setPadding(0, 0, 0, dp(prefs.getInt("barh", 66) + 30));
        list.setClipToPadding(false);
        summary = box(true);
        list.addHeaderView(summary, null, false);
        adapter = new BaseAdapter() {
            public int getCount() { return rows.size(); }
            public Object getItem(int i) { return rows.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View old, ViewGroup parent) { return views.computeIfAbsent(rows.get(i), o -> row(o)); }
            /* Rows are cached above, so ListView must not recycle them. */
            @Override public int getItemViewType(int i) { return IGNORE_ITEM_VIEW_TYPE; }
        };
        list.setAdapter(adapter);
        FrameLayout body = new FrameLayout(this);
        body.addView(list, -1, -1);
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));

        actions = box(false);
        actions.setPadding(dp(6), dp(10), dp(10), dp(10));
        actions.addView(Ui.iconButton(this, R.drawable.ic_close, v -> clearSelection()), dp(40), dp(40));
        actions.addView(count = bold("", 14, Ui.INK), lp(-2, -2, 0, 4, 0, 4, 0));
        a1 = Ui.button(this, 0, "", 0, v -> { if (tab == 0) move(); else backup(false); });
        a2 = Ui.button(this, 0, "", 3, v -> { if (tab == 0) delete(); else backup(true); });
        a1.setPadding(dp(8), dp(9), dp(8), dp(9));
        a2.setPadding(dp(8), dp(9), dp(8), dp(9));
        actions.addView(a1, lp(0, -1, 1, 4, 0, 4, 0));
        actions.addView(a2, lp(0, -1, 1, 4, 0, 0, 0));
        a1.setBackground(Ui.ripple(Ui.shape(this, Ui.PRI, 26, 0)));
        actions.setVisibility(View.GONE);
        dock(body, actions, false);

        nav = box(false);
        nav.setPadding(dp(5), dp(5), dp(5), dp(5));
        dock(body, nav, true);
        setContentView(root);
        refresh();
    }

    void dock(FrameLayout body, LinearLayout bar, boolean sized) {
        boolean floating = prefs.getInt("bar", 0) == 1;
        int screen = getResources().getDisplayMetrics().widthPixels;
        int width = !floating ? -1 : sized ? screen * prefs.getInt("barw", 80) / 100 : screen - dp(20);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(width, sized ? dp(prefs.getInt("barh", 66)) : -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        if (floating) p.bottomMargin = dp(12);
        bar.setBackground(Ui.shape(this, floating ? Ui.WHITE : Ui.BG, floating ? 44 : 0, floating ? 0x1F000000 : 0));
        bar.setElevation(dp(floating ? 10 : 6));
        body.addView(bar, p);
    }

    String look() {
        StringBuilder s = new StringBuilder();
        for (String k : new String[]{"theme", "bar", "barw", "barh", "pstyle", "pcolor", "pthick", "pspeed"}) s.append(prefs.getInt(k, -1)).append(',');
        return s.toString();
    }

    void navItem(int t, int icon, String label) {
        int color = tab == t ? Ui.PRI : Ui.SUB;
        LinearLayout item = box(true);
        item.setGravity(Gravity.CENTER);
        item.addView(Ui.image(this, icon, color), dp(22), dp(22));
        item.addView(bold(label, 12.5f, color), -2, -2);
        /* A radius larger than half the height draws a full pill. */
        Drawable pill = tab == t ? Ui.shape(this, Ui.alpha(Ui.PRI, 0x24), 44, Ui.alpha(Ui.PRI, 0x59)) : null;
        item.setBackground(new RippleDrawable(ColorStateList.valueOf(Ui.alpha(Ui.PRI, 0x30)), pill, Ui.shape(this, Ui.WHITE, 44, 0)));
        item.setOnClickListener(v -> show(t));
        nav.addView(item, new LinearLayout.LayoutParams(0, -1, 1));
    }

    void clearSelection() {
        for (Apk a : apks) a.sel = false;
        for (App x : apps) x.sel = false;
        refresh();
    }

    @Override protected void onResume() {
        super.onResume();
        /* First launch only. Kept outside backups, so a reinstall shows it again. */
        try {
            if (new File(getNoBackupFilesDir(), "intro").createNewFile()) {
                prefs.edit().putBoolean("pick", true).apply();
                startActivity(new Intent(this, SettingsActivity.class).putExtra("welcome", true));
                return;
            }
        } catch (IOException ignored) {}
        if (!look.equals(look())) {
            look = look();
            theme = Ui.load(this);
            setTheme(Ui.STYLES[theme]);
            buildUi();
        } else refresh();
        if (!Environment.isExternalStorageManager()) {
            status.setVisibility(View.VISIBLE);
            status.setText("Allow \"All files access\", or tap Rescan to ask again.");
            if (!asked) ask();
        } else {
            if (!scanned) scan();
            if (prefs.getBoolean("pick", false)) firstFolder();
        }
    }

    void firstFolder() {
        if (picking) return;
        picking = true;
        new FolderPicker(this, dir(), true, () -> {
            picking = false;
            prefs.edit().remove("pick").apply();
            refresh();
        }).show();
    }

    void ask() {
        asked = true;
        startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName())));
    }

    void show(int t) {
        if (tab == t) return;
        tab = t;
        refresh();
        listView.setSelection(0);
    }

    List<File> volumes() { return Ui.volumes(this); }

    void say(String s, int done, int max) {
        runOnUiThread(() -> {
            status.setVisibility(View.VISIBLE);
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
        a.date = f.lastModified();
        a.label = f.getName();
        String key = f.getPath() + "|" + a.size + "|" + a.date;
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
        views.clear();
        shown.clear();
        copies.clear();
        grouped.clear();
        ends.clear();
        paint.clear();
        byPkg.clear();
        for (App x : apps) byPkg.put(x.pi.packageName, x);
        String q = search.getText().toString().toLowerCase(Locale.ROOT);
        newest.clear();
        hasOld.clear();
        Map<String, Apk> top = new HashMap<>();
        for (Apk a : apks) if (!a.pkg.equals("?")) top.merge(a.pkg, a, (x, y) -> rank(x, y) >= 0 ? x : y);
        for (Apk a : apks) {
            Apk t = top.get(a.pkg);
            if (t != null && cmp(a.ver, a.code, t.ver, t.code) == 0)
                newest.merge(a.pkg, a, (x, y) -> x.date != y.date ? (x.date > y.date ? x : y) : inside(y.f) && !inside(x.f) ? y : x);
        }
        for (Apk a : apks) if (older(a)) hasOld.add(a.pkg);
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
            Map<String, Integer> tier = new HashMap<>();
            for (Map.Entry<String, List<Apk>> e : groups.entrySet()) {
                int t = e.getValue().size() > 1 ? 1 : 2;
                for (Apk a : e.getValue()) if (older(a) || a.hash != null && copies.getOrDefault(a.hash, 0) > 1) t = 0;
                tier.put(e.getKey(), t);
            }
            keys.sort(Comparator.comparing((String k) -> tier.get(k))
                .thenComparing(k -> groups.get(k).get(0).label.toLowerCase(Locale.ROOT)).thenComparing(k -> k));
            int n = 0;
            for (String k : keys) {
                List<Apk> g = groups.get(k);
                if (filter == 1 && g.size() < 2) continue;
                shown.addAll(g);
                for (Apk a : g) paint.put(a, n);
                if (g.size() > 1) {
                    Head h = new Head(k, g.get(0).label, g);
                    paint.put(h, n);
                    rows.add(h);
                    grouped.addAll(g);
                    if (!closed.contains(k)) {
                        rows.addAll(g);
                        ends.add(g.get(g.size() - 1));
                    }
                } else rows.addAll(g);
                n++;
            }
        } else {
            Map<String, List<Apk>> saved = new HashMap<>();
            for (Apk a : apks) if (inside(a.f)) saved.computeIfAbsent(a.pkg, k -> new ArrayList<>()).add(a);
            for (App x : apps) {
                x.best = -1;
                boolean ok = false;
                for (Apk a : saved.getOrDefault(x.pi.packageName, Collections.<Apk>emptyList())) {
                    x.best = a.code;
                    ok |= cmp(a.ver, a.code, x.pi.versionName, x.code) >= 0;
                }
                if (!ok && (x.label + " " + x.pi.packageName).toLowerCase(Locale.ROOT).contains(q)) {
                    paint.put(x, rows.size());
                    rows.add(x);
                } else x.sel = false;
            }
        }
        nav.removeAllViews();
        navItem(0, R.drawable.ic_apk, "APK files");
        navItem(1, R.drawable.ic_shield, "Not backed up");
        status.setVisibility(View.GONE);
        summarize();
        adapter.notifyDataSetChanged();
        bottom();
    }

    boolean older(Apk a) {
        Apk n = newest.get(a.pkg);
        if (n == null) return false;
        int c = cmp(a.ver, a.code, n.ver, n.code);
        return c < 0 || c == 0 && a.date < n.date;
    }

    static String when(long t) {
        return java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(new Date(t));
    }

    String size(long bytes) { return android.text.format.Formatter.formatShortFileSize(this, bytes); }

    /* Solid button in a card's text color. */
    TextView solid(int icon, String label, int color, View.OnClickListener c) {
        TextView t = Ui.button(this, icon, label, 0, c);
        t.setBackground(Ui.ripple(Ui.shape(this, color, 26, 0)));
        return t;
    }

    void summarize() {
        summary.removeAllViews();
        long total = 0, waste = 0;
        List<Apk> old = new ArrayList<>();
        for (Apk a : apks) {
            total += a.size;
            if (older(a)) { old.add(a); waste += a.size; }
        }
        LinearLayout card = box(true);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(Ui.shape(this, Ui.light(Ui.light(Ui.PRI)), 24, 0));
        card.addView(bold(apks.size() + " APKs · " + size(total), 20, Ui.INK));
        card.addView(text(tab == 1 ? rows.size() + " apps need backup" : shown.size() + " shown" + (filter == 0 ? "" : " · " + SHOW[filter]), 13, Ui.SUB));
        if (tab == 0 && !old.isEmpty() && !busy) card.addView(Ui.button(this, R.drawable.ic_trash,
            "Delete all old APKs (" + old.size() + (old.size() == 1 ? " file, " : " files, ") + size(waste) + ")", 3, v -> deleteOld(old)), lp(-1, -2, 0, 0, 10, 0, 0));
        summary.addView(card, lp(-1, -2, 0, 12, 6, 12, 2));
        if (rows.isEmpty() && !busy) {
            TextView e = text(!scanned ? "Allow file access, then tap refresh to scan." : tab == 0 ? "No APKs match. Try another search or filter." : "Every app is backed up.", 14, Ui.SUB);
            e.setGravity(Gravity.CENTER);
            e.setPadding(dp(24), dp(40), dp(24), dp(40));
            summary.addView(e);
        }
    }

    String about(Apk a) {
        return version(a.ver, a.code) + "\nSize: " + size(a.size) + "    Date: " + when(a.date) + "\n" + a.f.getParent();
    }

    void deleteOld(List<Apk> old) {
        if (busy || old.isEmpty()) return;
        List<Apk> list = new ArrayList<>(old);
        list.sort(Comparator.comparing((Apk a) -> a.label.toLowerCase(Locale.ROOT)).thenComparing(a -> a.pkg).thenComparing((x, y) -> rank(y, x)));
        boolean[] on = new boolean[list.size()];
        Sheet s = new Sheet(this, R.drawable.ic_trash, list.size() == 1 ? "Delete old APK?" : "Delete " + list.size() + " old APKs?")
            .message("Untick any file you want to keep. Deleted files can't be restored.");
        Map<String, Integer> tones = new HashMap<>();
        for (int i = 0; i < on.length; i++) {
            Apk a = list.get(i), n = newest.get(a.pkg);
            on[i] = true;
            String why = cmp(a.ver, a.code, n.ver, n.code) < 0 ? "Newer: " + Ui.ver(n.ver) : "Same version, newer file exists";
            s.check(tones.computeIfAbsent(a.pkg, k -> tones.size()), a.f.getName(), about(a) + "\n" + why, on, i);
        }
        s.button("Cancel", Sheet.PLAIN, null).button("Delete", Sheet.DANGER, () -> {
            List<Job> jobs = new ArrayList<>();
            for (int i = 0; i < on.length; i++) if (on[i]) { Apk a = list.get(i); jobs.add(() -> remove(a)); }
            if (!jobs.isEmpty()) work(jobs);
        });
        TextView go = s.lastButton();
        s.ticked = () -> {
            int n = 0;
            long bytes = 0;
            for (int i = 0; i < on.length; i++) if (on[i]) { n++; bytes += list.get(i).size; }
            go.setText("Delete " + n + " (" + size(bytes) + ")");
            go.setEnabled(n > 0);
            go.setAlpha(n > 0 ? 1 : .4f);
        };
        s.ticked.run();
        s.open();
    }

    void bottom() {
        int n = tab == 0 ? picked().size() : pickedApps().size();
        count.setText(n + " selected");
        Ui.label(a1, tab == 0 ? R.drawable.ic_move : R.drawable.ic_save, tab == 0 ? "Move to folder" : "Back up", Ui.WHITE);
        Ui.label(a2, tab == 0 ? R.drawable.ic_trash : R.drawable.ic_swap, tab == 0 ? "Delete" : "Swap", Ui.RED);
        actions.setVisibility(n > 0 && !busy ? View.VISIBLE : View.GONE);
        nav.setVisibility(n > 0 && !busy ? View.GONE : View.VISIBLE);
    }

    /* Version name first, version code second. Placeholder codes set by mods are ignored on equal names. */
    static final Pattern DOTTED = Pattern.compile("\\d+(\\.\\d+)+"), PLAIN = Pattern.compile("\\d+"),
        HASH = Pattern.compile("(?<![0-9A-Za-z])[vV]?(?=[0-9a-f]*[a-f])(?=[0-9a-f]*[0-9])[0-9a-f]{6,40}(?![0-9A-Za-z])");
    static final Map<String, String[]> NUMS = new ConcurrentHashMap<>();

    static String[] nums(String v) {
        return NUMS.computeIfAbsent(String.valueOf(v), s -> {
            Matcher m = DOTTED.matcher(s);
            if (!m.find() && (HASH.matcher(s).find() || !(m = PLAIN.matcher(s)).find())) return new String[0];
            String[] p = m.group().split("\\.");
            for (int i = 0; i < p.length; i++) p[i] = p[i].replaceFirst("^0+(?=\\d)", "");
            return p;
        });
    }

    static boolean fake(long c) { return c == 999999999L || c == Integer.MAX_VALUE; }

    static int cmp(String v1, long c1, String v2, long c2) {
        String[] x = nums(v1), y = nums(v2);
        if (x.length > 0 && y.length > 0) {
            for (int i = 0; i < Math.max(x.length, y.length); i++) {
                String p = i < x.length ? x[i] : "0";
                String q = i < y.length ? y[i] : "0";
                if (!p.equals(q)) return p.length() != q.length() ? Integer.compare(p.length(), q.length()) : Integer.signum(p.compareTo(q));
            }
            if (fake(c1) || fake(c2)) return 0;
        }
        return Long.compare(c1, c2);
    }

    static int rank(Apk x, Apk y) {
        int d = cmp(x.ver, x.code, y.ver, y.code);
        if (d != 0) return d;
        return x.code != y.code ? Long.compare(x.code, y.code) : Long.compare(x.date, y.date);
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
        return f.getPath();
    }

    /* One line; scrolls sideways when the path does not fit. */
    void marquee(TextView t) {
        t.setSingleLine();
        t.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        t.setMarqueeRepeatLimit(-1);
        t.setSelected(true);
    }

    Drawable seg(int color, boolean top, boolean bottom) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        float t = dp(top ? 22 : 5), b = dp(bottom ? 22 : 5);
        g.setCornerRadii(new float[]{t, t, t, t, b, b, b, b});
        return Ui.ripple(g);
    }

    /* One slice of the box around a group. The slices of its rows join into one outline. */
    Drawable frame(boolean top, boolean bottom) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        return new Drawable() {
            @Override public void draw(Canvas c) {
                Rect b = getBounds();
                float r = dp(28), w = dp(2), side = dp(6) + w / 2;
                RectF f = new RectF(side, top ? dp(8) + w / 2 : -2 * r, b.width() - side, bottom ? b.height() - w / 2 : b.height() + 2 * r);
                c.save();
                c.clipRect(b);
                p.setStyle(Paint.Style.FILL);
                p.setColor(Ui.alpha(Ui.PRI, 0x14));
                c.drawRoundRect(f, r, r, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(w);
                p.setColor(Ui.alpha(Ui.PRI, 0x80));
                c.drawRoundRect(f, r, r, p);
                c.restore();
            }
            @Override public void setAlpha(int a) {}
            @Override public void setColorFilter(ColorFilter cf) {}
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    TextView soft(int icon, String label, int color, View.OnClickListener c) {
        TextView t = Ui.button(this, 0, label, 2, c);
        t.setMinHeight(dp(38));
        t.setTextColor(color);
        t.setBackground(Ui.ripple(Ui.shape(this, Ui.alpha(color, 0x18), 20, 0)));
        Ui.drawable(t, icon, color, 16);
        return t;
    }

    void tag(Flow f, String label, int color) {
        TextView t = bold(label, 12, color);
        t.setPadding(dp(9), dp(3), dp(9), dp(3));
        t.setBackground(Ui.shape(this, Ui.alpha(color, 0x18), 8, 0));
        f.addView(t);
    }

    void line(LinearLayout col, String s) {
        TextView t = text(s, 13, Ui.SUB);
        marquee(t);
        col.addView(t, lp(-1, -2, 0, 0, 3, 0, 0));
    }

    static String version(String v, long code) {
        return "Version: " + Ui.ver(v) + " (" + (fake(code) ? "faked" : String.valueOf(code)) + ")";
    }

    /* Labelled values with a gap between them; a field that does not fit moves down whole. */
    void facts(LinearLayout col, String... fields) {
        Flow f = new Flow(this);
        f.gapX = 14;
        f.gapY = 1;
        for (String s : fields) f.addView(text(s, 13, Ui.SUB));
        col.addView(f, lp(-1, -2, 0, 0, 3, 0, 0));
    }

    void action(LinearLayout card, int icon, String label, int color, View.OnClickListener c) {
        LinearLayout.LayoutParams p = lp(-2, -2, 0, 0, 8, 0, 0);
        p.gravity = Gravity.END;
        card.addView(soft(icon, label, color, c), p);
    }

    View row(Object o) {
        if (o instanceof Head) return header((Head) o);
        Apk a = o instanceof Apk ? (Apk) o : null;
        App x = a == null ? (App) o : null;
        boolean on = a != null ? a.sel : x.sel, child = a != null && grouped.contains(a), old = a != null && older(a);
        Integer s = a == null ? null : vs(a);
        boolean last = !child || ends.contains(a);
        LinearLayout card = box(true), top = box(false), titles = box(true);
        Flow badges = new Flow(this);
        card.setPadding(dp(14), dp(12), dp(12), dp(12));
        ImageView icon = new ImageView(this);
        top.addView(icon, dp(42), dp(42));
        titles.addView(bold(a == null ? x.label : child ? a.f.getName() : a.label, child ? 14 : 16, Ui.INK));
        if (!child) titles.addView(text(a == null ? x.pi.packageName : a.pkg, 12.5f, Ui.SUB));
        top.addView(titles, lp(0, -2, 1, 12, 0, 4, 0));
        CheckBox check = new CheckBox(this);
        check.setChecked(on);
        check.setClickable(false);
        check.setFocusable(false);
        check.setButtonTintList(ColorStateList.valueOf(Ui.PRI));
        top.addView(check);
        card.addView(top);
        card.addView(badges, lp(-1, -2, 0, 0, 8, 0, 2));
        if (a != null) {
            PackageInfo inst = installed.get(a.pkg);
            if (a.pkg.equals("?")) tag(badges, "Cannot read APK", 0xFF5F6368);
            else if (s == null) tag(badges, "Not installed", 0xFF5F6368);
            else if (s == 0) tag(badges, "Installed", 0xFF15803D);
            else tag(badges, (s < 0 ? "Installed " : "Above installed ") + Ui.ver(inst.versionName), s < 0 ? 0xFFC2410C : BACKUP);
            if (old) tag(badges, "Older file", DEL);
            else if (hasOld.contains(a.pkg)) tag(badges, "Newest file", MOVE);
            if (a.hash != null && copies.getOrDefault(a.hash, 0) > 1) tag(badges, "Identical copy", 0xFF7C3AED);
            facts(card, version(a.ver, a.code), "Size: " + size(a.size), "Date: " + when(a.date));
            line(card, shortPath(child ? a.f.getParentFile() : a.f));
            App app = byPkg.get(a.pkg);
            File home = home(a.pkg);
            if (old) action(card, R.drawable.ic_trash, "Delete this old file", DEL, v -> deleteOld(Collections.singletonList(a)));
            if (s != null && s < 0) {
                Apk cur = current(a.pkg);
                if (cur == null && app != null) action(card, R.drawable.ic_save, "Back up installed " + Ui.ver(app.pi.versionName), BACKUP, v -> update(app, a));
                else if (cur != null && !old) action(card, R.drawable.ic_trash, "Delete old copies", DEL, v -> cleanup(cur));
            } else if (!old && home != null && !inside(a.f)) action(card, R.drawable.ic_move, "Move to " + shortPath(home), MOVE, v -> moveTo(a, home));
            icon(icon, inst != null ? a.pkg : a.f.getPath(), a.pkg, inst != null ? null : a.f);
        } else {
            tag(badges, x.best < 0 ? "Not in folder" : "Folder copy is older", x.best < 0 ? 0xFFC2410C : DEL);
            File home = home(x.pi.packageName);
            long bytes = new File(x.pi.applicationInfo.sourceDir).length();
            if (x.pi.applicationInfo.splitSourceDirs != null) for (String split : x.pi.applicationInfo.splitSourceDirs) bytes += new File(split).length();
            facts(card, version(x.pi.versionName, x.code), "Size: " + size(bytes), "Date: " + when(x.pi.lastUpdateTime));
            line(card, "Save to " + shortPath(home != null ? home : dir()));
            icon(icon, x.pi.packageName, x.pi.packageName, null);
        }
        int picked = Ui.light(Ui.light(Ui.PRI));
        card.setBackground(seg(on ? picked : Ui.WHITE, !child, last));
        card.setOnClickListener(v -> {
            boolean now = !check.isChecked();
            if (a != null) a.sel = now; else x.sel = now;
            check.setChecked(now);
            card.setBackground(seg(now ? picked : Ui.WHITE, !child, last));
            bottom();
        });
        LinearLayout wrap = box(true);
        if (child) wrap.setBackground(frame(false, last));
        wrap.setPadding(dp(12), dp(child ? 2 : 8), dp(12), child && last ? dp(6) : 0);
        wrap.addView(card, -1, -2);
        return wrap;
    }

    

    View header(Head h) {
        List<Apk> old = new ArrayList<>();
        for (Apk a : h.apks) if (older(a)) old.add(a);
        boolean open = !closed.contains(h.key);
        LinearLayout row = box(false), titles = box(true), wrap = box(true);
        row.setPadding(dp(14), dp(12), dp(10), dp(12));
        row.setBackground(seg(Ui.WHITE, true, !open));
        TextView name = bold(h.title, 16, Ui.INK);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        titles.addView(name);
        if (mode == 0) line(titles, h.key);
        Apk n = newest.get(h.apks.get(0).pkg);
        titles.addView(text(h.apks.size() + " files" + (mode == 0 && n != null ? " · newest " + Ui.ver(n.ver) : ""), 12.5f, Ui.PRI));
        row.addView(titles, lp(0, -2, 1, 0, 0, 8, 0));
        if (!old.isEmpty()) row.addView(soft(R.drawable.ic_trash, String.valueOf(old.size()), DEL, v -> deleteOld(old)));
        row.addView(Ui.image(this, open ? R.drawable.ic_down : R.drawable.ic_right, Ui.SUB), lp(dp(22), dp(22), 0, 6, 0, 0, 0));
        row.setOnClickListener(v -> {
            if (!closed.remove(h.key)) closed.add(h.key);
            refresh();
        });
        wrap.setBackground(frame(true, !open));
        wrap.setPadding(dp(12), dp(14), dp(12), open ? 0 : dp(6));
        wrap.addView(row, -1, -2);
        return wrap;
    }

    void update(App app, Apk old) {
        if (busy) return;
        File home = home(app.pi.packageName);
        List<File> to = new ArrayList<>();
        Sheet s = new Sheet(this, R.drawable.ic_save, "Back up " + app.label + " " + app.pi.versionName);
        for (File f : new File[]{home, dir(), old.f.getParentFile()}) {
            if (f == null || to.contains(f)) continue;
            s.item(to.size(), R.drawable.ic_folder, f.equals(home) ? "Its category folder" : f.equals(dir()) ? "Selected folder" : "Next to old file",
                shortPath(f), () -> backupTo(app, f));
            to.add(f);
        }
        s.button("Cancel", Sheet.PLAIN, null).open();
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
        seen(from, to);
        runOnUiThread(() -> { a.f = to; a.sel = false; });
    }

    void moveTo(Apk a, File d) {
        if (busy) return;
        confirm("Move file?", "To " + shortPath(d), Collections.singletonList(a), R.drawable.ic_move, "Move", Sheet.MAIN, () -> work(Collections.<Job>singletonList(() -> {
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
        boolean[] on = new boolean[others.size()];
        Sheet s = new Sheet(this, R.drawable.ic_copy, "Delete other copies?").message("Deleted files can't be restored.");
        Map<String, Integer> tones = new HashMap<>();
        for (int i = 0; i < on.length; i++) {
            Apk a = others.get(i), keep = best.get(i);
            int c = cmp(a.ver, a.code, keep.ver, keep.code);
            on[i] = c < 0 || c == 0 && a.date <= keep.date;
            s.check(tones.computeIfAbsent(a.pkg, k -> tones.size()), a.f.getName(), about(a), on, i);
        }
        s.button("Keep all", Sheet.PLAIN, null).button("Delete ticked", Sheet.DANGER, () -> {
            List<Job> jobs = new ArrayList<>();
            for (int i = 0; i < on.length; i++) if (on[i]) { Apk a = others.get(i); jobs.add(() -> remove(a)); }
            if (!jobs.isEmpty()) work(jobs);
        }).open();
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

    /* Ticks older files and byte-identical extras, per package. The newest file is always kept. */
    void autoSelect() {
        if (tab != 0) { show(0); }
        Set<String> seen = new HashSet<>();
        List<Apk> sorted = new ArrayList<>(apks);
        sorted.sort((x, y) -> {
            boolean nx = newest.get(x.pkg) == x, ny = newest.get(y.pkg) == y;
            if (nx != ny) return nx ? -1 : 1;
            return inside(x.f) != inside(y.f) ? (inside(x.f) ? -1 : 1) : Long.compare(y.date, x.date);
        });
        for (Apk a : sorted) {
            boolean extra = a.hash != null && !seen.add(a.hash);
            a.sel = !a.pkg.equals("?") && (older(a) || extra);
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

    void confirm(String title, String message, List<Apk> files, int icon, String ok, int kind, Runnable yes) {
        Sheet s = new Sheet(this, icon, title).message(message);
        for (int i = 0; i < files.size(); i++) {
            Apk a = files.get(i);
            boolean top = hasOld.contains(a.pkg) && newest.get(a.pkg) == a;
            s.item(i, 0, a.f.getName(), about(a) + (top ? "\nNewest file" : ""), null);
        }
        s.button("Cancel", Sheet.PLAIN, null).button(ok, kind, yes).open();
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

    void seen(File... files) {
        for (File f : files) MediaScannerConnection.scanFile(this, new String[]{f.getPath()}, null, null);
    }

    void remove(Apk a) throws IOException {
        Files.delete(a.f.toPath());
        seen(a.f);
        runOnUiThread(() -> apks.remove(a));
    }

    void delete() {
        List<Apk> files = picked();
        List<Job> jobs = new ArrayList<>();
        for (Apk a : files) jobs.add(() -> remove(a));
        if (busy || jobs.isEmpty()) return;
        confirm("Permanently delete " + jobs.size() + " files?", "This can't be undone.", files, R.drawable.ic_trash, "Delete", Sheet.DANGER, () -> work(jobs));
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
        confirm("Move " + jobs.size() + " files?", "To " + d, moving, R.drawable.ic_move, "Move", Sheet.MAIN, () -> work(jobs, () -> {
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
        List<Apk> old = new ArrayList<>();
        for (App x : pickedApps()) {
            List<Apk> mine = new ArrayList<>();
            if (swap) for (Apk a : apks) if (a.pkg.equals(x.pi.packageName) && cmp(a.ver, a.code, x.pi.versionName, x.code) < 0) { mine.add(a); old.add(a); }
            File h = home(x.pi.packageName), to = h != null ? h : d;
            jobs.add(() -> {
                Apk n = parse(save(x, to));
                runOnUiThread(() -> apks.add(n));
                for (Apk a : mine) remove(a);
            });
        }
        if (busy || jobs.isEmpty()) return;
        String msg = "Save to " + d + "\n(apps already in a subfolder are saved there)" + (old.isEmpty() ? "" : "\n\nThese older files will be permanently deleted:");
        confirm((swap ? "Swap " : "Back up ") + jobs.size() + " apps?", msg, old, swap ? R.drawable.ic_swap : R.drawable.ic_save,
            swap ? "Swap" : "Back up", old.isEmpty() ? Sheet.MAIN : Sheet.DANGER, () -> work(jobs));
    }
}
