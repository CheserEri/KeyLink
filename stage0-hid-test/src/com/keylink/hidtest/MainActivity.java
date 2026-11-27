package com.keylink.hidtest;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

public class MainActivity extends Activity {

    private TextView logView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);

        bar.addView(button("可被发现", new String[]{"discoverable"}));
        bar.addView(button("发送 Hello", new String[]{"type", "text", "Hello KeyLink 123"}));
        bar.addView(button("连接已配对设备", new String[]{"connect"}));

        logView = new TextView(this);
        logView.setTextSize(12);
        logView.setPadding(24, 24, 24, 24);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(logView);

        root.addView(bar);
        root.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);

        L.bind(logView);
        startService(new Intent(this, HidTestService.class));
    }

    private Button button(String text, final String[] action) {
        Button b = new Button(this);
        b.setText(text);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(MainActivity.this, HidTestService.class);
                i.putExtra("action", action[0]);
                for (int k = 1; k + 1 < action.length; k += 2) {
                    i.putExtra(action[k], action[k + 1]);
                }
                startService(i);
            }
        });
        return b;
    }

    @Override
    protected void onDestroy() {
        L.unbind(logView);
        super.onDestroy();
    }
}
