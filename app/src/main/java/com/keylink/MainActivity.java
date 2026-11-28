package com.keylink;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

/** 首页：蓝牙键盘设置 + 进入键盘。 */
public class MainActivity extends AppCompatActivity {

    private TextView status;
    private LinearLayout panel;
    private final Handler ui = new Handler(Looper.getMainLooper());

    /** 每秒刷一次状态；连接状态或设备列表变化时重建面板。 */
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (status != null) {
                status.setText(HidUi.statusLine());
            }
            if (!filled && HidService.get() != null) {
                fillPanel();
            } else if (!HidService.hostAddress.equals(lastHost)) {
                fillPanel();
            }
            ui.postDelayed(this, 1000);
        }
    };

    private boolean filled;
    private String lastHost = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        status = findViewById(R.id.status);
        panel = findViewById(R.id.panel);
        findViewById(R.id.btnKeyboard).setOnClickListener(v ->
                startActivity(new Intent(this, KeyboardActivity.class)));

        Intent i = new Intent(this, HidService.class);
        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(i);
        } else {
            startService(i);
        }
        ui.post(tick);
    }

    @Override
    protected void onResume() {
        super.onResume();
        fillPanel();
        if (status != null) {
            status.setText(HidUi.statusLine());
        }
    }

    /** 重建设备列表：配对状态可能在系统设置里变过。 */
    private void fillPanel() {
        if (panel == null) {
            return;
        }
        panel.removeAllViews();
        panel.addView(HidUi.panel(this, this::fillPanel));
        filled = HidService.get() != null;
        lastHost = HidService.hostAddress;
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacks(tick);
        super.onDestroy();
    }
}
