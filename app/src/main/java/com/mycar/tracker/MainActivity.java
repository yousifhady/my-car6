package com.mycar.tracker;

import androidx.fragment.app.FragmentActivity;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import java.io.File;
import java.io.FileOutputStream;
import java.util.concurrent.Executor;
import android.os.Bundle;
import android.webkit.*;
import android.view.WindowManager;
import android.graphics.Color;
import android.content.Intent;
import android.net.Uri;
import android.content.pm.PackageManager;
import android.app.DownloadManager;
import android.os.Environment;
import android.widget.Toast;
import android.os.Build;
import android.Manifest;
import android.content.SharedPreferences;

public class MainActivity extends FragmentActivity {
    private WebView webView;
    private GeolocationPermissions.Callback pendingGeoCallback;
    private String pendingGeoOrigin;
    private ValueCallback<Uri[]> filePathCallback;
    private static final int FILE_CHOOSER_REQUEST = 4103;
    private static final int BACKUP_CREATE_REQUEST = 4104;
    private String pendingBackupJson;

    public class NativeBridge {
        @JavascriptInterface public void saveBackup(String json) {
            runOnUiThread(() -> {
                pendingBackupJson = json;
                Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("application/json");
                intent.putExtra(Intent.EXTRA_TITLE, "MyCar_Backup_" + System.currentTimeMillis() + ".json");
                startActivityForResult(intent, BACKUP_CREATE_REQUEST);
            });
        }
        @JavascriptInterface public void authenticateBiometric() {
            runOnUiThread(() -> {
                BiometricPrompt prompt = new BiometricPrompt(MainActivity.this, ContextCompat.getMainExecutor(MainActivity.this), new BiometricPrompt.AuthenticationCallback() {
                    @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                        super.onAuthenticationSucceeded(result);
                        webView.evaluateJavascript("window.onMyCarBiometricResult && window.onMyCarBiometricResult(true)", null);
                    }
                    @Override public void onAuthenticationError(int code, CharSequence message) {
                        super.onAuthenticationError(code, message);
                        webView.evaluateJavascript("window.onMyCarBiometricResult && window.onMyCarBiometricResult(false)", null);
                    }
                    @Override public void onAuthenticationFailed() {
                        super.onAuthenticationFailed();
                    }
                });
                BiometricPrompt.PromptInfo info = new BiometricPrompt.PromptInfo.Builder()
                    .setTitle("فتح My Car")
                    .setSubtitle("استخدم بصمة الإصبع أو قفل الجهاز")
                    .setNegativeButtonText("استخدام PIN")
                    .build();
                prompt.authenticate(info);
            });
        }
        @JavascriptInterface public void openDocument(String base64, String mime, String name) {
            runOnUiThread(() -> {
                try {
                    byte[] bytes = android.util.Base64.decode(base64, android.util.Base64.DEFAULT);
                    File dir = new File(getCacheDir(), "documents"); dir.mkdirs();
                    String safe = (name == null ? "document" : name).replaceAll("[^a-zA-Z0-9._-]", "_");
                    File file = new File(dir, System.currentTimeMillis() + "_" + safe);
                    try (FileOutputStream out = new FileOutputStream(file)) { out.write(bytes); }
                    Uri uri = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".fileprovider", file);
                    Intent view = new Intent(Intent.ACTION_VIEW); view.setDataAndType(uri, mime == null || mime.isEmpty() ? "application/octet-stream" : mime);
                    view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(Intent.createChooser(view, "فتح المستند"));
                } catch (Exception e) { Toast.makeText(MainActivity.this, "لا يوجد تطبيق مناسب لفتح هذا المستند", Toast.LENGTH_LONG).show(); }
            });
        }
        @JavascriptInterface public void startSpeedMonitoring(int limitKmh) {
            runOnUiThread(() -> {
                int safeLimit = Math.max(10, Math.min(200, limitKmh));
                SharedPreferences prefs = getSharedPreferences(SpeedMonitorService.PREFS_NAME, MODE_PRIVATE);
                prefs.edit().putInt(SpeedMonitorService.KEY_LIMIT, safeLimit).apply();
                Intent serviceIntent = new Intent(MainActivity.this, SpeedMonitorService.class);
                serviceIntent.setAction(SpeedMonitorService.ACTION_START);
                serviceIntent.putExtra(SpeedMonitorService.EXTRA_LIMIT, safeLimit);
                try {
                    ContextCompat.startForegroundService(MainActivity.this, serviceIntent);
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, "تعذر بدء مراقبة السرعة في الخلفية: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
                requestNotificationPermissionIfNeeded();
            });
        }

        @JavascriptInterface public void updateSpeedLimit(int limitKmh) {
            int safeLimit = Math.max(10, Math.min(200, limitKmh));
            getSharedPreferences(SpeedMonitorService.PREFS_NAME, MODE_PRIVATE)
                .edit().putInt(SpeedMonitorService.KEY_LIMIT, safeLimit).apply();
            Intent serviceIntent = new Intent(MainActivity.this, SpeedMonitorService.class);
            serviceIntent.setAction(SpeedMonitorService.ACTION_UPDATE_LIMIT);
            serviceIntent.putExtra(SpeedMonitorService.EXTRA_LIMIT, safeLimit);
            try { startService(serviceIntent); } catch (Exception ignored) {}
        }

        @JavascriptInterface public void stopSpeedMonitoring() {
            Intent serviceIntent = new Intent(MainActivity.this, SpeedMonitorService.class);
            serviceIntent.setAction(SpeedMonitorService.ACTION_STOP);
            try { startService(serviceIntent); } catch (Exception ignored) {}
        }

        @JavascriptInterface public void keepScreenOn(boolean enabled) {
            runOnUiThread(() -> {
                if (enabled) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            });
        }
    }

    private void requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 4105);
        }
    }

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.rgb(15, 23, 42));
        getWindow().setNavigationBarColor(Color.rgb(15, 23, 42));
        webView = new WebView(this); setContentView(webView);
        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true); s.setAllowContentAccess(true); s.setLoadsImagesAutomatically(true);
        s.setJavaScriptCanOpenWindowsAutomatically(false); s.setSupportMultipleWindows(false);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW); s.setDefaultTextEncodingName("UTF-8");
        s.setGeolocationEnabled(true);
        webView.addJavascriptInterface(new NativeBridge(), "MyCarNative");
        webView.setWebChromeClient(new WebChromeClient() {
            @Override public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback callback) {
                boolean granted = checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED || checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
                if (granted) callback.invoke(origin, true, false); else { pendingGeoCallback=callback; pendingGeoOrigin=origin; requestPermissions(new String[]{android.Manifest.permission.ACCESS_FINE_LOCATION,android.Manifest.permission.ACCESS_COARSE_LOCATION},4102); }
            }
            @Override public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (filePathCallback != null) filePathCallback.onReceiveValue(null);
                filePathCallback = callback;
                Intent intent = params.createIntent();
                try { startActivityForResult(intent, FILE_CHOOSER_REQUEST); return true; }
                catch (Exception e) { filePathCallback=null; Toast.makeText(MainActivity.this,"تعذر فتح مدير الملفات",Toast.LENGTH_LONG).show(); return false; }
            }
        });
        webView.setDownloadListener((url, userAgent, contentDisposition, mimeType, contentLength) -> {
            try {
                DownloadManager.Request request = new DownloadManager.Request(Uri.parse(url));
                request.setMimeType(mimeType);
                request.addRequestHeader("User-Agent", userAgent);
                request.setTitle("My Car - النسخة الاحتياطية");
                request.setDescription("جارٍ حفظ النسخة الاحتياطية على الهاتف");
                request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED);
                request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, URLUtil.guessFileName(url, contentDisposition, mimeType));
                ((DownloadManager)getSystemService(DOWNLOAD_SERVICE)).enqueue(request);
                Toast.makeText(this,"جارٍ حفظ النسخة في مجلد التنزيلات",Toast.LENGTH_LONG).show();
            } catch (Exception e) { Toast.makeText(this,"تعذر حفظ النسخة الاحتياطية",Toast.LENGTH_LONG).show(); }
        });
        webView.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                String url=request.getUrl().toString(); if(url.startsWith("file:///android_asset/")) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url))); } catch(Exception ignored){} return true;
            }
        });
        if(savedInstanceState==null) webView.loadUrl("file:///android_asset/index.html"); else webView.restoreState(savedInstanceState);
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data) {
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==BACKUP_CREATE_REQUEST) {
            if(resultCode==RESULT_OK && data!=null && data.getData()!=null && pendingBackupJson!=null) {
                try (java.io.OutputStream out=getContentResolver().openOutputStream(data.getData())) {
                    out.write(pendingBackupJson.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                    Toast.makeText(this,"تم حفظ النسخة الاحتياطية في المكان المختار",Toast.LENGTH_LONG).show();
                } catch(Exception e) { Toast.makeText(this,"فشل حفظ النسخة الاحتياطية",Toast.LENGTH_LONG).show(); }
            }
            pendingBackupJson=null;
        }
        if(requestCode==FILE_CHOOSER_REQUEST && filePathCallback!=null) {
            Uri[] result = resultCode==RESULT_OK && data!=null ? WebChromeClient.FileChooserParams.parseResult(resultCode,data) : null;
            filePathCallback.onReceiveValue(result); filePathCallback=null;
        }
    }
    @Override public void onRequestPermissionsResult(int requestCode,String[] permissions,int[] grantResults) {
        super.onRequestPermissionsResult(requestCode,permissions,grantResults);
        if(requestCode==4102 && pendingGeoCallback!=null) { boolean granted=false; for(int r:grantResults) if(r==PackageManager.PERMISSION_GRANTED) granted=true; pendingGeoCallback.invoke(pendingGeoOrigin,granted,false); pendingGeoCallback=null; pendingGeoOrigin=null; }
        // 4105 is the Android 13+ notification permission request for the ongoing GPS notification.
    }
    @Override protected void onSaveInstanceState(Bundle outState){super.onSaveInstanceState(outState);if(webView!=null)webView.saveState(outState);}
    @Override public void onBackPressed(){if(webView!=null&&webView.canGoBack())webView.goBack();else super.onBackPressed();}
    @Override protected void onDestroy(){if(filePathCallback!=null)filePathCallback.onReceiveValue(null);if(webView!=null){webView.destroy();webView=null;}super.onDestroy();}
}
