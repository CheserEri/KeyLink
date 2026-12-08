package com.keylink;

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

/** 把本机注册成蓝牙 HID 键盘，并与已配对的电脑建立连接、下发按键。 */
public class HidService extends Service {

    static final String TAG = "KeyLinkHid";
    /** 与 RxService 的前台通知 id 区分开，否则两者会互相覆盖。 */
    private static final int NOTIFY_ID = 2;
    private static final String PREFS = "keylink";
    private static final String KEY_LAST_HOST = "last_host";

    /** 复合描述符：Report ID 1 = 键盘，Report ID 2 = 鼠标（触控板）。 */
    private static final byte[] HID_DESCRIPTOR = new byte[]{
            /* ---- 键盘 ---- */
            0x05, 0x01, 0x09, 0x06, (byte) 0xA1, 0x01, (byte) 0x85, 0x01,
            0x05, 0x07, 0x19, (byte) 0xE0, 0x29, (byte) 0xE7,
            0x15, 0x00, 0x25, 0x01, 0x75, 0x01, (byte) 0x95, 0x08, (byte) 0x81, 0x02,
            (byte) 0x95, 0x01, 0x75, 0x08, (byte) 0x81, 0x01,
            (byte) 0x95, 0x06, 0x75, 0x08, 0x15, 0x00, 0x25, 0x65, 0x05, 0x07,
            0x19, 0x00, 0x29, 0x65, (byte) 0x81, 0x00, (byte) 0xC0,
            /* ---- 鼠标：按键 3 位 + 5 位保留 + X/Y/滚轮 ---- */
            0x05, 0x01, 0x09, 0x02, (byte) 0xA1, 0x01, (byte) 0x85, 0x02,
            0x09, 0x01, (byte) 0xA1, 0x00,
            0x05, 0x09, 0x19, 0x01, 0x29, 0x03,
            0x15, 0x00, 0x25, 0x01, 0x75, 0x01, (byte) 0x95, 0x03, (byte) 0x81, 0x02,
            (byte) 0x95, 0x01, 0x75, 0x05, (byte) 0x81, 0x03,
            0x05, 0x01, 0x09, 0x30, 0x09, 0x31,
            0x15, (byte) 0x81, 0x25, 0x7F, 0x75, 0x08, (byte) 0x95, 0x02, (byte) 0x81, 0x06,
            0x09, 0x38, 0x15, (byte) 0x81, 0x25, 0x7F, 0x75, 0x08, (byte) 0x95, 0x01, (byte) 0x81, 0x06,
            (byte) 0xC0, (byte) 0xC0
    };

    public static volatile boolean registered;
    public static volatile boolean connected;
    public static volatile String hostName = "";
    public static volatile String hostAddress = "";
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
            if (isRegistered) {
                lastError = "";
                reconnectLast();
            } else {
                lastError = "蓝牙键盘注册失败";
            }
        }

        @Override
        public void onConnectionStateChanged(BluetoothDevice device, int state) {
            if (state == BluetoothProfile.STATE_CONNECTED) {
                host = device;
                connected = true;
                retry = 0;
                hostName = safeName(device);
                hostAddress = device.getAddress();
                lastError = "";
                main.removeCallbacks(connectTimeout);
                prefs.edit().putString(KEY_LAST_HOST, device.getAddress()).apply();
                Ui.log("蓝牙键盘已连接 " + hostName);
            } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                if (device.equals(host)) {
                    connected = false;
                    host = null;
                    hostName = "";
                    hostAddress = "";
                    releaseAll();
                    Ui.log("蓝牙键盘已断开");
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
            releaseAll();
            lastError = "电脑已断开蓝牙";
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        try {
            startForeground(NOTIFY_ID, buildNotification());
        } catch (Throwable t) {
            lastError = "前台服务启动失败: " + t.getMessage();
        }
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
        try {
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
        } catch (SecurityException e) {
            lastError = "缺少蓝牙权限，请在系统设置里允许";
            android.util.Log.e("KeyLink", "initBluetooth 权限失败, connect="
                    + (Build.VERSION.SDK_INT < 31 || checkSelfPermission(
                    android.Manifest.permission.BLUETOOTH_CONNECT)
                    == android.content.pm.PackageManager.PERMISSION_GRANTED), e);
        } catch (Throwable t) {
            lastError = "蓝牙不可用: " + t;
            Ui.err("初始化蓝牙失败: " + t);
        }
    }

    private void registerApp() {
        BluetoothHidDeviceAppSdpSettings sdp = new BluetoothHidDeviceAppSdpSettings(
                "KeyLink Keyboard", "KeyLink HID keyboard + touchpad", "KeyLink",
                BluetoothHidDevice.SUBCLASS1_COMBO, HID_DESCRIPTOR);
        try {
            // 必须用主线程 Executor：内联 Executor 在 Android 14+ 上收不到注册回调
            hid.registerApp(sdp, null, null, getMainExecutor(), callback);
        } catch (Throwable t) {
            lastError = "注册失败: " + t;
            android.util.Log.e("KeyLink", "registerApp 失败", t);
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
        for (BluetoothDevice d : bonded()) {
            if (d.getAddress().equals(addr)) {
                wantConnect = true;
                hid.connect(d);
                return;
            }
        }
        lastError = "找不到上次的电脑，请点「连接电脑」重选";
    }

    /** 已配对设备；缺蓝牙权限时返回空集合而不是崩溃。 */
    private Set<BluetoothDevice> bonded() {
        try {
            return adapter == null || adapter.getBondedDevices() == null
                    ? java.util.Collections.<BluetoothDevice>emptySet()
                    : adapter.getBondedDevices();
        } catch (Throwable t) {
            return java.util.Collections.emptySet();
        }
    }

    private void scheduleRetry() {
        if (retry >= 3) {
            lastError = "自动重连失败，请点「连接电脑」";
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
                for (BluetoothDevice d : bonded()) {
                    if (d.getAddress().equals(addr)) {
                        hid.connect(d);
                        return;
                    }
                }
            }
        }, 3000L * retry);
    }

    public Set<BluetoothDevice> bondedDevices() {
        try {
            return adapter == null ? null : adapter.getBondedDevices();
        } catch (Throwable t) {
            return null;
        }
    }

    public boolean connectTo(String address) {
        if (adapter == null || hid == null) {
            lastError = "蓝牙键盘还没准备好";
            return false;
        }
        try {
            BluetoothDevice d = adapter.getRemoteDevice(address);
            wantConnect = true;
            retry = 0;
            lastError = getString(R.string.rx_bt_connecting, safeName(d));
            main.removeCallbacks(connectTimeout);
            main.postDelayed(connectTimeout, 8000);
            return hid.connect(d);
        } catch (Throwable t) {
            lastError = "连接失败: " + t;
            return false;
        }
    }

    /** 8 秒还没连上就给出可执行的提示，避免一直卡在「正在连接」。 */
    private final Runnable connectTimeout = new Runnable() {
        @Override
        public void run() {
            if (!connected) {
                lastError = getString(R.string.rx_bt_timeout);
            }
        }
    };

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
        releaseAll();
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

    /** 当前真正按住的普通键（HID usage），最多 6 个，先按下的排前面。 */
    private final java.util.LinkedHashSet<Integer> heldKeys = new java.util.LinkedHashSet<>();

    /** 修饰键（0xE0~0xE7）对应的修饰位，非修饰键返回 0。 */
    private static int modBit(int usage) {
        return usage >= 0xE0 && usage <= 0xE7 ? 1 << (usage - 0xE0) : 0;
    }

    /** 组装键盘报文：修饰位 + 所有按住的键，这样多键按下和组合键能一次下发。 */
    private byte[] keyboardReport(int mods) {
        byte[] r = new byte[8];
        r[0] = (byte) mods;
        int i = 2;
        for (Integer code : heldKeys) {
            if (i >= 8) {
                break;
            }
            r[i++] = (byte) (int) code;
        }
        return r;
    }

    /**
     * 按下按键并保持。按住不放时由宿主系统自动连发，
     * 修饰键随同一次报文下发即可组成 Ctrl+C 这类组合键。
     */
    public boolean keyDown(final int usage, final int mods) {
        final BluetoothHidDevice d = hid;
        final BluetoothDevice t = host;
        if (d == null || t == null || !connected) {
            lastError = "未连接电脑";
            return false;
        }
        /* 修饰键（0xE0~0xE7）必须放进修饰位，放进键数组会被宿主丢弃 */
        final int bits = (mods | modBit(usage)) & 0xFF;
        final int code = modBit(usage) != 0 ? 0 : usage;
        keyQueue.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    if (code != 0) {
                        heldKeys.remove(code);
                        heldKeys.add(code);
                        /* 标准键盘报文只有 6 个键位，超出时挤掉最早按下的 */
                        while (heldKeys.size() > 6) {
                            heldKeys.remove(heldKeys.iterator().next());
                        }
                    }
                    if (!d.sendReport(t, 1, keyboardReport(bits))) {
                        lastError = "按键发送失败";
                    } else if ("按键发送失败".equals(lastError)) {
                        lastError = "";
                    }
                } catch (Throwable ex) {
                    lastError = "按键发送异常";
                }
            }
        });
        return true;
    }

    /** 松开按键，报文里保留其它仍按住的键，组合键之间可以连续敲。 */
    public boolean keyUp(final int usage, final int mods) {
        final BluetoothHidDevice d = hid;
        final BluetoothDevice t = host;
        if (d == null || t == null || !connected) {
            return false;
        }
        final int bits = mods & 0xFF;
        final int code = usage;
        keyQueue.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    heldKeys.remove(code);
                    d.sendReport(t, 1, keyboardReport(bits));
                } catch (Throwable ex) {
                    lastError = "按键发送异常";
                }
            }
        });
        return true;
    }

    /** 只同步修饰位（锁定/解除修饰键时用），不改变按住的键。 */
    public boolean sendMods(final int mods) {
        final BluetoothHidDevice d = hid;
        final BluetoothDevice t = host;
        if (d == null || t == null || !connected) {
            return false;
        }
        keyQueue.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    d.sendReport(t, 1, keyboardReport(mods & 0xFF));
                } catch (Throwable ignored) {
                }
            }
        });
        return true;
    }

    /** 松开所有键；断链或页面失焦时兜底，避免宿主设备卡键。 */
    public void releaseAll() {
        final BluetoothHidDevice d = hid;
        final BluetoothDevice t = host;
        final boolean live = d != null && t != null && connected;
        keyQueue.execute(new Runnable() {
            @Override
            public void run() {
                heldKeys.clear();
                if (!live) {
                    return;
                }
                try {
                    d.sendReport(t, 1, new byte[8]);
                } catch (Throwable ignored) {
                }
            }
        });
    }

    public String localName() {
        try {
            return adapter == null ? "未知" : adapter.getName();
        } catch (Throwable t) {
            return "未知";
        }
    }

    private volatile int mouseButtons;

    /** 触控板移动：dx/dy 相对位移，wheel 为滚轮档。 */
    public boolean sendMouse(final int dx, final int dy, final int wheel) {
        final BluetoothHidDevice d = hid;
        final BluetoothDevice t = host;
        if (d == null || t == null || !connected) {
            lastError = "未连接设备";
            return false;
        }
        keyQueue.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    d.sendReport(t, 2, new byte[]{(byte) mouseButtons,
                            (byte) clamp(dx), (byte) clamp(dy), (byte) clamp(wheel)});
                } catch (Throwable ex) {
                    lastError = "鼠标发送异常";
                }
            }
        });
        return true;
    }

    /** button：1 = 左键，2 = 右键。 */
    public boolean sendMouseButton(final int button, final boolean down) {
        if (down) {
            mouseButtons |= button;
        } else {
            mouseButtons &= ~button;
        }
        return sendMouse(0, 0, 0);
    }

    private static int clamp(int v) {
        return v > 127 ? 127 : (v < -127 ? -127 : v);
    }

    @SuppressLint("MissingPermission")
    public static String safeName(BluetoothDevice d) {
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
        String channel = "hid";
        if (Build.VERSION.SDK_INT >= 26 && nm != null) {
            nm.createNotificationChannel(new NotificationChannel(
                    channel, "KeyLink 蓝牙键盘", NotificationManager.IMPORTANCE_LOW));
        }
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, channel)
                : new Notification.Builder(this);
        return b.setContentTitle("KeyLink 蓝牙键盘")
                .setContentText("本机以蓝牙键盘身份运行")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .build();
    }
}
