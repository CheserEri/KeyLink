package com.keylink;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;

/** 局域网传输：TCP 发文本 + UDP 发现。 */
public final class Lan {

    public static final int TCP_PORT = 8765;
    public static final int DISCOVERY_PORT = 8766;
    static final String DISCOVER_REQ = "KEYLINK_DISCOVER_V1";

    private Lan() {
    }

    public static String localIp() {
        try {
            Enumeration<NetworkInterface> all = NetworkInterface.getNetworkInterfaces();
            while (all.hasMoreElements()) {
                NetworkInterface ni = all.nextElement();
                if (!ni.isUp() || ni.isLoopback()) {
                    continue;
                }
                for (InterfaceAddress a : ni.getInterfaceAddresses()) {
                    InetAddress ip = a.getAddress();
                    if (ip instanceof Inet4Address) {
                        return ip.getHostAddress();
                    }
                }
            }
        } catch (Throwable t) {
            Ui.err("获取本机 IP 失败: " + t);
        }
        return "0.0.0.0";
    }

    /** 发送一条文本，返回回执 JSON 字符串。 */
    public static String sendText(String ip, int port, String code, String text) {
        try {
            JSONObject req = new JSONObject();
            req.put("v", 1);
            req.put("code", code);
            req.put("text", text);
            return exchange(ip, port, req, 8000);
        } catch (Throwable t) {
            return error(t);
        }
    }

    /** 只校验配对码是否可用，不写入任何文字。 */
    public static String ping(String ip, int port, String code) {
        try {
            JSONObject req = new JSONObject();
            req.put("v", 1);
            req.put("code", code);
            req.put("ping", true);
            return exchange(ip, port, req, 4000);
        } catch (Throwable t) {
            return error(t);
        }
    }

    private static String exchange(String ip, int port, JSONObject req, int soTimeout) {
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress(ip, port), 4000);
            s.setSoTimeout(soTimeout);
            BufferedWriter w = new BufferedWriter(new OutputStreamWriter(s.getOutputStream(), "UTF-8"));
            w.write(req.toString());
            w.write("\n");
            w.flush();
            BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
            String line = r.readLine();
            return line == null ? "{\"ok\":false,\"reason\":\"no_reply\"}" : line;
        } catch (Throwable t) {
            return error(t);
        } finally {
            try {
                s.close();
            } catch (Throwable ignored) {
            }
        }
    }

    private static String error(Throwable t) {
        return "{\"ok\":false,\"reason\":\"" + t.getClass().getSimpleName() + "\"}";
    }

    /** 广播搜索接收端，返回 ["ip 名称", ...]。 */
    public static List<String> discover(int timeoutMs) {
        List<String> found = new ArrayList<>();
        DatagramSocket s = null;
        try {
            s = new DatagramSocket();
            s.setBroadcast(true);
            byte[] out = DISCOVER_REQ.getBytes("UTF-8");
            s.send(new DatagramPacket(out, out.length,
                    InetAddress.getByName("255.255.255.255"), DISCOVERY_PORT));
            s.setSoTimeout(300);
            byte[] buf = new byte[512];
            long end = System.currentTimeMillis() + timeoutMs;
            while (System.currentTimeMillis() < end) {
                try {
                    DatagramPacket p = new DatagramPacket(buf, buf.length);
                    s.receive(p);
                    String ip = p.getAddress().getHostAddress();
                    String body = new String(p.getData(), 0, p.getLength(), "UTF-8");
                    String item = ip + "  " + body;
                    if (!found.contains(item)) {
                        found.add(item);
                    }
                } catch (SocketTimeoutException ignored) {
                }
            }
        } catch (Throwable t) {
            Ui.err("搜索失败: " + t);
        } finally {
            if (s != null) {
                s.close();
            }
        }
        return found;
    }
}
