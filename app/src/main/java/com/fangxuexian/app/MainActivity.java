package com.fangxuexian.app;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.view.View;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import java.io.File;
import java.io.FileOutputStream;

public class MainActivity extends Activity {
    private WebView web;
    private static final int REQ_PICK_FILE = 1001;
    private ValueCallback<Uri[]> filePathCallback;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 修复：不再用 LAYOUT_FULLSCREEN 把内容顶到状态栏下，避免顶部信息栏遮挡标题
        getWindow().setStatusBarColor(Color.parseColor("#F1F7F4"));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
        web = new WebView(this);
        web.setBackgroundColor(Color.WHITE);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);          // 数据存在本机 localStorage
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setTextZoom(100);
        // 高分辨率渲染：按设备真实像素密度绘制，避免 UI 发糊
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(false);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            s.setLayoutAlgorithm(WebSettings.LayoutAlgorithm.NORMAL);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            WebView.setWebContentsDebuggingEnabled(true);
        }
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if ("file".equals(u.getScheme())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception ignored) {}
                return true;
            }
        });
        // 支持网页 <input type="file"> 选择备份文件
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams params) {
                if (filePathCallback != null) filePathCallback.onReceiveValue(null);
                filePathCallback = cb;
                try {
                    Intent i = new Intent(Intent.ACTION_GET_CONTENT);
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    i.setType("*/*");
                    startActivityForResult(Intent.createChooser(i, "选择备份文件"), REQ_PICK_FILE);
                } catch (Exception e) {
                    if (filePathCallback != null) { filePathCallback.onReceiveValue(null); filePathCallback = null; }
                }
                return true;
            }
        });
        setContentView(web);
        // 顶部由系统预留状态栏，仅补底部导航栏
        web.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(0, 0, 0, insets.getSystemWindowInsetBottom());
            return insets;
        });
        // JS 桥：网页调用 Android.saveBackup(json, filename) 直接写公共 Download 目录
        web.addJavascriptInterface(new Object() {
            @android.webkit.JavascriptInterface
            public void saveBackup(String json, String filename) {
                try {
                    File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "放学线备份");
                    if (!dir.exists() && !dir.mkdirs()) {
                        runOnUiThread(() -> Toast.makeText(MainActivity.this, "创建备份目录失败", Toast.LENGTH_SHORT).show());
                        return;
                    }
                    File f = new File(dir, filename);
                    FileOutputStream out = new FileOutputStream(f, false);
                    out.write(json.getBytes("UTF-8"));
                    out.close();
                    runOnUiThread(() -> Toast.makeText(MainActivity.this, "备份已保存到 Download/放学线备份", Toast.LENGTH_LONG).show());
                } catch (Exception e) {
                    final String msg = e.getMessage();
                    runOnUiThread(() -> Toast.makeText(MainActivity.this, "备份失败：" + msg, Toast.LENGTH_SHORT).show());
                }
            }
            @android.webkit.JavascriptInterface
            public void syncReminders(String json) { ScheduleReminder.sync(MainActivity.this, json); }
            @android.webkit.JavascriptInterface
            public String appVersion() { return "1.7"; }
        }, "Android");
        // Android 13+ 请求通知权限；低版本直接可用
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 2001);
            }
        }
        // 开机/升级后恢复上课提醒闹钟
        ScheduleReminder.restore(this);
        web.loadUrl("file:///android_asset/www/index.html");
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_PICK_FILE && filePathCallback != null) {
            Uri[] results = null;
            if (resultCode == RESULT_OK && data != null) {
                String s = data.getDataString();
                if (s != null) results = new Uri[]{ Uri.parse(s) };
            }
            filePathCallback.onReceiveValue(results);
            filePathCallback = null;
        }
    }

    @Override
    public void onBackPressed() {
        // 让网页自己处理“返回”：有上一页就回，否则退出
        web.evaluateJavascript(
            "(function(){var b=document.querySelector('button[aria-label=\"返回\"]');if(b){b.click();return 1}return 0})()",
            v -> { if (!"1".equals(v)) MainActivity.super.onBackPressed(); });
    }
}
