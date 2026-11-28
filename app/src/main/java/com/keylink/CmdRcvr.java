package com.keylink;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/** 仅用于 adb 调试：
 *  am broadcast -a com.keylink.CMD -p com.keylink --es action start|stop|status|discover
 *  am broadcast -a com.keylink.CMD -p com.keylink --es action send --es ip 192.168.x.x --es code 1234 --es text hello
 */
public class CmdRcvr extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getStringExtra("action");
        if (action == null) {
            Ui.err("CMD 缺少 action");
            return;
        }
        switch (action) {
            case "start":
                if (Build.VERSION.SDK_INT >= 26) {
                    context.startForegroundService(new Intent(context, RxService.class));
                } else {
                    context.startService(new Intent(context, RxService.class));
                }
                break;
            case "stop":
                RxService.stopAll();
                context.stopService(new Intent(context, RxService.class));
                break;
            case "status":
                Ui.log("status running=" + RxService.running
                        + " code=" + RxService.code
                        + " a11y=" + InjectA11y.ready()
                        + " ip=" + Lan.localIp()
                        + " last=" + RxService.lastMessage);
                break;
            case "discover":
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        Ui.log("发现结果: " + Lan.discover(1500));
                    }
                }).start();
                break;
            case "clip": {
                String text = intent.getStringExtra("text");
                String b64 = intent.getStringExtra("text64");
                if (b64 != null) {
                    try {
                        text = new String(android.util.Base64.decode(b64, android.util.Base64.NO_WRAP), "UTF-8");
                    } catch (Throwable t) {
                        Ui.err("base64 解码失败: " + t);
                    }
                }
                android.content.ClipboardManager cm = (android.content.ClipboardManager)
                        context.getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("keylink", text));
                Ui.log("剪贴板已写入: " + text);
                break;
            }
            case "send": {
                final String ip = intent.getStringExtra("ip");
                final String code = intent.getStringExtra("code");
                final String text = intent.getStringExtra("text");
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        Ui.log("发送结果: " + Lan.sendText(ip, Lan.TCP_PORT, code, text));
                    }
                }).start();
                break;
            }
            default:
                Ui.err("未知 action: " + action);
        }
    }
}
