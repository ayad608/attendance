package com.ayad608.attendance;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** Fires the reminder, then arms the same slot for tomorrow. */
public class ReminderReceiver extends BroadcastReceiver {

    static final String CHANNEL = "reminders";

    @Override
    public void onReceive(Context c, Intent intent) {
        String hhmm = intent.getStringExtra("hhmm");
        boolean checkIn = intent.getBooleanExtra("checkIn", true);
        String name = Reminders.prefs(c).getString("name", "");

        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) {
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationChannel ch = new NotificationChannel(CHANNEL, "تذكير الحضور", NotificationManager.IMPORTANCE_HIGH);
                ch.setDescription("تذكير بمواعيد الحضور والانصراف");
                nm.createNotificationChannel(ch);
            }
            Intent open = new Intent(c, MainActivity.class);
            open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pi = PendingIntent.getActivity(c, checkIn ? 11 : 12, open, flags);

            String title = checkIn ? "وقت الحضور" : "وقت الانصراف";
            String body = checkIn
                    ? (name.isEmpty() ? "" : name + "، ") + "ميعاد حضورك " + hhmm + " — افتح البرنامج وسجّل حضورك"
                    : (name.isEmpty() ? "" : name + "، ") + "ميعاد انصرافك " + hhmm + " — افتح البرنامج وسجّل انصرافك";

            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) b = new Notification.Builder(c, CHANNEL);
            else b = new Notification.Builder(c);
            b.setSmallIcon(R.drawable.ic_stat_att)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(new Notification.BigTextStyle().bigText(body))
                    .setAutoCancel(true)
                    .setContentIntent(pi);
            try {
                nm.notify(checkIn ? 1 : 2, b.build());
            } catch (SecurityException ignored) {
            }
        }

        Reminders.save(c, name,
                Reminders.prefs(c).getString("in", ""),
                Reminders.prefs(c).getString("out", ""),
                false, false, Reminders.todayKey());
    }
}
