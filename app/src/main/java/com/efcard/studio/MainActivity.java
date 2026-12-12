package com.efcard.studio;

import android.app.Activity;
import android.content.Intent;
import android.content.ContentValues;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import java.io.OutputStream;

public class MainActivity extends Activity {
    private WebView webView;
    private ValueCallback<Uri[]> filePathCallback;
    private static final int FILE_CHOOSER_REQUEST = 4102;
    private volatile boolean en = false;
    private String tr(String id, String eng) { return en ? eng : id; }

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Window w = getWindow();
        w.setStatusBarColor(android.graphics.Color.rgb(7,13,18));
        w.setNavigationBarColor(android.graphics.Color.rgb(7,13,18));
        if (Build.VERSION.SDK_INT >= 29) {
            w.setNavigationBarContrastEnforced(false);
            w.setStatusBarContrastEnforced(false);
        }
        webView = new WebView(this);
        webView.setBackgroundColor(android.graphics.Color.rgb(7,13,18));
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        settings.setMediaPlaybackRequiresUserGesture(true);
        CookieManager.getInstance().setAcceptCookie(true);
        webView.addJavascriptInterface(new AndroidBridge(), "Android");
        webView.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                return !"file".equals(uri.getScheme()) && !"about".equals(uri.getScheme());
            }
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (filePathCallback != null) filePathCallback.onReceiveValue(null);
                filePathCallback = callback;
                Intent intent = params.createIntent();
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                try { startActivityForResult(intent, FILE_CHOOSER_REQUEST); }
                catch (Exception e) { filePathCallback = null; Toast.makeText(MainActivity.this, tr("Tidak dapat membuka pemilih file","Cannot open file picker"), Toast.LENGTH_SHORT).show(); return false; }
                return true;
            }
        });
        webView.setBackgroundColor(0xFF070D12);
        webView.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(), insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        setContentView(webView);
        if (savedInstanceState == null) webView.loadUrl("file:///android_asset/index.html");
        else webView.restoreState(savedInstanceState);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == FILE_CHOOSER_REQUEST && filePathCallback != null) {
            filePathCallback.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data));
            filePathCallback = null;
        }
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (webView != null) webView.saveState(outState);
    }

    @Override public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    public class AndroidBridge {
        private StringBuilder pendingBase64;
        private String pendingName;
        private String pendingMime;

        @JavascriptInterface public void setLanguage(String lang) { en = "en".equals(lang); }

        @JavascriptInterface public synchronized void beginSaveFile(String fileName, String mimeType) {
            pendingName = fileName;
            pendingMime = mimeType;
            pendingBase64 = new StringBuilder();
        }

        @JavascriptInterface public synchronized void appendSaveFileChunk(String chunk) {
            if (pendingBase64 != null && chunk != null) pendingBase64.append(chunk);
        }

        @JavascriptInterface public synchronized void finishSaveFile() {
            if (pendingBase64 == null) return;
            final String name = pendingName;
            final String mime = pendingMime;
            final String encoded = pendingBase64.toString();
            pendingBase64 = null; pendingName = null; pendingMime = null;
            new Thread(() -> runOnUiThread(() -> saveToDownloads(name, mime, encoded))).start();
        }

        private String sanitizeName(String fileName, String fallback) {
            String safe = fileName == null ? fallback : fileName;
            safe = safe.replaceAll("[/\\\\:*?\"<>|\\p{Cntrl}]", "_").trim();
            if (safe.length() == 0 || safe.equals(".") || safe.equals("..")) safe = fallback;
            return safe;
        }

        private void saveToDownloads(String fileName, String mimeType, String base64) {
            try {
                String safeName = fileName == null ? "EFCard_Export" : fileName;
                safeName = safeName.replaceAll("[/\\\\:*?\"<>|\\p{Cntrl}]", "_").trim();
                safeName = safeName.replaceAll("[/\\\\:*?\"<>|\\p{Cntrl}]", "_").trim();
                if (safeName.length() == 0 || safeName.equals(".") || safeName.equals("..")) safeName = "EFCard_Export";
                byte[] bytes = android.util.Base64.decode(base64, android.util.Base64.DEFAULT);
                ContentValues values = new ContentValues();
                values.put(MediaStore.Downloads.DISPLAY_NAME, safeName);
                values.put(MediaStore.Downloads.MIME_TYPE, mimeType == null ? "application/octet-stream" : mimeType);
                values.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/EFCard Studio");
                Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
                if (uri == null) throw new Exception(tr("Media penyimpanan tidak tersedia","Storage unavailable"));
                try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                    if (out == null) throw new Exception(tr("Gagal membuka file tujuan","Cannot open destination file"));
                    out.write(bytes);
                }
                Toast.makeText(MainActivity.this, tr("File tersimpan di Download/EFCard Studio","File saved to Download/EFCard Studio"), Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                Toast.makeText(MainActivity.this, tr("Ekspor gagal: ","Export failed: ") + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
    }
}