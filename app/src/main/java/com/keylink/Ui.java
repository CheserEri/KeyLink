package com.keylink;

import android.util.Log;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 统一日志：同时输出到 logcat 和界面。 */
public final class Ui {

    static final String TAG = "KeyLink";
    private static final StringBuilder SB = new StringBuilder();
    private static TextView view;

    private Ui() {
    }

    static synchronized void bind(TextView tv) {
        view = tv;
        if (tv != null) {
            tv.setText(SB.length() == 0 ? "暂无日志" : SB.toString());
        }
    }

    static synchronized void unbind(TextView tv) {
        if (view == tv) {
            view = null;
        }
    }

    public static void log(String msg) {
        Log.i(TAG, msg);
        append(msg);
    }

    public static void err(String msg) {
        Log.e(TAG, msg);
        append("E/ " + msg);
    }

    private static synchronized void append(String msg) {
        String line = new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date()) + "  " + msg;
        SB.append(line).append('\n');
        if (SB.length() > 12000) {
            SB.delete(0, SB.length() - 12000);
        }
        final String all = SB.toString();
        if (view != null) {
            view.post(new Runnable() {
                @Override
                public void run() {
                    view.setText(all);
                }
            });
        }
    }
}
