package com.dsh.esurfing;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

/** 定时唤醒：穿透 Doze，被系统冻结后把服务拉回来 */
public class AlarmWake extends BroadcastReceiver {
    private static final long INTERVAL_MS = 15 * 60 * 1000L;

    @Override public void onReceive(Context c, Intent i) {
        try {
            SharedPreferences sp = c.getSharedPreferences("esurf", Context.MODE_PRIVATE);
            if (sp.getBoolean("shouldRun", false) && !EsurfService.alive()) {
                EsurfService.log("[兜底] 定时唤醒检查：服务未运行，重新拉起");
                EsurfService.launch(c);
            }
        } catch (Throwable t) {
            EsurfService.log("[兜底] 定时唤醒失败: " + t);
        }
        schedule(c);
    }

    public static void schedule(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            Intent i = new Intent(c, AlarmWake.class);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
            PendingIntent pi = PendingIntent.getBroadcast(c, 7, i, flags);
            long at = System.currentTimeMillis() + INTERVAL_MS;
            if (Build.VERSION.SDK_INT >= 23) {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            } else {
                am.set(AlarmManager.RTC_WAKEUP, at, pi);
            }
        } catch (Throwable t) {
            EsurfService.log("[兜底] 定时唤醒注册失败: " + t);
        }
    }
}
