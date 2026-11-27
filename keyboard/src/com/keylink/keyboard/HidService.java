package com.keylink.keyboard;

import android.annotation.SuppressLint;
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
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.util.Set;
import java.util.concurrent.Executor;

/** 把手机注册成蓝牙 HID 键盘，并负责连接、断线重连和按键下发。 */
public class HidService extends Service {

    static final String TAG = "KeyLinkKbd";
    private static final int NOTIFY_ID = 1;
    private static final String PREFS = "keylink";
    private static final String KEY_LAST_HOST = "last_host";

    /** 标准键盘描述符（Report ID = 1） */
    private static final byte[] KEYBOARD_DESCRIPTOR = new byte[]{
            0x05, 0x01, 0x09, 0x06, (byte) 0xA1, 0x01, (byte) 0x85, 0x01,
            0x05, 0x07, 0x19, (byte) 0xE0, 0x29, (byte) 0xE7,
            0x15, 0x00, 0x25, 0x01, 0x75, 0x01, (byte) 0x95, 0x08, (byte) 0x81, 0x02,
            (byte) 0x95, 0x01, 0x75, 0x08, (byte) 0x81, 0x01,
            (byte) 0x95, 0x06, 0x75, 0x08, 0x15, 0x00, 0x25, 0x65, 0x05, 0x07,
            0x19, 0x00, 0x29, 0x65, (byte) 0x81, 0x00, (byte) 0xC0
    };

    public static volatile boolean registered;
    public static volatile boolean connected;
    public static volatile String hostName = "";
    public static volatile String lastError = "";
    public static volatile boolean bluetoothOn;

    private static HidService instance;

    public static HidService get() {
        return instance;
    }

    private BluetoothAdapter adapter;
    private BluetoothHidDevice hid;
    private BluetoothDevice host;
    private SharedPreferences prefs;
    private boolean wantConnect;
    private int retry;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService keyQueue =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private final Executor executor = new Executor() {
        @Override
        public void execute(Runnable r) {
            r.run();
        }
    };

    private final BluetoothProfile.ServiceListener profileListener = new BluetoothProfile.ServiceListener() {
        @Override
        public void onServiceConnected(int profile, BluetoothProfile proxy) {
            if (profile == BluetoothProfile.HID_DEVICE && proxy instanceof BluetoothHidDevice) {
                hid = (BluetoothHidDevice) proxy;
                registerApp();
            } else {
                lastError = "系统不支持 HID Device";
            }
        }

        @Override
        public void onServiceDisconnected(int profile) {
            if (profile == BluetoothProfile.HID_DEVICE) {
                hid = null;
                registered = false;
            }
        }
    };

    private final BluetoothHidDevice.Callback callback = new BluetoothHidDevice.Callback() {
        @Override
        public void onAppStatusChanged(BluetoothDevice pluggedDevice, boolean isRegistered) {
            registered = isRegistered;
            android.util.Log.i(TAG, "app registered=" + isRegistered);
            if (isRegistered) {
                reconnectLast();
            }
        }

        @Override
        public void onConnectionStateChanged(BluetoothDevice device, int state) {
            android.util.Log.i(TAG, "conn state=" + state + " dev=" + safeName(device));
            if (state == BluetoothProfile.STATE_CONNECTED) {
                host = device;
                connected = true;
                retry = 0;
                hostName = safeName(device);
                prefs.edit().putString(KEY_LAST_HOST, device.getAddress()).apply();
            } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                if (device.equals(host)) {
                    connected = false;
                    host = null;
                }
                if (wantConnect) {
                    scheduleRetry();
                }
            }
        }

        @Override
        public void onGetReport(BluetoothDevice device, byte type, byte id, int bufferSize) {
            try {
                hid.replyReport(device, type, id, new byte[]{0, 0, 0, 0, 0, 0, 0, 0});
            } catch (Throwable ignored) {
            }
        }

        @Override
        public void onSetReport(BluetoothDevice device, byte type, byte id, byte[] data) {
            try {
                hid.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS);
            } catch (Throwable ignored) {
            }
        }

        @Override
        public void onSetProtocol(BluetoothDevice device, byte protocol) {
        }

        @Override
        public void onInterruptData(BluetoothDevice device, byte reportId, byte[] data) {
        }

        @Override
        public void onVirtualCableUnplug(BluetoothDevice device) {
            connected = false;
            host = null;
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        startForeground(NOTIFY_ID, buildNotification());
        initBluetooth();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        try {
            if (hid != null) {
                hid.unregisterApp();
            }
            if (adapter != null) {
                adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid);
            }
        } catch (Throwable ignored) {
        }
        instance = null;
        registered = false;
        connected = false;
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
            lastError = "没有蓝牙";
            return;
        }
        bluetoothOn = adapter.isEnabled();
        if (!bluetoothOn) {
            lastError = "蓝牙未开启";
            return;
        }
        adapter.getProfileProxy(this, profileListener, BluetoothProfile.HID_DEVICE);
    }

    private void registerApp() {
        BluetoothHidDeviceAppSdpSettings sdp = new BluetoothHidDeviceAppSdpSettings(
                "KeyLink Keyboard", "KeyLink HID keyboard", "KeyLink",
                BluetoothHidDevice.SUBCLASS1_KEYBOARD, KEYBOARD_DESCRIPTOR);
        try {
            hid.registerApp(sdp, null, null, executor, callback);
        } catch (Throwable t) {
            lastError = "注册失败: " + t;
        }
    }

    private void reconnectLast() {
        if (adapter == null || hid == null) {
            return;
        }
        String addr = prefs.getString(KEY_LAST_HOST, null);
        if (addr == null) {
            return;
        }
        for (BluetoothDevice d : adapter.getBondedDevices()) {
            if (d.getAddress().equals(addr)) {
                wantConnect = true;
                hid.connect(d);
                return;
            }
        }
    }

    private void scheduleRetry() {
        if (retry >= 3) {
            return;
        }
        retry++;
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                String addr = prefs.getString(KEY_LAST_HOST, null);
                if (addr == null || adapter == null || hid == null || connected) {
                    return;
                }
                for (BluetoothDevice d : adapter.getBondedDevices()) {
                    if (d.getAddress().equals(addr)) {
                        hid.connect(d);
                        return;
                    }
                }
            }
        }, 3000L * retry);
    }

    public Set<BluetoothDevice> bondedDevices() {
        return adapter == null ? null : adapter.getBondedDevices();
    }

    public boolean connectTo(String address) {
        if (adapter == null || hid == null) {
            lastError = "HID 尚未就绪";
            return false;
        }
        BluetoothDevice d = adapter.getRemoteDevice(address);
        wantConnect = true;
        retry = 0;
        return hid.connect(d);
    }

    public void disconnect() {
        wantConnect = false;
        try {
            if (hid != null && host != null) {
                hid.disconnect(host);
            }
        } catch (Throwable ignored) {
        }
        connected = false;
        host = null;
    }

    /** 申请可被发现，调用后系统会弹确认框。 */
    public void requestDiscoverable() {
        Intent i = new Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE);
        i.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
        } catch (Throwable t) {
            lastError = "无法请求可被发现: " + t;
        }
    }

    /** 发送一次按键（按下 + 抬起）。mods 为修饰键位掩码。 */
    public boolean sendKey(final int usage, final int mods) {
        if (hid == null || host == null) {
            lastError = "未连接";
            return false;
        }
        keyQueue.execute(new Runnable() {
            @Override
            public void run() {
                BluetoothHidDevice d = hid;
                BluetoothDevice t = host;
                if (d == null || t == null) {
                    android.util.Log.e(TAG, "queue: no device");
                    return;
                }
                try {
                    boolean r1 = d.sendReport(t, 1, new byte[]{0, 0, 0, 0, 0, 0, 0, 0});
                    Thread.sleep(10);
                    boolean r2 = d.sendReport(t, 1, new byte[]{(byte) mods, 0, (byte) usage, 0, 0, 0, 0, 0});
                    Thread.sleep(25);
                    boolean r3 = d.sendReport(t, 1, new byte[]{0, 0, 0, 0, 0, 0, 0, 0});
                    Thread.sleep(10);
                    android.util.Log.i(TAG, "key usage=" + usage + " mods=" + mods
                            + " r=" + r1 + "," + r2 + "," + r3);
                } catch (Throwable ex) {
                    android.util.Log.e(TAG, "key failed", ex);
                }
            }
        });
        return true;
    }

    public String localName() {
        try {
            return adapter == null ? "未知" : adapter.getName();
        } catch (Throwable t) {
            return "未知";
        }
    }

    @SuppressLint("MissingPermission")
    static String safeName(BluetoothDevice d) {
        if (d == null) {
            return "";
        }
        try {
            String n = d.getName();
            return n == null ? d.getAddress() : n;
        } catch (Throwable t) {
            return d.getAddress();
        }
    }

    private Notification buildNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        String channel = "kbd";
        if (Build.VERSION.SDK_INT >= 26 && nm != null) {
            nm.createNotificationChannel(new NotificationChannel(
                    channel, "KeyLink 键盘", NotificationManager.IMPORTANCE_LOW));
        }
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, channel)
                : new Notification.Builder(this);
        return b.setContentTitle("KeyLink 键盘")
                .setContentText("虚拟蓝牙键盘运行中")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .build();
    }
}
