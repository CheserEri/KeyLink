package com.keylink.hidtest;

import android.util.Log;
import android.widget.TextView;

/** 简单日志：同时写入 logcat 和界面文本，便于 adb 读取与肉眼观察。 */
public final class L {

    private static final StringBuilder SB = new StringBuilder();
    private static TextView view;

    private L() {
    }

    public static synchronized void bind(TextView tv) {
        view = tv;
        refresh();
    }

    public static synchronized void unbind(TextView tv) {
        if (view == tv) {
            view = null;
        }
    }

    public static void i(String tag, String msg) {
        Log.i(tag, msg);
        append("I/" + msg);
    }

    public static void e(String tag, String msg) {
        Log.e(tag, msg);
        append("E/" + msg);
    }

    private static synchronized void append(String line) {
        SB.append(line).append('\n');
        refresh();
    }

    private static synchronized void refresh() {
        if (view == null) {
            return;
        }
        final String text = SB.toString();
        view.post(new Runnable() {
            @Override
            public void run() {
                view.setText(text);
            }
        });
    }
}
