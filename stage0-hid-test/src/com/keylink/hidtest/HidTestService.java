package com.keylink.hidtest;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothHidDevice;
import android.bluetooth.BluetoothHidDeviceAppSdpSettings;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;

/**
 * 阶段 0 验证：本机是否能作为蓝牙 HID 键盘（HID Device 角色），
 * 并把按键发送到已连接的 Host（PC / 平板）。
 */
public class HidTestService extends Service {

    static final String TAG = "KeyLinkHid";
    private static final int NOTIFY_ID = 1001;

    /** 标准键盘描述符（Report ID = 1）。 */
    private static final byte[] KEYBOARD_DESCRIPTOR = new byte[]{
            0x05, 0x01, 0x09, 0x06, (byte) 0xA1, 0x01, (byte) 0x85, 0x01,
            0x05, 0x07, 0x19, (byte) 0xE0, 0x29, (byte) 0xE7,
            0x15, 0x00, 0x25, 0x01, 0x75, 0x01, (byte) 0x95, 0x08, (byte) 0x81, 0x02,
            (byte) 0x95, 0x01, 0x75, 0x08, (byte) 0x81, 0x01,
            (byte) 0x95, 0x06, 0x75, 0x08, 0x15, 0x00, 0x25, 0x65, 0x05, 0x07,
            0x19, 0x00, 0x29, 0x65, (byte) 0x81, 0x00, (byte) 0xC0
    };

    private static final Map<Character, int[]> CHAR_MAP = new HashMap<Character, int[]>();

    static {
        String lower = "abcdefghijklmnopqrstuvwxyz";
        for (int i = 0; i < lower.length(); i++) {
            CHAR_MAP.put(lower.charAt(i), new int[]{0x00, 0x04 + i});
            CHAR_MAP.put(Character.toUpperCase(lower.charAt(i)), new int[]{0x02, 0x04 + i});
        }
        for (int i = 1; i <= 9; i++) {
            CHAR_MAP.put((char) ('0' + i), new int[]{0x00, 0x1D + i});
        }
        CHAR_MAP.put('0', new int[]{0x00, 0x27});
        CHAR_MAP.put(' ', new int[]{0x00, 0x2C});
        CHAR_MAP.put('\n', new int[]{0x00, 0x28});
        CHAR_MAP.put('\t', new int[]{0x00, 0x2B});
        CHAR_MAP.put('-', new int[]{0x00, 0x2D});
        CHAR_MAP.put('=', new int[]{0x00, 0x2E});
        CHAR_MAP.put('[', new int[]{0x00, 0x2F});
        CHAR_MAP.put(']', new int[]{0x00, 0x30});
        CHAR_MAP.put('\\', new int[]{0x00, 0x31});
        CHAR_MAP.put(';', new int[]{0x00, 0x33});
        CHAR_MAP.put('\'', new int[]{0x00, 0x34});
        CHAR_MAP.put('`', new int[]{0x00, 0x35});
        CHAR_MAP.put(',', new int[]{0x00, 0x36});
        CHAR_MAP.put('.', new int[]{0x00, 0x37});
        CHAR_MAP.put('/', new int[]{0x00, 0x38});
        CHAR_MAP.put('_', new int[]{0x02, 0x2D});
        CHAR_MAP.put('+', new int[]{0x02, 0x2E});
        CHAR_MAP.put('{', new int[]{0x02, 0x2F});
        CHAR_MAP.put('}', new int[]{0x02, 0x30});
        CHAR_MAP.put('|', new int[]{0x02, 0x31});
        CHAR_MAP.put(':', new int[]{0x02, 0x33});
        CHAR_MAP.put('"', new int[]{0x02, 0x34});
        CHAR_MAP.put('~', new int[]{0x02, 0x35});
        CHAR_MAP.put('<', new int[]{0x02, 0x36});
        CHAR_MAP.put('>', new int[]{0x02, 0x37});
        CHAR_MAP.put('?', new int[]{0x02, 0x38});
        CHAR_MAP.put('!', new int[]{0x02, 0x1E});
        CHAR_MAP.put('@', new int[]{0x02, 0x1F});
        CHAR_MAP.put('#', new int[]{0x02, 0x20});
        CHAR_MAP.put('$', new int[]{0x02, 0x21});
        CHAR_MAP.put('%', new int[]{0x02, 0x22});
        CHAR_MAP.put('^', new int[]{0x02, 0x23});
        CHAR_MAP.put('&', new int[]{0x02, 0x24});
        CHAR_MAP.put('*', new int[]{0x02, 0x25});
        CHAR_MAP.put('(', new int[]{0x02, 0x26});
        CHAR_MAP.put(')', new int[]{0x02, 0x27});
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Executor executor = new Executor() {
        @Override
        public void execute(Runnable r) {
            r.run();
        }
    };

    private BluetoothAdapter adapter;
    private BluetoothHidDevice hid;
    private BluetoothDevice host;

    private final android.content.BroadcastReceiver bondReceiver = new android.content.BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            BluetoothDevice d = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
            int state = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, -1);
            L.i(TAG, "RESULT bondStateChanged " + name(d) + " state=" + state);
            if (state == BluetoothDevice.BOND_BONDED && d != null && hid != null) {
                L.i(TAG, "RESULT connect after bond=" + hid.connect(d));
            }
        }
    };

    private final BluetoothProfile.ServiceListener profileListener = new BluetoothProfile.ServiceListener() {
        @Override
        public void onServiceConnected(int profile, BluetoothProfile proxy) {
            L.i(TAG, "RESULT onServiceConnected profile=" + profile + " proxy=" + proxy);
            if (profile == BluetoothProfile.HID_DEVICE && proxy instanceof BluetoothHidDevice) {
                hid = (BluetoothHidDevice) proxy;
                registerApp();
            } else {
                L.e(TAG, "RESULT HID_DEVICE proxy unavailable, ROM may not support HID Device role");
            }
        }

        @Override
        public void onServiceDisconnected(int profile) {
            L.e(TAG, "RESULT onServiceDisconnected profile=" + profile);
            if (profile == BluetoothProfile.HID_DEVICE) {
                hid = null;
            }
        }
    };

    private final BluetoothHidDevice.Callback callback = new BluetoothHidDevice.Callback() {
        @Override
        public void onAppStatusChanged(BluetoothDevice pluggedDevice, boolean registered) {
            L.i(TAG, "RESULT onAppStatusChanged registered=" + registered
                    + " plugged=" + name(pluggedDevice));
        }

        @Override
        public void onConnectionStateChanged(BluetoothDevice device, int state) {
            L.i(TAG, "RESULT onConnectionStateChanged device=" + name(device) + " state=" + stateLabel(state));
            if (state == BluetoothProfile.STATE_CONNECTED) {
                host = device;
            } else if (state == BluetoothProfile.STATE_DISCONNECTED && device.equals(host)) {
                host = null;
            }
        }

        @Override
        public void onGetReport(BluetoothDevice device, byte type, byte id, int bufferSize) {
            L.i(TAG, "onGetReport type=" + type + " id=" + id + " size=" + bufferSize);
            try {
                hid.replyReport(device, type, id, new byte[]{0, 0, 0, 0, 0, 0, 0, 0});
            } catch (Throwable t) {
                L.e(TAG, "replyReport failed: " + t);
            }
        }

        @Override
        public void onSetReport(BluetoothDevice device, byte type, byte id, byte[] data) {
            L.i(TAG, "onSetReport type=" + type + " id=" + id);
            try {
                hid.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS);
            } catch (Throwable t) {
                L.e(TAG, "reportError failed: " + t);
            }
        }

        @Override
        public void onSetProtocol(BluetoothDevice device, byte protocol) {
            L.i(TAG, "onSetProtocol protocol=" + protocol);
        }

        @Override
        public void onInterruptData(BluetoothDevice device, byte reportId, byte[] data) {
            L.i(TAG, "onInterruptData id=" + reportId + " len=" + (data == null ? 0 : data.length));
        }

        @Override
        public void onVirtualCableUnplug(BluetoothDevice device) {
            L.i(TAG, "onVirtualCableUnplug " + name(device));
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        startForeground(NOTIFY_ID, buildNotification());
        registerReceiver(bondReceiver, new android.content.IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED));
        initBluetooth();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            handle(intent);
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        try {
            unregisterReceiver(bondReceiver);
        } catch (Throwable ignored) {
        }
        try {
            if (hid != null) {
                hid.unregisterApp();
            }
            if (adapter != null) {
                adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid);
            }
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void initBluetooth() {
        BluetoothManager bm = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        adapter = bm == null ? null : bm.getAdapter();
        if (adapter == null) {
            L.e(TAG, "RESULT no bluetooth adapter");
            return;
        }
        L.i(TAG, "adapter=" + adapter.getAddress() + " enabled=" + adapter.isEnabled()
                + " name=" + adapter.getName());
        boolean requested = adapter.getProfileProxy(this, profileListener, BluetoothProfile.HID_DEVICE);
        L.i(TAG, "RESULT getProfileProxy(HID_DEVICE) requested=" + requested);
    }

    private void registerApp() {
        BluetoothHidDeviceAppSdpSettings sdp = new BluetoothHidDeviceAppSdpSettings(
                "KeyLink Keyboard",
                "KeyLink HID test keyboard",
                "KeyLink",
                BluetoothHidDevice.SUBCLASS1_KEYBOARD,
                KEYBOARD_DESCRIPTOR);
        try {
            boolean ok = hid.registerApp(sdp, null, null, executor, callback);
            L.i(TAG, "RESULT registerApp returned " + ok);
        } catch (Throwable t) {
            L.e(TAG, "RESULT registerApp threw: " + t);
        }
    }

    private void handle(Intent intent) {
        String action = intent.getStringExtra("action");
        if (action == null) {
            action = "status";
        }
        L.i(TAG, "CMD action=" + action);
        switch (action) {
            case "discoverable":
                makeDiscoverable();
                break;
            case "status":
                dumpStatus();
                break;
            case "type":
                typeText(intent.getStringExtra("text"));
                break;
            case "raw":
                sendKey(intent.getIntExtra("usage", 0x04), intent.getBooleanExtra("shift", false));
                break;
            case "connect": {
                String addr = intent.getStringExtra("addr");
                connect(addr);
                break;
            }
            case "pair": {
                String addr = intent.getStringExtra("addr");
                if (adapter == null || addr == null || addr.length() != 17) {
                    L.e(TAG, "RESULT pair failed: bad addr");
                    break;
                }
                BluetoothDevice d = adapter.getRemoteDevice(addr);
                L.i(TAG, "RESULT createBond(" + name(d) + ")=" + d.createBond()
                        + " bondState=" + d.getBondState());
                break;
            }
            case "unregister":
                if (hid != null) {
                    hid.unregisterApp();
                    L.i(TAG, "unregisterApp called");
                }
                break;
            default:
                L.e(TAG, "unknown action " + action);
        }
    }

    private void makeDiscoverable() {
        if (adapter == null) {
            return;
        }
        L.i(TAG, "scanMode(before)=" + adapter.getScanMode());
        try {
            Intent i = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
            i.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 600);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            L.i(TAG, "RESULT requested discoverable via system dialog");
        } catch (Throwable t) {
            L.e(TAG, "RESULT discoverable request failed: " + t);
        }
    }

    private void dumpStatus() {
        L.i(TAG, "STATUS hid=" + hid + " host=" + name(host));
        if (adapter != null) {
            L.i(TAG, "STATUS scanMode=" + adapter.getScanMode() + " discovering=" + adapter.isDiscovering());
            Set<BluetoothDevice> bonded = adapter.getBondedDevices();
            if (bonded != null) {
                for (BluetoothDevice d : bonded) {
                    L.i(TAG, "STATUS bonded " + d.getAddress() + " " + d.getName() + " type=" + d.getType());
                }
            }
        }
    }

    private void connect(String addr) {
        if (hid == null) {
            L.e(TAG, "RESULT connect failed: hid null");
            return;
        }
        if (addr != null && addr.length() == 17) {
            BluetoothDevice d = adapter.getRemoteDevice(addr);
            boolean ok = hid.connect(d);
            L.i(TAG, "RESULT connect(" + name(d) + ")=" + ok);
            return;
        }
        Set<BluetoothDevice> bonded = adapter.getBondedDevices();
        if (bonded == null || bonded.isEmpty()) {
            L.e(TAG, "RESULT no bonded device to connect");
            return;
        }
        for (BluetoothDevice d : bonded) {
            if (host != null) {
                break;
            }
            boolean ok = hid.connect(d);
            L.i(TAG, "RESULT connect(" + name(d) + ")=" + ok);
        }
    }

    private void typeText(String text) {
        if (text == null) {
            return;
        }
        if (host == null) {
            L.e(TAG, "RESULT type failed: no connected host");
            return;
        }
        L.i(TAG, "RESULT typing \"" + text + "\"");
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            final int[] code = CHAR_MAP.get(c);
            if (code == null) {
                L.e(TAG, "unsupported char: " + c);
                continue;
            }
            final int index = i;
            main.postDelayed(new Runnable() {
                @Override
                public void run() {
                    sendKey(code[1], code[0] != 0);
                }
            }, 120L * index);
        }
    }

    private void sendKey(int usage, boolean shift) {
        if (hid == null || host == null) {
            L.e(TAG, "RESULT sendKey skipped: hid=" + (hid != null) + " host=" + (host != null));
            return;
        }
        byte mod = (byte) (shift ? 0x02 : 0x00);
        byte[] down = new byte[]{mod, 0, (byte) usage, 0, 0, 0, 0, 0};
        byte[] up = new byte[]{0, 0, 0, 0, 0, 0, 0, 0};
        boolean ok = hid.sendReport(host, 1, down);
        L.i(TAG, "RESULT sendReport usage=0x" + Integer.toHexString(usage) + " shift=" + shift + " ok=" + ok);
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (hid != null && host != null) {
                    hid.sendReport(host, 1, up);
                }
            }
        }, 40);
    }

    private static String name(BluetoothDevice d) {
        if (d == null) {
            return "null";
        }
        try {
            return d.getAddress() + "/" + d.getName();
        } catch (Throwable t) {
            return d.getAddress();
        }
    }

    private static String stateLabel(int state) {
        switch (state) {
            case BluetoothProfile.STATE_DISCONNECTED:
                return "DISCONNECTED";
            case BluetoothProfile.STATE_CONNECTING:
                return "CONNECTING";
            case BluetoothProfile.STATE_CONNECTED:
                return "CONNECTED";
            case BluetoothProfile.STATE_DISCONNECTING:
                return "DISCONNECTING";
            default:
                return String.valueOf(state);
        }
    }

    private Notification buildNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        String channelId = "hid_test";
        if (Build.VERSION.SDK_INT >= 26 && nm != null) {
            nm.createNotificationChannel(new NotificationChannel(
                    channelId, "HID Test", NotificationManager.IMPORTANCE_LOW));
        }
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(this, channelId);
        } else {
            b = new Notification.Builder(this);
        }
        return b.setContentTitle("KeyLink HID Test")
                .setContentText("虚拟蓝牙键盘运行中")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .build();
    }
}
