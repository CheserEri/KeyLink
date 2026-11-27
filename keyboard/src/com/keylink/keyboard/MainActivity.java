package com.keylink.keyboard;

import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothDevice;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.Set;

public class MainActivity extends Activity {

    static MainActivity instance;

    private WebView web;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            if (web != null) {
                String line = statusLine();
                web.evaluateJavascript("window.updateStatus&&window.updateStatus("
                        + JSONObject.quote(line) + ")", null);
            }
            ui.postDelayed(this, 800);
        }
    };

    /** 供 adb 调试：在键盘里模拟按下某个键。 */
    static void pressKeyById(String keyId) {
        MainActivity a = instance;
        if (a == null || a.web == null) {
            return;
        }
        final String js = "var b=document.querySelector('[data-id=\"" + keyId
                + "\"]');if(b){b.dispatchEvent(new PointerEvent('pointerdown',{bubbles:true}));"
                + "setTimeout(function(){window.dispatchEvent(new PointerEvent('pointerup',{bubbles:true}))},90);}";
        a.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                a.web.evaluateJavascript(js, null);
            }
        });
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        web = new WebView(this);
        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setSupportZoom(false);
        ws.setBuiltInZoomControls(false);
        ws.setDisplayZoomControls(false);
        ws.setDomStorageEnabled(false);
        ws.setAllowFileAccess(true);
        web.setBackgroundColor(0xFFDFE8FF);
        web.addJavascriptInterface(new Bridge(), "Android");
        web.loadUrl("file:///android_asset/keyboard.html");

        setContentView(web, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        instance = this;

        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(new Intent(this, HidService.class));
        } else {
            startService(new Intent(this, HidService.class));
        }
        ui.post(poll);
    }

    private String statusLine() {
        StringBuilder sb = new StringBuilder();
        sb.append(HidService.bluetoothOn ? "蓝牙开" : "蓝牙关")
                .append(" · ").append(HidService.registered ? "已注册" : "未注册")
                .append(" · ");
        if (HidService.connected) {
            sb.append("已连接 ").append(HidService.hostName);
        } else {
            sb.append("未连接（点 ⚙ 连接）");
        }
        if (HidService.lastError != null && !HidService.lastError.isEmpty()) {
            sb.append(" · ").append(HidService.lastError);
        }
        return sb.toString();
    }

    private class Bridge {
        @JavascriptInterface
        public boolean key(String id, int mods) {
            HidService service = HidService.get();
            if (service == null) {
                return false;
            }
            int usage = HidKeys.usageOf(id);
            if (usage < 0) {
                return false;
            }
            return service.sendKey(usage, mods);
        }

        @JavascriptInterface
        public boolean connected() {
            return HidService.connected;
        }

        @JavascriptInterface
        public String statusText() {
            return statusLine();
        }

        @JavascriptInterface
        public void openSettings() {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    MainActivity.this.openSettings();
                }
            });
        }
    }

    private void openSettings() {
        HidService service = HidService.get();

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(8), dp(16), dp(8));

        TextView hint = new TextView(this);
        hint.setTextSize(13);
        hint.setText("本机：" + (service == null ? "服务启动中…" : service.localName())
                + "\n\n1. 点「允许被发现」\n2. 在电脑的蓝牙设置里搜索并配对这台手机\n"
                + "3. 回到这里点一下那台电脑");
        box.addView(hint);

        Button discover = new Button(this);
        discover.setText("允许被发现（120 秒）");
        discover.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HidService s = HidService.get();
                if (s != null) {
                    s.requestDiscoverable();
                }
            }
        });
        box.addView(discover);

        ScrollView scroll = new ScrollView(this);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);

        Set<BluetoothDevice> bonded = service == null ? null : service.bondedDevices();
        if (bonded == null || bonded.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("暂无已配对设备");
            list.addView(empty);
        } else {
            for (final BluetoothDevice d : bonded) {
                Button item = new Button(this);
                item.setAllCaps(false);
                item.setText(HidService.safeName(d) + "\n" + d.getAddress());
                item.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        HidService s = HidService.get();
                        if (s != null) {
                            s.connectTo(d.getAddress());
                        }
                        HidService.lastError = "";
                    }
                });
                list.addView(item);
            }
        }
        scroll.addView(list);
        box.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        Button disconnect = new Button(this);
        disconnect.setText("断开连接");
        disconnect.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                HidService s = HidService.get();
                if (s != null) {
                    s.disconnect();
                }
            }
        });
        box.addView(disconnect);

        new AlertDialog.Builder(this)
                .setTitle("连接设置")
                .setView(box)
                .setNegativeButton("关闭", null)
                .show();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacks(poll);
        if (web != null) {
            web.destroy();
        }
        if (instance == this) {
            instance = null;
        }
        super.onDestroy();
    }
}
