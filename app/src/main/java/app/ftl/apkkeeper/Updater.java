package app.ftl.apkkeeper;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.*;
import android.net.Uri;
import android.widget.Toast;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;

class Updater {
    static final String REPO = "https://github.com/BlazeFTL/Apk-Keeper";
    static final String API = "https://api.github.com/repos/BlazeFTL/Apk-Keeper/releases/latest";
    static final long DAY = 86400000L;

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("p", 0); }

    /* 0 off, 1 daily, 2 weekly */
    static int freq(Context c) { return prefs(c).getInt("upd", 2); }

    static long period(Context c) { return freq(c) == 1 ? DAY : 7 * DAY; }

    static String version(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; }
        catch (Exception e) { return "?"; }
    }

    static boolean newer(Context c, String tag) { return MainActivity.cmp(tag, 0, version(c), 0) > 0; }

    /* {tag, download url}, or null when the repo has no release. */
    static String[] fetch(Context c) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(API).openConnection();
        h.setConnectTimeout(10000);
        h.setReadTimeout(10000);
        h.setRequestProperty("Accept", "application/vnd.github+json");
        try {
            if (h.getResponseCode() == 404) return null;
            if (h.getResponseCode() != 200) throw new IOException("HTTP " + h.getResponseCode());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = h.getInputStream()) {
                byte[] b = new byte[8192];
                for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
            }
            JSONObject j = new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
            String tag = j.getString("tag_name"), url = j.getString("html_url");
            JSONArray assets = j.optJSONArray("assets");
            for (int i = 0; assets != null && i < assets.length(); i++) {
                JSONObject a = assets.getJSONObject(i);
                if (a.getString("name").endsWith(".apk")) url = a.getString("browser_download_url");
            }
            prefs(c).edit().putString("tag", tag).putString("url", url).putLong("last", System.currentTimeMillis()).apply();
            return new String[]{tag, url};
        } finally {
            h.disconnect();
        }
    }

    static void offer(Activity a, String tag, String url) {
        if (a.isFinishing() || a.isDestroyed()) return;
        new AlertDialog.Builder(a).setTitle("Update available: " + tag)
            .setMessage("You have version " + version(a) + ".")
            .setPositiveButton("Download", (d, w) -> a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))))
            .setNegativeButton("Later", null)
            .setNeutralButton("Skip this version", (d, w) -> prefs(a).edit().putString("skip", tag).apply())
            .show();
    }

    static void check(Activity a, boolean manual, Runnable done) {
        new Thread(() -> {
            String[] r = null;
            String error = null;
            try { r = fetch(a); } catch (Exception e) { error = e.getMessage(); }
            String[] found = r;
            String failed = error;
            a.runOnUiThread(() -> {
                if (found != null && newer(a, found[0]) && (manual || !found[0].equals(prefs(a).getString("skip", "")))) offer(a, found[0], found[1]);
                else if (manual) Toast.makeText(a, failed != null ? "Update check failed: " + failed
                    : found == null ? "No release published yet" : "You have the latest version", Toast.LENGTH_LONG).show();
                if (done != null) done.run();
            });
        }).start();
    }

    static void onLaunch(Activity a) {
        if (freq(a) == 0) return;
        String tag = prefs(a).getString("tag", null);
        if (System.currentTimeMillis() - prefs(a).getLong("last", 0) >= period(a)) check(a, false, null);
        else if (tag != null && newer(a, tag) && !tag.equals(prefs(a).getString("skip", ""))) offer(a, tag, prefs(a).getString("url", REPO));
    }

    static void schedule(Context c) {
        JobScheduler s = c.getSystemService(JobScheduler.class);
        if (freq(c) == 0) { s.cancel(1); return; }
        JobInfo old = s.getPendingJob(1);
        if (old != null && old.getIntervalMillis() == period(c)) return;
        s.schedule(new JobInfo.Builder(1, new ComponentName(c, UpdateJob.class))
            .setPeriodic(period(c))
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setPersisted(true)
            .build());
    }
}
