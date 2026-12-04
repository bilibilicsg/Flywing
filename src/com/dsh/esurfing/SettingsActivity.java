package com.dsh.esurfing;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * 独立设置页：网络 / 检测 / 工具 / 关于 四组平铺，不再有二级折叠。
 * 配色与首页共用 res/values/colors.xml + res/values-night/colors.xml；
 * 所有设置直接写入 "esurf" SharedPreferences，key 与旧版完全一致。
 */
public class SettingsActivity extends Activity {
    // 配色：与首页共用同一套 R.color（values / values-night 由系统按 uiMode 选择）
    private int BG, CARD, PRIMARY, GREEN_DARK, TEXT, SUB, SOFT, STATUS_BAR, NAV_BAR;
    private boolean dark;

    private EditText ssid, twStart, twEnd;
    private android.widget.Switch forceWifi, bind, ssidFallback;
    private LinearLayout srow;
    private android.widget.SeekBar probeBar;
    private TextView probeLabel;
    private boolean suppressPerm = false;

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    /** 从资源加载当前深浅色的一套颜色（values / values-night 由系统按 uiMode 选择）。 */
    private void loadColors() {
        BG = getColor(R.color.bg);
        CARD = getColor(R.color.card);
        TEXT = getColor(R.color.text);
        SUB = getColor(R.color.sub);
        SOFT = getColor(R.color.soft);
        PRIMARY = getColor(R.color.primary);
        GREEN_DARK = getColor(R.color.green_dark);
        STATUS_BAR = getColor(R.color.status_bar);
        NAV_BAR = getColor(R.color.nav_bar);
    }

    /** 深色下对话框也跟着系统走；浅色保持浅色对话框。 */
    private android.app.AlertDialog.Builder dialog() {
        if (dark) {
            return new android.app.AlertDialog.Builder(this,
                    android.R.style.Theme_DeviceDefault_Dialog_Alert);
        }
        return new android.app.AlertDialog.Builder(this);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { if (getActionBar() != null) getActionBar().hide(); } catch (Throwable t) { }

        // 跟随系统深浅色：uiMode 只用来决定状态栏/导航栏图标深浅；配色由资源自动切换
        dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        loadColors();
        getWindow().setStatusBarColor(STATUS_BAR);
        getWindow().setNavigationBarColor(NAV_BAR);
        getWindow().getDecorView().setSystemUiVisibility(dark ? 0
                : (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR));

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        sv.addView(root);

        // ---------- 页头：← 设置 ----------
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setBackgroundColor(CARD);
        head.setPadding(dp(16), dp(16), dp(16), dp(16));
        root.addView(head);

        TextView back = new TextView(this);
        back.setText("←");
        back.setTextSize(22);
        back.setTextColor(TEXT);
        back.setPadding(dp(2), 0, dp(14), 0);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        head.addView(back);

        TextView title = new TextView(this);
        title.setText("设置");
        title.setTextSize(20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(TEXT);
        head.addView(title);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(14), dp(16), dp(28));
        root.addView(body);

        // ---------- 1) 网络 ----------
        LinearLayout net = card(body);
        cardTitle(net, "网络");

        forceWifi = switchRow(net, "认证请求强制走 Wi-Fi", "不走移动数据", false);
        bind = switchRow(net, "只在指定 Wi-Fi 下认证", "不在目标 Wi-Fi 时不发起认证", false);

        srow = new LinearLayout(this);
        srow.setOrientation(LinearLayout.HORIZONTAL);
        srow.setGravity(Gravity.CENTER_VERTICAL);
        srow.setVisibility(View.GONE);
        ssid = new EditText(this);
        ssid.setSingleLine(true);
        ssid.setTextSize(15);
        ssid.setHint("SSID（留空 = 任意 Wi-Fi）");
        srow.addView(ssid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tint(ssid);
        Button cur = smallBtn("读取");
        cur.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (Build.VERSION.SDK_INT >= 23) {
                    if (Build.VERSION.SDK_INT >= 33)
                        requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                                "android.permission.NEARBY_WIFI_DEVICES"}, 3);
                    else
                        requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 3);
                }
                String c = currentSsid();
                if (c == null)
                    Toast.makeText(SettingsActivity.this, "读不到 SSID：回首页点 Wi-Fi 那行看诊断", Toast.LENGTH_LONG).show();
                else {
                    ssid.setText(c);
                    Toast.makeText(SettingsActivity.this, "已填入：" + c, Toast.LENGTH_SHORT).show();
                }
            }
        });
        srow.addView(cur);
        net.addView(srow);

        ssidFallback = switchRow(net, "读不到 Wi-Fi 名称时仍然认证", "系统脱敏时按 Wi-Fi 类型放行", true);

        // ---------- 2) 检测 ----------
        LinearLayout det = card(body);
        cardTitle(det, "检测");

        probeLabel = new TextView(this);
        probeLabel.setTextSize(13);
        probeLabel.setTextColor(SUB);
        probeLabel.setPadding(0, dp(4), 0, 0);
        probeLabel.setText("掉线检测间隔：45 秒");
        det.addView(probeLabel);

        probeBar = new android.widget.SeekBar(this);
        probeBar.setMax(58);
        probeBar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(android.widget.SeekBar sb, int p, boolean fromUser) {
                probeLabel.setText("掉线检测间隔：" + (10 + p * 5) + " 秒");
            }
            public void onStartTrackingTouch(android.widget.SeekBar sb) { }
            public void onStopTrackingTouch(android.widget.SeekBar sb) {
                getSharedPreferences("esurf", MODE_PRIVATE).edit()
                    .putInt("probeSec", 10 + sb.getProgress() * 5).apply();
            }
        });
        det.addView(probeBar);

        det.addView(label("认证时段（留空 = 全天）"));
        LinearLayout twRow = new LinearLayout(this);
        twRow.setOrientation(LinearLayout.HORIZONTAL);
        twRow.setGravity(Gravity.CENTER_VERTICAL);
        twStart = new EditText(this);
        twStart.setHint("08:00");
        twStart.setTextSize(14);
        twStart.setSingleLine(true);
        twRow.addView(twStart, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tint(twStart);
        TextView dash = new TextView(this);
        dash.setText(" 至 ");
        dash.setTextColor(SUB);
        twRow.addView(dash);
        twEnd = new EditText(this);
        twEnd.setHint("23:00");
        twEnd.setTextSize(14);
        twEnd.setSingleLine(true);
        twRow.addView(twEnd, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        tint(twEnd);
        det.addView(twRow);

        // ---------- 3) 工具 ----------
        LinearLayout tools = card(body);
        cardTitle(tools, "工具");
        LinearLayout g1 = new LinearLayout(this);
        g1.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout g2 = new LinearLayout(this);
        g2.setOrientation(LinearLayout.HORIZONTAL);
        Button diagB = gridBtn("一键诊断");
        diagB.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { diagnostics(); }
        });
        Button exB = gridBtn("导出配置");
        exB.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { exportCfg(); }
        });
        Button imB = gridBtn("导入配置");
        imB.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { importCfg(); }
        });
        Button permB = gridBtn("权限设置");
        permB.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                try {
                    Intent i = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                    i.setData(android.net.Uri.parse("package:" + getPackageName()));
                    startActivity(i);
                } catch (Throwable t) { }
            }
        });
        Button updB = gridBtn("检查更新");
        updB.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { UpdateChecker.checkManually(SettingsActivity.this); }
        });
        g1.addView(diagB); g1.addView(exB);
        g2.addView(imB); g2.addView(updB);
        LinearLayout g3 = new LinearLayout(this);
        g3.setOrientation(LinearLayout.HORIZONTAL);
        g3.addView(permB);
        tools.addView(g1);
        tools.addView(g2);
        tools.addView(g3);

        // ---------- 4) 关于 ----------
        LinearLayout aboutCard = card(body);
        LinearLayout aboutRow = new LinearLayout(this);
        aboutRow.setOrientation(LinearLayout.HORIZONTAL);
        aboutRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView aboutT = new TextView(this);
        aboutT.setText("关于飞翼");
        aboutT.setTextSize(15);
        aboutT.setTypeface(Typeface.DEFAULT_BOLD);
        aboutT.setTextColor(TEXT);
        aboutRow.addView(aboutT, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView aboutArrow = new TextView(this);
        aboutArrow.setText("›");
        aboutArrow.setTextSize(16);
        aboutArrow.setTextColor(SUB);
        aboutRow.addView(aboutArrow);
        aboutRow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showAboutDialog(); }
        });
        aboutCard.addView(aboutRow);

        setContentView(sv);

        // 载入现有设置：先赋值、后挂监听，避免初始化时弹权限框或反复写盘
        SharedPreferences p = getSharedPreferences("esurf", MODE_PRIVATE);
        probeBar.setProgress(Math.max(0, Math.min(58, (p.getInt("probeSec", 45) - 10) / 5)));
        probeLabel.setText("掉线检测间隔：" + (10 + probeBar.getProgress() * 5) + " 秒");
        twStart.setText(p.getString("twStart", ""));
        twEnd.setText(p.getString("twEnd", ""));
        ssid.setText(p.getString("ssid", ""));
        forceWifi.setChecked(p.getBoolean("forceWifi", true));
        ssidFallback.setChecked(p.getBoolean("ssidFallback", true));
        bind.setChecked(p.getBoolean("bind", false));
        srow.setVisibility(p.getBoolean("bind", false) ? View.VISIBLE : View.GONE);
        wireListeners();
    }

    /** 监听统一在这里挂载（初始化完成之后），避免 setChecked 触发权限申请。 */
    private void wireListeners() {
        forceWifi.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                getSharedPreferences("esurf", MODE_PRIVATE).edit().putBoolean("forceWifi", checked).apply();
            }
        });
        ssidFallback.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                getSharedPreferences("esurf", MODE_PRIVATE).edit().putBoolean("ssidFallback", checked).apply();
            }
        });
        bind.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                srow.setVisibility(checked ? View.VISIBLE : View.GONE);
                if (checked && !suppressPerm && Build.VERSION.SDK_INT >= 23)
                    requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 3);
                getSharedPreferences("esurf", MODE_PRIVATE).edit().putBoolean("bind", checked).apply();
            }
        });
    }

    private void saveSettings() {
        SharedPreferences.Editor e = getSharedPreferences("esurf", MODE_PRIVATE).edit();
        e.putBoolean("bind", bind.isChecked());
        e.putBoolean("forceWifi", forceWifi.isChecked());
        e.putBoolean("ssidFallback", ssidFallback.isChecked());
        e.putString("ssid", ssid.getText().toString().trim());
        e.putInt("probeSec", 10 + probeBar.getProgress() * 5);
        e.putString("twStart", twStart.getText().toString().trim());
        e.putString("twEnd", twEnd.getText().toString().trim());
        e.apply();
    }

    // ---------------- 工具 ----------------
    private void diagnostics() {
        StringBuilder b = new StringBuilder();
        b.append("Flywing ").append(verName()).append(" 诊断\n");
        b.append("设备: ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL).append("\n");
        b.append("系统: Android ").append(Build.VERSION.RELEASE)
         .append(" (SDK ").append(Build.VERSION.SDK_INT).append(")\n");
        b.append("状态: ").append(EsurfService.status).append("\n");
        b.append("速率: ↓").append(EsurfService.down).append("  ↑").append(EsurfService.up)
         .append("  延迟 ").append(EsurfService.ping).append("\n");
        b.append("探测: ").append(EsurfService.lastProbe).append("\n");
        try {
            b.append("权限: 定位=").append(hasPerm(Manifest.permission.ACCESS_FINE_LOCATION))
             .append(" 通知=").append(hasPerm("android.permission.POST_NOTIFICATIONS"))
             .append(" 电池优化=").append(((android.os.PowerManager) getSystemService(POWER_SERVICE))
                    .isIgnoringBatteryOptimizations(getPackageName()) ? "已豁免" : "未豁免").append("\n");
        } catch (Throwable t) { }
        if (EsurfService.lastFreezeMs > 0)
            b.append("进程冻结: 最近一次约 ").append(EsurfService.lastFreezeMs / 1000).append(" 秒\n");
        b.append("掉线: ").append(EsurfService.dropCount).append(" 次");
        if (EsurfService.lastDropTs > 0) {
            b.append("，上次 ").append(android.text.format.DateFormat.format("MM-dd HH:mm", EsurfService.lastDropTs));
        }
        b.append("\n\n最近日志:\n");
        String[] lines = EsurfService.dump().split("\n");
        for (int i = Math.max(0, lines.length - 40); i < lines.length; i++) b.append(lines[i]).append('\n');
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("diag", b.toString()));
        Toast.makeText(this, "诊断信息已复制，可直接贴到 Issues", Toast.LENGTH_LONG).show();
    }

    private void exportCfg() {
        try {
            org.json.JSONObject o = new org.json.JSONObject();
            SharedPreferences spref = getSharedPreferences("esurf", MODE_PRIVATE);
            o.put("user", spref.getString("user", ""));
            o.put("pass", spref.getString("pass", ""));
            o.put("chan", spref.getInt("chan", 1));
            o.put("bind", bind.isChecked());
            o.put("ssid", ssid.getText().toString().trim());
            o.put("probeSec", 10 + probeBar.getProgress() * 5);
            o.put("twStart", twStart.getText().toString().trim());
            o.put("twEnd", twEnd.getText().toString().trim());
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("cfg", o.toString()));
            Toast.makeText(this, "配置已复制到剪贴板", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(this, "导出失败: " + t, Toast.LENGTH_SHORT).show();
        }
    }

    private void importCfg() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm.getPrimaryClip() == null || cm.getPrimaryClip().getItemCount() == 0) {
                Toast.makeText(this, "剪贴板为空", Toast.LENGTH_SHORT).show();
                return;
            }
            String txt = cm.getPrimaryClip().getItemAt(0).coerceToText(this).toString();
            org.json.JSONObject o = new org.json.JSONObject(txt);
            getSharedPreferences("esurf", MODE_PRIVATE).edit()
                .putString("user", o.optString("user", ""))
                .putString("pass", o.optString("pass", ""))
                .putInt("chan", o.optInt("chan", 1)).apply();
            suppressPerm = true;
            bind.setChecked(o.optBoolean("bind", false));
            suppressPerm = false;
            ssid.setText(o.optString("ssid", ""));
            probeBar.setProgress(Math.max(0, Math.min(58, (o.optInt("probeSec", 45) - 10) / 5)));
            twStart.setText(o.optString("twStart", ""));
            twEnd.setText(o.optString("twEnd", ""));
            saveSettings();
            Toast.makeText(this, "配置已导入并保存", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(this, "导入失败：需要先「导出配置」复制的 JSON", Toast.LENGTH_LONG).show();
        }
    }

    private void showAboutDialog() {
        String text = "Flywing " + verName() + "\n\n"
            + "【Flywing是什么】\n"
            + "面向广东天翼校园网的安卓客户端。把开源认证引擎内置进 App，用原生界面完成一键认证、"
            + "后台保活、掉线自动重连，并显示实时网速、延迟与当前 Wi-Fi。\n\n"
            + "【它是怎么工作的】\n"
            + "1. 点登录后启动前台服务，把内置引擎加载到同一进程\n"
            + "2. 引擎读取本地账号，走 ticket → auth 流程向学校认证服务器登录\n"
            + "3. 登录成功后按服务端下发的心跳周期维持会话\n"
            + "4. 每 N 秒探测一次外网，被踢就换新身份立刻重新登录\n"
            + "5. 认证请求绑定到 Wi-Fi，不会被移动数据抢走\n\n"
            + "【开源地址】\n"
            + "项目： " + PROJECT_URL + "\n"
            + "上游引擎： " + UPSTREAM_URL + "\n"
            + "安卓参考： " + ANDROID_URL + "\n"
            + "开源协议： Apache-2.0\n\n"
            + "【免责声明】\n"
            + "仅供学习交流，请遵守所在学校的网络使用规定；账号密码只保存在本机。";

        TextView tv = new TextView(this);
        tv.setTextSize(12);
        tv.setLineSpacing(dp(2), 1f);
        tv.setTextIsSelectable(true);
        tv.setTextColor(TEXT);
        tv.setLinkTextColor(GREEN_DARK);
        tv.setAutoLinkMask(android.text.util.Linkify.WEB_URLS);
        tv.setText(text);
        tv.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
        tv.setPadding(dp(20), dp(8), dp(20), dp(8));
        ScrollView sv = new ScrollView(this);
        sv.addView(tv);
        dialog()
            .setTitle("关于飞翼")
            .setView(sv)
            .setPositiveButton("知道了", null)
            .show();
    }

    // ---------------- 控件工具 ----------------
    private LinearLayout card(LinearLayout parent) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD);
        g.setCornerRadius(dp(16));
        l.setBackground(g);
        l.setPadding(dp(16), dp(14), dp(16), dp(14));
        l.setElevation(dp(2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        l.setLayoutParams(lp);
        parent.addView(l);
        return l;
    }

    private void cardTitle(LinearLayout parent, String t) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(15);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setTextColor(TEXT);
        v.setPadding(0, dp(2), 0, dp(4));
        parent.addView(v);
    }

    private TextView label(String t) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(12);
        v.setTextColor(SUB);
        v.setPadding(0, dp(10), 0, dp(2));
        return v;
    }

    private Button smallBtn(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(12);
        b.setTextColor(GREEN_DARK);
        b.setBackgroundColor(Color.TRANSPARENT);
        b.setPadding(dp(8), dp(2), dp(8), dp(2));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setStateListAnimator(null);
        return b;
    }

    private Button gridBtn(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(13);
        b.setTextColor(TEXT);
        GradientDrawable g = new GradientDrawable();
        g.setColor(SOFT);
        g.setCornerRadius(dp(10));
        b.setBackground(g);
        b.setStateListAnimator(null);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(2), dp(6), dp(2), 0);
        b.setLayoutParams(lp);
        return b;
    }

    /** 微信/QQ 风格：左边标题+说明，右边滑动开关 */
    private android.widget.Switch switchRow(LinearLayout parent, String title, String desc, boolean dimTitle) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(10), 0, dp(6));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(14);
        t.setTextColor(dimTitle ? SUB : TEXT);
        col.addView(t);
        if (desc != null) {
            TextView d = new TextView(this);
            d.setText(desc);
            d.setTextSize(11);
            d.setTextColor(SUB);
            d.setPadding(0, dp(2), 0, 0);
            col.addView(d);
        }
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final android.widget.Switch sw = new android.widget.Switch(this);
        sw.setShowText(false);
        sw.setButtonDrawable(null);
        sw.setThumbTintList(new android.content.res.ColorStateList(
                new int[][]{ {android.R.attr.state_checked}, {} },
                new int[]{ Color.WHITE, Color.WHITE }));
        sw.setTrackTintList(new android.content.res.ColorStateList(
                new int[][]{ {android.R.attr.state_checked}, {} },
                new int[]{ PRIMARY, dark ? 0xFF3A4048 : 0xFFD5D9DE }));
        row.addView(sw);
        parent.addView(row);
        return sw;
    }

    private void tint(android.view.View v) {
        try {
            if (v instanceof EditText) {
                EditText e = (EditText) v;
                e.setTextColor(TEXT);
                e.setHintTextColor(SUB);
                e.setBackgroundTintList(android.content.res.ColorStateList.valueOf(PRIMARY));
            }
        } catch (Throwable t) { }
    }

    private String currentSsid() {
        try {
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            WifiInfo wi = wm.getConnectionInfo();
            if (wi == null || wi.getSSID() == null) return null;
            String s = wi.getSSID();
            if (s.startsWith("\"") && s.endsWith("\"") && s.length() > 1) s = s.substring(1, s.length() - 1);
            if (s.equals("<unknown ssid>") || s.length() == 0) return null;
            return s;
        } catch (Throwable t) { return null; }
    }

    private String hasPerm(String p) {
        try {
            return checkSelfPermission(p) == android.content.pm.PackageManager.PERMISSION_GRANTED ? "已授权" : "未授权";
        } catch (Throwable t) { return "?"; }
    }

    private String verName() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (Throwable t) { return "?"; }
    }

    private static final String PROJECT_URL = "https://github.com/bilibilicsg/Flywing";
    private static final String UPSTREAM_URL = "https://github.com/BadGhost520/ESurfingClient-CVersion";
    private static final String ANDROID_URL = "https://github.com/anshenglv/ESurfingClient-CVersion-Android-APK";

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        for (int i = 0; i < res.length; i++) {
            if (res[i] != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                String n = perms[i].substring(perms[i].lastIndexOf('.') + 1);
                Toast.makeText(this, "未授权：" + n + "（Wi-Fi 绑定可能失效）", Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override protected void onPause() {
        super.onPause();
        try { saveSettings(); } catch (Throwable t) { }
    }
}
