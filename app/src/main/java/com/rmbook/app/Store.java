package com.rmbook.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Files on the phone: the ledger (data.json), a backup of the previous save, and the notification queue. */
final class Store {
    private static final Object LOCK = new Object();
    private static final String DATA = "data.json", BAK = "data.bak.json", TMP = "data.json.tmp", QUEUE = "queue.jsonl";
    private static final int MAX_QUEUE = 300;

    private Store() { }

    // ---------- ledger ----------
    static String readData(Context c) {
        synchronized (LOCK) {
            File f = new File(c.getFilesDir(), DATA);
            if (!f.exists()) f = new File(c.getFilesDir(), BAK);
            if (!f.exists()) return "";
            try { return readFile(f); } catch (IOException e) { return ""; }
        }
    }

    static boolean writeData(Context c, String json) {
        if (json == null || json.isEmpty()) return false;
        synchronized (LOCK) {
            File dir = c.getFilesDir();
            File f = new File(dir, DATA), tmp = new File(dir, TMP), bak = new File(dir, BAK);
            try (FileOutputStream os = new FileOutputStream(tmp)) {
                os.write(json.getBytes(StandardCharsets.UTF_8));
                os.getFD().sync();
            } catch (IOException e) {
                return false;
            }
            // rename() replaces the target on Android, so the previous save becomes the backup.
            if (f.exists() && !f.renameTo(bak)) return tmp.renameTo(f);
            return tmp.renameTo(f);
        }
    }

    // ---------- notification queue (written by TxnListener, read by the page) ----------
    static void appendNotif(Context c, JSONObject o) {
        synchronized (LOCK) {
            List<String> lines = queueLines(c);
            lines.add(o.toString());
            while (lines.size() > MAX_QUEUE) lines.remove(0);
            writeQueue(c, lines);
        }
    }

    static String peekNotifs(Context c) {
        synchronized (LOCK) {
            JSONArray a = new JSONArray();
            for (String line : queueLines(c)) {
                try { a.put(new JSONObject(line)); } catch (JSONException ignored) { }
            }
            return a.toString();
        }
    }

    static void ackNotifs(Context c, int n) {
        if (n <= 0) return;
        synchronized (LOCK) {
            List<String> lines = queueLines(c);
            writeQueue(c, n >= lines.size() ? new ArrayList<String>() : new ArrayList<>(lines.subList(n, lines.size())));
        }
    }

    /** Valid JSON lines only, so peek and ack always count the same entries. */
    private static List<String> queueLines(Context c) {
        List<String> out = new ArrayList<>();
        File f = new File(c.getFilesDir(), QUEUE);
        if (!f.exists()) return out;
        try {
            for (String line : readFile(f).split("\n")) {
                String t = line.trim();
                if (t.isEmpty()) continue;
                try { new JSONObject(t); out.add(t); } catch (JSONException ignored) { }
            }
        } catch (IOException ignored) { }
        return out;
    }

    private static void writeQueue(Context c, List<String> lines) {
        File f = new File(c.getFilesDir(), QUEUE);
        StringBuilder sb = new StringBuilder();
        for (String l : lines) sb.append(l).append('\n');
        try (FileOutputStream os = new FileOutputStream(f, false)) {
            os.write(sb.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) { }
    }

    // ---------- which apps to watch ----------
    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("cfg", Context.MODE_PRIVATE);
    }

    static void setMonitored(Context c, String json) {
        prefs(c).edit().putString("monitored", json == null ? "[]" : json).apply();
    }

    static Set<String> getMonitored(Context c) {
        Set<String> s = new HashSet<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("monitored", "[]"));
            for (int i = 0; i < a.length(); i++) s.add(a.optString(i));
        } catch (JSONException ignored) { }
        return s;
    }

    // ---------- notifications already queued (so a later scan does not queue them again) ----------
    private static final int SEEN_MAX = 400;

    static synchronized boolean wasSeen(Context c, String id) {
        return c.getSharedPreferences("seen", Context.MODE_PRIVATE).getString("ids", "").contains("\n" + id + "\n");
    }

    static synchronized void markSeen(Context c, String id) {
        android.content.SharedPreferences p = c.getSharedPreferences("seen", Context.MODE_PRIVATE);
        String all = p.getString("ids", "\n");
        if (all.contains("\n" + id + "\n")) return;
        all = all + id + "\n";
        String[] parts = all.split("\n");
        if (parts.length > SEEN_MAX) {
            StringBuilder b = new StringBuilder("\n");
            for (int i = parts.length - SEEN_MAX; i < parts.length; i++) if (!parts[i].isEmpty()) b.append(parts[i]).append('\n');
            all = b.toString();
        }
        p.edit().putString("ids", all).apply();
    }

    /** Has the user given this app notification access (in the phone's settings)? */
    static boolean notifEnabled(Context c) {
        String flat = android.provider.Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        return flat != null && flat.contains(c.getPackageName());
    }

    static String appLabel(Context c, String pkg) {
        try {
            PackageManager pm = c.getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            return String.valueOf(pm.getApplicationLabel(ai));
        } catch (Exception e) {
            return pkg;
        }
    }

    // ---------- helpers ----------
    static String readFile(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            return readAll(in);
        }
    }

    static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        return new String(bo.toByteArray(), StandardCharsets.UTF_8);
    }
}
