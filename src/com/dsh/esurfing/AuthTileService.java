package com.dsh.esurfing;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.Icon;
import android.os.Handler;
import android.os.Looper;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/**
 * 快捷设置磁贴：下拉控制中心一键认证 / 断开。
 * 磁贴状态跟随 EsurfService.running / status，面板展开期间每秒轻量刷新一次。
 */
public class AuthTileService extends TileService {
    private static final long REFRESH_MS = 1000L;

    private Handler handler;
    private final Runnable refresh = new Runnable() {
        public void run() {
            updateTile();
            if (handler != null) handler.postDelayed(this, REFRESH_MS);
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        handler = new Handler(Looper.getMainLooper());
    }

    @Override public void onStartListening() {
        super.onStartListening();
        if (handler == null) handler = new Handler(Looper.getMainLooper());
        handler.removeCallbacks(refresh);
        updateTile();
        handler.postDelayed(refresh, REFRESH_MS);
    }

    @Override public void onStopListening() {
        if (handler != null) handler.removeCallbacks(refresh);
        super.onStopListening();
    }

    @Override public void onTileAdded() {
        super.onTileAdded();
        updateTile();
    }

    @Override public void onDestroy() {
        if (handler != null) handler.removeCallbacks(refresh);
        super.onDestroy();
    }

    @Override public void onClick() {
        try {
            SharedPreferences sp = getSharedPreferences("esurf", MODE_PRIVATE);
            if (!isOn()) {
                // 未运行：一键认证
                sp.edit().putBoolean("shouldRun", true).apply();
                log("[磁贴] 一键认证");
                EsurfService.launch(this);
            } else {
                // 运行中：断开并停服务（与通知栏/主页的停止逻辑保持一致）
                sp.edit().putBoolean("shouldRun", false).apply();
                log("[磁贴] 断开连接");
                try { stopService(new Intent(this, EsurfService.class)); } catch (Throwable t) { }
                EsurfService.status = "已停止";
                EsurfService.running = false;
            }
        } catch (Throwable t) {
            log("[磁贴] 操作失败: " + t);
        }
        updateTile();
    }

    private static boolean isConnected(String st) {
        return st.indexOf("已认证") >= 0 || st.indexOf("已连接") >= 0;
    }

    /** 服务是否在跑：running 比服务启动晚一两拍，用 status 兜底判断 */
    private static boolean isOn() {
        if (EsurfService.running) return true;
        String st = EsurfService.status == null ? "" : EsurfService.status;
        return st.length() > 0 && !"未运行".equals(st) && !"已停止".equals(st);
    }

    private void log(String s) {
        try { EsurfService.log(s); } catch (Throwable t) { }
    }

    /** 按运行/认证状态刷新磁贴；getQsTile() 在未绑定时可能为 null，直接跳过。 */
    private void updateTile() {
        try {
            Tile tile = getQsTile();
            if (tile == null) return;
            String st = EsurfService.status == null ? "" : EsurfService.status;
            String label;
            int state;
            if (!isOn()) {
                label = "飞翼";
                state = Tile.STATE_INACTIVE;
            } else if (isConnected(st)) {
                label = "飞翼 · 已连接";
                state = Tile.STATE_ACTIVE;
            } else if (st.indexOf("失败") >= 0) {
                // 运行中但认证失败：仍算「已开启」，文案提示失败，方便点击重试
                label = "飞翼 · 认证失败";
                state = Tile.STATE_ACTIVE;
            } else {
                label = "飞翼 · 认证中";
                state = Tile.STATE_ACTIVE;
            }
            tile.setLabel(label);
            tile.setIcon(Icon.createWithResource(this, R.drawable.ic_stat));
            tile.setState(state);
            tile.updateTile();
        } catch (Throwable t) {
            // 磁贴刷新失败不影响服务
        }
    }
}
