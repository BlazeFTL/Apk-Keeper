package app.ftl.apkkeeper;

import android.app.*;
import android.app.job.JobParameters;
import android.app.job.JobService;
import android.content.Intent;
import android.net.Uri;

public class UpdateJob extends JobService {
    @Override public boolean onStartJob(JobParameters params) {
        new Thread(() -> {
            try {
                String[] r = Updater.fetch(this);
                if (r != null && Updater.newer(this, r[0]) && !r[0].equals(Updater.prefs(this).getString("skip", ""))) {
                    NotificationManager m = getSystemService(NotificationManager.class);
                    m.createNotificationChannel(new NotificationChannel("upd", "Updates", NotificationManager.IMPORTANCE_DEFAULT));
                    PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(Intent.ACTION_VIEW, Uri.parse(r[1])), PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                    m.notify(1, new Notification.Builder(this, "upd")
                        .setSmallIcon(R.drawable.ic_download)
                        .setContentTitle("APK Keeper " + r[0] + " is available")
                        .setContentText("Tap to download")
                        .setContentIntent(open)
                        .setAutoCancel(true)
                        .build());
                }
            } catch (Exception ignored) {
            }
            jobFinished(params, false);
        }).start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) { return false; }
}
