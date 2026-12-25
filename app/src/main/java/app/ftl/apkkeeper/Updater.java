package app.ftl.apkkeeper;

import android.app.Activity;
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

    /* {tag, download url}, or null when the repo has no public release. */
    static String[] fetch(Context c) throws Exception {
        String[] r;
        try { r = api(); }
        catch (Exception e) { r = web(); }
        if (r != null)
            prefs(c).edit().putString("tag", r[0]).putString("url", r[1]).putLong("last", System.currentTimeMillis()).apply();
        return r;
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(10000);
        h.setReadTimeout(10000);
        h.setRequestProperty("User-Agent", "ApkKeeper");
        return h;
    }

    private static String[] api() throws Exception {
        HttpURLConnection h = open(API);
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
            return new String[]{tag, url};
        } finally {
            h.disconnect();
        }
    }

    /* Fallback without the API rate limit: /releases/latest redirects to /releases/tag/<tag>. */
    private static String[] web() throws IOException {
        HttpURLConnection h = open(REPO + "/releases/latest");
        h.setInstanceFollowRedirects(false);
        try {
            int code = h.getResponseCode();
            if (code == 404) return null;
            String to = h.getHeaderField("Location");
            if (code / 100 != 3 || to == null) throw new IOException("HTTP " + code);
            int at = to.indexOf("/releases/tag/");
            if (at < 0) return null;
            String tag = to.substring(at + "/releases/tag/".length());
            return new String[]{tag, REPO + "/releases/download/" + tag + "/ApkKeeper-" + tag + ".apk"};
        } finally {
            h.disconnect();
        }
    }

    static void offer(Activity a, String tag, String url) {
        if (a.isFinishing() || a.isDestroyed()) return;
        new Sheet(a, R.drawable.ic_download, "Update available: " + tag)
            .message("You have version " + version(a) + ".")
            .button("Download", Sheet.MAIN, () -> a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))))
            .button("Later", Sheet.PLAIN, null)
            .button("Skip this version", Sheet.PLAIN, () -> prefs(a).edit().putString("skip", tag).apply())
            .open();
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
                    : found == null ? "No public release found in the repo" : "You have the latest version", Toast.LENGTH_LONG).show();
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
