package com.keylink;

import android.content.Intent;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import org.json.JSONObject;

/** 键盘端：全屏 87 键键盘，把本机注册成蓝牙键盘直接敲给宿主设备。 */
public class KeyboardActivity extends AppCompatActivity {

    private WebView web;
    private volatile String pushedStatus = "";
    private final Handler ui = new Handler(Looper.getMainLooper());

    /** 每秒刷一次顶部状态，反映蓝牙连接/断开。 */
    private final Runnable statusTick = new Runnable() {
        @Override
        public void run() {
            pushStatus();
            ui.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        applyEdgeToEdge();

        setContentView(R.layout.activity_keyboard);

        web = findViewById(R.id.web);
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setAllowFileAccess(true);
        ws.setDomStorageEnabled(true);
        ws.setSupportZoom(false);
        ws.setBuiltInZoomControls(false);
        ws.setDisplayZoomControls(false);
        ws.setTextZoom(100);
        web.setBackgroundColor(getColor(R.color.keyboard_bg));
        applyBottomInset(web);
        web.addJavascriptInterface(new Bridge(), "Android");
        web.loadUrl("file:///android_asset/keyboard.html");

        startHidService();
        ui.post(statusTick);
    }

    /** 把自己注册成蓝牙键盘，连接宿主设备。 */
    private void startHidService() {
        Intent i = new Intent(this, HidService.class);
        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(i);
        } else {
            startService(i);
        }
    }

    /**
     * 铺到底部手势条（小白条）下方：导航栏透明 + 关闭强制对比度，
     * 否则 MIUI 会在手势条区域盖一层黑边。
     */
    private void applyEdgeToEdge() {
        Window w = getWindow();
        WindowCompat.setDecorFitsSystemWindows(w, false);
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        // 允许铺进摄像头挖孔区，否则系统会把整个窗口从挖孔处往里挤，留下一条黑边
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setAttributes(lp);
        }
        if (Build.VERSION.SDK_INT >= 29) {
            w.setNavigationBarDividerColor(Color.TRANSPARENT);
            w.setNavigationBarContrastEnforced(false);
            w.setStatusBarContrastEnforced(false);
        }
    }

    /** 只避开底部手势条；左右和顶部由页面里的 safe-area 处理，避免重复留白。 */
    private void applyBottomInset(View view) {
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(0, 0, 0, bars.bottom);
            return insets;
        });
    }

    private void eval(String js) {
        if (web != null) {
            web.evaluateJavascript(js, null);
        }
    }

    private void pushStatus() {
        final String line = HidUi.statusLine();
        if (line.equals(pushedStatus)) {
            return;
        }
        pushedStatus = line;
        ui.post(() -> eval("window.updateStatus&&window.updateStatus("
                + JSONObject.quote(line) + ")"));
    }

    private class Bridge {

        /** id 为键盘键 id，mods 为当前按下的修饰键位掩码。 */
        @JavascriptInterface
        public boolean key(String id, int mods) {
            int usage = HidKeys.usageOf(id);
            if (usage < 0) {
                return false;
            }
            HidService hid = HidService.get();
            return hid != null && HidService.connected && hid.sendKey(usage, mods);
        }

        @JavascriptInterface
        public String statusText() {
            return HidUi.statusLine();
        }

        /** 触控板：dx/dy 相对位移，wheel 滚轮档。 */
        @JavascriptInterface
        public boolean mouse(int dx, int dy, int wheel) {
            HidService hid = HidService.get();
            return hid != null && HidService.connected && hid.sendMouse(dx, dy, wheel);
        }

        /** button：1 = 左键，2 = 右键。 */
        @JavascriptInterface
        public boolean mouseBtn(int button, boolean down) {
            HidService hid = HidService.get();
            return hid != null && HidService.connected && hid.sendMouseButton(button, down);
        }

        @JavascriptInterface
        public void settings() {
            ui.post(() -> HidUi.showDialog(KeyboardActivity.this));
        }

        @JavascriptInterface
        public void back() {
            ui.post(KeyboardActivity.this::finish);
        }
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacks(statusTick);
        if (web != null) {
            web.removeJavascriptInterface("Android");
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
