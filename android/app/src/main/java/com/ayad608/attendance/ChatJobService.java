package com.ayad608.attendance;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobParameters;
import android.app.job.JobService;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

/** Runs about every 15 minutes: if the chat has something newer than what the phone has seen, notify. */
public class ChatJobService extends JobService {

    static final String CHANNEL = "chat";

    @Override
    public boolean onStartJob(final JobParameters params) {
        final Context ctx = getApplicationContext();
        new Thread(new Runnable() {
            public void run() {
                try {
                    String tok = ChatWatcher.token(ctx);
                    if (!tok.isEmpty()) {
                        String[] last = ChatWatcher.newest(ctx, tok);
                        SharedPreferences p = ChatWatcher.prefs(ctx);
                        if (last != null && !last[0].isEmpty()) {
                            long seen = p.getLong("seenAt", 0);
                            long at = parseMillis(last[0]);
                            String myUid = p.getString("uid", "");
                            if (at > seen + 1000 && !last[1].equals(myUid)) {
                                ChatJobService.notify(ctx, last[2], last[3]);
                                // remember it, so the same message is not announced again next run
                                p.edit().putLong("seenAt", at).apply();
                            }
                        }
                    }
                    // tasks assigned to this worker: ring once per new task
                    String myUid2 = ChatWatcher.prefs(ctx).getString("uid", "");
                    if (!myUid2.isEmpty()) {
                        String[] task = ChatWatcher.newestTask(ctx, tok, myUid2);
                        if (task != null && "new".equals(task[2]) && !task[1].isEmpty()) {
                            long seenTask = ChatWatcher.prefs(ctx).getLong("seenTaskAt", 0);
                            long at = parseMillis(task[0]);
                            if (at > seenTask) {
                                ChatJobService.notifyTask(ctx, task[1]);
                                ChatWatcher.prefs(ctx).edit().putLong("seenTaskAt", at).apply();
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
                jobFinished(params, false);
            }
        }).start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }

    static long parseMillis(String iso) {
        try {
            String head = iso.length() >= 19 ? iso.substring(0, 19) : iso;
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss");
            f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            return f.parse(head).getTime();
        } catch (Exception e) {
            return 0;
        }
    }

    static final String CH_TASKS = "tasks";

    static void notifyTask(Context c, String title) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CH_TASKS, "مهام جديدة", NotificationManager.IMPORTANCE_HIGH);
            ch.enableVibration(true);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(c, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(c, 22, open, flags);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) b = new Notification.Builder(c, CH_TASKS);
        else b = new Notification.Builder(c);
        b.setSmallIcon(R.drawable.ic_stat_att)
                .setContentTitle("مهمة جديدة")
                .setContentText(title)
                .setStyle(new Notification.BigTextStyle().bigText(title))
                .setContentIntent(pi)
                .setAutoCancel(true);
        nm.notify(4, b.build());
    }

    static void notify(Context c, String name, String text) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "شات الموظفين", NotificationManager.IMPORTANCE_DEFAULT);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(c, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(c, 21, open, flags);
        String body = (name.isEmpty() ? "" : name + ": ") + text;
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) b = new Notification.Builder(c, CHANNEL);
        else b = new Notification.Builder(c);
        b.setSmallIcon(R.drawable.ic_stat_att)
                .setContentTitle("رسالة جديدة في الشات")
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(pi);
        try {
            nm.notify(3, b.build());
        } catch (SecurityException ignored) {
        }
    }
}
