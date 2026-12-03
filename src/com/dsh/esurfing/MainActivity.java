package com.dsh.esurfing;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private static final int BG = 0xFFF2F4F7, CARD = 0xFFFFFFFF, PRIMARY = 0xFF00A67E,
            GREEN_DARK = 0xFF00805F, GREEN_BG = 0xFFE3F6F0, TEXT = 0xFF111418, SUB = 0xFF6B7280,
            DANGER = 0xFFE5484D, SOFT = 0xFFF3F4F6;

    private EditText eu, ep, ssid, twStart, twEnd;
    private Spinner sp;
    private CheckBox bind, forceWifi, ssidFallback;
    private LinearLayout srow;
    private TextView acctChip;
    private TextView status, logView, pill, stats, probeLabel, wifiLine;
    private TextView permLocBtn, permNotiBtn, permBattBtn, acctRowBtn, onbTitle;
    private LinearLayout onbBody;
    private boolean onbExpanded = false;
    private Button go, bottomBtn;
    private ScrollView logScroll;
    private android.widget.SeekBar probeBar;
    private boolean followTail = true;

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable poll = new Runnable() {
        public void run() { refresh(); h.postDelayed(this, 700); }
    };

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { if (getActionBar() != null) getActionBar().hide(); } catch (Throwable t) { }
        getWindow().setStatusBarColor(0xFFFFFFFF);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        sv.addView(root);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setBackgroundColor(0xFFFFFFFF);
        head.setPadding(dp(20), dp(16), dp(16), dp(16));
        root.addView(head);

        LinearLayout headLeft = new LinearLayout(this);
        headLeft.setOrientation(LinearLayout.VERTICAL);
        head.addView(headLeft, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView title = new TextView(this);
        title.setText("飞翼");
        title.setTextSize(26);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(TEXT);
        headLeft.addView(title);

        TextView sub = new TextView(this);
        sub.setText("作者bilibilicsg");
        sub.setTextSize(13);
        sub.setTextColor(SUB);
        sub.setPadding(0, dp(4), 0, 0);
        headLeft.addView(sub);

        acctChip = new TextView(this);
        acctChip.setTextSize(12);
        acctChip.setTextColor(GREEN_DARK);
        acctChip.setPadding(dp(12), dp(7), dp(12), dp(7));
        GradientDrawable chipBg = new GradientDrawable();
        chipBg.setColor(GREEN_BG);
        chipBg.setCornerRadius(dp(18));
        acctChip.setBackground(chipBg);
        acctChip.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showAccountDialog(); }
        });
        head.addView(acctChip);

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(14), dp(16), dp(28));
        root.addView(body);

        // ---------- 状态卡 ----------
        LinearLayout sc = card(body);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        status = new TextView(this);
        status.setText("未运行");
        status.setTextSize(18);
        status.setTypeface(Typeface.DEFAULT_BOLD);
        status.setTextColor(TEXT);
        row.addView(status, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        pill = new TextView(this);
        pill.setTextSize(11);
        pill.setPadding(dp(10), dp(4), dp(10), dp(4));
        row.addView(pill);
        sc.addView(row);

        stats = new TextView(this);
        stats.setTextSize(12);
        stats.setTextColor(SUB);
        stats.setPadding(0, dp(8), 0, 0);
        stats.setText("↓ 0 B/s    ↑ 0 B/s    延迟 -- ms\n本次累计 ↓0 B  ↑0 B    掉线 0 次");
        sc.addView(stats);

        wifiLine = new TextView(this);
        wifiLine.setTextSize(12);
        wifiLine.setTextColor(GREEN_DARK);
        wifiLine.setPadding(0, dp(6), 0, 0);
        wifiLine.setText("Wi-Fi：—");
        wifiLine.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                boolean locPerm = false;
                boolean nearby = false;
                boolean locOn = false;
                try {
                    locPerm = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                            == android.content.pm.PackageManager.PERMISSION_GRANTED;
                    if (Build.VERSION.SDK_INT >= 33)
                        nearby = checkSelfPermission("android.permission.NEARBY_WIFI_DEVICES")
                            == android.content.pm.PackageManager.PERMISSION_GRANTED;
                    android.location.LocationManager lm =
                        (android.location.LocationManager) getSystemService(LOCATION_SERVICE);
                    locOn = Build.VERSION.SDK_INT >= 28 ? lm.isLocationEnabled() : true;
                } catch (Throwable t) { }
                new android.app.AlertDialog.Builder(MainActivity.this)
                    .setTitle("Wi-Fi 名称读取诊断")
                    .setMessage("定位权限：" + (locPerm ? "已授权" : "未授权")
                            + "\n附近设备权限：" + (Build.VERSION.SDK_INT >= 33 ? (nearby ? "已授权" : "未授权") : "无需")
                            + "\n系统定位开关：" + (locOn ? "已打开" : "已关闭")
                            + "\n读到的名称：" + (EsurfService.wifiName.length() == 0 ? "（空）" : EsurfService.wifiName)
                            + "\n\nAndroid 13+ 若仍显示「未知（系统脱敏）」，通常是定位权限被设为「仅使用期间」，"
                            + "后台时系统会打码。到系统设置把定位改成「始终允许」，或忽略它——"
                            + "「强制走 Wi-Fi」已保证不走移动数据。")
                    .setPositiveButton("知道了", null)
                    .show();
            }
        });
        sc.addView(wifiLine);

        // ---------- 首次使用引导 ----------
        LinearLayout pc = card(body);
        onbTitle = new TextView(this);
        onbTitle.setText("首次使用引导");
        onbTitle.setTextSize(15);
        onbTitle.setTypeface(Typeface.DEFAULT_BOLD);
        onbTitle.setTextColor(TEXT);
        pc.addView(onbTitle);

        onbBody = new LinearLayout(this);
        onbBody.setOrientation(LinearLayout.VERTICAL);
        pc.addView(onbBody);
        onbTitle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                boolean show = onbBody.getVisibility() != View.VISIBLE;
                onbExpanded = show;
                onbBody.setVisibility(show ? View.VISIBLE : View.GONE);
            }
        });

        TextView onbTip = new TextView(this);
        onbTip.setTextSize(11);
        onbTip.setTextColor(SUB);
        onbTip.setText("按顺序点右边按钮，缺哪项就补哪项，全部完成后飞翼才能稳定保持在线。");
        onbTip.setPadding(0, dp(4), 0, dp(2));
        onbBody.addView(onbTip);

        permNotiBtn = permRow(onbBody, "① 允许通知",
                "授权后认证状态、实时网速会显示在通知栏。点「授权」→ 弹窗里选「允许」。");
        permLocBtn = permRow(onbBody, "② 允许定位",
                "安卓 10 以上读 Wi-Fi 名称必须给定位，用于「只在指定 Wi-Fi 下认证」。点「授权」→ 选「允许」。");
        permBattBtn = permRow(onbBody, "③ 电池优化设为「不受限制」",
                "点「去设置」→ 找到飞翼 → 选「无限制/不限制」，否则锁屏后会被系统冻结掉线。");
        acctRowBtn = permRow(onbBody, "④ 填写账号密码",
                "点「去填写」输入校园网账号、密码，选择认证通道后保存。");

        permNotiBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (Build.VERSION.SDK_INT >= 33)
                    requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 4);
                else Toast.makeText(MainActivity.this, "当前系统默认允许通知", Toast.LENGTH_SHORT).show();
            }
        });
        permLocBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (Build.VERSION.SDK_INT >= 23)
                    requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 3);
            }
        });
        permBattBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { askIgnoreBattery(); }
        });
        acctRowBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showAccountDialog(); }
        });

        // ---------- 主按钮 ----------
        go = new Button(this);
        go.setText("登录");
        go.setTextSize(17);
        go.setTextColor(Color.WHITE);
        go.setTypeface(Typeface.DEFAULT_BOLD);
        go.setPadding(0, dp(15), 0, dp(15));
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        glp.bottomMargin = dp(14);
        go.setLayoutParams(glp);
        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggle(); }
        });
        body.addView(go);

        // ---------- 账号卡 ----------
        // ---------- 设置卡 ----------
        LinearLayout settings = card(body);
        LinearLayout settingsBody = new LinearLayout(this);
        settingsBody.setOrientation(LinearLayout.VERTICAL);
        settingsBody.setVisibility(View.GONE);
        settings.addView(settingsBody);
        sectionHeader(settings, "设置", settingsBody);

        LinearLayout wBody = sectionBody(settingsBody);
        sectionHeader(settingsBody, "网络绑定", wBody);

        forceWifi = new CheckBox(this);
        forceWifi.setText("认证请求强制走 Wi-Fi（不走移动数据）");
        forceWifi.setTextSize(14);
        forceWifi.setTextColor(TEXT);
        wBody.addView(forceWifi);
        tint(forceWifi);

        bind = new CheckBox(this);
        bind.setText("只在指定 Wi-Fi 下认证");
        bind.setTextSize(14);
        bind.setTextColor(TEXT);
        wBody.addView(bind);
        tint(bind);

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
                    Toast.makeText(MainActivity.this, "读不到 SSID：点状态栏那行看诊断", Toast.LENGTH_LONG).show();
                else {
                    ssid.setText(c);
                    Toast.makeText(MainActivity.this, "已填入：" + c, Toast.LENGTH_SHORT).show();
                }
            }
        });
        srow.addView(cur);
        wBody.addView(srow);

        ssidFallback = new CheckBox(this);
        ssidFallback.setText("读不到 Wi-Fi 名称时仍然认证");
        ssidFallback.setTextSize(13);
        ssidFallback.setTextColor(SUB);
        wBody.addView(ssidFallback);
        tint(ssidFallback);

        bind.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                srow.setVisibility(checked ? View.VISIBLE : View.GONE);
                if (checked && Build.VERSION.SDK_INT >= 23)
                    requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 3);
                getSharedPreferences("esurf", MODE_PRIVATE).edit().putBoolean("bind", checked).apply();
            }
        });

        divider(settingsBody);
        LinearLayout advBody = sectionBody(settingsBody);
        sectionHeader(settingsBody, "高级设置", advBody);

        probeLabel = new TextView(this);
        probeLabel.setTextSize(13);
        probeLabel.setTextColor(SUB);
        probeLabel.setPadding(0, dp(10), 0, 0);
        probeLabel.setText("掉线检测间隔：45 秒");
        advBody.addView(probeLabel);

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
        advBody.addView(probeBar);

        advBody.addView(label("认证时段（留空 = 全天）"));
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
        advBody.addView(twRow);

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
        g1.addView(diagB); g1.addView(exB);
        g2.addView(imB); g2.addView(permB);
        advBody.addView(g1);
        advBody.addView(g2);

        divider(settings);

        LinearLayout aboutRow = new LinearLayout(this);
        aboutRow.setOrientation(LinearLayout.HORIZONTAL);
        aboutRow.setGravity(Gravity.CENTER_VERTICAL);
        aboutRow.setPadding(0, dp(12), 0, dp(4));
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
        settings.addView(aboutRow);

        // ---------- 日志卡 ----------
        LinearLayout lc = card(body);
        LinearLayout lrow = new LinearLayout(this);
        lrow.setOrientation(LinearLayout.HORIZONTAL);
        lrow.setGravity(Gravity.CENTER_VERTICAL);
        TextView lt = new TextView(this);
        lt.setText("运行日志");
        lt.setTextSize(15);
        lt.setTypeface(Typeface.DEFAULT_BOLD);
        lt.setTextColor(TEXT);
        lrow.addView(lt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bottomBtn = smallBtn("最新 ↓");
        bottomBtn.setVisibility(View.GONE);
        bottomBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                followTail = true;
                if (logScroll != null) logScroll.fullScroll(View.FOCUS_DOWN);
                bottomBtn.setVisibility(View.GONE);
            }
        });
        lrow.addView(bottomBtn);
        Button copy = smallBtn("复制");
        copy.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("log", EsurfService.dump()));
                Toast.makeText(MainActivity.this, "日志已复制", Toast.LENGTH_SHORT).show();
            }
        });
        lrow.addView(copy);
        lc.addView(lrow);

        logView = new TextView(this);
        logView.setTextSize(10.5f);
        logView.setTypeface(Typeface.MONOSPACE);
        logView.setTextColor(0xFF374151);
        logView.setText("等待启动…");
        logScroll = new ScrollView(this);
        logScroll.addView(logView);
        logScroll.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, android.view.MotionEvent e) {
                switch (e.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                    case android.view.MotionEvent.ACTION_MOVE:
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                        break;
                    case android.view.MotionEvent.ACTION_UP:
                    case android.view.MotionEvent.ACTION_CANCEL:
                        v.getParent().requestDisallowInterceptTouchEvent(false);
                        break;
                }
                return false;
            }
        });
        logScroll.getViewTreeObserver().addOnScrollChangedListener(
            new android.view.ViewTreeObserver.OnScrollChangedListener() {
                public void onScrollChanged() {
                    boolean atBottom = !logScroll.canScrollVertically(1);
                    followTail = atBottom;
                    if (bottomBtn != null) bottomBtn.setVisibility(atBottom ? View.GONE : View.VISIBLE);
                }
            });
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(240));
        llp.topMargin = dp(8);
        lc.addView(logScroll, llp);

        TextView foot = new TextView(this);
        foot.setTextSize(11);
        foot.setTextColor(SUB);
        foot.setText("v5.0 · 内置引擎（JNI，arm64）\n仅用于广东校园网认证，账号密码只保存在本机。");
        foot.setPadding(0, dp(6), 0, 0);
        body.addView(foot);

        sv.setFocusableInTouchMode(true);
        sv.setFocusable(true);
        sv.requestFocus();
        setContentView(sv);

        SharedPreferences p = getSharedPreferences("esurf", MODE_PRIVATE);
        probeBar.setProgress(Math.max(0, Math.min(58, (p.getInt("probeSec", 45) - 10) / 5)));
        probeLabel.setText("掉线检测间隔：" + (10 + probeBar.getProgress() * 5) + " 秒");
        twStart.setText(p.getString("twStart", ""));
        twEnd.setText(p.getString("twEnd", ""));
        forceWifi.setChecked(p.getBoolean("forceWifi", true));
        ssidFallback.setChecked(p.getBoolean("ssidFallback", true));
        bind.setChecked(p.getBoolean("bind", false));
        srow.setVisibility(p.getBoolean("bind", false) ? View.VISIBLE : View.GONE);
        bind.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                if (checked && Build.VERSION.SDK_INT >= 23)
                    requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 3);
                getSharedPreferences("esurf", MODE_PRIVATE).edit().putBoolean("bind", checked).apply();
            }
        });
        ssid.setText(p.getString("ssid", ""));
        if (!p.getBoolean("permIntro", false)) {
            p.edit().putBoolean("permIntro", true).apply();
            new android.app.AlertDialog.Builder(this)
                .setTitle("首次使用说明")
                .setMessage("飞翼需要三项系统授权才能稳定工作：\n\n"
                        + "1. 定位 —— 安卓 10 以上读 Wi-Fi 名称必须给，用于「只在指定 Wi-Fi 下认证」\n"
                        + "2. 通知 —— 把认证状态、网速显示在通知栏\n"
                        + "3. 电池优化豁免 —— 防止后台被系统冻结导致静默掉线\n\n"
                        + "点「逐项授权」会依次弹出系统授权框，也可以稍后在页面顶部的「权限与保活」里逐项处理。")
                .setPositiveButton("逐项授权", new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int w) {
                        if (Build.VERSION.SDK_INT >= 33)
                            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                                    "android.permission.NEARBY_WIFI_DEVICES",
                                    "android.permission.POST_NOTIFICATIONS"}, 5);
                        else if (Build.VERSION.SDK_INT >= 23)
                            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, 5);
                        askIgnoreBattery();
                    }
                })
                .setNegativeButton("稍后", null)
                .show();
        }
    }

    // ---------------- 控件工具 ----------------
    private TextView permRow(LinearLayout parent, String title, String desc) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(10), 0, 0);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(14);
        t.setTextColor(TEXT);
        col.addView(t);
        TextView d = new TextView(this);
        d.setText(desc);
        d.setTextSize(11);
        d.setTextColor(SUB);
        col.addView(d);
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView btn = new TextView(this);
        btn.setTextSize(13);
        btn.setTextColor(PRIMARY);
        btn.setPadding(dp(10), dp(4), 0, dp(4));
        row.addView(btn);
        parent.addView(row);
        return btn;
    }

    private void updatePerms() {
        try {
            boolean loc = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)
                    == android.content.pm.PackageManager.PERMISSION_GRANTED;
            boolean noti = Build.VERSION.SDK_INT < 33
                    || checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                    == android.content.pm.PackageManager.PERMISSION_GRANTED;
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            boolean batt = pm.isIgnoringBatteryOptimizations(getPackageName());
            String user = getSharedPreferences("esurf", MODE_PRIVATE).getString("user", "").trim();
            boolean hasAcc = user.length() > 0;

            int done = (noti ? 1 : 0) + (loc ? 1 : 0) + (batt ? 1 : 0) + (hasAcc ? 1 : 0);

            permNotiBtn.setText(noti ? "已完成 ✓" : "授权");
            permNotiBtn.setTextColor(noti ? SUB : PRIMARY);
            permLocBtn.setText(loc ? "已完成 ✓" : "授权");
            permLocBtn.setTextColor(loc ? SUB : PRIMARY);
            permBattBtn.setText(batt ? "已完成 ✓" : "去设置");
            permBattBtn.setTextColor(batt ? SUB : PRIMARY);
            acctRowBtn.setText(hasAcc ? "已完成 ✓" : "去填写");
            acctRowBtn.setTextColor(hasAcc ? SUB : PRIMARY);

            if (onbTitle != null) {
                onbTitle.setText(done == 4 ? "初始化完成 ✓（点开可复查）" : "首次使用引导（" + done + "/4 已完成）");
                onbTitle.setTextColor(done == 4 ? GREEN_DARK : TEXT);
            }
            if (onbBody != null && done == 4 && !onbExpanded) {
                onbBody.setVisibility(View.GONE);
            }
        } catch (Throwable t) { }
    }

    private TextView label(String t) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(12);
        v.setTextColor(SUB);
        v.setPadding(0, dp(10), 0, dp(2));
        return v;
    }

    private void divider(LinearLayout parent) {
        View v = new View(this);
        v.setBackgroundColor(0xFFEDEFF2);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        lp.topMargin = dp(6);
        parent.addView(v, lp);
    }

    private LinearLayout sectionBody(LinearLayout parent) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setVisibility(View.GONE);
        parent.addView(b);
        return b;
    }

    private void sectionHeader(LinearLayout parent, String title, final LinearLayout body) {
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0, dp(12), 0, dp(2));
        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(15);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(TEXT);
        head.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView arrow = new TextView(this);
        arrow.setText("展开 ▾");
        arrow.setTextSize(12);
        arrow.setTextColor(SUB);
        head.addView(arrow);
        head.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                boolean show = body.getVisibility() != View.VISIBLE;
                body.setVisibility(show ? View.VISIBLE : View.GONE);
                arrow.setText(show ? "收起 ▴" : "展开 ▾");
            }
        });
        parent.addView(head);
    }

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

    private void tint(android.view.View v) {
        try {
            if (v instanceof EditText)
                ((EditText) v).setBackgroundTintList(android.content.res.ColorStateList.valueOf(PRIMARY));
            else if (v instanceof CheckBox)
                ((CheckBox) v).setButtonTintList(android.content.res.ColorStateList.valueOf(PRIMARY));
        } catch (Throwable t) { }
    }

    // ---------------- 业务 ----------------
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

    private static final String PROJECT_URL = "https://github.com/bilibilicsg/Flywing";   // TODO: 换成你的仓库
    private static final String UPSTREAM_URL = "https://github.com/BadGhost520/ESurfingClient-CVersion";
    private static final String ANDROID_URL = "https://github.com/anshenglv/ESurfingClient-CVersion-Android-APK";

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
        tv.setAutoLinkMask(android.text.util.Linkify.WEB_URLS);
        tv.setText(text);
        tv.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
        tv.setPadding(dp(20), dp(8), dp(20), dp(8));
        ScrollView sv = new ScrollView(this);
        sv.addView(tv);
        new android.app.AlertDialog.Builder(this)
            .setTitle("关于飞翼")
            .setView(sv)
            .setPositiveButton("知道了", null)
            .show();
    }

    private void showAccountDialog() {
        final SharedPreferences p = getSharedPreferences("esurf", MODE_PRIVATE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(4), dp(20), 0);

        box.addView(label("账号（学号）"));
        final EditText u = new EditText(this);
        u.setSingleLine(true);
        u.setTextSize(16);
        u.setText(p.getString("user", ""));
        u.setHint("请输入校园网账号");
        box.addView(u);
        tint(u);

        box.addView(label("密码"));
        final EditText pw = new EditText(this);
        pw.setSingleLine(true);
        pw.setTextSize(16);
        pw.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pw.setText(p.getString("pass", ""));
        pw.setHint("请输入密码");
        box.addView(pw);
        tint(pw);

        box.addView(label("认证通道"));
        final Spinner sp2 = new Spinner(this);
        sp2.setAdapter(new android.widget.ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Windows（默认）", "Linux", "Android", "iOS", "macOS"}));
        sp2.setSelection(Math.max(0, Math.min(4, p.getInt("chan", 1) - 1)));
        box.addView(sp2);

        new android.app.AlertDialog.Builder(this)
            .setTitle("账号")
            .setView(box)
            .setPositiveButton("保存", new android.content.DialogInterface.OnClickListener() {
                public void onClick(android.content.DialogInterface d, int w) {
                    String name = u.getText().toString().trim();
                    if (name.length() == 0) {
                        Toast.makeText(MainActivity.this, "账号不能为空", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    p.edit().putString("user", name)
                            .putString("pass", pw.getText().toString())
                            .putInt("chan", sp2.getSelectedItemPosition() + 1).apply();
                    acctChip.setText(accountLabel());
                    Toast.makeText(MainActivity.this, "账号已保存", Toast.LENGTH_SHORT).show();
                }
            })
            .setNeutralButton("保存并登录", new android.content.DialogInterface.OnClickListener() {
                public void onClick(android.content.DialogInterface d, int w) {
                    String name = u.getText().toString().trim();
                    if (name.length() == 0) {
                        Toast.makeText(MainActivity.this, "账号不能为空", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    p.edit().putString("user", name)
                            .putString("pass", pw.getText().toString())
                            .putInt("chan", sp2.getSelectedItemPosition() + 1)
                            .putBoolean("shouldRun", true).apply();
                    acctChip.setText(accountLabel());
                    saveSettings();
                    KeepAliveJob.schedule(MainActivity.this);
                    askIgnoreBattery();
                    EsurfService.launch(MainActivity.this);
                }
            })
            .setNegativeButton("取消", null)
            .show();
    }

    private void toggle() {
        if (EsurfService.running) {
            getSharedPreferences("esurf", MODE_PRIVATE).edit().putBoolean("shouldRun", false).apply();
            stopService(new Intent(this, EsurfService.class));
            EsurfService.status = "已停止";
            EsurfService.running = false;
            Toast.makeText(this, "已退出登录", Toast.LENGTH_SHORT).show();
        } else {
            SharedPreferences sp0 = getSharedPreferences("esurf", MODE_PRIVATE);
            if (sp0.getString("user", "").length() == 0 || sp0.getString("pass", "").length() == 0) {
                Toast.makeText(this, "请先填写账号和密码", Toast.LENGTH_SHORT).show();
                showAccountDialog();
                return;
            }
            saveSettings();
            getSharedPreferences("esurf", MODE_PRIVATE).edit().putBoolean("shouldRun", true).apply();
            KeepAliveJob.schedule(this);
            askIgnoreBattery();
            EsurfService.launch(this);
            if (acctChip != null) acctChip.setText(accountLabel());
        }
        refresh();
    }

    private void refresh() {
        boolean run = EsurfService.running;
        String st = EsurfService.status;
        status.setText(st);
        boolean ok = st.indexOf("已认证") >= 0 || st.indexOf("已连接") >= 0;
        boolean bad = st.indexOf("失败") >= 0;

        go.setText(!run ? "登录" : ok ? "停止" : bad ? "重新认证" : "认证中…");
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(run ? DANGER : PRIMARY);
        bg.setCornerRadius(dp(14));
        go.setBackground(bg);

        pill.setText(!run ? "未运行" : ok ? "已连接" : bad ? "认证失败" : "认证中");
        GradientDrawable pg = new GradientDrawable();
        pg.setColor(ok ? GREEN_BG : bad ? 0xFFFEE2E2 : SOFT);
        pg.setCornerRadius(dp(20));
        pill.setBackground(pg);
        pill.setTextColor(ok ? GREEN_DARK : bad ? 0xFFB91C1C : SUB);

        updatePerms();
        if (acctChip != null) acctChip.setText(accountLabel());

        if (stats != null) {
            String l1 = run ? ("↓ " + EsurfService.down + "    ↑ " + EsurfService.up
                    + "    延迟 " + EsurfService.ping)
                    : "↓ 0 B/s    ↑ 0 B/s    延迟 -- ms";
            String l2 = "本次累计 ↓" + human(EsurfService.sessionRx)
                    + "  ↑" + human(EsurfService.sessionTx)
                    + "    掉线 " + EsurfService.dropCount + " 次";
            stats.setText(l1 + "\n" + l2);
            if (wifiLine != null) {
                String wn = EsurfService.wifiName;
                wifiLine.setText("Wi-Fi：" + (wn == null || wn.length() == 0 ? "未连接" : wn)
                        + "  ⓘ");
            }
        }

        String l = EsurfService.dump();
        if (l.length() == 0 && !run) {
            l = "已停止，运行日志与掉线次数已清空";
            if (!l.equals(logView.getText().toString())) logView.setText(l);
        }
        if (l.length() > 0 && !l.equals(logView.getText().toString())) {
            final boolean follow = followTail;
            logView.setText(l);
            if (follow && logScroll != null) {
                logScroll.post(new Runnable() {
                    public void run() { if (followTail) logScroll.fullScroll(View.FOCUS_DOWN); }
                });
            }
        }
    }

    private static String human(long b) {
        if (b < 1024) return b + " B";
        if (b < 1048576) return String.format(java.util.Locale.US, "%.1f KB", b / 1024.0);
        if (b < 1073741824L) return String.format(java.util.Locale.US, "%.1f MB", b / 1048576.0);
        return String.format(java.util.Locale.US, "%.2f GB", b / 1073741824.0);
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

    private String accountLabel() {
        String u = getSharedPreferences("esurf", MODE_PRIVATE).getString("user", "").trim();
        if (u.length() == 0) return "未设置账号 ▾";
        if (u.length() <= 7) return u + " ▾";
        return u.substring(0, 3) + "****" + u.substring(u.length() - 3) + " ▾";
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
            android.content.pm.PackageManager pm = getPackageManager();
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
            bind.setChecked(o.optBoolean("bind", false));
            ssid.setText(o.optString("ssid", ""));
            probeBar.setProgress(Math.max(0, Math.min(58, (o.optInt("probeSec", 45) - 10) / 5)));
            twStart.setText(o.optString("twStart", ""));
            twEnd.setText(o.optString("twEnd", ""));
            saveSettings();
            acctChip.setText(accountLabel());
            Toast.makeText(this, "配置已导入并保存", Toast.LENGTH_SHORT).show();
        } catch (Throwable t) {
            Toast.makeText(this, "导入失败：需要先「导出配置」复制的 JSON", Toast.LENGTH_LONG).show();
        }
    }

    private void checkUpdate() {
        final String repo = "bilibilicsg/Flywing";   // TODO: 换成你的 GitHub 仓库 owner/repo
        Toast.makeText(this, "正在检查…", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            public void run() {
                String msg;
                try {
                    java.net.HttpURLConnection c = (java.net.HttpURLConnection)
                        new java.net.URL("https://api.github.com/repos/" + repo + "/releases/latest").openConnection();
                    c.setConnectTimeout(5000);
                    c.setReadTimeout(5000);
                    c.setRequestProperty("Accept", "application/vnd.github+json");
                    if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
                    java.io.BufferedReader r = new java.io.BufferedReader(
                        new java.io.InputStreamReader(c.getInputStream(), "UTF-8"));
                    StringBuilder sb = new StringBuilder();
                    String ln;
                    while ((ln = r.readLine()) != null) sb.append(ln);
                    r.close();
                    String tag = new org.json.JSONObject(sb.toString()).optString("tag_name", "");
                    msg = "最新版本：" + tag + "（当前 " + verName() + "）";
                } catch (Throwable t) {
                    msg = "检查失败（仓库未配置或网络不通）";
                }
                final String m = msg;
                runOnUiThread(new Runnable() {
                    public void run() { Toast.makeText(MainActivity.this, m, Toast.LENGTH_LONG).show(); }
                });
            }
        }).start();
    }

    private void askIgnoreBattery() {
        try {
            if (Build.VERSION.SDK_INT < 23) return;
            SharedPreferences sp0 = getSharedPreferences("esurf", MODE_PRIVATE);
            if (sp0.getBoolean("askedBatt", false)) return;
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
            if (pm.isIgnoringBatteryOptimizations(getPackageName())) return;
            sp0.edit().putBoolean("askedBatt", true).apply();
            Intent i = new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            i.setData(android.net.Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Throwable t) { }
    }

    @Override protected void onResume() {
        super.onResume();
        try {
            getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            android.view.inputmethod.InputMethodManager imm =
                (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            View f = getCurrentFocus();
            if (f != null) imm.hideSoftInputFromWindow(f.getWindowToken(), 0);
        } catch (Throwable t) { }
        h.post(poll);
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        for (int i = 0; i < res.length; i++) {
            if (res[i] != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                String n = perms[i].substring(perms[i].lastIndexOf('.') + 1);
                Toast.makeText(this, "未授权：" + n + "（Wi-Fi 绑定/通知可能失效）", Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override protected void onPause() {
        super.onPause();
        h.removeCallbacks(poll);
        try { saveSettings(); } catch (Throwable t) { }
    }
}
