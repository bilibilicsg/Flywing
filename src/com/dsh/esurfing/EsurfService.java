package com.dsh.esurfing;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkRequest;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.io.RandomAccessFile;
import java.util.LinkedList;

public class EsurfService extends Service {
    static final String CH = "esurf6";
    // 两次快速重认证的最短间隔，避免连续失败时连环重启引擎
    private static final long FAST_RESTART_GAP_MS = 10000L;
    public static volatile String status = "未运行";
    public static volatile String down = "0 B/s";
    public static volatile String up = "0 B/s";
    public static volatile String ping = "-- ms";
    public static volatile boolean running = false;
    public static volatile long sessionRx = 0;
    public static volatile long sessionTx = 0;
    public static volatile int dropCount = 0;
    public static volatile long lastDropTs = 0;
    public static volatile String lastProbe = "";
    public static volatile String wifiName = "";
    public static volatile long lastFreezeMs = 0;

    private static final LinkedList<String> LOG = new LinkedList<String>();

    private PowerManager.WakeLock wl;
    private ConnectivityManager.NetworkCallback wifiCb;
    private ConnectivityManager.NetworkCallback netCb;
    private volatile boolean netWifi = false;
    private volatile boolean stop = true;
    private Thread worker, statsThread, watchThread, probeThread, tailThread;
    private volatile long lastProbeTs = 0;
    private volatile boolean fastRestart = false;      // 探测判定掉线：不等引擎登出重试，直接起新会话
    private volatile boolean fastRestarting = false;   // 快速重启进行中（此时不再触发探测/二次重启）
    private volatile long lastFastRestartTs = 0;       // 上次快速重启的时间戳
    private volatile int probeFailStreak = 0;          // 连续探测失败次数（退避用）
    private int iconId = -1;

    private static boolean libLoaded = false;
    private static String libError = "";

    private static synchronized boolean loadLib() {
        if (libLoaded) return true;
        try {
            System.loadLibrary("esurf");
            libLoaded = true;
            return true;
        } catch (Throwable t) {
            libError = String.valueOf(t);
            return false;
        }
    }

    public native int startNative(String dir);
    public native void stopNative();
    public native int nativeStatus();

    static synchronized void log(String s) {
        LOG.addLast(s);
        while (LOG.size() > 500) LOG.removeFirst();
    }

    public static synchronized String dump() {
        StringBuilder b = new StringBuilder();
        for (String s : LOG) b.append(s).append('\n');
        return b.toString();
    }

    public static boolean alive() { return running; }

    public static void launch(Context c) {
        Intent i = new Intent(c, EsurfService.class);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
        else c.startService(i);
    }

    @Override public void onCreate() {
        super.onCreate();
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CH) == null) {
            NotificationChannel ch = new NotificationChannel(CH, "校园网连接", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        startForeground(1, note("正在启动…"));
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "esurf:auth");
            wl.setReferenceCounted(false);
            wl.acquire();
            log("[保活] 已持有 CPU 唤醒锁");
        } catch (Throwable t) {
            log("[保活] 唤醒锁失败: " + t);
        }
        try {
            android.content.IntentFilter f = new android.content.IntentFilter();
            f.addAction(Intent.ACTION_SCREEN_ON);
            f.addAction(Intent.ACTION_USER_PRESENT);
            registerReceiver(screenRx, f);
        } catch (Throwable t) { }
        // 每次启动都从零开始统计（旧的掉线次数/流量不带到本次会话）
        SharedPreferences sp0 = getSharedPreferences("esurf", MODE_PRIVATE);
        dropCount = 0;
        lastDropTs = 0;
        sessionRx = 0;
        sessionTx = 0;
        sp0.edit().putInt("dropCount", 0).putLong("lastDrop", 0).apply();
        KeepAliveJob.schedule(this);
        AlarmWake.schedule(this);
        startNetWatch();
        applyWifiBinding(sp0.getBoolean("bind", false));
        log("[引擎] 内置 native 引擎已加载");
    }

    @Override public int onStartCommand(Intent i, int f, int id) {
        String act = i == null ? null : i.getAction();
        if ("ACTION_RETRY".equals(act)) {
            log("[操作] 通知栏点了重试");
            stopEngine("手动重试");
        } else if ("ACTION_PAUSE".equals(act)) {
            log("[操作] 通知栏点了暂停");
            getSharedPreferences("esurf", MODE_PRIVATE).edit().putBoolean("shouldRun", false).apply();
            stop = true;
            stopSelf();
            return START_NOT_STICKY;
        }
        getSharedPreferences("esurf", MODE_PRIVATE).edit().putBoolean("shouldRun", true).apply();
        startAll();
        return START_STICKY;
    }

    private synchronized void startAll() {
        stop = false;
        if (worker == null || !worker.isAlive()) {
            worker = newThread("engine", new Runnable() { public void run() { loop(); } });
            worker.start();
        }
        if (statsThread == null || !statsThread.isAlive()) {
            statsThread = newThread("stats", new Runnable() { public void run() { statsLoop(); } });
            statsThread.start();
        }
        if (watchThread == null || !watchThread.isAlive()) {
            watchThread = newThread("watchdog", new Runnable() { public void run() { watchdog(); } });
            watchThread.start();
        }
        if (probeThread == null || !probeThread.isAlive()) {
            probeThread = newThread("probe-loop", new Runnable() { public void run() { probeLoop(); } });
            probeThread.start();
        }
        if (tailThread == null || !tailThread.isAlive()) {
            tailThread = newThread("log-tail", new Runnable() { public void run() { tailLoop(); } });
            tailThread.start();
        }
    }

    private Thread newThread(final String name, final Runnable body) {
        Thread t = new Thread(new Runnable() {
            public void run() {
                try { body.run(); }
                catch (Throwable e) { log("[线程异常 " + name + "] " + e); }
            }
        });
        t.setName(name);
        t.setDaemon(true);
        return t;
    }

    // ---------------- 引擎主循环 ----------------
    private void loop() {
        File dir = new File(getFilesDir(), "run");
        dir.mkdirs();
        try { writeConfig(dir); } catch (Throwable t) { log("配置写入失败: " + t); }
        while (!stop) {
            try {
                if (!gateOk()) {
                    status = gateStatus();
                    push(status);
                    Thread.sleep(2000);
                    continue;
                }
                if (!loadLib()) {
                    status = "引擎加载失败";
                    push(status);
                    log("[引擎] 加载失败: " + libError);
                    Thread.sleep(10000);
                    continue;
                }
                // 掉线快速重认证：探测线程置位后，这里不等引擎的 term.cgi 登出重试
                if (fastRestart) {
                    doFastRestart(dir);
                    continue;
                }
                int st = nativeStatus();
                if (st == 0) {
                    status = "认证中…";
                    push(status);
                    int r = startNative(dir.getAbsolutePath());
                    running = r == 1;
                    log("[引擎] 启动结果=" + r);
                } else if (st == 2) {
                    running = false;
                } else {
                    running = true;
                }
                Thread.sleep(1000);
            } catch (InterruptedException e) { return; }
              catch (Throwable t) { log("引擎循环异常: " + t); }
        }
        running = false;
    }

    private void stopEngine(String why) {
        log("[引擎] " + why + "，停止当前会话");
        try { if (libLoaded) stopNative(); } catch (Throwable t) { }
    }

    /**
     * 掉线快速重认证。
     * 引擎 stopNative() 是异步的：它置退出标志并起一个分离线程做收尾
     * （先尝试 term.cgi 登出，失败时 15 秒超时 x 最多 5 次，最坏约 75 秒）。
     * 这里不等它走完登出重试，而是短 sleep 轮询 nativeStatus()，一旦回到 0
     * （已停稳、可被 startNative() 接受）就立刻起新会话；引擎 refresh_states()
     * 会换新身份重新认证。最多等 5 秒，超时也强启一次。
     * 注意：nativeStatus()==2 表示「正在退出」，此时 startNative() 会返回 0，
     * 所以不能把 !=1 当成已停止。
     */
    private void doFastRestart(File dir) {
        fastRestart = false;
        fastRestarting = true;
        long t0 = System.currentTimeMillis();
        lastFastRestartTs = t0;
        try {
            log("[引擎] 掉线快速重认证");
            boolean ready = false;
            // 短 sleep 轮询，最长等 5 秒
            while (!stop) {
                int st = -1;
                try { st = nativeStatus(); } catch (Throwable t) { }
                if (st == 0) { ready = true; break; }
                if (System.currentTimeMillis() - t0 >= 5000L) break;
                try { Thread.sleep(100); } catch (InterruptedException e) { return; }
            }
            if (stop) return;
            if (!ready) log("[引擎] 引擎退出超时，强制重启");
            status = "认证中…";
            push(status);
            int r = startNative(dir.getAbsolutePath());
            running = r == 1;
            long cost = System.currentTimeMillis() - t0;
            if (r == 1) log("[引擎] 快速重启成功，用时 " + cost + " ms");
            else log("[引擎] 快速重启结果=" + r + "（引擎仍在退出，待其停稳后自动重启）");
        } finally {
            fastRestarting = false;
        }
    }

    // ---------------- 日志尾随 ----------------
    private void tailLoop() {
        File dir = new File(getFilesDir(), "run/logs");
        int seen = 0;
        File cur = null;
        while (!stop) {
            try {
                File[] fs = dir.listFiles();
                File newest = null;
                if (fs != null) {
                    for (File f : fs) {
                        if (!f.isFile()) continue;
                        if (newest == null || f.lastModified() > newest.lastModified()) newest = f;
                    }
                }
                if (newest != null) {
                    if (!newest.equals(cur)) { cur = newest; seen = 0; }
                    java.util.List<String> lines = readLines(newest);
                    if (lines.size() < seen) seen = 0;
                    for (; seen < lines.size(); seen++) {
                        String ln = lines.get(seen);
                        log(ln);
                        classify(ln);
                    }
                }
                Thread.sleep(1000);
            } catch (InterruptedException e) { return; }
              catch (Throwable t) { try { Thread.sleep(1000); } catch (InterruptedException e2) { return; } }
        }
    }

    private static java.util.List<String> readLines(File f) throws Exception {
        java.util.List<String> out = new java.util.ArrayList<String>();
        RandomAccessFile raf = new RandomAccessFile(f, "r");
        byte[] buf = new byte[4096];
        java.io.ByteArrayOutputStream line = new java.io.ByteArrayOutputStream();
        long len = raf.length();
        if (len > 512 * 1024) raf.seek(len - 512 * 1024);
        int n;
        while ((n = raf.read(buf)) > 0) {
            for (int i = 0; i < n; i++) {
                if (buf[i] == '\n') {
                    out.add(new String(line.toByteArray(), "UTF-8"));
                    line.reset();
                } else line.write(buf[i]);
            }
        }
        if (line.size() > 0) out.add(new String(line.toByteArray(), "UTF-8"));
        raf.close();
        return out;
    }

    private void classify(String l) {
        String s = status;
        int si = l.indexOf("Sub-Error: ");
        if (si > 0) {
            String sub = l.substring(si + 11).trim();
            int c = sub.indexOf(',');
            if (c > 0) sub = sub.substring(0, c).trim();
            s = "认证失败：" + reason(sub);
        } else if (l.contains("认证成功") || l.contains("已认证") || l.contains("登录成功")) {
            s = "已认证";
        } else if (l.contains("认证失败") || l.contains("登录失败") || l.contains("密码错误") || l.contains("账号或密码")) {
            s = "认证失败";
        } else if (l.contains("已连接至互联网") || l.contains("已连接")) {
            s = "已连接";
        } else if (l.contains("将在") && l.contains("重试")) {
            if (status.startsWith("认证失败")) s = "认证失败（稍后重试）";
            else s = "认证中…";
        } else if (l.contains("需要认证") || l.contains("选择认证服务器")) {
            s = "认证中…";
        } else if (l.contains("等待")) {
            // 心跳/等待类日志不许把已连接状态打回认证中
            if (!(status.startsWith("已认证") || status.startsWith("已连接"))) s = "认证中…";
        }
        if (!s.equals(status)) { status = s; push(s); }
    }

    private static String reason(String sub) {
        if (sub.equals("13004000")) return "账号密码错误 / 欠费 / 状态异常";
        if (sub.equals("13012000") || sub.equals("140100")) return "账号或密码错误";
        if (sub.equals("13014000")) return "终端数超限，先退出其他设备";
        if (sub.equals("13015000") || sub.equals("13017000")) return "账号欠费";
        if (sub.equals("13016000") || sub.equals("140104")) return "账号不存在（不要加 @ 后缀）";
        if (sub.equals("13018000")) return "该账号不支持 portal 认证";
        if (sub.equals("13019000")) return "终端类型不支持，换个认证通道试试";
        if (sub.equals("13001000")) return "认证被拒，检查密码/欠费";
        if (sub.equals("11010000")) return "校园网端口未开通";
        if (sub.equals("13003000")) return "认证服务器忙，稍后重试";
        if (sub.equals("401")) return "账号已在别处登录";
        return "错误码 " + sub;
    }

    // ---------------- 统计 ----------------
    private static String fmt(double bps) {
        if (bps < 1024) return Math.round(bps) + " B/s";
        if (bps < 1024 * 1024) return String.format(java.util.Locale.US, "%.1f KB/s", bps / 1024);
        return String.format(java.util.Locale.US, "%.2f MB/s", bps / 1048576);
    }

    private void statsLoop() {
        try {
            long lastRx = android.net.TrafficStats.getTotalRxBytes();
            long lastTx = android.net.TrafficStats.getTotalTxBytes();
            long last = System.currentTimeMillis();
            int tick = 0;
            while (!stop) {
                long tickStart = System.currentTimeMillis();
                Thread.sleep(1000);
                long now = System.currentTimeMillis();
                long elapsed = now - tickStart;
                if (elapsed > 30000) {
                    lastFreezeMs = elapsed;
                    log("[保活] 检测到进程被系统冻结约 " + (elapsed / 1000) + " 秒");
                    push(status);
                }
                long rx = android.net.TrafficStats.getTotalRxBytes();
                long tx = android.net.TrafficStats.getTotalTxBytes();
                double dt = (now - last) / 1000.0;
                if (dt <= 0 || rx < 0 || lastRx < 0) { last = now; lastRx = rx; lastTx = tx; continue; }
                down = fmt((rx - lastRx) / dt);
                up = fmt((tx - lastTx) / dt);
                if (rx > lastRx) sessionRx += (rx - lastRx);
                if (tx > lastTx) sessionTx += (tx - lastTx);
                lastRx = rx; lastTx = tx; last = now;
                if (++tick % 5 == 0) ping = probePingValue();
                String sn = currentSsid();
                wifiName = sn != null ? sn : (netWifi ? "未知（系统脱敏）" : "");
                if (tick % 3 == 0) push(status);
            }
        } catch (Throwable t) {
            log("[统计线程异常] " + t);
        }
    }

    private static String probePingValue() {
        String[] targets = {"14.146.227.141:7001", "223.5.5.5:53"};
        for (String t : targets) {
            int c = t.lastIndexOf(':');
            String host = t.substring(0, c);
            int port = Integer.parseInt(t.substring(c + 1));
            long t0 = System.nanoTime();
            java.net.Socket so = null;
            try {
                so = new java.net.Socket();
                so.connect(new java.net.InetSocketAddress(host, port), 1500);
                return ((System.nanoTime() - t0) / 1000000L) + " ms";
            } catch (Throwable e) {
                // next
            } finally {
                try { if (so != null) so.close(); } catch (Throwable e) { }
            }
        }
        return "超时";
    }

    // ---------------- 探测 / 网络 ----------------
    private final android.content.BroadcastReceiver screenRx = new android.content.BroadcastReceiver() {
        public void onReceive(Context c, Intent i) {
            log("[探测] 屏幕亮起/解锁");
            triggerProbe();
        }
    };

    private long probeIntervalMs() {
        int sec = getSharedPreferences("esurf", MODE_PRIVATE).getInt("probeSec", 45);
        if (sec < 10) sec = 10;
        return sec * 1000L;
    }

    private boolean probeOnce() {
        java.net.HttpURLConnection c = null;
        try {
            c = (java.net.HttpURLConnection) new java.net.URL("http://connect.rom.miui.com/generate_204").openConnection();
            c.setConnectTimeout(2500);
            c.setReadTimeout(2500);
            c.setInstanceFollowRedirects(false);
            int code = c.getResponseCode();
            lastProbe = code == 204 ? "在线" : ("被拦截(" + code + ")");
            return code == 204;
        } catch (Throwable t) {
            lastProbe = "探测失败";
            return false;
        } finally {
            try { if (c != null) c.disconnect(); } catch (Throwable t) { }
        }
    }

    // 连续失败退避：2s → 4s → 8s → 16s → 封顶 30s；成功一次立即复位
    private long probeThrottleMs() {
        int n = probeFailStreak;
        if (n <= 0) return 2000L;
        long d = 2000L << Math.min(n - 1, 4);
        return d > 30000L ? 30000L : d;
    }

    private void triggerProbe() {
        if (!running || fastRestart || fastRestarting) return;
        long now = System.currentTimeMillis();
        if (now - lastProbeTs < probeThrottleMs()) return;
        lastProbeTs = now;
        newThread("probe", new Runnable() {
            public void run() {
                if (probeOnce()) {
                    probeFailStreak = 0;   // 成功一次立即复位退避
                } else {
                    probeFailStreak++;
                    dropCount++;
                    lastDropTs = System.currentTimeMillis();
                    getSharedPreferences("esurf", MODE_PRIVATE).edit()
                        .putInt("dropCount", dropCount).putLong("lastDrop", lastDropTs).apply();
                    log("[探测] 被踢下线（" + lastProbe + "）");
                    long t = System.currentTimeMillis();
                    if (t - lastFastRestartTs < FAST_RESTART_GAP_MS) {
                        log("[引擎] 刚重启过引擎，等待其自行恢复");
                        return;
                    }
                    log("[探测] 触发快速重认证");
                    stopEngine("探测到掉线");   // 立即返回，引擎在后台异步退出
                    fastRestart = true;         // 置位后由 loop() 轮询到可启动状态再 startNative()
                }
            }
        }).start();
    }

    private void probeLoop() {
        long tick = 0;
        while (!stop) {
            try { Thread.sleep(1000); } catch (InterruptedException e) { return; }
            tick++;
            if (tick * 1000 >= probeIntervalMs()) {
                tick = 0;
                if (running && getSharedPreferences("esurf", MODE_PRIVATE).getBoolean("shouldRun", false)) {
                    // 周期探测按用户设置的间隔强制触发一次；事件触发的探测才受退避节流
                    lastProbeTs = 0;
                    triggerProbe();
                }
            }
        }
    }

    private void startNetWatch() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            netCb = new ConnectivityManager.NetworkCallback() {
                public void onCapabilitiesChanged(Network n, android.net.NetworkCapabilities c) {
                    boolean w = c.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI);
                    if (w != netWifi) {
                        netWifi = w;
                        log("[网络] 默认网络切换为 " + (w ? "Wi-Fi" : "非 Wi-Fi"));
                    }
                    if (!gateOk()) stopEngine("已离开目标 Wi-Fi");
                    else triggerProbe();
                }
                public void onLost(Network n) {
                    netWifi = false;
                    if (!gateOk()) stopEngine("Wi-Fi 已断开");
                }
            };
            cm.registerDefaultNetworkCallback(netCb);
            log("[网络] 已开始监听默认网络");
        } catch (Throwable t) {
            log("[网络] 监听失败: " + t);
        }
    }

    private void applyWifiBinding(boolean enabled) {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (wifiCb != null) {
                try { cm.unregisterNetworkCallback(wifiCb); } catch (Throwable t) { }
                wifiCb = null;
            }
            if (!enabled) { cm.bindProcessToNetwork(null); return; }
            NetworkRequest req = new NetworkRequest.Builder()
                .addTransportType(android.net.NetworkCapabilities.TRANSPORT_WIFI).build();
            wifiCb = new ConnectivityManager.NetworkCallback() {
                public void onAvailable(Network n) {
                    try { cm.bindProcessToNetwork(n); } catch (Throwable t) { }
                }
                public void onLost(Network n) {
                    try { cm.bindProcessToNetwork(null); } catch (Throwable t) { }
                }
            };
            cm.registerNetworkCallback(req, wifiCb);
            log("[网络绑定] 本应用网络已绑定到 Wi-Fi");
        } catch (Throwable t) {
            log("[网络绑定] 绑定失败: " + t);
        }
    }

    private boolean gateOk() {
        SharedPreferences sp = getSharedPreferences("esurf", MODE_PRIVATE);
        boolean force = sp.getBoolean("forceWifi", true);
        if (force && !netWifi) return false;
        if (!sp.getBoolean("bind", false)) return true;
        String target = sp.getString("ssid", "").trim();
        if (target.length() == 0) return true;
        String cur = currentSsid();
        if (cur == null) return sp.getBoolean("ssidFallback", true);   // 读不到时默认放行
        return cur.equalsIgnoreCase(target);
    }

    private String gateStatus() {
        SharedPreferences sp = getSharedPreferences("esurf", MODE_PRIVATE);
        String target = sp.getString("ssid", "").trim();
        if (sp.getBoolean("forceWifi", true) && !netWifi) return "等待 Wi-Fi…";
        if (!netWifi) return "等待 Wi-Fi…";
        if (target.length() == 0) return "等待 Wi-Fi…";
        if (currentSsid() == null) {
            boolean perm = checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)
                    == android.content.pm.PackageManager.PERMISSION_GRANTED;
            if (!perm) return "未授权定位，读不到 Wi-Fi 名称";
            if (!locationOn()) return "请打开系统定位开关";
            return "读不到 Wi-Fi 名称（已按设置继续认证）";
        }
        return "等待 Wi-Fi：" + target;
    }

    private String currentSsid() {
        String raw = null;
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
                Network n = cm.getActiveNetwork();
                android.net.NetworkCapabilities caps = n == null ? null : cm.getNetworkCapabilities(n);
                if (caps != null && caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) {
                    android.net.TransportInfo ti = caps.getTransportInfo();
                    if (ti instanceof WifiInfo) raw = ((WifiInfo) ti).getSSID();
                }
            }
            if (raw == null) {
                ConnectivityManager cm2 = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
                for (Network nn : cm2.getAllNetworks()) {
                    android.net.NetworkCapabilities cc = cm2.getNetworkCapabilities(nn);
                    if (cc == null || !cc.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI)) continue;
                    android.net.TransportInfo ti2 = cc.getTransportInfo();
                    if (ti2 instanceof WifiInfo) {
                        String v = ((WifiInfo) ti2).getSSID();
                        if (v != null) { raw = v; break; }
                    }
                }
            }
            if (raw == null) {
                WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
                WifiInfo wi = wm.getConnectionInfo();
                if (wi != null) raw = wi.getSSID();
            }
        } catch (Throwable t) { return null; }
        if (raw == null) return null;
        String s = raw;
        if (s.startsWith("\"") && s.endsWith("\"") && s.length() > 1) s = s.substring(1, s.length() - 1);
        if (s.equals("<unknown ssid>") || s.length() == 0) return null;
        return s;
    }

    private boolean locationOn() {
        try {
            android.location.LocationManager lm = (android.location.LocationManager) getSystemService(LOCATION_SERVICE);
            if (Build.VERSION.SDK_INT >= 28) return lm.isLocationEnabled();
            return lm.isProviderEnabled(android.location.LocationManager.GPS_PROVIDER);
        } catch (Throwable t) { return false; }
    }

    // ---------------- 看门狗 ----------------
    private void watchdog() {
        while (!stop) {
            try { Thread.sleep(5000); } catch (InterruptedException e) { return; }
            try {
                if (worker == null || !worker.isAlive()) {
                    log("[守护] 认证线程已退出，正在重启");
                    worker = newThread("engine", new Runnable() { public void run() { loop(); } });
                    worker.start();
                }
                if (statsThread == null || !statsThread.isAlive()) {
                    log("[守护] 统计线程已退出，正在重启");
                    statsThread = newThread("stats", new Runnable() { public void run() { statsLoop(); } });
                    statsThread.start();
                }
                if (tailThread == null || !tailThread.isAlive()) {
                    tailThread = newThread("log-tail", new Runnable() { public void run() { tailLoop(); } });
                    tailThread.start();
                }
                boolean engineUp = libLoaded && nativeStatus() == 1;
                if (running != engineUp) {
                    running = engineUp;
                    log("[守护] 同步引擎状态: " + (engineUp ? "运行中" : "已停止"));
                }
            } catch (Throwable t) {
                log("[守护] 自检异常: " + t);
            }
        }
    }

    @Override public void onTaskRemoved(Intent root) {
        super.onTaskRemoved(root);
        try {
            // 用户从最近任务划掉：日志与统计归零（后台继续保活）
            synchronized (EsurfService.class) { LOG.clear(); }
            dropCount = 0;
            lastDropTs = 0;
            sessionRx = 0;
            sessionTx = 0;
            down = "0 B/s";
            up = "0 B/s";
            ping = "-- ms";
            getSharedPreferences("esurf", MODE_PRIVATE).edit()
                .putInt("dropCount", 0).putLong("lastDrop", 0).apply();

            if (getSharedPreferences("esurf", MODE_PRIVATE).getBoolean("shouldRun", false)) {
                log("[守护] 任务被划掉，统计已归零，后台继续保活");
                startAll();
                KeepAliveJob.schedule(this);
                AlarmWake.schedule(this);
            }
        } catch (Throwable t) { }
    }

    // ---------------- 通知 ----------------
    private Icon smallIcon() {
        try {
            if (iconId <= 0) {
                int n = 96;
                Bitmap bm = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
                android.graphics.Canvas c = new android.graphics.Canvas(bm);
                android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                p.setColor(0xFFFFFFFF);
                p.setStyle(android.graphics.Paint.Style.STROKE);
                p.setStrokeWidth(n * 0.13f);
                p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                c.drawCircle(n * 0.46f, n * 0.46f, n * 0.28f, p);
                android.graphics.Path tail = new android.graphics.Path();
                tail.moveTo(n * 0.20f, n * 0.74f);
                tail.quadTo(n * 0.62f, n * 0.92f, n * 0.90f, n * 0.42f);
                c.drawPath(tail, p);
                iconId = 1;
                return Icon.createWithBitmap(bm);
            }
        } catch (Throwable t) { }
        try { return Icon.createWithResource(this, R.drawable.ic_stat); } catch (Throwable t) { }
        return Icon.createWithBitmap(Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888));
    }

    private Notification note(String text) {
        Notification.Builder b = new Notification.Builder(this, CH)
            .setSmallIcon(smallIcon())
            .setColor(0xFF00A67E)
            .setLargeIcon(android.graphics.BitmapFactory.decodeResource(getResources(), R.drawable.ic_logo))
            .setContentTitle((text.indexOf("已认证") >= 0 || text.indexOf("已连接") >= 0) ? "飞翼 · 已连接"
                             : text.indexOf("失败") >= 0 ? "飞翼 · 认证失败" : "飞翼")
            .setContentText(((text.indexOf("已认证") >= 0 || text.indexOf("已连接") >= 0) ? "✅ " + text
                             : text.indexOf("失败") >= 0 ? "❌ " + text : text)
                             + (running ? "   ↓" + down + "  ↑" + up + "  " + ping : ""))
            .setOngoing(true);
        try {
            Intent ri = new Intent(this, EsurfService.class).setAction("ACTION_RETRY");
            PendingIntent pr = PendingIntent.getService(this, 1, ri,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Intent pi = new Intent(this, EsurfService.class).setAction("ACTION_PAUSE");
            PendingIntent pp = PendingIntent.getService(this, 2, pi,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            b.addAction(new Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_stat), "重试", pr).build());
            b.addAction(new Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_stat), "暂停", pp).build());
        } catch (Throwable t) { }
        return b.build();
    }

    private void push(String text) {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            nm.notify(1, note(text));
        } catch (Throwable t) { }
    }

    // ---------------- 配置 ----------------
    private static String q(String s) {
        if (s == null) s = "";
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c == '\n') b.append("\\n");
            else b.append(c);
        }
        return b.append('"').toString();
    }

    private String timeWindowsJson() {
        SharedPreferences sp = getSharedPreferences("esurf", MODE_PRIVATE);
        String st = sp.getString("twStart", "").trim();
        String en = sp.getString("twEnd", "").trim();
        if (st.length() == 0 || en.length() == 0) return "";
        String[] days = {"mon", "tue", "wed", "thu", "fri", "sat", "sun"};
        StringBuilder b = new StringBuilder("  \"time_windows\": [\n");
        for (int i = 0; i < days.length; i++) {
            b.append("    {\"start\": \"").append(days[i]).append(" ").append(st)
             .append("\", \"end\": \"").append(days[i]).append(" ").append(en).append("\"}");
            b.append(i == days.length - 1 ? "\n" : ",\n");
        }
        b.append("  ],\n");
        return b.toString();
    }

    private void writeConfig(File dir) throws Exception {
        SharedPreferences sp = getSharedPreferences("esurf", MODE_PRIVATE);
        String user = sp.getString("user", "");
        String pass = sp.getString("pass", "");
        int chan = sp.getInt("chan", 1);
        String json =
            "{\n" +
            "  \"enabled\": true,\n" +
            "  \"web_external_acc\": false,\n" +
            "  \"log_lv\": 4,\n" +
            "  \"log_dir\": " + q(dir.getAbsolutePath()) + ",\n" +
            "  \"conn_timeout\": 10,\n" +
            "  \"op_timeout\": 15,\n" +
            "  \"web_port\": 8888,\n" +
            "  \"probe_hosts\": [\n" +
            "    {\"host\": \"connectivitycheck.platform.hicloud.com\", \"ips\": [\"183.61.185.93\", \"125.88.255.53\"]},\n" +
            "    {\"host\": \"connect.rom.miui.com\", \"ips\": [\"202.69.4.32\", \"220.181.104.183\"]}\n" +
            "  ],\n" +
            timeWindowsJson() +
            "  \"accounts\": [\n" +
            "    {\"username\": " + q(user) + ", \"password\": " + q(pass) + ", \"channel\": " + chan + ", \"mark\": \"\", \"time_windows\": []}\n" +
            "  ]\n" +
            "}\n";
        File f = new File(dir, "ESurfingClient.json");
        FileOutputStream o = new FileOutputStream(f);
        OutputStreamWriter w = new OutputStreamWriter(o, "UTF-8");
        w.write(json);
        w.close();
    }

    @Override public void onDestroy() {
        stop = true;
        try { if (libLoaded) stopNative(); } catch (Throwable t) { }
        try { if (wl != null && wl.isHeld()) wl.release(); } catch (Throwable t) { }
        try { unregisterReceiver(screenRx); } catch (Throwable t) { }
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            if (netCb != null) cm.unregisterNetworkCallback(netCb);
        } catch (Throwable t) { }
        applyWifiBinding(false);
        running = false;
        status = "已停止";
        // 关闭应用时清空运行日志与掉线统计
        synchronized (EsurfService.class) { LOG.clear(); }
        dropCount = 0;
        lastDropTs = 0;
        sessionRx = 0;
        sessionTx = 0;
        down = "0 B/s";
        up = "0 B/s";
        ping = "-- ms";
        wifiName = "";
        lastProbe = "";
        try {
            getSharedPreferences("esurf", MODE_PRIVATE).edit()
                .putInt("dropCount", 0).putLong("lastDrop", 0).apply();
        } catch (Throwable t) { }
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
