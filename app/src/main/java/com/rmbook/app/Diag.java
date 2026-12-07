package com.rmbook.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * A small on-phone record of what the notification listener sees, so "why was this not recorded?"
 * can be answered from the app's settings. Nothing here leaves the phone.
 */
final class Diag {
    private static final int MAX = 30;
    private Diag() { }

    private static SharedPreferences p(Context c) { return c.getSharedPreferences("diag", Context.MODE_PRIVATE); }

    static void connected(Context c, boolean on) {
        p(c).edit().putBoolean("connected", on).putLong(on ? "connected_at" : "disconnected_at", System.currentTimeMillis()).apply();
    }

    /** Any notification from any app: proves the listener is alive. */
    static void seen(Context c, String pkg, long time) {
        p(c).edit().putString("last_pkg", pkg).putLong("last_time", time).apply();
    }

    /** What happened to a notification from a monitored app. */
    static synchronized void log(Context c, String pkg, String title, long time, String result) {
        try {
            JSONArray a = new JSONArray(p(c).getString("recent", "[]"));
            JSONObject o = new JSONObject();
            o.put("app", Store.appLabel(c, pkg));
            o.put("title", title == null ? "" : title.length() > 60 ? title.substring(0, 60) : title);
            o.put("time", time);
            o.put("result", result);
            JSONArray b = new JSONArray();
            b.put(o);
            for (int i = 0; i < a.length() && b.length() < MAX; i++) b.put(a.get(i));
            p(c).edit().putString("recent", b.toString()).apply();
        } catch (Exception ignored) { }
    }

    static String report(Context c) {
        try {
            SharedPreferences s = p(c);
            JSONObject o = new JSONObject();
            o.put("connected", s.getBoolean("connected", false));
            o.put("connectedAt", s.getLong("connected_at", 0));
            o.put("disconnectedAt", s.getLong("disconnected_at", 0));
            String pkg = s.getString("last_pkg", "");
            o.put("lastApp", pkg.isEmpty() ? "" : Store.appLabel(c, pkg));
            o.put("lastTime", s.getLong("last_time", 0));
            o.put("recent", new JSONArray(s.getString("recent", "[]")));
            return o.toString();
        } catch (Exception e) {
            return "{}";
        }
    }
}
