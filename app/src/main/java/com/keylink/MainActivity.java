package com.keylink;

import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

/** 首页：选择这台设备当键盘还是当接收端。 */
public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        findViewById(R.id.cardKeyboard).setOnClickListener(v ->
                startActivity(new Intent(this, KeyboardActivity.class)));

        findViewById(R.id.cardReceiver).setOnClickListener(v ->
                startActivity(new Intent(this, ReceiverActivity.class)));
    }
}
