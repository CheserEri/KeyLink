package com.keylink.hidtest;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * 无障碍最小原型：把收到的文本通过 ACTION_SET_TEXT 写入当前焦点控件。
 * 用于验证"不写输入法是否也能注入整段中文"。
 */
public class SetTextA11y extends AccessibilityService {

    static final String TAG = "KeyLinkA11y";
    static final String ACTION_SET_TEXT = "com.keylink.a11y.SETTEXT";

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
            if (text == null) {
                L.e(TAG, "RESULT empty text");
                return;
            }
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) {
                L.e(TAG, "RESULT no root window");
                return;
            }
            AccessibilityNodeInfo focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (focused == null) {
                L.e(TAG, "RESULT no focused input node");
                return;
            }
            L.i(TAG, "focused cls=" + focused.getClassName() + " id=" + focused.getViewIdResourceName());
            Bundle args = new Bundle();
            args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
            boolean ok = focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
            L.i(TAG, "RESULT ACTION_SET_TEXT ok=" + ok + " len=" + text.length());
        }
    };

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        registerReceiver(rx, new IntentFilter(ACTION_SET_TEXT));
        L.i(TAG, "accessibility connected");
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
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }
}
