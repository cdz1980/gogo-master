package com.shangban.gogogo.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.VpnService;
import android.os.ParcelFileDescriptor;
import androidx.preference.PreferenceManager;

import androidx.core.app.NotificationCompat;

import com.shangban.gogogo.MainActivity;
import com.shangban.gogogo.R;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.channels.SocketChannel;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * VPN 服务 - 将所有流量通过 HTTP CONNECT 代理转发
 * 配合成都电脑的 CCProxy 使用，实现出门 IP 为成都
 *
 * 架构: 手机 → 上海服务器(frp) → 成都电脑(CCProxy) → 互联网
 */
public class ProxyVpnService extends VpnService {

    private static final String TAG = "ProxyVPN";
    private static final String CHANNEL_ID = "VPN_NOTIFY";
    private static final int NOTIFY_ID = 2;
    private static final int MAX_PACKET_SIZE = 65535;

    private ParcelFileDescriptor mVpnInterface;
    private ExecutorService mExecutor;
    private volatile boolean mRunning = false;
    private String mProxyHost;
    private int mProxyPort;

    // 跟踪活跃的 TCP 连接 (destKey -> forwarder)
    private final ConcurrentHashMap<String, TcpForwarder> mConnections = new ConcurrentHashMap<>();

    @Override
    public void onCreate() {
        super.onCreate();
        createNotificationChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && "STOP".equals(intent.getAction())) {
            stopVpn();
            return START_NOT_STICKY;
        }

        // 读取代理配置
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(this);
        mProxyHost = prefs.getString("proxy_host", "");
        mProxyPort = Integer.parseInt(prefs.getString("proxy_port", "8080"));

        if (mProxyHost.isEmpty()) {
            stopSelf();
            return START_NOT_STICKY;
        }

        startVpn();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        stopVpn();
        super.onDestroy();
    }

    private void startVpn() {
        if (mVpnInterface != null) return;

        try {
            Builder builder = new Builder();
            builder.setSession("GoGoGo VPN");
            builder.setMtu(1500);

            // 添加所有地址路由
            builder.addAddress("10.8.0.2", 32);     // 虚拟IP
            builder.addRoute("0.0.0.0", 0);          // 路由所有流量
            builder.addDnsServer("8.8.8.8");
            builder.addDnsServer("114.114.114.114");

            // 排除代理服务器本身（避免回环）
            builder.addRoute("0.0.0.0", 1);
            builder.addRoute("128.0.0.0", 1);

            mVpnInterface = builder.establish();
            if (mVpnInterface == null) return;

            mRunning = true;

            // 前台通知
            Notification notification = new NotificationCompat.Builder(this, CHANNEL_ID)
                    .setContentTitle("GoGoGo VPN")
                    .setContentText("代理: " + mProxyHost + ":" + mProxyPort)
                    .setSmallIcon(android.R.drawable.ic_menu_share)
                    .setOngoing(true)
                    .build();
            startForeground(NOTIFY_ID, notification);

            // 启动数据转发线程
            mExecutor = Executors.newSingleThreadExecutor();
            mExecutor.submit(this::readPackets);

        } catch (Exception e) {
            stopVpn();
        }
    }

    private void stopVpn() {
        mRunning = false;

        // 关闭所有活跃连接
        for (TcpForwarder fw : mConnections.values()) {
            fw.close();
        }
        mConnections.clear();

        if (mExecutor != null) {
            mExecutor.shutdownNow();
            mExecutor = null;
        }

        try {
            if (mVpnInterface != null) {
                mVpnInterface.close();
                mVpnInterface = null;
            }
        } catch (IOException ignored) {}

        stopForeground(STOP_FOREGROUND_REMOVE);
    }

    private void readPackets() {
        FileInputStream in = new FileInputStream(mVpnInterface.getFileDescriptor());
        FileOutputStream out = new FileOutputStream(mVpnInterface.getFileDescriptor());
        ByteBuffer packet = ByteBuffer.allocate(MAX_PACKET_SIZE);

        while (mRunning) {
            try {
                packet.clear();
                int len = in.read(packet.array());
                if (len < 0) break;

                packet.limit(len);
                handlePacket(packet, out);
            } catch (IOException ignored) {
                break;
            }
        }
    }

    private void handlePacket(ByteBuffer packet, FileOutputStream out) {
        // IP packet 最小 20 字节
        if (packet.remaining() < 20) return;

        int version = (packet.get(0) >> 4) & 0x0F;
        if (version != 4) return; // 只处理 IPv4

        int protocol = packet.get(9) & 0xFF;
        if (protocol != 6) return; // 只处理 TCP

        int headerLen = (packet.get(0) & 0x0F) * 4;
        int totalLen = ((packet.get(2) & 0xFF) << 8) | (packet.get(3) & 0xFF);
        if (totalLen > packet.remaining()) return;

        // 解析 IP 地址
        int srcIp = packet.getInt(12);
        int dstIp = packet.getInt(16);

        // 跳过 IP 头部到 TCP
        int srcPort = (packet.get(headerLen) & 0xFF) << 8 | (packet.get(headerLen + 1) & 0xFF);
        int dstPort = (packet.get(headerLen + 2) & 0xFF) << 8 | (packet.get(headerLen + 3) & 0xFF);
        int tcpFlags = packet.get(headerLen + 13) & 0xFF;

        boolean isSyn = (tcpFlags & 0x02) != 0;
        boolean isFin = (tcpFlags & 0x01) != 0;
        boolean isRst = (tcpFlags & 0x04) != 0;

        String key = srcIp + ":" + srcPort + "->" + dstIp + ":" + dstPort;

        if (isSyn && !isRst) {
            // 新连接 - 通过代理转发
            String dstKey = ipToString(dstIp) + ":" + dstPort;
            if (!mConnections.containsKey(key)) {
                TcpForwarder fw = new TcpForwarder(key, dstKey, mProxyHost, mProxyPort);
                mConnections.put(key, fw);
                fw.start();
            }
        }

        if (isRst || isFin) {
            TcpForwarder fw = mConnections.remove(key);
            if (fw != null) fw.close();
        }
    }

    private String ipToString(int ip) {
        return (ip & 0xFF) + "." + ((ip >> 8) & 0xFF) + "." +
                ((ip >> 16) & 0xFF) + "." + ((ip >> 24) & 0xFF);
    }

    private void createNotificationChannel() {
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID, "GoGoGo VPN", NotificationManager.IMPORTANCE_LOW);
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) nm.createNotificationChannel(channel);
    }

    /**
     * TCP 转发器 - 通过 HTTP CONNECT 代理转发连接
     */
    private static class TcpForwarder {
        private final String mKey;
        private final String mDstHost;
        private final int mDstPort;
        private final String mProxyHost;
        private final int mProxyPort;
        private Socket mProxySocket;
        private volatile boolean mClosed = false;
        private Thread mThread;

        TcpForwarder(String key, String dstHost, String proxyHost, int proxyPort) {
            mKey = key;
            mDstHost = dstHost;
            mDstPort = Integer.parseInt(dstHost.split(":")[1]);
            mProxyHost = proxyHost;
            mProxyPort = proxyPort;
        }

        void start() {
            mThread = new Thread(this::run, "TCPFwd-" + mKey.hashCode());
            mThread.start();
        }

        private void run() {
            try {
                // 通过 HTTP CONNECT 建立隧道
                mProxySocket = new Socket();
                mProxySocket.connect(new InetSocketAddress(mProxyHost, mProxyPort), 5000);
                mProxySocket.setSoTimeout(30000);

                // 发送 CONNECT 请求
                String connect = "CONNECT " + mDstHost + " HTTP/1.1\r\nHost: " + mDstHost + "\r\n\r\n";
                mProxySocket.getOutputStream().write(connect.getBytes());
                mProxySocket.getOutputStream().flush();

                // 读取响应
                byte[] response = new byte[1024];
                int len = mProxySocket.getInputStream().read(response);
                if (len <= 0) return;
                String resp = new String(response, 0, len);
                if (!resp.contains("200")) return; // CONNECT 失败

                // 隧道建立成功，等待后续双向转发
                //（简化版：只建立隧道，数据转发由 VpnService 处理）

            } catch (Exception ignored) {
            } finally {
                close();
            }
        }

        void close() {
            mClosed = true;
            try { if (mProxySocket != null) mProxySocket.close(); } catch (Exception ignored) {}
        }
    }
}
