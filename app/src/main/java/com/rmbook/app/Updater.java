package com.rmbook.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * In-app updates. Every build is also published to a small public repo that only holds the APK,
 * so the phone can check and download without logging in to GitHub.
 */
final class Updater {
    static final String REPO = "Kai706/SheepBook-Releases";
    private static final String API = "https://api.github.com/repos/" + REPO + "/releases/latest";

    interface Progress { void at(int pct); }

    private Updater() { }

    /** 1.02.03 > 1.2.1 etc. A leading "v" is ignored. */
    static int compare(String a, String b) {
        String[] x = clean(a).split("\\."), y = clean(b).split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? num(x[i]) : 0, q = i < y.length ? num(y[i]) : 0;
            if (p != q) return p < q ? -1 : 1;
        }
        return 0;
    }
    private static String clean(String v) { return v == null ? "0" : v.trim().replaceFirst("^[vV]", ""); }
    private static int num(String s) { try { return Integer.parseInt(s.replaceAll("\\D", "")); } catch (Exception e) { return 0; } }

    /** {version, notes, url, size} of the newest published build. */
    static JSONObject latest() throws Exception {
        HttpURLConnection con = (HttpURLConnection) new URL(API).openConnection();
        con.setRequestProperty("Accept", "application/vnd.github+json");
        con.setRequestProperty("User-Agent", "SheepBook-Android");
        con.setConnectTimeout(12000);
        con.setReadTimeout(15000);
        int code = con.getResponseCode();
        if (code == 404) throw new IOException("还没有发布过安装包");
        if (code != 200) throw new IOException("GitHub 返回 " + code);
        JSONObject r = new JSONObject(readAll(con.getInputStream()));
        con.disconnect();
        JSONObject out = new JSONObject();
        out.put("version", clean(r.optString("tag_name", "0")));
        out.put("notes", r.optString("body", "").trim());
        JSONArray as = r.optJSONArray("assets");
        if (as != null) for (int i = 0; i < as.length(); i++) {
            JSONObject a = as.optJSONObject(i);
            if (a != null && a.optString("name", "").toLowerCase().endsWith(".apk")) {
                out.put("url", a.optString("browser_download_url", ""));
                out.put("size", a.optLong("size"));
                break;
            }
        }
        if (out.optString("url", "").isEmpty()) throw new IOException("新版本里没有安装包");
        return out;
    }

    static File apkFile(Context c, String version) {
        return new File(new File(c.getCacheDir(), "update"), "SheepBook-" + clean(version) + ".apk");
    }

    static boolean isDownloaded(Context c, JSONObject rel) {
        File f = apkFile(c, rel.optString("version"));
        long size = rel.optLong("size");
        return f.exists() && f.length() > 0 && (size <= 0 || f.length() == size);
    }

    static boolean onMeteredNetwork(Context c) {
        ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
        return cm == null || cm.isActiveNetworkMetered();
    }

    static File download(Context c, JSONObject rel, Progress p) throws Exception {
        File f = apkFile(c, rel.optString("version"));
        if (isDownloaded(c, rel)) return f;
        File dir = f.getParentFile();
        if (dir != null) {
            if (!dir.exists() && !dir.mkdirs()) throw new IOException("没有缓存空间");
            File[] old = dir.listFiles();
            if (old != null) for (File o : old) if (!o.equals(f)) o.delete();
        }
        File part = new File(f.getPath() + ".part");
        HttpURLConnection con = (HttpURLConnection) new URL(rel.getString("url")).openConnection();
        con.setRequestProperty("User-Agent", "SheepBook-Android");
        con.setInstanceFollowRedirects(true);
        con.setConnectTimeout(15000);
        con.setReadTimeout(30000);
        if (con.getResponseCode() != 200) throw new IOException("下载失败（" + con.getResponseCode() + "）");
        long total = con.getContentLength() > 0 ? con.getContentLength() : rel.optLong("size");
        try (InputStream in = con.getInputStream(); OutputStream os = new FileOutputStream(part)) {
            byte[] buf = new byte[64 * 1024];
            long got = 0; int n, last = -1;
            while ((n = in.read(buf)) > 0) {
                os.write(buf, 0, n);
                got += n;
                if (total > 0 && p != null) {
                    int pct = (int) (got * 100 / total);
                    if (pct != last && pct % 5 == 0) { last = pct; p.at(pct); }
                }
            }
        } finally {
            con.disconnect();
        }
        if (!part.renameTo(f)) throw new IOException("保存安装包失败");
        return f;
    }

    /** Opens the system installer. Returns false if the phone first needs "安装未知应用" allowed for this app. */
    static boolean install(Activity a, File f) {
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            try {
                a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName())));
            } catch (Exception ignored) { }
            return false;
        }
        Uri u = FileProvider.getUriForFile(a, a.getPackageName() + ".files", f);
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(u, "application/vnd.android.package-archive");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        a.startActivity(i);
        return true;
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[16 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        in.close();
        return new String(bo.toByteArray(), StandardCharsets.UTF_8);
    }
}
