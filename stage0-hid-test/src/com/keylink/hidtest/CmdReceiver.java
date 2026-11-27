package com.keylink.hidtest;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 通过 adb 广播控制被测服务：am broadcast -a com.keylink.hidtest.CMD -p com.keylink.hidtest --es action status */
public class CmdReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        Intent svc = new Intent(context, HidTestService.class);
        svc.putExtras(intent);
        svc.setAction(intent.getAction());
        try {
            context.startService(svc);
        } catch (Throwable t) {
            L.e(HidTestService.TAG, "startService failed: " + t);
        }
    }
}
