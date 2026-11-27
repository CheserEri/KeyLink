package com.keylink;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

public class MainActivity extends Activity {

    private LinearLayout root;
    private LinearLayout senderBox;
    private LinearLayout receiverBox;

    private EditText textInput;
    private EditText ipInput;
    private EditText codeInput;
    private TextView devicesView;
    private TextView rxStatus;
    private TextView logView;

    private final Handler ui = new Handler(Looper.getMainLooper());

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            if (rxStatus != null) {
                rxStatus.setText("状态：" + (RxService.running ? "接收中" : "已停止")
                        + "\n地址：" + Lan.localIp() + ":" + Lan.TCP_PORT
                        + "\n配对码：" + (RxService.running ? RxService.code : "—")
                        + "\n无障碍：" + (InjectA11y.ready() ? "已开启" : "未开启")
                        + "\n最近：" + (RxService.lastMessage.isEmpty() ? "—" : RxService.lastMessage));
            }
            ui.postDelayed(this, 700);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), dp(12), dp(12), dp(12));

        LinearLayout tabs = new LinearLayout(this);
        Button tabSend = new Button(this);
        tabSend.setText("发送");
        tabSend.setOnClickListener(new android.view.View.OnClickListener() {
            @Override
            public void onClick(android.view.View v) {
                showSender();
            }
        });
        Button tabRecv = new Button(this);
        tabRecv.setText("接收");
        tabRecv.setOnClickListener(new android.view.View.OnClickListener() {
            @Override
            public void onClick(android.view.View v) {
                showReceiver();
            }
        });
        tabs.addView(tabSend, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        tabs.addView(tabRecv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(tabs);

        buildSender();
        buildReceiver();

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);
        showSender();
        ui.post(poll);
    }

    private void buildSender() {
        senderBox = new LinearLayout(this);
        senderBox.setOrientation(LinearLayout.VERTICAL);

        textInput = new EditText(this);
        textInput.setHint("在这里输入要发送的文字（使用系统输入法）");
        textInput.setMinLines(4);
        textInput.setGravity(android.view.Gravity.TOP);
        textInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        senderBox.addView(textInput);

        Button find = new Button(this);
        find.setText("搜索局域网设备");
        devicesView = new TextView(this);
        devicesView.setText("尚未搜索");
        find.setOnClickListener(new android.view.View.OnClickListener() {
            @Override
            public void onClick(android.view.View v) {
                doDiscover();
            }
        });
        senderBox.addView(find);
        senderBox.addView(devicesView);

        ipInput = new EditText(this);
        ipInput.setHint("接收端 IP（也可手动填写）");
        ipInput.setInputType(InputType.TYPE_CLASS_TEXT);
        senderBox.addView(ipInput);

        codeInput = new EditText(this);
        codeInput.setHint("配对码（4 位数字）");
        codeInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        senderBox.addView(codeInput);

        Button send = new Button(this);
        send.setText("发送");
        send.setOnClickListener(new android.view.View.OnClickListener() {
            @Override
            public void onClick(android.view.View v) {
                doSend();
            }
        });
        senderBox.addView(send);
    }

    private void buildReceiver() {
        receiverBox = new LinearLayout(this);
        receiverBox.setOrientation(LinearLayout.VERTICAL);

        rxStatus = new TextView(this);
        rxStatus.setTextSize(14);
        receiverBox.addView(rxStatus);

        LinearLayout row = new LinearLayout(this);
        Button start = new Button(this);
        start.setText("开始接收");
        start.setOnClickListener(new android.view.View.OnClickListener() {
            @Override
            public void onClick(android.view.View v) {
                if (Build.VERSION.SDK_INT >= 26) {
                    startForegroundService(new Intent(MainActivity.this, RxService.class));
                } else {
                    startService(new Intent(MainActivity.this, RxService.class));
                }
            }
        });
        Button stop = new Button(this);
        stop.setText("停止");
        stop.setOnClickListener(new android.view.View.OnClickListener() {
            @Override
            public void onClick(android.view.View v) {
                RxService.stopAll();
                stopService(new Intent(MainActivity.this, RxService.class));
            }
        });
        row.addView(start, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(stop, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        receiverBox.addView(row);

        Button a11y = new Button(this);
        a11y.setText("打开无障碍设置（必须开启）");
        a11y.setOnClickListener(new android.view.View.OnClickListener() {
            @Override
            public void onClick(android.view.View v) {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            }
        });
        receiverBox.addView(a11y);
    }

    private void showSender() {
        root.removeView(receiverBox);
        root.removeView(senderBox);
        root.addView(senderBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        root.removeView(logView);
        attachLog();
    }

    private void showReceiver() {
        root.removeView(senderBox);
        root.removeView(receiverBox);
        root.addView(receiverBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.removeView(logView);
        attachLog();
        Ui.log("当前为接收端");
    }

    private void attachLog() {
        if (logView == null) {
            logView = new TextView(this);
            logView.setTextSize(11);
            logView.setPadding(0, dp(8), 0, 0);
        }
        root.addView(logView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        Ui.bind(logView);
    }

    private void doDiscover() {
        devicesView.setText("搜索中…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<String> found = Lan.discover(1800);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (found.isEmpty()) {
                            devicesView.setText("没有搜到设备，请确认两台设备在同一 WiFi");
                        } else {
                            StringBuilder sb = new StringBuilder();
                            for (String s : found) {
                                sb.append("• ").append(s).append('\n');
                            }
                            devicesView.setText(sb.toString());
                            ipInput.setText(found.get(0).split("\\s+")[0]);
                        }
                    }
                });
            }
        }).start();
    }

    private void doSend() {
        final String ip = ipInput.getText().toString().trim();
        final String code = codeInput.getText().toString().trim();
        final String text = textInput.getText().toString();
        if (ip.isEmpty() || text.isEmpty()) {
            Ui.err("请填写 IP 和文字");
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                final String result = Lan.sendText(ip, Lan.TCP_PORT, code, text);
                Ui.log("发送结果: " + result);
            }
        }).start();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onDestroy() {
        ui.removeCallbacks(poll);
        Ui.unbind(logView);
        super.onDestroy();
    }
}
