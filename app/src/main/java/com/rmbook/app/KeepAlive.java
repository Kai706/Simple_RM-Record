package com.rmbook.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

/**
 * Keeps the app's process running with a small, silent notification, so that closing the app
 * (swiping it away) or the phone's battery saver does not stop the TNG / bank notification reader.
 */
public class KeepAlive extends Service {
    private static final String CHANNEL = "keep_alive";
    private static final int ID = 3001;
    private static final long CHECK_EVERY = 10 * 60 * 1000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Every 10 minutes: if the phone has silently dropped the notification reader, bind it again and catch up. */
    private final Runnable watchdog = new Runnable() {
        @Override
        public void run() {
            try {
                if (Store.notifEnabled(KeepAlive.this)) {
                    if (!TxnListener.isLive()) TxnListener.forceRebind(KeepAlive.this);
                    else TxnListener.rescan();
                }
            } catch (Exception ignored) { }
            handler.postDelayed(this, CHECK_EVERY);
        }
    };

    static boolean wanted(Context c) {
        return c.getSharedPreferences("cfg", Context.MODE_PRIVATE).getBoolean("keep_alive", true);
    }

    static void set(Context c, boolean on) {
        c.getSharedPreferences("cfg", Context.MODE_PRIVATE).edit().putBoolean("keep_alive", on).apply();
        if (on) start(c); else c.stopService(new Intent(c, KeepAlive.class));
    }

    /** Safe to call from anywhere: if the phone does not allow starting it right now, it is simply skipped. */
    static void start(Context c) {
        if (!wanted(c)) return;
        try {
            Intent i = new Intent(c, KeepAlive.class);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
        } catch (Exception ignored) { }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!wanted(this)) { stopSelf(); return START_NOT_STICKY; }
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26 && nm != null && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "后台记账（常驻）", NotificationManager.IMPORTANCE_MIN);
            ch.setDescription("让手机不要关掉自动记账。可以在 App 设置里关掉。");
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 3, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        Notification n = b.setSmallIcon(R.drawable.ic_stat_wallet)
                .setColor(0xFF2A9D8F)
                .setContentTitle("绵羊记账正在帮你记账")
                .setContentText("TNG 和银行的通知会自动记下来")
                .setContentIntent(pi)
                .setOngoing(true)
                .setShowWhen(false)
                .build();
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            else startForeground(ID, n);
        } catch (Exception e) {
            stopSelf();
            return START_NOT_STICKY;
        }
        handler.removeCallbacks(watchdog);
        handler.postDelayed(watchdog, 15000);
        return START_STICKY;
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // the app was swiped away: make sure we keep running
        start(this);
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(watchdog);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
