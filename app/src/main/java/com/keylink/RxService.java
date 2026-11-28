package com.keylink;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Random;

/** 接收端后台服务：TCP 收文本 + UDP 应答发现。 */
public class RxService extends Service {

    public static volatile boolean running;
    public static volatile String code = "";
    public static volatile String lastMessage = "";

    private ServerSocket server;
    private DatagramSocket discovery;

    @Override
    public void onCreate() {
        super.onCreate();
        startForeground(1, buildNotification());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!running) {
            start();
        }
        return START_STICKY;
    }

    private void start() {
        code = String.valueOf(1000 + new Random().nextInt(9000));
        running = true;
        new Thread(new Runnable() {
            @Override
            public void run() {
                serveTcp();
            }
        }, "kl-tcp").start();
        new Thread(new Runnable() {
            @Override
            public void run() {
                serveDiscovery();
            }
        }, "kl-udp").start();
        Ui.log("接收端已启动 " + Lan.localIp() + ":" + Lan.TCP_PORT + "  配对码 " + code);
    }

    private void serveTcp() {
        try {
            server = new ServerSocket(Lan.TCP_PORT);
            while (running) {
                final Socket socket = server.accept();
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        handle(socket);
                    }
                }, "kl-conn").start();
            }
        } catch (Throwable t) {
            if (running) {
                Ui.err("TCP 监听中断: " + t);
            }
        }
    }

    private void handle(Socket socket) {
        String reply = "{\"ok\":false,\"reason\":\"error\"}";
        try {
            socket.setSoTimeout(8000);
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(socket.getInputStream(), "UTF-8"));
            String line = reader.readLine();
            JSONObject req = new JSONObject(line == null ? "{}" : line);
            String given = req.optString("code");
            String text = req.optString("text");

            if (!code.equals(given)) {
                reply = "{\"ok\":false,\"reason\":\"bad_code\"}";
                Ui.err("配对码错误，拒绝");
            } else if (req.optBoolean("ping")) {
                reply = "{\"ok\":true,\"reason\":null}";
                Ui.log("配对码校验通过");
            } else if (text.isEmpty()) {
                reply = "{\"ok\":false,\"reason\":\"empty\"}";
            } else if (!InjectA11y.ready()) {
                reply = "{\"ok\":false,\"reason\":\"no_a11y\"}";
                Ui.err("未开启无障碍，无法注入");
            } else if (!InjectA11y.inject(text)) {
                reply = "{\"ok\":false,\"reason\":\"inject_failed\"}";
            } else {
                reply = "{\"ok\":true,\"reason\":null}";
                lastMessage = text;
                Ui.log("已注入 " + text.length() + " 字");
            }

            BufferedWriter writer = new BufferedWriter(
                    new OutputStreamWriter(socket.getOutputStream(), "UTF-8"));
            writer.write(reply);
            writer.write("\n");
            writer.flush();
        } catch (Throwable t) {
            Ui.err("处理连接失败: " + t);
        } finally {
            try {
                socket.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private void serveDiscovery() {
        try {
            discovery = new DatagramSocket(Lan.DISCOVERY_PORT);
            byte[] buf = new byte[256];
            while (running) {
                DatagramPacket packet = new DatagramPacket(buf, buf.length);
                discovery.receive(packet);
                String req = new String(packet.getData(), 0, packet.getLength(), "UTF-8").trim();
                if (!Lan.DISCOVER_REQ.equals(req)) {
                    continue;
                }
                JSONObject body = new JSONObject();
                body.put("name", Build.MODEL);
                body.put("port", Lan.TCP_PORT);
                byte[] out = body.toString().getBytes("UTF-8");
                discovery.send(new DatagramPacket(out, out.length,
                        packet.getAddress(), packet.getPort()));
            }
        } catch (Throwable t) {
            if (running) {
                Ui.err("发现服务中断: " + t);
            }
        }
    }

    public static void stopAll() {
        running = false;
    }

    @Override
    public void onDestroy() {
        running = false;
        try {
            if (server != null) {
                server.close();
            }
        } catch (Throwable ignored) {
        }
        try {
            if (discovery != null) {
                discovery.close();
            }
        } catch (Throwable ignored) {
        }
        Ui.log("接收端已停止");
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private Notification buildNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        String channel = "rx";
        if (Build.VERSION.SDK_INT >= 26 && nm != null) {
            nm.createNotificationChannel(new NotificationChannel(
                    channel, "KeyLink 接收", NotificationManager.IMPORTANCE_LOW));
        }
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, channel)
                : new Notification.Builder(this);
        return b.setContentTitle("KeyLink 接收中")
                .setContentText("等待发送端连接")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .build();
    }
}
