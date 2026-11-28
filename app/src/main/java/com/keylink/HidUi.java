package com.keylink;

import android.app.Activity;
import android.bluetooth.BluetoothDevice;
import android.content.Intent;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.Set;

/** 蓝牙键盘连接面板：首页内嵌与键盘页弹窗共用同一套内容。 */
final class HidUi {

    private HidUi() {
    }

    static int dp(Activity a, int v) {
        return (int) (v * a.getResources().getDisplayMetrics().density + 0.5f);
    }

    static String statusLine() {
        if (HidService.connected) {
            return "已连接 " + HidService.hostName;
        }
        if (!HidService.bluetoothOn) {
            return "蓝牙未开启";
        }
        if (HidService.registered) {
            return "未连接设备";
        }
        if (!HidService.lastError.isEmpty()) {
            return HidService.lastError;
        }
        return "正在注册蓝牙键盘…";
    }

    /** 生成连接面板：说明 + 两个操作 + 已配对设备列表。 */
    static LinearLayout panel(final Activity a, final Runnable afterConnect) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);

        TextView hint = new TextView(a);
        hint.setText(R.string.kbd_ble_hint);
        hint.setTextSize(12.5f);
        hint.setLineSpacing(dp(a, 3), 1f);
        hint.setTextColor(a.getColor(R.color.text_secondary));
        box.addView(hint);

        LinearLayout actions = new LinearLayout(a);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(0, dp(a, 12), 0, dp(a, 4));

        MaterialButton discover = pill(a, R.string.rx_bt_discover);
        discover.setOnClickListener(v -> {
            HidService s = HidService.get();
            if (s != null) {
                s.requestDiscoverable();
            }
        });
        actions.addView(discover, new LinearLayout.LayoutParams(0, dp(a, 42), 1f));

        MaterialButton sys = pill(a, R.string.rx_bt_sys);
        sys.setOnClickListener(v -> a.startActivity(
                new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)));
        LinearLayout.LayoutParams sysLp = new LinearLayout.LayoutParams(0, dp(a, 42), 1f);
        sysLp.setMarginStart(dp(a, 10));
        actions.addView(sys, sysLp);
        box.addView(actions);

        HidService service = HidService.get();
        Set<BluetoothDevice> bonded = service == null ? null : service.bondedDevices();
        if (bonded == null || bonded.isEmpty()) {
            TextView empty = new TextView(a);
            empty.setText(R.string.rx_bt_no_device);
            empty.setTextSize(12.5f);
            empty.setTextColor(a.getColor(R.color.text_secondary));
            empty.setPadding(0, dp(a, 16), 0, dp(a, 16));
            box.addView(empty);
        } else {
            boolean first = true;
            for (final BluetoothDevice d : bonded) {
                if (!first) {
                    box.addView(line(a));
                }
                first = false;
                box.addView(row(a, d, afterConnect));
            }
        }
        return box;
    }

    private static MaterialButton pill(Activity a, int text) {
        MaterialButton b = new MaterialButton(a, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        b.setAllCaps(false);
        b.setText(text);
        b.setTextSize(13);
        b.setCornerRadius(dp(a, 12));
        b.setInsetTop(0);
        b.setInsetBottom(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(a, 8), 0, dp(a, 8), 0);
        return b;
    }

    private static View line(Activity a) {
        View v = new View(a);
        v.setBackgroundColor(a.getColor(R.color.divider));
        v.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1));
        return v;
    }

    /** 一行设备：名称 + 地址，右侧显示已连接标记或箭头。 */
    private static View row(final Activity a, final BluetoothDevice d, final Runnable afterConnect) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(a, 13), 0, dp(a, 13));

        TypedValue tv = new TypedValue();
        a.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        row.setBackgroundResource(tv.resourceId);
        row.setClickable(true);

        LinearLayout texts = new LinearLayout(a);
        texts.setOrientation(LinearLayout.VERTICAL);

        TextView name = new TextView(a);
        name.setText(HidService.safeName(d));
        name.setTextSize(15);
        name.setTextColor(a.getColor(R.color.text_primary));
        name.setTypeface(Typeface.DEFAULT, Typeface.NORMAL);
        texts.addView(name);

        TextView addr = new TextView(a);
        addr.setText(d.getAddress());
        addr.setTextSize(11.5f);
        addr.setTextColor(a.getColor(R.color.text_secondary));
        addr.setPadding(0, dp(a, 2), 0, 0);
        texts.addView(addr);

        row.addView(texts, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        boolean on = d.getAddress().equals(HidService.hostAddress);
        TextView tail = new TextView(a);
        tail.setText(on ? a.getString(R.string.rx_bt_on) : "›");
        tail.setTextSize(on ? 11.5f : 18f);
        tail.setTextColor(on ? a.getColor(R.color.brand_primary)
                : a.getColor(R.color.text_secondary));
        row.addView(tail);

        row.setOnClickListener(v -> {
            HidService s = HidService.get();
            if (s != null) {
                s.connectTo(d.getAddress());
            }
            if (afterConnect != null) {
                afterConnect.run();
            }
        });
        return row;
    }

    /** 键盘页齿轮用：把同一套面板放进弹窗。 */
    static void showDialog(final Activity a) {
        final androidx.appcompat.app.AlertDialog[] holder = new androidx.appcompat.app.AlertDialog[1];
        LinearLayout panel = panel(a, () -> {
            if (holder[0] != null) {
                holder[0].dismiss();
            }
        });
        panel.setPadding(dp(a, 20), dp(a, 8), dp(a, 20), 0);
        holder[0] = new MaterialAlertDialogBuilder(a)
                .setTitle(R.string.kbd_ble_title)
                .setView(panel)
                .setPositiveButton(R.string.rx_bt_disconnect, (d, which) -> {
                    HidService s = HidService.get();
                    if (s != null) {
                        s.disconnect();
                    }
                })
                .setNegativeButton(R.string.rx_bt_close, null)
                .create();
        holder[0].show();
    }
}
