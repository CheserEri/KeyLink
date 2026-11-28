package com.keylink;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Intent;
import android.graphics.Path;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * 接收端注入：把文本写入当前焦点输入框，再点一次第一个候选词。
 * 目前按 UU远程 自带键盘面板的布局取值，属于针对该版本 UI 的适配。
 */
public class InjectA11y extends AccessibilityService {

    /** 候选词 1 的相对坐标（在 2340x1080 上实测 1451,228） */
    private static final float CANDIDATE_X = 0.620f;
    private static final float CANDIDATE_Y = 0.211f;
    private static final long TAP_DELAY_MS = 300L;

    private static InjectA11y instance;

    public static boolean ready() {
        return instance != null;
    }

    public static boolean inject(String text) {
        InjectA11y s = instance;
        return s != null && s.doInject(text);
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        Ui.log("无障碍服务已连接");
    }

    @Override
    public boolean onUnbind(Intent intent) {
        if (instance == this) {
            instance = null;
        }
        Ui.log("无障碍服务已断开");
        return super.onUnbind(intent);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }

    private boolean doInject(String text) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            Ui.err("注入失败：拿不到当前窗口");
            return false;
        }
        AccessibilityNodeInfo node = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (node == null) {
            Ui.err("注入失败：没有焦点输入框");
            return false;
        }
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        boolean ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);
        Ui.log("写入 " + text.length() + " 字 ok=" + ok + " 目标=" + node.getPackageName());
        if (!ok) {
            return false;
        }
        new Handler(Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override
            public void run() {
                tapCandidate();
            }
        }, TAP_DELAY_MS);
        return true;
    }

    private void tapCandidate() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        float x = dm.widthPixels * CANDIDATE_X;
        float y = dm.heightPixels * CANDIDATE_Y;
        Path p = new Path();
        p.moveTo(x, y);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, 60))
                .build();
        boolean ok = dispatchGesture(gesture, null, null);
        Ui.log("点候选 " + (int) x + "," + (int) y + " ok=" + ok);
    }
}
