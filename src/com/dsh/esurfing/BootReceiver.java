package com.dsh.esurfing;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        try {
            SharedPreferences sp = c.getSharedPreferences("esurf", Context.MODE_PRIVATE);
            if (!sp.getBoolean("shouldRun", false)) return;
            if (sp.getString("user", "").length() == 0) return;
            if (EsurfService.alive()) return;
            EsurfService.launch(c);
        } catch (Throwable t) {
            EsurfService.log("[开机] 拉起失败: " + t);
        }
    }
}
