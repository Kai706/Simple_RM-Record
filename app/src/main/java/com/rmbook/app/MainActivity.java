package com.rmbook.app;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.speech.RecognizerIntent;
import android.util.Base64;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The whole UI is the same page as the web version (assets/index.html), shown in a WebView.
 * This class gives that page what a web page cannot do: read notifications, use the camera,
 * recognise text on the phone, use speech recognition and save files.
 */
public class MainActivity extends Activity {
    private static final int REQ_CAMERA = 11, REQ_GALLERY = 12, REQ_VOICE = 13, REQ_FILE = 14, REQ_POST = 15;
    private static WeakReference<MainActivity> current = new WeakReference<>(null);

    private WebView web;
    private FrameLayout root;
    private boolean pageReady = false;
    private Uri photoUri;
    private List<Uri> pendingImages;
    private String pendingText;
    private String pendingOpen;
    private JSONObject update;          // newest release found by the update check
    private ValueCallback<Uri[]> fileCallback;
    private TextRecognizer recognizer;

    // ---------- lifecycle ----------
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        current = new WeakReference<>(this);
        if (state != null) photoUri = state.getParcelable("photoUri");

        root = new FrameLayout(this);
        root.setBackgroundColor(isDark() ? 0xFF0B0D14 : 0xFFF3F4F9);
        web = new WebView(this);
        web.setBackgroundColor(Color.TRANSPARENT);
        root.addView(web, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);
        setupSystemBars(root);
        final long t0 = SystemClock.uptimeMillis();
        root.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                if (!pageReady && SystemClock.uptimeMillis() - t0 < 1500) return false;
                root.getViewTreeObserver().removeOnPreDrawListener(this);
                return true;
            }
        });
        Reminder.schedule(this);
        KeepAlive.start(this);
        pendingOpen = getIntent() == null ? null : getIntent().getStringExtra("open");

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true); // the page lives in file:///android_asset/
        s.setAllowContentAccess(true);
        s.setTextZoom(100);

        web.addJavascriptInterface(new Bridge(), "Android");
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri u = request.getUrl();
                if ("file".equals(u.getScheme())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) { }
                return true; // never navigate the app page away
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                pageReady = true;
                if (pendingImages != null) { List<Uri> l = pendingImages; pendingImages = null; runOcrBatch(l); }
                if (pendingText != null) { String t = pendingText; pendingText = null; jsCall("__onSharedText", t); }
                if (pendingOpen != null) { String o = pendingOpen; pendingOpen = null; jsCall("__openTab", o); }
                root.invalidate();
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                try {
                    // WebView's own intent only uses the first accept type, which greys out .csv / some .json files.
                    // Images keep the normal picker; anything else opens the file browser with every file selectable.
                    boolean images = false;
                    String[] acc = params.getAcceptTypes();
                    if (acc != null && acc.length > 0) { images = true; for (String a : acc) if (a == null || !a.startsWith("image/")) { images = false; break; } }
                    Intent pick;
                    if (images) pick = params.createIntent();
                    else {
                        pick = new Intent(Intent.ACTION_GET_CONTENT);
                        pick.addCategory(Intent.CATEGORY_OPENABLE);
                        pick.setType("*/*");
                        if (params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) pick.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                    }
                    startActivityForResult(pick, REQ_FILE);
                } catch (Exception e) {
                    fileCallback = null;
                    return false;
                }
                return true;
            }
        });

        handleShare(getIntent());
        web.loadUrl("file:///android_asset/index.html");
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (photoUri != null) out.putParcelable("photoUri", photoUri);
    }

    @Override
    protected void onResume() {
        super.onResume();
        current = new WeakReference<>(this);
        web.onResume();
        if (pageReady) js("window.__onResume&&__onResume()");
    }

    @Override
    protected void onPause() {
        web.onPause();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (recognizer != null) recognizer.close();
        web.destroy();
        super.onDestroy();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleShare(intent);
        String open = intent == null ? null : intent.getStringExtra("open");
        if (open != null) { if (pageReady) jsCall("__openTab", open); else pendingOpen = open; }
    }

    @Override
    public void onBackPressed() {
        if (!pageReady) { super.onBackPressed(); return; }
        web.evaluateJavascript("window.__onBack?__onBack():false", value -> {
            if (!"true".equals(value)) defaultBack();
        });
    }

    private void defaultBack() {
        super.onBackPressed();
    }

    /** Called from TxnListener when a new notification was queued. */
    static void onNotifQueued() {
        MainActivity a = current.get();
        if (a != null && a.pageReady) a.js("window.__onNotif&&__onNotif()");
    }

    // ---------- system bars ----------
    private boolean isDark() {
        return (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    private void setupSystemBars(View root) {
        Window w = getWindow();
        boolean dark = isDark();
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            w.setStatusBarColor(Color.TRANSPARENT);
            w.setNavigationBarColor(Color.TRANSPARENT);
            WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                c.setSystemBarsAppearance(dark ? 0 : mask, mask);
            }
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                Insets i = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime() | WindowInsets.Type.displayCutout());
                v.setPadding(i.left, i.top, i.right, i.bottom);
                return WindowInsets.CONSUMED;
            });
        } else {
            int bg = dark ? 0xFF0B0D14 : 0xFFF3F4F9;
            w.setStatusBarColor(bg);
            w.setNavigationBarColor(bg);
            View decor = w.getDecorView();
            int flags = decor.getSystemUiVisibility();
            if (!dark) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            decor.setSystemUiVisibility(flags);
        }
    }

    // ---------- calling the page ----------
    private void js(String code) {
        runOnUiThread(() -> { if (web != null) web.evaluateJavascript(code, null); });
    }

    private void jsCall(String fn, String arg) {
        js("window." + fn + "&&" + fn + "(" + JSONObject.quote(arg == null ? "" : arg) + ")");
    }

    private void jsCall3(String fn, String arg, int i, int n) {
        js("window." + fn + "&&" + fn + "(" + JSONObject.quote(arg == null ? "" : arg) + "," + i + "," + n + ")");
    }

    private void showToast(String msg) {
        runOnUiThread(() -> Toast.makeText(this, msg, Toast.LENGTH_SHORT).show());
    }

    // ---------- shared screenshots / text ----------
    private void handleShare(Intent i) {
        if (i == null || i.getType() == null) return;
        if (Intent.ACTION_SEND_MULTIPLE.equals(i.getAction()) && i.getType().startsWith("image/")) {
            ArrayList<Uri> list = i.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (list == null || list.isEmpty()) return;
            if (pageReady) runOcrBatch(list); else pendingImages = list;
            return;
        }
        if (!Intent.ACTION_SEND.equals(i.getAction())) return;
        if (i.getType().startsWith("image/")) {
            Uri u = i.getParcelableExtra(Intent.EXTRA_STREAM);
            if (u == null) return;
            List<Uri> one = new ArrayList<>();
            one.add(u);
            if (pageReady) runOcrBatch(one); else pendingImages = one;
        } else if (i.getType().startsWith("text/")) {
            String t = i.getStringExtra(Intent.EXTRA_TEXT);
            if (t == null || t.trim().isEmpty()) return;
            if (pageReady) jsCall("__onSharedText", t); else pendingText = t;
        }
    }

    // ---------- camera / gallery / voice ----------
    private void takePhoto() {
        try {
            File dir = new File(getCacheDir(), "camera");
            if (!dir.exists() && !dir.mkdirs()) throw new IOException("no cache dir");
            File f = new File(dir, "shot.jpg");
            photoUri = FileProvider.getUriForFile(this, getPackageName() + ".files", f);
            Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            i.putExtra(MediaStore.EXTRA_OUTPUT, photoUri);
            i.setClipData(ClipData.newRawUri("", photoUri));
            i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivityForResult(i, REQ_CAMERA);
        } catch (ActivityNotFoundException e) {
            showToast("没有找到相机 App");
        } catch (Exception e) {
            showToast("打不开相机：" + e.getMessage());
        }
    }

    private void pickImage() {
        Intent i;
        if (Build.VERSION.SDK_INT >= 33) {
            i = new Intent(MediaStore.ACTION_PICK_IMAGES);
            i.putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, Math.min(20, MediaStore.getPickImagesMaxLimit()));
        } else {
            i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("image/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        }
        try {
            startActivityForResult(i, REQ_GALLERY);
        } catch (ActivityNotFoundException e) {
            Intent g = new Intent(Intent.ACTION_GET_CONTENT);
            g.setType("image/*");
            g.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
            try { startActivityForResult(g, REQ_GALLERY); } catch (Exception e2) { showToast("找不到相册"); }
        }
    }

    private void startVoice(String lang) {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        if (lang != null && !lang.isEmpty()) i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang);
        i.putExtra(RecognizerIntent.EXTRA_PROMPT, "说出消费，例如：午餐十五块，打车二十");
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
        try {
            startActivityForResult(i, REQ_VOICE);
        } catch (ActivityNotFoundException e) {
            jsCall("__onVoiceError", "这台手机没有语音识别服务。请安装或更新 Google App，或者用键盘上的麦克风键说话。");
        }
    }

    // ---------- in-app update helpers ----------
    private void runDownload(JSONObject rel, boolean manual) {
        try {
            updateState("downloading", manual, rel, "pct", "0");
            Updater.download(this, rel, pct -> updateState("downloading", manual, rel, "pct", String.valueOf(pct)));
            updateState("ready", manual, rel, null, null);
        } catch (Exception e) {
            updateState("error", manual, rel, "msg", e.getMessage() == null ? "下载失败" : e.getMessage());
        }
    }

    private void updateState(String state, boolean manual, JSONObject rel, String k, String v) {
        try {
            JSONObject o = new JSONObject();
            o.put("state", state);
            o.put("manual", manual);
            o.put("current", appVersion());
            if (rel != null) { o.put("version", rel.optString("version")); o.put("notes", rel.optString("notes")); o.put("size", rel.optLong("size")); }
            if (k != null) o.put(k, v);
            String js = o.toString();
            runOnUiThread(() -> { if (pageReady) jsCall("__onUpdate", js); });
        } catch (JSONException ignored) { }
    }

    private void openNotifAppSettings() {
        try {
            Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            startActivity(i);
        } catch (Exception e) {
            openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, true);
        }
    }

    private static final String[] ICON_KEYS = {"teal", "ledger", "sheep", "macaron", "shark", "mono", "mint", "glass"};

    private void applyAppIcon() {
        android.content.SharedPreferences p = getSharedPreferences("cfg", MODE_PRIVATE);
        String want = p.getString("icon_want", null), now = p.getString("icon_now", "teal");
        if (want == null || want.equals(now)) return;
        boolean known = false;
        for (String k : ICON_KEYS) if (k.equals(want)) known = true;
        if (!known) return;
        PackageManager pm = getPackageManager();
        try {
            // turn the new one on first, so there is never a moment without an icon
            pm.setComponentEnabledSetting(new ComponentName(this, getPackageName() + ".Ic_" + want),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
            for (String k : ICON_KEYS) if (!k.equals(want))
                pm.setComponentEnabledSetting(new ComponentName(this, getPackageName() + ".Ic_" + k),
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
            p.edit().putString("icon_now", want).apply();
        } catch (Exception ignored) { }
    }

    @Override
    protected void onStop() {
        super.onStop();
        applyAppIcon();
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        if (req == REQ_POST && pageReady) js("window.__onResume&&__onResume()");
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_FILE) {
            if (fileCallback != null) {
                fileCallback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(res, data));
                fileCallback = null;
            }
            return;
        }
        if (res != RESULT_OK) return;
        if (req == REQ_CAMERA && photoUri != null) {
            List<Uri> one = new ArrayList<>();
            one.add(photoUri);
            runOcrBatch(one);
        } else if (req == REQ_GALLERY && data != null) {
            List<Uri> list = new ArrayList<>();
            ClipData cd = data.getClipData();
            if (cd != null) for (int k = 0; k < cd.getItemCount() && list.size() < 20; k++) { Uri u = cd.getItemAt(k).getUri(); if (u != null) list.add(u); }
            if (list.isEmpty() && data.getData() != null) list.add(data.getData());
            if (!list.isEmpty()) runOcrBatch(list);
        } else if (req == REQ_VOICE && data != null) {
            ArrayList<String> r = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
            JSONArray a = new JSONArray();
            if (r != null) for (String s : r) a.put(s);
            jsCall("__onVoice", a.toString());
        }
    }

    // ---------- on-device text recognition ----------
    /** Recognise the images one after another; the page collects the results of all of them. */
    private void runOcrBatch(List<Uri> uris) {
        final List<Uri> list = new ArrayList<>(uris);
        ocrAt(list, 0);
    }

    private void ocrAt(List<Uri> list, int i) {
        if (i >= list.size()) return;
        final int n = list.size();
        new Thread(() -> {
            int[] wh = imageSize(list.get(i));
            if (wh != null && wh[1] > wh[0] * 2.2 && wh[1] > 3000) {
                ocrTall(list.get(i), wh[0], wh[1], i, n, () -> ocrAt(list, i + 1));
                return;
            }
            Bitmap bmp = null;
            try { bmp = loadBitmap(list.get(i), 2200); } catch (Exception ignored) { }
            if (bmp == null) {
                jsCall3("__onOcrError", "第 " + (i + 1) + " 张图片打不开，已跳过。", i, n);
                runOnUiThread(() -> ocrAt(list, i + 1));
                return;
            }
            jsCall3("__onOcrStart", thumbnail(bmp), i, n);
            final Bitmap img = bmp;
            runOnUiThread(() -> recognize(img, i, n, () -> ocrAt(list, i + 1)));
        }).start();
    }

    private int[] imageSize(Uri uri) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, o);
        } catch (Exception e) {
            return null;
        }
        return o.outWidth > 0 && o.outHeight > 0 ? new int[] { o.outWidth, o.outHeight } : null;
    }

    /**
     * A scrolling screenshot (a whole month of TNG history) is too tall to read in one go: shrinking it
     * makes the text unreadable. Read it in overlapping strips and put the lines back in page coordinates.
     */
    private void ocrTall(Uri uri, int w, int h, int i, int n, Runnable next) {
        BitmapRegionDecoder dec = null;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in != null) dec = BitmapRegionDecoder.newInstance(in, false);
        } catch (Exception ignored) { }
        if (dec == null) {
            jsCall3("__onOcrError", "第 " + (i + 1) + " 张长截图打不开，已跳过。", i, n);
            runOnUiThread(next);
            return;
        }
        int sample = 1;
        while (w / sample > 1440) sample *= 2;
        final int strip = 2400 * sample, overlap = 200 * sample;
        final List<Rect> parts = new ArrayList<>();
        for (int y = 0; y < h; y += strip - overlap) {
            parts.add(new Rect(0, y, w, Math.min(h, y + strip)));
            if (y + strip >= h) break;
        }
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        Bitmap first = null;
        try { first = dec.decodeRegion(parts.get(0), o); } catch (Exception ignored) { }
        jsCall3("__onOcrStart", first != null ? thumbnail(first) : "", i, n);
        final BitmapRegionDecoder d = dec;
        final int smp = sample;
        final JSONArray all = new JSONArray();
        runOnUiThread(() -> stripAt(d, parts, 0, smp, overlap / smp, all, w / smp, h / smp, i, n, next));
    }

    private void stripAt(BitmapRegionDecoder dec, List<Rect> parts, int k, int sample, int ov, JSONArray all, int outW, int outH, int i, int n, Runnable next) {
        if (k >= parts.size()) {
            dec.recycle();
            try {
                JSONObject out = new JSONObject();
                out.put("lines", all);
                out.put("w", outW);
                out.put("h", outH);
                jsCall3("__onOcr", out.toString(), i, n);
            } catch (JSONException e) {
                jsCall3("__onOcrError", "识别结果出错了，请再试一次。", i, n);
            }
            next.run();
            return;
        }
        Rect r = parts.get(k);
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        Bitmap part = null;
        try { part = dec.decodeRegion(r, o); } catch (Exception ignored) { }
        if (part == null) { stripAt(dec, parts, k + 1, sample, ov, all, outW, outH, i, n, next); return; }
        final int dy = r.top / sample, ph = part.getHeight(), last = parts.size() - 1;
        if (recognizer == null) recognizer = TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
        recognizer.process(InputImage.fromBitmap(part, 0))
            .addOnSuccessListener(text -> {
                for (Text.TextBlock block : text.getTextBlocks()) {
                    for (Text.Line line : block.getLines()) {
                        Rect b = line.getBoundingBox();
                        if (b != null) {
                            // keep each line from one strip only: the overlap is split down the middle
                            int cy = (b.top + b.bottom) / 2;
                            if ((k > 0 && cy < ov / 2) || (k < last && cy >= ph - ov / 2)) continue;
                        }
                        try {
                            JSONObject jo = new JSONObject();
                            jo.put("text", line.getText());
                            if (b != null) { jo.put("l", b.left); jo.put("t", b.top + dy); jo.put("r", b.right); jo.put("b", b.bottom + dy); }
                            all.put(jo);
                        } catch (JSONException ignored) { }
                    }
                }
                jsCall3("__onOcrProgress", "", k + 1, parts.size());
                stripAt(dec, parts, k + 1, sample, ov, all, outW, outH, i, n, next);
            })
            .addOnFailureListener(e -> stripAt(dec, parts, k + 1, sample, ov, all, outW, outH, i, n, next));
    }

    private void recognize(Bitmap img, int i, int n, Runnable next) {
        try {
            if (recognizer == null) recognizer = TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
            recognizer.process(InputImage.fromBitmap(img, 0))
                .addOnSuccessListener(text -> {
                    try {
                        JSONArray lines = new JSONArray();
                        for (Text.TextBlock block : text.getTextBlocks()) {
                            for (Text.Line line : block.getLines()) {
                                JSONObject o = new JSONObject();
                                o.put("text", line.getText());
                                Rect r = line.getBoundingBox();
                                if (r != null) { o.put("l", r.left); o.put("t", r.top); o.put("r", r.right); o.put("b", r.bottom); }
                                lines.put(o);
                            }
                        }
                        JSONObject out = new JSONObject();
                        out.put("lines", lines);
                        out.put("w", img.getWidth());
                        out.put("h", img.getHeight());
                        jsCall3("__onOcr", out.toString(), i, n);
                    } catch (JSONException e) {
                        jsCall3("__onOcrError", "识别结果出错了，请再试一次。", i, n);
                    }
                    next.run();
                })
                .addOnFailureListener(e -> {
                    jsCall3("__onOcrError", "文字识别失败：" + e.getMessage(), i, n);
                    next.run();
                });
        } catch (Exception e) {
            jsCall3("__onOcrError", "文字识别失败：" + e.getMessage(), i, n);
            next.run();
        }
    }

    private Bitmap loadBitmap(Uri uri, int maxSide) throws IOException {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, bounds);
        }
        int sample = 1;
        while (Math.max(bounds.outWidth, bounds.outHeight) / sample > maxSide) sample *= 2;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        Bitmap b;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            b = BitmapFactory.decodeStream(in, null, opts);
        }
        if (b == null) return null;
        int rotate = 0;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in != null) {
                int o = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                if (o == ExifInterface.ORIENTATION_ROTATE_90) rotate = 90;
                else if (o == ExifInterface.ORIENTATION_ROTATE_180) rotate = 180;
                else if (o == ExifInterface.ORIENTATION_ROTATE_270) rotate = 270;
            }
        } catch (Exception ignored) { }
        if (rotate != 0) {
            Matrix m = new Matrix();
            m.postRotate(rotate);
            b = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
        }
        return b;
    }

    private String thumbnail(Bitmap b) {
        float scale = 240f / Math.max(b.getWidth(), b.getHeight());
        Bitmap t = scale < 1 ? Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * scale)), Math.max(1, Math.round(b.getHeight() * scale)), true) : b;
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        t.compress(Bitmap.CompressFormat.JPEG, 70, bo);
        return "data:image/jpeg;base64," + Base64.encodeToString(bo.toByteArray(), Base64.NO_WRAP);
    }

    // ---------- settings screens, apps, files ----------
    private void openSettings(String action, boolean withPackage) {
        try {
            Intent i = new Intent(action);
            if (withPackage) i.setData(Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) {
            try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Exception ignored) { }
        }
    }

    private boolean notifEnabled() {
        String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return flat != null && flat.contains(getPackageName() + "/");
    }

    private String listApps() {
        PackageManager pm = getPackageManager();
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> found = pm.queryIntentActivities(i, 0);
        JSONArray a = new JSONArray();
        Set<String> seen = new HashSet<>();
        for (ResolveInfo ri : found) {
            if (ri.activityInfo == null) continue;
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(getPackageName()) || !seen.add(pkg)) continue;
            try {
                JSONObject o = new JSONObject();
                o.put("pkg", pkg);
                o.put("label", String.valueOf(ri.loadLabel(pm)));
                a.put(o);
            } catch (JSONException ignored) { }
        }
        return a.toString();
    }

    private void share(String name, String data) {
        try {
            File dir = new File(getCacheDir(), "export");
            if (!dir.exists() && !dir.mkdirs()) throw new IOException("no cache dir");
            File f = new File(dir, name.replaceAll("[\\\\/:*?\"<>|]", "_"));
            try (OutputStream os = new FileOutputStream(f)) {
                os.write(data.getBytes(StandardCharsets.UTF_8));
            }
            Uri u = FileProvider.getUriForFile(this, getPackageName() + ".files", f);
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType(name.endsWith(".csv") ? "text/csv" : "application/json");
            i.putExtra(Intent.EXTRA_STREAM, u);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, "保存或发送 " + name));
        } catch (Exception e) {
            showToast("导出失败：" + e.getMessage());
        }
    }

    private void shareImage(String name, String base64) {
        try {
            byte[] bytes = Base64.decode(base64, Base64.DEFAULT);
            File dir = new File(getCacheDir(), "export");
            if (!dir.exists() && !dir.mkdirs()) throw new IOException("no cache dir");
            File f = new File(dir, name.replaceAll("[\\\\/:*?\"<>|]", "_"));
            try (OutputStream os = new FileOutputStream(f)) {
                os.write(bytes);
            }
            Uri u = FileProvider.getUriForFile(this, getPackageName() + ".files", f);
            Intent i = new Intent(Intent.ACTION_SEND);
            i.setType("image/png");
            i.putExtra(Intent.EXTRA_STREAM, u);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, "保存或分享小票"));
        } catch (Exception e) {
            showToast("分享失败：" + e.getMessage());
        }
    }

    private void setPageBackground(String css) {
        try {
            int c = Color.parseColor(css.trim());
            root.setBackgroundColor(c);
            if (Build.VERSION.SDK_INT < 30) {
                getWindow().setStatusBarColor(c);
                getWindow().setNavigationBarColor(c);
            }
        } catch (Exception ignored) { }
    }

    private String appVersion() {
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            return pi.versionName;
        } catch (Exception e) {
            return "";
        }
    }

    // ---------- what the page can call (window.Android) ----------
    public final class Bridge {
        @JavascriptInterface public String loadData() { return Store.readData(MainActivity.this); }
        @JavascriptInterface public boolean saveData(String json) { return Store.writeData(MainActivity.this, json); }
        @JavascriptInterface public String peekNotifs() { return Store.peekNotifs(MainActivity.this); }
        @JavascriptInterface public void ackNotifs(int n) { Store.ackNotifs(MainActivity.this, n); }
        @JavascriptInterface public void setMonitored(String json) { Store.setMonitored(MainActivity.this, json); }
        @JavascriptInterface public String getApps() { return listApps(); }
        @JavascriptInterface public boolean isNotifEnabled() { return notifEnabled(); }
        @JavascriptInterface public void openNotifSettings() { runOnUiThread(() -> openSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, false)); }
        @JavascriptInterface public void openAppDetails() { runOnUiThread(() -> openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, true)); }
        @JavascriptInterface public void openBatterySettings() { runOnUiThread(() -> openSettings(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, false)); }
        @JavascriptInterface public void takePhoto() { runOnUiThread(MainActivity.this::takePhoto); }
        @JavascriptInterface public void pickImage() { runOnUiThread(MainActivity.this::pickImage); }
        @JavascriptInterface public void startVoice(String lang) { runOnUiThread(() -> MainActivity.this.startVoice(lang)); }
        @JavascriptInterface public void shareFile(String name, String data) { runOnUiThread(() -> share(name, data)); }
        @JavascriptInterface public void toast(String msg) { showToast(msg); }
        @JavascriptInterface public void shareImage(String name, String base64) { runOnUiThread(() -> MainActivity.this.shareImage(name, base64)); }
        @JavascriptInterface public void setBackground(String css) { runOnUiThread(() -> setPageBackground(css)); }
        @JavascriptInterface public String version() { return appVersion(); }

        // ---------- in-app update ----------
        @JavascriptInterface
        public void checkUpdate(boolean manual) {
            new Thread(() -> {
                try {
                    JSONObject rel = Updater.latest();
                    String cur = appVersion();
                    if (Updater.compare(rel.optString("version"), cur) <= 0) { updateState("latest", manual, rel, "current", cur); return; }
                    update = rel;
                    if (Updater.isDownloaded(MainActivity.this, rel)) { updateState("ready", manual, rel, null, null); return; }
                    if (!manual && !Updater.onMeteredNetwork(MainActivity.this)) { runDownload(rel, manual); return; }
                    updateState("available", manual, rel, "metered", String.valueOf(Updater.onMeteredNetwork(MainActivity.this)));
                } catch (Exception e) {
                    updateState("error", manual, null, "msg", e.getMessage() == null ? "网络连不上" : e.getMessage());
                }
            }).start();
        }
        @JavascriptInterface
        public void downloadUpdate() {
            JSONObject rel = update;
            if (rel == null) { checkUpdate(true); return; }
            new Thread(() -> runDownload(rel, true)).start();
        }
        @JavascriptInterface
        public void installUpdate() {
            JSONObject rel = update;
            if (rel == null || !Updater.isDownloaded(MainActivity.this, rel)) { downloadUpdate(); return; }
            runOnUiThread(() -> {
                if (!Updater.install(MainActivity.this, Updater.apkFile(MainActivity.this, rel.optString("version")))) updateState("needPerm", true, rel, null, null);
            });
        }

        // ---------- daily reminder ----------
        @JavascriptInterface
        public String reminder() {
            try {
                JSONObject o = new JSONObject();
                o.put("on", Reminder.isOn(MainActivity.this));
                o.put("h", Reminder.hour(MainActivity.this));
                o.put("m", Reminder.minute(MainActivity.this));
                o.put("canPost", Reminder.canPost(MainActivity.this));
                return o.toString();
            } catch (JSONException e) { return "{}"; }
        }
        @JavascriptInterface public void setReminder(boolean on, int h, int m) { Reminder.set(MainActivity.this, on, h, m); }
        /** Home-screen icon to match the theme. Switched when the app goes to the background, so the screen you are on is not disturbed. */
        @JavascriptInterface public void setAppIcon(String key) { getSharedPreferences("cfg", MODE_PRIVATE).edit().putString("icon_want", key).apply(); }
        @JavascriptInterface public boolean keepAlive() { return KeepAlive.wanted(MainActivity.this); }
        @JavascriptInterface public void setKeepAlive(boolean on) { KeepAlive.set(MainActivity.this, on); }
        @JavascriptInterface public String listenerDiag() { return Diag.report(MainActivity.this); }
        @JavascriptInterface public int testReminder() { return Reminder.check(MainActivity.this, true); }
        @JavascriptInterface
        public void askPostNotif() {
            runOnUiThread(() -> {
                if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED
                        && getSharedPreferences("cfg", MODE_PRIVATE).getInt("post_asked", 0) < 2) {
                    getSharedPreferences("cfg", MODE_PRIVATE).edit().putInt("post_asked", getSharedPreferences("cfg", MODE_PRIVATE).getInt("post_asked", 0) + 1).apply();
                    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_POST);
                } else {
                    openNotifAppSettings();
                }
            });
        }

        @JavascriptInterface
        public void rebind() {
            // Switching the listener component off and on makes the system bind it again — this also works after an
            // app update, when some phones (Xiaomi) leave it unbound while settings still say "已开启".
            ComponentName cn = new ComponentName(MainActivity.this, TxnListener.class);
            PackageManager pm = getPackageManager();
            try {
                pm.setComponentEnabledSetting(cn, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
                pm.setComponentEnabledSetting(cn, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
            } catch (Exception ignored) { }
            if (Build.VERSION.SDK_INT >= 24) {
                try { NotificationListenerService.requestRebind(cn); } catch (Exception ignored) { }
            }
        }

        /** Puts a sample TNG notification in the queue, to check the parsing without a real payment. */
        @JavascriptInterface
        public void testNotif() {
            try {
                JSONObject o = new JSONObject();
                o.put("pkg", "test");
                o.put("app", "测试（模拟 TNG）");
                o.put("title", "Payment Successful");
                o.put("text", "You have paid RM12.80 to TEALIVE SUNWAY PYRAMID.");
                o.put("time", System.currentTimeMillis());
                Store.appendNotif(MainActivity.this, o);
                onNotifQueued();
            } catch (JSONException ignored) { }
        }
    }
}
