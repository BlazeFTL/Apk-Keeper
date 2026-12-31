package app.ftl.apkkeeper;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.drawable.ColorDrawable;
import android.os.Environment;
import android.os.StatFs;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.text.TextUtils;
import android.text.format.Formatter;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.*;

class FolderPicker extends Dialog {
    private final Activity act;
    private final Runnable done;
    private final boolean setup;
    private final List<StorageVolume> volumes = new ArrayList<>();
    private final List<File> folders = new ArrayList<>();
    private final LinearLayout drives, crumbs;
    private final HorizontalScrollView trail;
    private final ListView list;
    private final TextView empty;
    private final BaseAdapter adapter;
    private File dir;

    private static class Row { ImageView icon; TextView name, info; }

    FolderPicker(Activity a, File start, boolean setup, Runnable done) {
        super(a, android.R.style.Theme_Material_Light_NoActionBar);
        this.act = a;
        this.setup = setup;
        this.done = done;
        for (StorageVolume v : a.getSystemService(StorageManager.class).getStorageVolumes())
            if (v.getDirectory() != null) volumes.add(v);
        setCancelable(!setup);

        LinearLayout root = column();
        root.setBackgroundColor(MainActivity.PAGE);

        LinearLayout bar = row();
        bar.setPadding(dp(8), dp(8), dp(8), dp(4));
        if (!setup) bar.addView(tool(R.drawable.ic_back, v -> dismiss()), dp(44), dp(44));
        TextView title = Ui.text(a, setup ? "Choose backup folder" : "Choose folder", 21, Ui.INK, true);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -2, 1);
        tp.setMarginStart(dp(setup ? 12 : 8));
        bar.addView(title, tp);
        bar.addView(tool(R.drawable.ic_newfolder, v -> newFolder()), dp(44), dp(44));
        root.addView(bar);
        if (setup) {
            TextView hint = Ui.text(a, "Backups and moved APKs are saved here.", 14, Ui.SUB, false);
            hint.setPadding(dp(20), 0, dp(20), dp(4));
            root.addView(hint);
        }

        drives = row();
        drives.setPadding(dp(8), dp(8), dp(8), dp(4));
        root.addView(drives, -1, -2);

        crumbs = row();
        crumbs.setPadding(dp(12), 0, dp(12), 0);
        trail = new HorizontalScrollView(a);
        trail.setHorizontalScrollBarEnabled(false);
        trail.addView(crumbs);
        root.addView(trail, -1, dp(48));

        FrameLayout body = new FrameLayout(a);
        android.graphics.drawable.GradientDrawable surface = Ui.shape(a, Ui.WHITE, 0, 0);
        float r = dp(24);
        surface.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        body.setBackground(surface);
        body.setClipToOutline(true);
        list = new ListView(a);
        list.setDivider(null);
        list.setPadding(0, dp(8), 0, dp(8));
        list.setClipToPadding(false);
        adapter = new BaseAdapter() {
            public int getCount() { return folders.size(); }
            public Object getItem(int i) { return folders.get(i); }
            public long getItemId(int i) { return i; }
            public View getView(int i, View old, ViewGroup parent) { return folderRow(folders.get(i), old); }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p, v, i, id) -> open(folders.get(i)));
        body.addView(list, -1, -1);
        empty = Ui.text(a, "No folders here", 14, Ui.SUB, false);
        empty.setGravity(Gravity.CENTER);
        body.addView(empty, -1, -1);
        root.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout foot = row();
        foot.setBackgroundColor(Ui.WHITE);
        foot.setPadding(dp(12), dp(8), dp(12), dp(12));
        TextView no = Ui.button(a, 0, setup ? "Use default" : "Cancel", 2, v -> {
            if (setup) choose(new File(Environment.getExternalStorageDirectory(), "ApkKeeper"));
            else dismiss();
        });
        TextView yes = Ui.button(a, 0, "Use this folder", 0, v -> choose(dir));
        yes.setBackground(Ui.ripple(Ui.shape(a, Ui.PRI, 26, 0)));
        for (TextView b : new TextView[]{no, yes}) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
            p.setMargins(dp(4), 0, dp(4), 0);
            foot.addView(b, p);
        }
        root.addView(foot, -1, -2);

        setContentView(root, new ViewGroup.LayoutParams(-1, -1));
        Window w = getWindow();
        w.setBackgroundDrawable(new ColorDrawable(MainActivity.PAGE));
        w.setLayout(-1, -1);
        w.setStatusBarColor(MainActivity.PAGE);
        w.setNavigationBarColor(Ui.WHITE);
        w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);

        File at = start;
        while (at != null && !at.isDirectory()) at = at.getParentFile();
        if (at == null || volumeOf(at) == null)
            at = volumes.isEmpty() ? Environment.getExternalStorageDirectory() : volumes.get(0).getDirectory();
        open(at);
    }

    @Override public void onBackPressed() {
        StorageVolume v = volumeOf(dir);
        if (v != null && !dir.equals(v.getDirectory())) open(dir.getParentFile());
        else if (!setup) dismiss();
    }

    private int dp(int v) { return Ui.dp(act, v); }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(act);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(act);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private ImageView tool(int icon, View.OnClickListener c) {
        ImageView v = Ui.iconButton(act, icon, c);
        v.setBackground(Ui.ripple(Ui.shape(act, 0, 22, 0)));
        return v;
    }

    private void choose(File f) {
        act.getSharedPreferences("p", 0).edit().putString("dir", f.getPath()).apply();
        dismiss();
        done.run();
    }

    private StorageVolume volumeOf(File f) {
        for (StorageVolume v : volumes) {
            File r = v.getDirectory();
            if (f.equals(r) || f.getPath().startsWith(r.getPath() + "/")) return v;
        }
        return null;
    }

    private String label(StorageVolume v) { return v.isPrimary() ? "Internal storage" : v.getDescription(act); }

    private void open(File f) {
        dir = f;
        folders.clear();
        File[] subs = f.listFiles(File::isDirectory);
        if (subs != null) {
            Arrays.sort(subs, Comparator.comparing((File x) -> x.getName().startsWith("."))
                .thenComparing(File::getName, String.CASE_INSENSITIVE_ORDER));
            Collections.addAll(folders, subs);
        }
        adapter.notifyDataSetChanged();
        list.setSelection(0);
        empty.setVisibility(folders.isEmpty() ? View.VISIBLE : View.GONE);
        drives();
        crumbs();
    }

    private void drives() {
        drives.removeAllViews();
        StorageVolume now = volumeOf(dir);
        for (StorageVolume v : volumes) {
            File root = v.getDirectory();
            long total = 0, free = 0;
            try {
                StatFs s = new StatFs(root.getPath());
                total = s.getTotalBytes();
                free = s.getAvailableBytes();
            } catch (IllegalArgumentException ignored) {}
            boolean on = v.equals(now);
            LinearLayout card = column();
            card.setPadding(dp(14), dp(12), dp(14), dp(12));
            card.setBackground(Ui.ripple(Ui.shape(act, on ? Ui.light(Ui.light(Ui.PRI)) : Ui.WHITE, 20, on ? Ui.PRI : 0)));
            card.setOnClickListener(x -> open(root));
            LinearLayout head = row();
            head.addView(Ui.image(act, v.isRemovable() ? R.drawable.ic_sd : R.drawable.ic_phone, Ui.PRI), dp(22), dp(22));
            TextView name = Ui.text(act, label(v), 14, Ui.INK, true);
            name.setSingleLine();
            name.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, -2, 1);
            np.setMarginStart(dp(8));
            head.addView(name, np);
            card.addView(head);
            TextView space = Ui.text(act, Formatter.formatShortFileSize(act, free) + " free of " + Formatter.formatShortFileSize(act, total), 12, Ui.SUB, false);
            space.setSingleLine();
            space.setPadding(0, dp(6), 0, dp(8));
            card.addView(space);
            float used = total == 0 ? 0 : 1f - (float) free / total;
            LinearLayout track = row();
            View full = new View(act), rest = new View(act);
            full.setBackground(Ui.shape(act, Ui.PRI, 3, 0));
            rest.setBackground(Ui.shape(act, Ui.alpha(Ui.PRI, 0x33), 3, 0));
            track.addView(full, new LinearLayout.LayoutParams(0, -1, used));
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, -1, 1 - used);
            rp.setMarginStart(dp(3));
            track.addView(rest, rp);
            card.addView(track, -1, dp(5));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
            p.setMargins(dp(4), 0, dp(4), 0);
            drives.addView(card, p);
        }
    }

    private void crumbs() {
        crumbs.removeAllViews();
        StorageVolume v = volumeOf(dir);
        if (v == null) return;
        List<File> path = new ArrayList<>();
        for (File f = dir; f != null; f = f.getParentFile()) {
            path.add(0, f);
            if (f.equals(v.getDirectory())) break;
        }
        for (int i = 0; i < path.size(); i++) {
            File f = path.get(i);
            boolean last = i == path.size() - 1;
            if (i > 0) crumbs.addView(Ui.image(act, R.drawable.ic_right, Ui.SUB), dp(16), dp(16));
            TextView t = Ui.text(act, i == 0 ? label(v) : f.getName(), 14, last ? Ui.PRI : Ui.SUB, last);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(8), 0, dp(8), 0);
            t.setBackground(Ui.ripple(Ui.shape(act, 0, 12, 0)));
            t.setOnClickListener(x -> open(f));
            crumbs.addView(t, -2, dp(40));
        }
        trail.post(() -> trail.fullScroll(View.FOCUS_RIGHT));
    }

    private View folderRow(File f, View old) {
        Row h;
        if (old == null) {
            h = new Row();
            LinearLayout line = row();
            line.setPadding(dp(16), dp(10), dp(12), dp(10));
            h.icon = Ui.image(act, R.drawable.ic_folder, Ui.PRI);
            h.icon.setPadding(dp(9), dp(9), dp(9), dp(9));
            h.icon.setBackground(Ui.shape(act, Ui.alpha(Ui.PRI, 0x1A), 12, 0));
            line.addView(h.icon, dp(42), dp(42));
            LinearLayout texts = column();
            h.name = Ui.text(act, "", 16, Ui.INK, false);
            h.name.setSingleLine();
            h.name.setEllipsize(TextUtils.TruncateAt.MIDDLE);
            h.info = Ui.text(act, "", 12.5f, Ui.SUB, false);
            texts.addView(h.name);
            texts.addView(h.info);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
            p.setMargins(dp(16), 0, dp(8), 0);
            line.addView(texts, p);
            line.addView(Ui.image(act, R.drawable.ic_right, Ui.SUB), dp(18), dp(18));
            line.setTag(h);
            old = line;
        } else h = (Row) old.getTag();
        String[] items = f.list();
        int n = items == null ? 0 : items.length;
        h.name.setText(f.getName());
        h.info.setText(n + (n == 1 ? " item · " : " items · ")
            + java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(new Date(f.lastModified())));
        float fade = f.getName().startsWith(".") ? .55f : 1;
        h.icon.setAlpha(fade);
        h.name.setAlpha(fade);
        return old;
    }

    private void newFolder() {
        EditText name = new EditText(act);
        name.setSingleLine();
        name.setHint("Folder name");
        FrameLayout wrap = new FrameLayout(act);
        wrap.setPadding(dp(20), dp(8), dp(20), 0);
        wrap.addView(name);
        new AlertDialog.Builder(act).setTitle("New folder").setView(wrap)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Create", (d, i) -> {
                String s = name.getText().toString().trim();
                File f = new File(dir, s);
                if (s.isEmpty() || s.contains("/") || s.equals(".") || s.equals("..") || !f.mkdir() && !f.isDirectory())
                    Toast.makeText(act, "Can't create folder", Toast.LENGTH_SHORT).show();
                else open(f);
            }).show();
    }
}
