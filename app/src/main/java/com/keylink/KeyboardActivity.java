package com.keylink;

import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.textfield.TextInputEditText;

import org.json.JSONObject;

import java.util.List;

/** 键盘端：全屏 87 键键盘，敲的字整理成整段文本发给接收端。 */
public class KeyboardActivity extends AppCompatActivity {

    static final String PREFS = "keylink";
    static final String KEY_IP = "target_ip";
    static final String KEY_CODE = "target_code";

    private WebView web;
    private SharedPreferences prefs;
    private BottomSheetDialog sheet;

    private volatile String lastResult = "";
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        applyEdgeToEdge();

        setContentView(R.layout.activity_keyboard);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);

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
        if (Build.VERSION.SDK_INT >= 29) {
            w.setNavigationBarDividerColor(Color.TRANSPARENT);
            w.setNavigationBarContrastEnforced(false);
            w.setStatusBarContrastEnforced(false);
        }
    }

    /** 让内容避开手势条：只在最外层加一次内边距，避免出现双层黑边。 */
    private void applyBottomInset(View view) {
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, insets) -> {
            Insets bars = insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(bars.left, 0, bars.right, bars.bottom);
            return insets;
        });
    }

    private void eval(String js) {
        if (web != null) {
            web.evaluateJavascript(js, null);
        }
    }

    private void pushStatus() {
        ui.post(() -> eval("window.updateStatus&&window.updateStatus("
                + JSONObject.quote(statusLine()) + ")"));
    }

    private String statusLine() {
        String ip = prefs.getString(KEY_IP, "");
        if (ip == null || ip.isEmpty()) {
            return "未设置接收端 · 点右上角齿轮连接";
        }
        String code = prefs.getString(KEY_CODE, "");
        StringBuilder sb = new StringBuilder(ip).append(" · 配对码 ").append(code);
        if (!lastResult.isEmpty()) {
            sb.append(" · ").append(lastResult);
        }
        return sb.toString();
    }

    private String reasonText(String reason) {
        if (reason == null || reason.isEmpty()) {
            return getString(R.string.conn_fail);
        }
        switch (reason) {
            case "bad_code":
                return getString(R.string.conn_bad_code);
            case "no_a11y":
                return getString(R.string.conn_no_a11y);
            case "inject_failed":
                return "对方没有可写入的输入框";
            case "empty":
                return "内容为空";
            case "no_reply":
                return "对方没有回应";
            case "ConnectException":
                return "连不上对方，检查 IP 和是否已开始接收";
            case "SocketTimeoutException":
                return "连接超时，两台设备可能不在同一 Wi-Fi";
            default:
                return getString(R.string.conn_fail) + "（" + reason + "）";
        }
    }

    private void showConnectSheet() {
        if (sheet != null && sheet.isShowing()) {
            return;
        }
        sheet = new BottomSheetDialog(this);
        View content = getLayoutInflater().inflate(R.layout.sheet_connect, null);
        sheet.setContentView(content);

        TextInputEditText ipInput = content.findViewById(R.id.ipInput);
        TextInputEditText codeInput = content.findViewById(R.id.codeInput);
        MaterialButton btnScan = content.findViewById(R.id.btnScan);
        MaterialButton btnConnect = content.findViewById(R.id.btnConnect);
        TextView sheetStatus = content.findViewById(R.id.sheetStatus);
        LinearLayout deviceList = content.findViewById(R.id.deviceList);

        ipInput.setText(prefs.getString(KEY_IP, ""));
        codeInput.setText(prefs.getString(KEY_CODE, ""));
        sheetStatus.setText(statusLine());

        btnScan.setOnClickListener(v -> {
            btnScan.setEnabled(false);
            btnScan.setText(R.string.conn_scanning);
            deviceList.removeAllViews();
            new Thread(() -> {
                List<String> found = Lan.discover(1600);
                ui.post(() -> {
                    btnScan.setEnabled(true);
                    btnScan.setText(R.string.conn_scan);
                    if (found.isEmpty()) {
                        sheetStatus.setText(R.string.conn_empty);
                        return;
                    }
                    sheetStatus.setText("找到 " + found.size() + " 台设备，点一下填入 IP");
                    for (String item : found) {
                        String ip = item.split("\\s+")[0];
                        TextView row = new TextView(this);
                        row.setText(item);
                        row.setTextSize(14);
                        row.setTextColor(getColor(R.color.text_primary));
                        int pad = dp(12);
                        row.setPadding(pad, pad, pad, pad);
                        TypedValue tv = new TypedValue();
                        getTheme().resolveAttribute(
                                android.R.attr.selectableItemBackground, tv, true);
                        row.setBackgroundResource(tv.resourceId);
                        row.setOnClickListener(x -> ipInput.setText(ip));
                        deviceList.addView(row);
                    }
                });
            }).start();
        });

        btnConnect.setOnClickListener(v -> {
            String ip = ipInput.getText() == null ? "" : ipInput.getText().toString().trim();
            String code = codeInput.getText() == null ? "" : codeInput.getText().toString().trim();
            if (ip.isEmpty() || code.length() != 4) {
                sheetStatus.setText(R.string.conn_need_input);
                return;
            }
            prefs.edit().putString(KEY_IP, ip).putString(KEY_CODE, code).apply();
            btnConnect.setEnabled(false);
            sheetStatus.setText("连接中…");
            new Thread(() -> {
                String reply = Lan.ping(ip, Lan.TCP_PORT, code);
                boolean ok = false;
                String reason = "";
                try {
                    JSONObject o = new JSONObject(reply);
                    ok = o.optBoolean("ok");
                    reason = o.optString("reason", "");
                } catch (Throwable ignored) {
                }
                final boolean fok = ok;
                final String freason = reason;
                ui.post(() -> {
                    btnConnect.setEnabled(true);
                    if (fok) {
                        lastResult = "已连接";
                        sheetStatus.setText("已连接，可以开始打字");
                        sheet.dismiss();
                    } else {
                        lastResult = reasonText(freason);
                        sheetStatus.setText(lastResult);
                    }
                    pushStatus();
                });
            }).start();
        });

        sheet.show();
        BottomSheetBehavior<FrameLayout> behavior = sheet.getBehavior();
        if (behavior != null) {
            behavior.setSkipCollapsed(true);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        }
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void dispatchSend(String text) {
        String ip = prefs.getString(KEY_IP, "");
        String code = prefs.getString(KEY_CODE, "");
        final String ftext = text == null ? "" : text;
        new Thread(() -> {
            String reply = Lan.sendText(ip, Lan.TCP_PORT, code, ftext);
            boolean ok = false;
            String reason = "";
            try {
                JSONObject o = new JSONObject(reply);
                ok = o.optBoolean("ok");
                reason = o.optString("reason", "");
            } catch (Throwable ignored) {
            }
            lastResult = ok ? "已发送 " + ftext.length() + " 字" : reasonText(reason);
            final boolean fok = ok;
            final String msg = lastResult;
            ui.post(() -> {
                eval("window.onSend&&window.onSend(" + fok + "," + JSONObject.quote(msg) + ")");
                pushStatus();
            });
        }).start();
    }

    private class Bridge {

        @JavascriptInterface
        public boolean send(String text) {
            String ip = prefs.getString(KEY_IP, "");
            String code = prefs.getString(KEY_CODE, "");
            if (ip == null || ip.isEmpty() || code == null || code.isEmpty()) {
                return false;
            }
            dispatchSend(text);
            return true;
        }

        @JavascriptInterface
        public String statusText() {
            return statusLine();
        }

        @JavascriptInterface
        public void settings() {
            ui.post(KeyboardActivity.this::showConnectSheet);
        }

        @JavascriptInterface
        public void back() {
            ui.post(KeyboardActivity.this::finish);
        }
    }

    @Override
    protected void onDestroy() {
        if (sheet != null) {
            sheet.dismiss();
            sheet = null;
        }
        if (web != null) {
            web.removeJavascriptInterface("Android");
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
