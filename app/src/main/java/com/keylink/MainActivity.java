package com.keylink;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

/** 首页：蓝牙键盘设置 + 进入键盘。 */
public class MainActivity extends AppCompatActivity {

    private static final int REQ_BT = 1;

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

        startHid();
        ui.post(tick);
    }

    /** Android 12 起蓝牙权限是运行时权限，没授权就启动服务会直接闪退。 */
    private void startHid() {
        if (Build.VERSION.SDK_INT >= 31 && !hasBtPermission()) {
            requestPermissions(new String[]{
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.BLUETOOTH_ADVERTISE}, REQ_BT);
            return;
        }
        Intent i = new Intent(this, HidService.class);
        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(i);
        } else {
            startService(i);
        }
    }

    private boolean hasBtPermission() {
        if (Build.VERSION.SDK_INT < 31) {
            return true;
        }
        return checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                == PackageManager.PERMISSION_GRANTED
                && checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE)
                == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    public void onRequestPermissionsResult(int requestCode,
                                           @NonNull String[] permissions,
                                           @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_BT) {
            return;
        }
        if (hasBtPermission()) {
            startHid();
        } else if (status != null) {
            status.setText("需要「附近的设备」权限才能注册蓝牙键盘");
        }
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
