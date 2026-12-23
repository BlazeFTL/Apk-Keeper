package app.ftl.apkkeeper;

import android.app.*;
import android.content.*;
import android.content.pm.*;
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
import java.util.zip.*;

public class MainActivity extends Activity {
    static class Apk { File f; String pkg = "?", ver = "?", label, hash; long code, size; boolean sel; }
    static class App { PackageInfo pi; String label; long code, best = -1; boolean sel; }

    List<Apk> apks = new ArrayList<>();
    List<App> apps = new ArrayList<>();
    final List<Object> rows = new ArrayList<>();
    final Map<String, Long> installed = new HashMap<>();
    final Map<String, Integer> copies = new HashMap<>();
    SharedPreferences prefs, cache;
    TextView status;
    EditText search;
    ProgressBar progress;
    LinearLayout fileBar, appBar;
    BaseAdapter adapter;
    int tab, mode;
    boolean dupesOnly, busy, scanned, asked;
    final String[] MODES = {"Package", "App name", "File name"};

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("p", 0);
        cache = getSharedPreferences("c", 0);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = bar(root), opts = bar(root);
        button(top, "APK files", v -> show(0));
        button(top, "Installed", v -> show(1));
        button(top, "Rescan", v -> scan());
        button(opts, "Group: Package", v -> { mode = (mode + 1) % 3; ((Button) v).setText("Group: " + MODES[mode]); refresh(); });
        button(opts, "Show: All", v -> { dupesOnly = !dupesOnly; ((Button) v).setText(dupesOnly ? "Show: Duplicates" : "Show: All"); refresh(); });
        search = new EditText(this);
        search.setHint("Filter: name, package, version, path");
        search.setSingleLine();
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int d) {}
            public void onTextChanged(CharSequence s, int a, int c, int d) {}
            public void afterTextChanged(Editable e) { refresh(); }
        });
        root.addView(search);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        root.addView(progress);
        status = new TextView(this);
        status.setPadding(24, 0, 24, 8);
        root.addView(status);
        ListView list = new ListView(this);
        adapter = new BaseAdapter() {
            public int getCount() { return rows.size(); }
            public Object getItem(int i) { return rows.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View old, ViewGroup parent) { return row(rows.get(i)); }
        };
        list.setAdapter(adapter);
        root.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        fileBar = bar(root);
        button(fileBar, "Auto-select", v -> autoSelect());
        button(fileBar, "Delete", v -> delete());
        button(fileBar, "Move", v -> move());
        button(fileBar, "Folder", v -> pick(dir()));
        appBar = bar(root);
        button(appBar, "Select all", v -> { for (Object o : rows) if (o instanceof App) ((App) o).sel = true; adapter.notifyDataSetChanged(); });
        button(appBar, "Back up", v -> backup(false));
        button(appBar, "Swap", v -> backup(true));
        button(appBar, "Folder", v -> pick(dir()));
        appBar.setVisibility(View.GONE);
        setContentView(root);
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

    LinearLayout bar(LinearLayout root) { LinearLayout l = new LinearLayout(this); root.addView(l); return l; }

    void button(LinearLayout l, String text, View.OnClickListener c) {
        Button x = new Button(this);
        x.setText(text);
        x.setAllCaps(false);
        x.setOnClickListener(c);
        l.addView(x, new LinearLayout.LayoutParams(0, -2, 1));
    }

    void show(int t) {
        tab = t;
        fileBar.setVisibility(t == 0 ? View.VISIBLE : View.GONE);
        appBar.setVisibility(t == 1 ? View.VISIBLE : View.GONE);
        refresh();
    }

    List<File> volumes() {
        List<File> r = new ArrayList<>();
        for (StorageVolume v : getSystemService(StorageManager.class).getStorageVolumes())
            if (v.getDirectory() != null) r.add(v.getDirectory());
        return r;
    }

    void say(String s, int done, int max) {
        runOnUiThread(() -> {
            status.setText(s);
            progress.setIndeterminate(max == 0);
            if (max > 0) { progress.setMax(max); progress.setProgress(done); }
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
            Map<String, Long> inst = new HashMap<>();
            for (PackageInfo p : pm.getInstalledPackages(0)) {
                inst.put(p.packageName, p.getLongVersionCode());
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
                progress.setIndeterminate(false);
                progress.setProgress(progress.getMax());
                refresh();
                status.append(" Scan took " + secs + "s.");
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

    void refresh() {
        if (adapter == null) return;
        rows.clear();
        String q = search.getText().toString().toLowerCase(Locale.ROOT);
        if (tab == 0) {
            Map<String, List<Apk>> groups = new TreeMap<>();
            for (Apk a : apks) {
                a.sel = a.sel && a.f.exists();
                if ((a.f.getPath() + " " + a.pkg + " " + a.label + " " + a.ver).toLowerCase(Locale.ROOT).contains(q))
                    groups.computeIfAbsent(group(a), k -> new ArrayList<>()).add(a);
            }
            groups.forEach((k, g) -> {
                if (dupesOnly && g.size() < 2) return;
                g.sort((x, y) -> Long.compare(y.code, x.code));
                rows.add(k + " (" + g.size() + ")");
                rows.addAll(g);
            });
            status.setText(apks.size() + " APK files.");
        } else {
            for (App x : apps)
                if (x.best < x.code && (x.label + " " + x.pi.packageName).toLowerCase(Locale.ROOT).contains(q)) rows.add(x);
            status.setText(rows.size() + " apps need backup.");
        }
        adapter.notifyDataSetChanged();
    }

    View row(Object o) {
        if (o instanceof String) {
            TextView t = new TextView(this);
            t.setText((String) o);
            t.setTextSize(16);
            t.setTypeface(null, android.graphics.Typeface.BOLD);
            t.setPadding(24, 28, 24, 8);
            return t;
        }
        CheckBox c = new CheckBox(this);
        c.setPadding(16, 12, 16, 12);
        if (o instanceof Apk) {
            Apk a = (Apk) o;
            Long i = installed.get(a.pkg);
            String tag = i == null ? "Not installed" : a.code < i ? "Older than installed" : a.code > i ? "Newer than installed" : "Same as installed";
            if (a.hash != null && copies.getOrDefault(a.hash, 0) > 1) tag += ", IDENTICAL COPY";
            c.setText(a.f.getName() + "\n" + a.label + " / " + a.pkg + "\nv" + a.ver + " (" + a.code + "), " + android.text.format.Formatter.formatShortFileSize(this, a.size) + "\n" + tag + "\n" + a.f.getParent());
            c.setChecked(a.sel);
            c.setOnCheckedChangeListener((v, on) -> a.sel = on);
        } else {
            App x = (App) o;
            c.setText(x.label + "\n" + x.pi.packageName + "\nInstalled v" + x.pi.versionName + " (" + x.code + ")\n" + (x.best < 0 ? "No backup" : "Backup is older (" + x.best + ")"));
            c.setChecked(x.sel);
            c.setOnCheckedChangeListener((v, on) -> x.sel = on);
        }
        return c;
    }

    /* Ticks only older versions and byte-identical extras, per package. */
    void autoSelect() {
        Map<String, Long> max = new HashMap<>();
        for (Apk a : apks) max.merge(a.pkg, a.code, Math::max);
        Set<String> seen = new HashSet<>();
        List<Apk> sorted = new ArrayList<>(apks);
        sorted.sort((x, y) -> Long.compare(y.f.lastModified(), x.f.lastModified()));
        for (Apk a : sorted) {
            boolean extra = a.hash != null && !seen.add(a.hash);
            a.sel = !a.pkg.equals("?") && (a.code < max.get(a.pkg) || extra);
        }
        adapter.notifyDataSetChanged();
    }

    List<Apk> picked() {
        List<Apk> r = new ArrayList<>();
        for (Object o : rows) if (o instanceof Apk && ((Apk) o).sel) r.add((Apk) o);
        return r;
    }

    void confirm(String title, String message, Runnable yes) {
        new AlertDialog.Builder(this).setTitle(title).setMessage(message)
            .setPositiveButton("OK", (d, w) -> yes.run()).setNegativeButton("Cancel", null).show();
    }

    interface Job { void run() throws Exception; }

    void work(List<Job> jobs) {
        busy = true;
        new Thread(() -> {
            int fail = 0, n = 0;
            for (Job j : jobs) {
                say("Working " + (++n) + "/" + jobs.size(), n, jobs.size());
                try { j.run(); } catch (Exception e) { fail++; }
            }
            String msg = (jobs.size() - fail) + " done, " + fail + " failed";
            runOnUiThread(() -> { Toast.makeText(this, msg, Toast.LENGTH_LONG).show(); busy = false; scan(); });
        }).start();
    }

    static String names(List<File> files) {
        StringBuilder s = new StringBuilder();
        for (File f : files) s.append(f.getPath()).append("\n\n");
        return s.toString();
    }

    void delete() {
        List<File> files = new ArrayList<>();
        for (Apk a : picked()) files.add(a.f);
        if (busy || files.isEmpty()) return;
        List<Job> jobs = new ArrayList<>();
        for (File f : files) jobs.add(() -> Files.delete(f.toPath()));
        confirm("Permanently delete " + files.size() + " files?", names(files), () -> work(jobs));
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
        for (Apk a : picked()) if (!d.equals(a.f.getParentFile()))
            jobs.add(() -> { Files.createDirectories(d.toPath()); Files.move(a.f.toPath(), free(d, a.f.getName()).toPath()); });
        if (busy || jobs.isEmpty()) return;
        confirm("Move " + jobs.size() + " files?", "To " + d, () -> work(jobs));
    }

    void save(App x, File d) throws IOException {
        ApplicationInfo ai = x.pi.applicationInfo;
        String[] splits = ai.splitSourceDirs;
        String name = (x.label + "_" + x.pi.versionName + "_" + x.code + "_" + x.pi.packageName).replaceAll("[\\\\/:*?\"<>|]", "-");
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
    }

    void backup(boolean swap) {
        File d = dir();
        List<Job> jobs = new ArrayList<>();
        List<File> old = new ArrayList<>();
        for (Object o : rows) {
            if (!(o instanceof App) || !((App) o).sel) continue;
            App x = (App) o;
            List<File> mine = new ArrayList<>();
            if (swap) for (Apk a : apks) if (a.pkg.equals(x.pi.packageName) && a.code < x.code) mine.add(a.f);
            old.addAll(mine);
            jobs.add(() -> { save(x, d); for (File f : mine) Files.delete(f.toPath()); });
        }
        if (busy || jobs.isEmpty()) return;
        String msg = "Save to " + d + (old.isEmpty() ? "" : "\n\nThese older files will be permanently deleted:\n\n" + names(old));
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
        if (d != null) items.add("..");
        for (File f : subs) items.add(d == null ? f.getPath() : f.getName());
        AlertDialog.Builder b = new AlertDialog.Builder(this)
            .setTitle(d == null ? "Storage" : d.getPath())
            .setItems(items.toArray(new String[0]), (x, i) -> {
                if (d == null) pick(subs.get(i));
                else if (i == 0) pick(volumes().contains(d) ? null : d.getParentFile());
                else pick(subs.get(i - 1));
            })
            .setNegativeButton("Cancel", null);
        if (d != null) {
            b.setPositiveButton("Use this", (x, w) -> prefs.edit().putString("dir", d.getPath()).apply());
            b.setNeutralButton("New \"ApkKeeper\" here", (x, w) -> prefs.edit().putString("dir", new File(d, "ApkKeeper").getPath()).apply());
        }
        b.show();
    }
}
