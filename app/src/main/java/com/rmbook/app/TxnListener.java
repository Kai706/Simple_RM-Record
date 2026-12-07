package com.rmbook.app;

import android.app.Notification;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.util.Log;

import org.json.JSONObject;

import java.util.Collections;
import java.util.regex.Pattern;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reads notifications from the apps the user chose (TNG, banks, SMS) and queues them.
 * Nothing is parsed or sent anywhere here: the page reads the queue and decides what is a transaction.
 */
public class TxnListener extends NotificationListenerService {
    private static final String TAG = "RMBook";

    /** Last text seen per notification key, so an update of the same notification is not queued twice. */
    private static final Map<String, String> LAST = Collections.synchronizedMap(new LinkedHashMap<String, String>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
            return size() > 200;
        }
    });

    private static final Pattern MONEY = Pattern.compile("(?i)(rm|myr)\\s*[-+]?\\s*\\d");

    @Override
    public void onListenerConnected() {
        Diag.connected(this, true);
        KeepAlive.start(this);
        // the listener runs all day, so it is a good place to make sure the evening reminder is armed
        try { Reminder.schedule(this); } catch (Exception ignored) { }
    }

    @Override
    public void onListenerDisconnected() {
        Diag.connected(this, false);
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            if (sbn == null) return;
            String pkg = sbn.getPackageName();
            if (pkg == null || pkg.equals(getPackageName())) return;
            Diag.seen(this, pkg, sbn.getPostTime());
            if (!Store.getMonitored(this).contains(pkg)) return;
            Notification n = sbn.getNotification();
            if (n == null) return;
            Bundle ex = n.extras;
            if (ex == null) { Diag.log(this, pkg, "", sbn.getPostTime(), "没有内容"); return; }

            String title = str(ex.getCharSequence(Notification.EXTRA_TITLE));
            String text = str(ex.getCharSequence(Notification.EXTRA_BIG_TEXT));
            if (text.isEmpty()) text = str(ex.getCharSequence(Notification.EXTRA_TEXT));
            CharSequence[] lines = ex.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
            if (lines != null) {
                StringBuilder sb = new StringBuilder(text);
                for (CharSequence l : lines) if (l != null) sb.append('\n').append(l);
                text = sb.toString();
            }
            text = text.trim();
            if (title.isEmpty() && text.isEmpty()) { Diag.log(this, pkg, "", sbn.getPostTime(), "没有文字"); return; }
            // Some apps post each transaction as a "group summary". Keep those when they carry an amount;
            // a summary that just repeats a transaction is dropped later as a duplicate.
            if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0 && !MONEY.matcher(title + " " + text).find()) {
                Diag.log(this, pkg, title, sbn.getPostTime(), "汇总通知，没有金额"); return;
            }

            String sig = title + "|" + text;
            String prev = LAST.put(sbn.getKey(), sig);
            if (sig.equals(prev)) { Diag.log(this, pkg, title, sbn.getPostTime(), "同一条通知更新，跳过"); return; }

            JSONObject o = new JSONObject();
            o.put("pkg", pkg);
            o.put("app", Store.appLabel(this, pkg));
            o.put("title", title);
            o.put("text", text);
            o.put("time", sbn.getPostTime());
            Store.appendNotif(this, o);
            Diag.log(this, pkg, title, sbn.getPostTime(), "已收下");
            MainActivity.onNotifQueued();
        } catch (Throwable t) {
            Log.w(TAG, "notification skipped", t);
        }
    }

    private static String str(CharSequence c) {
        return c == null ? "" : c.toString();
    }
}
