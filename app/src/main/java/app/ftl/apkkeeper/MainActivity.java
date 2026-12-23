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
    static final int BG = 0xFFFEF7FF, CARD = 0xFFF3EDF7, SEL = 0xFFD9C8FA, PRI = 0xFF6750A4, INK = 0xFF1D1B20, SUB = 0xFF49454F;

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
    TextView status, count, tabFiles, tabApps, groupChip, showChip, a1, a2;
    EditText search;
    Wavy progress;
    LinearLayout actions;
    BaseAdapter adapter;
    int tab, mode, filter;
    boolean busy, scanned, asked;
    final String[] MODES = {"Package", "App name", "File name"};
    final String[] SHOW = {"All", "Duplicates", "Older than installed", "Not installed", "Outside folder"};

    class Wavy extends View {
        float f = -1;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Wavy() {
            super(MainActivity.this);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp(4));
            p.setStrokeCap(Paint.Cap.ROUND);
        }
        @Override protected void onDraw(Canvas c) {
            long t = SystemClock.uptimeMillis();
            float w = getWidth() - dp(24), y = getHeight() / 2f;
            float from = f < 0 ? (t % 1400) / 1400f * w * 1.4f - w * .4f : 0, to = f < 0 ? from + w * .4f : w * f;
            p.setColor(SEL);
            c.drawLine(dp(12), y, dp(12) + w, y, p);
            android.graphics.Path path = new android.graphics.Path();
            for (float x = Math.max(0, from); x <= Math.min(w, to); x += 4) {
                float yy = y + (float) Math.sin(x / dp(6) - t / 120.0) * dp(3);
                if (path.isEmpty()) path.moveTo(dp(12) + x, yy); else path.lineTo(dp(12) + x, yy);
            }
            p.setColor(PRI);
            c.drawPath(path, p);
            postInvalidateOnAnimation();
        }
    }

    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    Drawable round(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(22));
        return new RippleDrawable(ColorStateList.valueOf(0x336750A4), g, null);
    }

    TextView text(String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        return t;
    }

    TextView pill(String s, int bg, int fg, View.OnClickListener c) {
        TextView t = text(s, c == null ? 12 : 14, fg);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(c == null ? 10 : 16), dp(c == null ? 3 : 10), dp(c == null ? 10 : 16), dp(c == null ? 3 : 10));
        t.setBackground(round(bg));
        if (c != null) t.setOnClickListener(c);
        return t;
    }

    void add(LinearLayout l, View v, int width, float weight) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(width, -2, weight);
        p.setMargins(dp(4), dp(3), dp(4), dp(3));
        l.addView(v, p);
    }

    void menu(View v, String[] items, IntConsumer pick) {
        PopupMenu m = new PopupMenu(this, v);
        for (int i = 0; i < items.length; i++) m.getMenu().add(0, i, i, items[i]);
        m.setOnMenuItemClickListener(it -> { pick.accept(it.getItemId()); return true; });
        m.show();
    }

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("p", 0);
        cache = getSharedPreferences("c", 0);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setLayoutTransition(new LayoutTransition());
        TextView title = text("APK Keeper", 28, INK);
        title.setTypeface(null, Typeface.BOLD);
        title.setPadding(dp(16), dp(14), 0, dp(6));
        root.addView(title);
        LinearLayout tabs = new LinearLayout(this), chips = new LinearLayout(this);
        add(tabs, tabFiles = pill("APK files", CARD, INK, v -> show(0)), 0, 1);
        add(tabs, tabApps = pill("Not backed up", CARD, INK, v -> show(1)), 0, 1);
        root.addView(tabs);
        add(chips, groupChip = pill("", CARD, INK, v -> menu(v, MODES, i -> { mode = i; refresh(); })), -2, 0);
        add(chips, showChip = pill("", CARD, INK, v -> menu(v, SHOW, i -> { filter = i; refresh(); })), -2, 0);
        add(chips, pill("Select all / none", CARD, INK, v -> selectAll()), -2, 0);
        add(chips, pill("Auto-select old", CARD, INK, v -> autoSelect()), -2, 0);
        add(chips, pill("Collapse / expand", CARD, INK, v -> {
            if (closed.isEmpty()) { for (Object o : rows) if (o instanceof Head) closed.add(((Head) o).key); } else closed.clear();
            refresh();
        }), -2, 0);
        add(chips, pill("Folder", CARD, INK, v -> pick(dir())), -2, 0);
        add(chips, pill("Rescan", CARD, INK, v -> scan()), -2, 0);
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(chips);
        root.addView(scroll);
        search = new EditText(this);
        search.setHint("Search name, package, version, path");
        search.setSingleLine();
        search.setBackground(round(CARD));
        search.setPadding(dp(18), dp(10), dp(18), dp(10));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int d) {}
            public void onTextChanged(CharSequence s, int a, int c, int d) {}
            public void afterTextChanged(Editable e) { refresh(); }
        });
        add(root, search, -1, 0);
        progress = new Wavy();
        progress.setVisibility(View.GONE);
        root.addView(progress, -1, dp(18));
        status = text("", 12, SUB);
        status.setPadding(dp(16), 0, dp(16), dp(4));
        root.addView(status);
        ListView list = new ListView(this);
        list.setDivider(null);
        adapter = new BaseAdapter() {
            public int getCount() { return rows.size(); }
            public Object getItem(int i) { return rows.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View old, ViewGroup parent) { return row(rows.get(i)); }
        };
        list.setAdapter(adapter);
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(dp(8), dp(6), dp(8), dp(6));
        actions.setBackgroundColor(CARD);
        add(actions, count = text("", 15, INK), 0, 1);
        add(actions, a1 = pill("", PRI, Color.WHITE, v -> { if (tab == 0) move(); else backup(false); }), -2, 0);
        add(actions, a2 = pill("", SEL, INK, v -> { if (tab == 0) delete(); else backup(true); }), -2, 0);
        actions.setVisibility(View.GONE);
        root.addView(actions);
        setContentView(root);
        refresh();
    }

    @Override protected void onResume() {
        super.onResume();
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

    List<File> volumes() {
        List<File> r = new ArrayList<>();
        for (StorageVolume v : getSystemService(StorageManager.class).getStorageVolumes())
            if (v.getDirectory() != null) r.add(v.getDirectory());
        return r;
    }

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
        tabFiles.setBackground(round(tab == 0 ? PRI : CARD));
        tabFiles.setTextColor(tab == 0 ? Color.WHITE : INK);
        tabApps.setBackground(round(tab == 1 ? PRI : CARD));
        tabApps.setTextColor(tab == 1 ? Color.WHITE : INK);
        groupChip.setText("Group: " + MODES[mode] + " ▾");
        showChip.setText("Show: " + SHOW[filter] + " ▾");
        groupChip.setVisibility(tab == 0 ? View.VISIBLE : View.GONE);
        showChip.setVisibility(tab == 0 ? View.VISIBLE : View.GONE);
        status.setText((tab == 0 ? shown.size() + " of " + apks.size() + " APKs shown" : rows.size() + " apps need backup") + "\nFolder: " + dir());
        adapter.notifyDataSetChanged();
        bottom();
    }

    void bottom() {
        int n = tab == 0 ? picked().size() : pickedApps().size();
        count.setText(n + " selected");
        a1.setText(tab == 0 ? "Move to folder" : "Back up");
        a2.setText(tab == 0 ? "Delete" : "Swap");
        actions.setVisibility(n > 0 && !busy ? View.VISIBLE : View.GONE);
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

    void line(LinearLayout col, String key, String value) {
        LinearLayout l = new LinearLayout(this);
        l.setPadding(0, dp(4), 0, 0);
        l.addView(text(key, 12, SUB), dp(68), -2);
        l.addView(text(value, 13, INK), new LinearLayout.LayoutParams(0, -2, 1));
        col.addView(l);
    }

    void action(LinearLayout card, String label, View.OnClickListener c) { add(card, pill(label, PRI, Color.WHITE, c), -1, 0); }

    View row(Object o) {
        if (o instanceof Head) {
            Head h = (Head) o;
            TextView t = text((closed.contains(h.key) ? "▸  " : "▾  ") + h.title + "  (" + h.apks.size() + " files)" + (mode == 0 ? "\n" + h.key : ""), 15, PRI);
            t.setTypeface(null, Typeface.BOLD);
            t.setPadding(dp(16), dp(10), dp(16), dp(10));
            t.setBackground(round(0xFFE8DEF8));
            t.setOnClickListener(v -> { if (!closed.remove(h.key)) closed.add(h.key); refresh(); });
            LinearLayout frame = new LinearLayout(this);
            frame.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable edge = new GradientDrawable();
            edge.setStroke(dp(2), PRI);
            edge.setCornerRadius(dp(30));
            frame.setBackground(edge);
            frame.setPadding(dp(8), dp(8), dp(8), dp(8));
            frame.addView(t);
            if (!closed.contains(h.key)) for (Apk k : h.apks) frame.addView(row(k));
            FrameLayout outer = new FrameLayout(this);
            outer.setPadding(dp(10), dp(8), dp(10), dp(8));
            outer.addView(frame);
            return outer;
        }
        Apk a = o instanceof Apk ? (Apk) o : null;
        App x = a == null ? (App) o : null;
        boolean on = a != null ? a.sel : x.sel, child = a != null && grouped.contains(a);
        LinearLayout card = new LinearLayout(this), top = new LinearLayout(this), titles = new LinearLayout(this), pills = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        titles.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(10), dp(12));
        card.setBackground(round(on ? SEL : CARD));
        top.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(this);
        top.addView(icon, dp(40), dp(40));
        TextView name = text(a == null ? x.label : child ? a.f.getName() : a.label, child ? 14 : 16, INK);
        name.setTypeface(null, Typeface.BOLD);
        titles.addView(name);
        if (!child) titles.addView(text(a != null ? a.pkg : x.pi.packageName, 12, SUB));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -2, 1);
        tp.leftMargin = dp(12);
        top.addView(titles, tp);
        CheckBox box = new CheckBox(this);
        box.setChecked(on);
        box.setClickable(false);
        box.setFocusable(false);
        top.addView(box);
        card.addView(top);
        card.addView(pills);
        if (a != null) {
            Integer s = vs(a);
            PackageInfo inst = installed.get(a.pkg);
            if (s == null) add(pills, pill("Not installed", 0xFFE6E0E9, INK, null), -2, 0);
            else if (s < 0) add(pills, pill("Older than installed " + inst.versionName, 0xFFFFDAD6, 0xFF8C1D18, null), -2, 0);
            else if (s > 0) add(pills, pill("Newer than installed " + inst.versionName, 0xFFD3E3FD, 0xFF0842A0, null), -2, 0);
            else add(pills, pill("Installed", 0xFFC4EED0, 0xFF0F5223, null), -2, 0);
            if (a.hash != null && copies.getOrDefault(a.hash, 0) > 1) add(pills, pill("Identical", 0xFFFFD8E4, 0xFF633B48, null), -2, 0);
            line(card, "Version", a.ver + "  (code " + a.code + (fake(a.code) ? ", faked by mod)" : ")"));
            line(card, "Size", android.text.format.Formatter.formatShortFileSize(this, a.size));
            line(card, "Modified", java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(new Date(a.f.lastModified())));
            line(card, "Folder", shortPath(a.f.getParentFile()));
            if (!child) line(card, "File", a.f.getName());
            App app = byPkg.get(a.pkg);
            File home = home(a.pkg);
            if (s != null && s < 0) {
                Apk cur = current(a.pkg);
                if (cur != null) action(card, "Delete old copies", v -> cleanup(cur));
                else if (app != null) action(card, "Back up installed " + app.pi.versionName, v -> update(app, a));
            } else if (home != null && !inside(a.f)) action(card, "Move to " + shortPath(home), v -> moveTo(a, home));
            boolean has = inst != null;
            icon(icon, has ? a.pkg : a.f.getPath(), a.pkg, has ? null : a.f);
        } else {
            add(pills, pill(x.best < 0 ? "Not in folder" : "Folder copy is older", 0xFFFFDAD6, 0xFF8C1D18, null), -2, 0);
            line(card, "Installed", x.pi.versionName + "  (code " + x.code + ")");
            File home = home(x.pi.packageName);
            line(card, "Save to", shortPath(home != null ? home : dir()));
            icon(icon, x.pi.packageName, x.pi.packageName, null);
        }
        card.setOnClickListener(v -> {
            boolean now = !box.isChecked();
            if (a != null) a.sel = now; else x.sel = now;
            box.setChecked(now);
            card.setBackground(round(now ? SEL : CARD));
            bottom();
        });
        LinearLayout wrap = new LinearLayout(this);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, -2, 1);
        if (child) cp.topMargin = dp(8);
        else cp.setMargins(dp(10), dp(4), dp(10), dp(4));
        wrap.addView(card, cp);
        return wrap;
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

    /* Folder browser; null lists the storage volumes. */
    void pick(File d) {
        List<File> subs = new ArrayList<>();
        if (d == null) subs.addAll(volumes());
        else {
            File[] l = d.listFiles(File::isDirectory);
            if (l != null) { Arrays.sort(l); subs.addAll(Arrays.asList(l)); }
        }
        List<String> items = new ArrayList<>();
        if (d != null) items.add("⬆  Up");
        for (File f : subs) items.add("📁  " + (d == null ? f.getPath() : f.getName()));
        AlertDialog.Builder b = new AlertDialog.Builder(this)
            .setTitle(d == null ? "Storage" : d.getPath())
            .setItems(items.toArray(new String[0]), (x, i) -> {
                if (d == null) pick(subs.get(i));
                else if (i == 0) pick(volumes().contains(d) ? null : d.getParentFile());
                else pick(subs.get(i - 1));
            })
            .setNegativeButton("Cancel", null);
        if (d != null) b.setPositiveButton("Use this folder", (x, w) -> {
            prefs.edit().putString("dir", d.getPath()).apply();
            /* Show what can be moved in. */
            tab = 0;
            filter = 4;
            refresh();
        });
        b.show();
    }
}
