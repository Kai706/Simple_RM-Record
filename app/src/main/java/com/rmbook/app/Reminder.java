package com.rmbook.app;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Every evening (20:00 by default) checks whether today has transactions waiting in 待确认,
 * and if so posts one notification. Also re-arms itself after reboot, app update and clock changes.
 */
public class Reminder extends BroadcastReceiver {
    static final String ACTION = "com.rmbook.app.REMIND";
    private static final String CHANNEL = "daily_pending";
    private static final int NOTIF_ID = 2001;

    private static final Pattern MONEY = Pattern.compile("(?i)(rm|myr)\\s*[-+]?\\s*\\d");
    private static final Pattern NOT_TXN = Pattern.compile("(?i)(\\btac\\b|\\botp\\b|\\bpin\\b|验证码|verification|code is|promo|cashback up to|\\bdeal\\b|\\boffer\\b|voucher|unsuccessful|failed|declined|request(ed)? (rm|myr)|meminta)");

    @Override
    public void onReceive(Context c, Intent i) {
        String a = i == null ? null : i.getAction();
        if (ACTION.equals(a)) {
            try { check(c, false); } catch (Exception ignored) { }
        }
        schedule(c); // ACTION, BOOT_COMPLETED, MY_PACKAGE_REPLACED, TIME_SET, TIMEZONE_CHANGED
        if ("android.intent.action.BOOT_COMPLETED".equals(a) || "android.intent.action.MY_PACKAGE_REPLACED".equals(a)) {
            KeepAlive.start(c);
            // after an update some phones leave the notification reader unbound — bind it again straight away
            if ("android.intent.action.MY_PACKAGE_REPLACED".equals(a) && Store.notifEnabled(c)) TxnListener.forceRebind(c);
        }
    }

    // ---------- settings (kept in SharedPreferences so this works without opening the app) ----------
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("cfg", Context.MODE_PRIVATE); }
    static boolean isOn(Context c) { return prefs(c).getBoolean("remind_on", true); }
    static int hour(Context c) { return prefs(c).getInt("remind_h", 20); }
    static int minute(Context c) { return prefs(c).getInt("remind_m", 0); }

    static void set(Context c, boolean on, int h, int m) {
        prefs(c).edit().putBoolean("remind_on", on).putInt("remind_h", Math.max(0, Math.min(23, h))).putInt("remind_m", Math.max(0, Math.min(59, m))).apply();
        schedule(c);
    }

    static boolean canPost(Context c) {
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) return false;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        return nm == null || nm.areNotificationsEnabled();
    }

    // ---------- alarm ----------
    private static PendingIntent alarmIntent(Context c) {
        Intent i = new Intent(c, Reminder.class).setAction(ACTION);
        return PendingIntent.getBroadcast(c, 1, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void schedule(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (am == null) return;
        PendingIntent pi = alarmIntent(c);
        am.cancel(pi);
        if (!isOn(c)) return;
        Calendar t = Calendar.getInstance();
        t.set(Calendar.HOUR_OF_DAY, hour(c));
        t.set(Calendar.MINUTE, minute(c));
        t.set(Calendar.SECOND, 0);
        t.set(Calendar.MILLISECOND, 0);
        if (t.getTimeInMillis() <= System.currentTimeMillis() + 1000) t.add(Calendar.DAY_OF_MONTH, 1);
        long at = t.getTimeInMillis();
        try {
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        } catch (SecurityException e) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        }
    }

    // ---------- what is waiting today ----------
    private static long todayStart() {
        Calendar t = Calendar.getInstance();
        t.set(Calendar.HOUR_OF_DAY, 0);
        t.set(Calendar.MINUTE, 0);
        t.set(Calendar.SECOND, 0);
        t.set(Calendar.MILLISECOND, 0);
        return t.getTimeInMillis();
    }

    /** Lines describing today's waiting transactions: ones already in 待确认, plus bank/TNG notifications the app has not opened yet. */
    static List<String> pendingToday(Context c) {
        long t0 = todayStart();
        List<String> out = new ArrayList<>();
        boolean auto = false;
        try {
            String raw = Store.readData(c);
            if (raw != null && !raw.isEmpty()) {
                JSONObject o = new JSONObject(raw);
                JSONObject st = o.optJSONObject("settings");
                auto = st != null && st.optBoolean("autoConfirm", false);
                JSONArray tx = o.optJSONArray("txns");
                if (tx != null) for (int k = 0; k < tx.length(); k++) {
                    JSONObject t = tx.optJSONObject(k);
                    if (t == null || !"pending".equals(t.optString("status")) || t.optLong("t") < t0) continue;
                    String note = t.optString("note", "").trim();
                    out.add((note.isEmpty() ? "一笔交易" : note) + " MYR " + String.format(Locale.US, "%.2f", t.optLong("amt") / 100.0));
                }
            }
        } catch (Exception ignored) { }
        if (!auto) {
            try {
                JSONArray q = new JSONArray(Store.peekNotifs(c));
                for (int k = 0; k < q.length(); k++) {
                    JSONObject n = q.optJSONObject(k);
                    if (n == null || n.optLong("time") < t0) continue;
                    String s = n.optString("title", "") + " " + n.optString("text", "");
                    if (!MONEY.matcher(s).find() || NOT_TXN.matcher(s).find()) continue;
                    out.add(n.optString("app", "通知") + " 的一笔新交易");
                }
            } catch (Exception ignored) { }
        }
        return out;
    }

    /** Posts the reminder if anything is waiting (or always, for the 试一下 button). Returns how many are waiting. */
    static int check(Context c, boolean test) {
        List<String> items = pendingToday(c);
        if (items.isEmpty() && !test) return 0;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null || !canPost(c)) return items.size();
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, c.getString(R.string.remind_channel), NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("每晚提醒你确认当天还没确认的交易");
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(c, MainActivity.class).putExtra("open", "inbox").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 2, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String title, text;
        if (items.isEmpty()) {
            title = "提醒测试";
            text = "今天没有待确认的交易。之后每晚到点，有待确认的才会提醒你。";
        } else {
            title = "今天还有 " + items.size() + " 笔交易待确认";
            StringBuilder b = new StringBuilder();
            for (int k = 0; k < Math.min(3, items.size()); k++) { if (k > 0) b.append("、"); b.append(items.get(k)); }
            if (items.size() > 3) b.append(" 等");
            text = b.toString();
        }
        Notification.Builder nb = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CHANNEL) : new Notification.Builder(c);
        nb.setSmallIcon(R.drawable.ic_stat_wallet)
                .setColor(0xFF2A9D8F)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text + (items.isEmpty() ? "" : "\n点开确认一下，账目才准。")))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setShowWhen(true);
        try { nm.notify(NOTIF_ID, nb.build()); } catch (SecurityException ignored) { }
        return items.size();
    }
}
