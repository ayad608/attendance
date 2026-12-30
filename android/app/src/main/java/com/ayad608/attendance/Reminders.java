package com.ayad608.attendance;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import java.util.Calendar;

/** Stores the employee's own times and keeps two daily alarms in sync with them. */
public class Reminders {

    static final String PREFS = "nrc_reminders";
    static final int LEAD_MINUTES = 5;
    static final int REQ_IN = 1;
    static final int REQ_OUT = 2;

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static void save(Context c, String name, String inTime, String outTime,
                     boolean inDone, boolean outDone, String day) {
        prefs(c).edit()
                .putString("name", name == null ? "" : name)
                .putString("in", inTime == null ? "" : inTime)
                .putString("out", outTime == null ? "" : outTime)
                .putBoolean("inDone", inDone)
                .putBoolean("outDone", outDone)
                .putString("day", day == null ? "" : day)
                .apply();
        reschedule(c);
    }

    static void reschedule(Context c) {
        SharedPreferences p = prefs(c);
        String today = p.getString("day", "");
        boolean fresh = today.equals(todayKey());
        boolean inDone = fresh && p.getBoolean("inDone", false);
        boolean outDone = fresh && p.getBoolean("outDone", false);
        String in = p.getString("in", "");
        String out = p.getString("out", "");
        cancel(c, REQ_IN);
        cancel(c, REQ_OUT);
        if (!in.isEmpty() && !inDone) set(c, REQ_IN, in, true);
        if (!out.isEmpty() && !outDone) set(c, REQ_OUT, out, false);
    }

    /* ===== تنبيهات المهام: تنبيه قبل الميعاد بنص ساعة وتنبيه في الميعاد ===== */
    static final String TASK_KEY = "taskAlerts";
    static final String TASK_CODES = "taskCodes";

    static void saveTasks(Context c, String json) {
        prefs(c).edit().putString(TASK_KEY, json == null ? "" : json).apply();
        scheduleTasks(c);
    }

    static void scheduleTasks(Context c) {
        cancelTasks(c);
        String json = prefs(c).getString(TASK_KEY, "");
        if (json == null || json.isEmpty()) return;
        StringBuilder codes = new StringBuilder();
        try {
            org.json.JSONArray a = new org.json.JSONArray(json);
            long now = System.currentTimeMillis();
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("id", "");
                String title = o.optString("title", "");
                String time = o.optString("time", "");
                if (id.isEmpty() || time.isEmpty()) continue;
                long due = atToday(time);
                if (due <= 0) continue;
                long lead = o.optLong("lead", 30) * 60000L;
                long early = due - lead;
                if (early > now + 5000) {
                    int rc = codeFor(id, true);
                    setAt(c, rc, title, time, early, true);
                    codes.append(rc).append(',');
                }
                if (due > now + 5000) {
                    int rc = codeFor(id, false);
                    setAt(c, rc, title, time, due, false);
                    codes.append(rc).append(',');
                }
            }
        } catch (Exception ignored) {
        }
        prefs(c).edit().putString(TASK_CODES, codes.toString()).apply();
    }

    static void cancelTasks(Context c) {
        String codes = prefs(c).getString(TASK_CODES, "");
        if (codes == null || codes.isEmpty()) return;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        for (String s : codes.split(",")) {
            if (s.isEmpty()) continue;
            try {
                int rc = Integer.parseInt(s.trim());
                PendingIntent pi = PendingIntent.getBroadcast(c, rc, new Intent(c, ReminderReceiver.class), piFlags());
                if (am != null) am.cancel(pi);
                pi.cancel();
            } catch (Exception ignored) {
            }
        }
        prefs(c).edit().putString(TASK_CODES, "").apply();
    }

    private static int piFlags() {
        int f = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) f |= PendingIntent.FLAG_IMMUTABLE;
        return f;
    }

    private static int codeFor(String id, boolean early) {
        int h = id.hashCode();
        if (h < 0) h = -h;
        return 100000 + (h % 100000) * 2 + (early ? 1 : 0);
    }

    private static void setAt(Context c, int req, String title, String hhmm, long at, boolean early) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Intent i = new Intent(c, ReminderReceiver.class);
        i.putExtra("task", true);
        i.putExtra("title", title == null ? "" : title);
        i.putExtra("hhmm", hhmm);
        i.putExtra("early", early);
        PendingIntent pi = PendingIntent.getBroadcast(c, req, i, piFlags());
        boolean exact = true;
        if (Build.VERSION.SDK_INT >= 31) exact = am.canScheduleExactAlarms();
        try {
            if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        }
    }

    /** اليوم الحالي بالميلي ثانية لوقت HH:MM (0 لو الوقت غلط). */
    static long atToday(String hhmm) {
        int[] hm = parse(hhmm);
        if (hm == null) return 0;
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, hm[0]);
        cal.set(Calendar.MINUTE, hm[1]);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    private static void set(Context c, int req, String hhmm, boolean checkIn) {
        long at = nextTrigger(hhmm);
        if (at <= 0) return;
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = pending(c, req, hhmm, checkIn);
        boolean exact = true;
        if (Build.VERSION.SDK_INT >= 31) exact = am.canScheduleExactAlarms();
        try {
            if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        }
    }

    static PendingIntent pending(Context c, int req, String hhmm, boolean checkIn) {
        Intent i = new Intent(c, ReminderReceiver.class);
        i.putExtra("hhmm", hhmm);
        i.putExtra("checkIn", checkIn);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, req, i, flags);
    }

    static void cancel(Context c, int req) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = pending(c, req, "", true);
        am.cancel(pi);
        pi.cancel();
    }

    /** Milliseconds until the next HH:MM minus the lead time; tomorrow if that has passed. */
    static long nextTrigger(String hhmm) {
        int[] hm = parse(hhmm);
        if (hm == null) return 0;
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, hm[0]);
        cal.set(Calendar.MINUTE, hm[1]);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        long at = cal.getTimeInMillis() - LEAD_MINUTES * 60_000L;
        long now = System.currentTimeMillis();
        if (at <= now + 1000) at += 24L * 60L * 60L * 1000L;
        return at;
    }

    static int[] parse(String hhmm) {
        if (hhmm == null) return null;
        String s = hhmm.trim();
        int c = s.indexOf(':');
        if (c <= 0) return null;
        try {
            int h = Integer.parseInt(s.substring(0, c));
            int m = Integer.parseInt(s.substring(c + 1));
            if (h < 0 || h > 23 || m < 0 || m > 59) return null;
            return new int[]{h, m};
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static String todayKey() {
        Calendar c = Calendar.getInstance();
        return c.get(Calendar.YEAR) + "-" + pad(c.get(Calendar.MONTH) + 1) + "-" + pad(c.get(Calendar.DAY_OF_MONTH));
    }

    private static String pad(int n) {
        return n < 10 ? "0" + n : String.valueOf(n);
    }
}
