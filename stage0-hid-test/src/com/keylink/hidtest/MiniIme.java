package com.keylink.hidtest;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.inputmethodservice.InputMethodService;
import android.view.View;
import android.view.inputmethod.InputConnection;

/**
 * 最小接收型输入法：不显示键盘，只把广播收到的文本 commitText 给当前输入连接。
 * 用于验证"A 手机打完整文字 -> B 一次性注入当前焦点输入框"是否可行。
 */
public class MiniIme extends InputMethodService {

    static final String TAG = "KeyLinkIme";
    static final String ACTION_COMMIT = "com.keylink.ime.COMMIT";

    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String text = intent.getStringExtra("text");
            String b64 = intent.getStringExtra("text64");
            if (b64 != null) {
                try {
                    text = new String(android.util.Base64.decode(b64, android.util.Base64.NO_WRAP), "UTF-8");
                } catch (Throwable t) {
                    L.e(TAG, "base64 decode failed: " + t);
                }
            }
            InputConnection ic = getCurrentInputConnection();
            L.i(TAG, "received text=" + text + " connection=" + ic);
            if (ic == null) {
                L.e(TAG, "RESULT no input connection");
                return;
            }
            if (text == null) {
                L.e(TAG, "RESULT empty text");
                return;
            }
            boolean ok = ic.commitText(text, 1);
            L.i(TAG, "RESULT commitText ok=" + ok + " len=" + text.length());
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        registerReceiver(rx, new IntentFilter(ACTION_COMMIT));
        L.i(TAG, "IME created, package=" + getPackageName());
    }

    @Override
    public void onDestroy() {
        try {
            unregisterReceiver(rx);
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }

    @Override
    public View onCreateInputView() {
        // 不显示任何键盘界面
        return null;
    }
}
