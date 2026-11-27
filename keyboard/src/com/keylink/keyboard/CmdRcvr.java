package com.keylink.keyboard;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** adb 调试入口：
 *  am broadcast -a com.keylink.kbd.CMD -p com.keylink.keyboard --es action status
 *  am broadcast -a com.keylink.kbd.CMD -p com.keylink.keyboard --es action text --es text "Hello"
 *  am broadcast -a com.keylink.kbd.CMD -p com.keylink.keyboard --es action key --ei usage 40
 *  am broadcast -a com.keylink.kbd.CMD -p com.keylink.keyboard --es action connect --es addr AA:BB:CC:DD:EE:FF
 */
public class CmdRcvr extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getStringExtra("action");
        final HidService service = HidService.get();
        if (action == null || service == null) {
            return;
        }
        switch (action) {
            case "status":
                android.util.Log.i("KeyLinkKbd", "registered=" + HidService.registered
                        + " connected=" + HidService.connected
                        + " host=" + HidService.hostName);
                break;
            case "discoverable":
                service.requestDiscoverable();
                break;
            case "press":
                MainActivity.pressKeyById(intent.getStringExtra("key"));
                break;
            case "connect":
                service.connectTo(intent.getStringExtra("addr"));
                break;
            case "disconnect":
                service.disconnect();
                break;
            case "key":
                service.sendKey(intent.getIntExtra("usage", Keys.SPACE),
                        intent.getIntExtra("mods", 0));
                break;
            case "text": {
                String text = intent.getStringExtra("text");
                if (text == null) {
                    break;
                }
                for (int i = 0; i < text.length(); i++) {
                    int[] code = Keys.of(text.charAt(i));
                    if (code == null) {
                        continue;
                    }
                    service.sendKey(code[1], code[0]);
                }
                break;
            }
            default:
                break;
        }
    }
}
