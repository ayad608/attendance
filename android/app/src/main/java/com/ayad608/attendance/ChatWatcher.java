package com.ayad608.attendance;

import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

/** Keeps a free, battery-cheap watch on the staff chat: a 15-minute periodic job. */
public class ChatWatcher {

    static final String PREFS = "nrc_chat";
    static final int JOB_ID = 4211;
    static final String KEY = "AIzaSyAYHmXRlsIWDQcXl0guPznWPHzWSyTHeG0";
    static final String PROJECT = "quotes-nr";

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Called once at login: turns the credentials into a refresh token and forgets the password. */
    static boolean start(Context c, String email, String password) {
        try {
            String body = "email=" + URLEncoder.encode(email, "UTF-8")
                    + "&password=" + URLEncoder.encode(password, "UTF-8")
                    + "&returnSecureToken=true";
            String json = post("https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=" + KEY, body);
            org.json.JSONObject o = new org.json.JSONObject(json);
            String refresh = o.optString("refreshToken", "");
            String uid = o.optString("localId", "");
            String token = o.optString("idToken", "");
            if (refresh.isEmpty()) return false;
            prefs(c).edit().putString("refresh", refresh).putString("uid", uid)
                    .putString("token", token).putLong("tokenAt", System.currentTimeMillis()).apply();
            schedule(c);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static void stop(Context c) {
        prefs(c).edit().remove("refresh").remove("token").remove("uid").apply();
        JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js != null) js.cancel(JOB_ID);
    }

    static void schedule(Context c) {
        if (prefs(c).getString("refresh", "").isEmpty()) return;
        JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(c, ChatJobService.class))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(15 * 60 * 1000L)
                .setPersisted(true)
                .build();
        js.schedule(job);
    }

    /** A fresh ID token, refreshing the stored one when it is older than 50 minutes. */
    static String token(Context c) {
        SharedPreferences p = prefs(c);
        String tok = p.getString("token", "");
        long at = p.getLong("tokenAt", 0);
        if (!tok.isEmpty() && System.currentTimeMillis() - at < 50 * 60 * 1000L) return tok;
        String refresh = p.getString("refresh", "");
        if (refresh.isEmpty()) return "";
        try {
            String body = "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(refresh, "UTF-8");
            String json = post("https://securetoken.googleapis.com/v1/token?key=" + KEY, body);
            org.json.JSONObject o = new org.json.JSONObject(json);
            tok = o.optString("id_token", "");
            String nr = o.optString("refresh_token", refresh);
            if (tok.isEmpty()) return "";
            p.edit().putString("token", tok).putLong("tokenAt", System.currentTimeMillis())
                    .putString("refresh", nr).apply();
            return tok;
        } catch (Exception e) {
            return "";
        }
    }

    /** Newest message in the staff chat, or null. */
    static String[] newest(Context c, String idToken) {
        try {
            String url = "https://firestore.googleapis.com/v1/projects/" + PROJECT
                    + "/databases/(default)/documents:runQuery";
            String body = "{\"structuredQuery\":{\"from\":[{\"collectionId\":\"chat\"}],"
                    + "\"orderBy\":[{\"field\":{\"fieldPath\":\"at\"},\"direction\":\"DESCENDING\"}],\"limit\":1}}";
            String json = postAuth(url, body, idToken);
            org.json.JSONArray arr = new org.json.JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                org.json.JSONObject row = arr.optJSONObject(i);
                if (row == null) continue;
                org.json.JSONObject doc = row.optJSONObject("document");
                if (doc == null) continue;
                org.json.JSONObject f = doc.optJSONObject("fields");
                if (f == null) continue;
                String at = f.optJSONObject("at") == null ? "" : f.optJSONObject("at").optString("timestampValue", "");
                String uid = f.optJSONObject("uid") == null ? "" : f.optJSONObject("uid").optString("stringValue", "");
                String name = f.optJSONObject("name") == null ? "" : f.optJSONObject("name").optString("stringValue", "");
                String text = f.optJSONObject("text") == null ? "" : f.optJSONObject("text").optString("stringValue", "");
                return new String[]{at, uid, name, text};
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /** Newest assigned task for this user: {at, title, status, id} or null. */
    static String[] newestTask(Context c, String idToken, String uid) {
        try {
            String url = "https://firestore.googleapis.com/v1/projects/" + PROJECT
                    + "/databases/(default)/documents:runQuery";
            String body = "{\"structuredQuery\":{\"from\":[{\"collectionId\":\"tasks\"}],"
                    + "\"where\":{\"fieldFilter\":{\"field\":{\"fieldPath\":\"uid\"},\"op\":\"EQUAL\","
                    + "\"value\":{\"stringValue\":\"" + uid + "\"}}},\"limit\":20}}";
            String json = postAuth(url, body, idToken);
            org.json.JSONArray arr = new org.json.JSONArray(json);
            String[] best = null;
            long bestAt = 0;
            for (int i = 0; i < arr.length(); i++) {
                org.json.JSONObject row = arr.optJSONObject(i);
                if (row == null) continue;
                org.json.JSONObject doc = row.optJSONObject("document");
                if (doc == null) continue;
                org.json.JSONObject f = doc.optJSONObject("fields");
                if (f == null) continue;
                String at = f.optJSONObject("at") == null ? "" : f.optJSONObject("at").optString("timestampValue", "");
                long t = ChatJobService.parseMillis(at);
                if (t <= bestAt) continue;
                bestAt = t;
                String title = f.optJSONObject("title") == null ? "" : f.optJSONObject("title").optString("stringValue", "");
                String status = f.optJSONObject("status") == null ? "" : f.optJSONObject("status").optString("stringValue", "");
                String id = doc.optString("name", "");
                best = new String[]{at, title, status, id};
            }
            return best;
        } catch (Exception ignored) {
        }
        return null;
    }

    static String post(String url, String body) throws Exception {
        return postAuth(url, body, null);
    }

    static String postAuth(String url, String body, String bearer) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(15000);
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/json");
        if (bearer != null && !bearer.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + bearer);
        OutputStream os = c.getOutputStream();
        os.write(body.getBytes("UTF-8"));
        os.close();
        InputStream in = c.getResponseCode() >= 400 ? c.getErrorStream() : c.getInputStream();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return bo.toString("UTF-8");
    }
}
