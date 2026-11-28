package com.keylink;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;

/** 接收端：显示配对码与本机地址，启停接收服务。 */
public class ReceiverActivity extends AppCompatActivity {

    private TextView statusText;
    private TextView codeText;
    private TextView addrText;
    private TextView a11yText;
    private TextView logText;
    private ScrollView logScroll;
    private MaterialButton btnToggle;
    private MaterialButton btnA11y;

    private final Handler ui = new Handler(Looper.getMainLooper());

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            refresh();
            ui.postDelayed(this, 700);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_receiver);

        statusText = findViewById(R.id.statusText);
        codeText = findViewById(R.id.codeText);
        addrText = findViewById(R.id.addrText);
        a11yText = findViewById(R.id.a11yText);
        logText = findViewById(R.id.logText);
        logScroll = findViewById(R.id.logScroll);
        btnToggle = findViewById(R.id.btnToggle);
        btnA11y = findViewById(R.id.btnA11y);

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());

        btnToggle.setOnClickListener(v -> {
            if (RxService.running) {
                RxService.stopAll();
                stopService(new Intent(this, RxService.class));
            } else {
                Intent i = new Intent(this, RxService.class);
                if (Build.VERSION.SDK_INT >= 26) {
                    startForegroundService(i);
                } else {
                    startService(i);
                }
            }
            ui.postDelayed(this::refresh, 200);
        });

        btnA11y.setOnClickListener(v ->
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));

        Ui.bind(logText);
        ui.post(poll);
    }

    private void refresh() {
        boolean running = RxService.running;
        statusText.setText(running ? "● 接收中" : "● 未启动");
        statusText.setTextColor(getColor(running ? R.color.online : R.color.text_secondary));

        codeText.setText(running && !RxService.code.isEmpty() ? RxService.code : "— — — —");
        addrText.setText(Lan.localIp() + " : " + Lan.TCP_PORT);

        boolean a11y = InjectA11y.ready();
        a11yText.setText(a11y ? R.string.rx_a11y_on : R.string.rx_a11y_off);
        a11yText.setTextColor(getColor(a11y ? R.color.text_secondary : R.color.danger));
        btnA11y.setVisibility(a11y ? View.GONE : View.VISIBLE);

        btnToggle.setText(running ? R.string.rx_stop : R.string.rx_start);
        logScroll.post(() -> logScroll.fullScroll(View.FOCUS_DOWN));
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacks(poll);
        Ui.unbind(logText);
        super.onDestroy();
    }
}
