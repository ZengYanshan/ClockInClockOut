package com.clockinclockout.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.webkit.JavascriptInterface;
import android.webkit.JsResult;
import android.webkit.WebChromeClient;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.ByteArrayInputStream;
import java.io.IOException;

public class MainActivity extends Activity {
    private static final String HOST = "appassets.androidplatform.net";
    private WebView webView;
    private static final int EXPORT_BACKUP = 41;
    private static final int IMPORT_BACKUP = 42;
    private static final int MAX_BACKUP_BYTES = 4 * 1024 * 1024;
    private String pendingExport;
    private boolean choosingBackup;

    public class BackupBridge {
        @JavascriptInterface
        public void exportJson(String content, String name) {
            runOnUiThread(() -> {
                if (choosingBackup) { return; }
                if (content == null || content.getBytes(StandardCharsets.UTF_8).length > MAX_BACKUP_BYTES) {
                    backupResult("error", "备份超过 4 MB，无法导出");
                    return;
                }
                pendingExport = content;
                Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("application/json");
                intent.putExtra(Intent.EXTRA_TITLE, name);
                launchBackupPicker(intent, EXPORT_BACKUP);
            });
        }

        @JavascriptInterface
        public void importJson() {
            runOnUiThread(() -> {
                if (choosingBackup) { return; }
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");
                launchBackupPicker(intent, IMPORT_BACKUP);
            });
        }
    }

    private void launchBackupPicker(Intent intent, int request) {
        try {
            choosingBackup = true;
            startActivityForResult(intent, request);
        } catch (RuntimeException exception) {
            choosingBackup = false;
            pendingExport = null;
            backupResult("error", "无法打开系统文件选择器");
        }
    }

    private void backupResult(String key, String value) {
        if (isFinishing() || isDestroyed()) { return; }
        String detail = "{\"" + key + "\":" + JSONObject.quote(value) + "}";
        webView.evaluateJavascript("window.dispatchEvent(new CustomEvent('backup-result', { detail: " + detail + " }));", null);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent intent) {
        super.onActivityResult(requestCode, resultCode, intent);
        if (requestCode != EXPORT_BACKUP && requestCode != IMPORT_BACKUP) { return; }
        choosingBackup = false;
        String content = pendingExport;
        pendingExport = null;
        if (resultCode != RESULT_OK || intent == null || intent.getData() == null) { return; }
        new Thread(() -> {
            try {
                if (requestCode == EXPORT_BACKUP) {
                    if (content == null) { throw new IOException("备份已失效，请重新导出"); }
                    try (OutputStream output = getContentResolver().openOutputStream(intent.getData(), "wt")) {
                        if (output == null) { throw new IOException(); }
                        output.write(content.getBytes(StandardCharsets.UTF_8));
                    }
                    runOnUiThread(() -> backupResult("saved", "true"));
                } else {
                    try (InputStream input = getContentResolver().openInputStream(intent.getData());
                            ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                        if (input == null) { throw new IOException(); }
                        byte[] buffer = new byte[8192];
                        int count;
                        while ((count = input.read(buffer)) != -1) {
                            if (output.size() + count > MAX_BACKUP_BYTES) { throw new IOException("备份文件不能超过 4 MB"); }
                            output.write(buffer, 0, count);
                        }
                        String imported = new String(output.toByteArray(), StandardCharsets.UTF_8);
                        runOnUiThread(() -> backupResult("content", imported));
                    }
                }
            } catch (Exception exception) {
                runOnUiThread(() -> backupResult("error", "文件操作失败，请确认文件可访问且不超过 4 MB"));
            }
        }).start();
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setBackgroundDrawable(new ColorDrawable(0xff363e49));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowManager.LayoutParams attributes = getWindow().getAttributes();
            attributes.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(attributes);
        }
        webView = new WebView(this);
        webView.setBackgroundColor(0xff363e49);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onJsConfirm(WebView view, String url, String message, JsResult result) {
                new AlertDialog.Builder(MainActivity.this)
                    .setTitle("确认恢复备份")
                    .setMessage(message)
                    .setPositiveButton("继续", (dialog, which) -> result.confirm())
                    .setNegativeButton("取消", (dialog, which) -> result.cancel())
                    .setOnCancelListener(dialog -> result.cancel())
                    .show();
                return true;
            }
        });
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return !HOST.equals(request.getUrl().getHost());
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                String path = request.getUrl().getPath();
                if (HOST.equals(request.getUrl().getHost()) && path != null && !path.contains("..")) {
                    String asset = path.equals("/") ? "index.html" : path.substring(1);
                    String mime = "application/octet-stream";
                    if (asset.endsWith(".html")) {
                        mime = "text/html";
                    } else if (asset.endsWith(".js")) {
                        mime = "application/javascript";
                    } else if (asset.endsWith(".css")) {
                        mime = "text/css";
                    } else if (asset.endsWith(".svg")) {
                        mime = "image/svg+xml";
                    }
                    try {
                        return new WebResourceResponse(mime, "UTF-8", getAssets().open(asset));
                    } catch (IOException exception) {
                        // Missing assets return a local error without a network request.
                    }
                }
                return new WebResourceResponse("text/plain", "UTF-8", 404, "Not Found",
                    java.util.Collections.emptyMap(), new ByteArrayInputStream(new byte[0]));
            }
        });
        webView.addJavascriptInterface(new BackupBridge(), "BackupBridge");
        setContentView(webView);
        configureSystemBars();
        webView.loadUrl("https://" + HOST + "/index.html");
    }

    private void configureSystemBars() {
        getWindow().setStatusBarColor(0xff222932);
        getWindow().setNavigationBarColor(0xff222932);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            getWindow().setStatusBarContrastEnforced(false);
            getWindow().setNavigationBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            getWindow().setDecorFitsSystemWindows(true);
            WindowInsetsController controller = getWindow().getDecorView().getWindowInsetsController();
            if (controller != null) {
                controller.setSystemBarsAppearance(0,
                    WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
                controller.show(WindowInsets.Type.systemBars());
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            configureSystemBars();
        }
    }

    @Override
    public void onBackPressed() {
        webView.evaluateJavascript("Boolean(history.state && (history.state.page !== 'home' || history.state.modal))", value -> {
            if ("true".equals(value)) {
                webView.evaluateJavascript("window.history.back();", null);
            } else {
                finish();
            }
        });
    }

    @Override
    protected void onDestroy() {
        webView.destroy();
        super.onDestroy();
    }
}
