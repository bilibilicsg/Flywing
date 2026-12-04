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
    // 配色：浅色在 res/values/colors.xml，深色在 res/values-night/colors.xml，
    // 系统按 Configuration.uiMode 自动选同名资源，界面代码统一用 getColor 读取，不写死颜色。
    private int BG, CARD, PRIMARY, GREEN_DARK, GREEN_BG, TEXT, SUB, DANGER, SOFT,
            LOG_TEXT, BAD_BG, BAD_TEXT, STATUS_BAR, NAV_BAR;
    private boolean dark;

    private TextView acctChip;
    private TextView status, logView, pill, stats, wifiLine;
    private TextView permLocBtn, permNotiBtn, permBattBtn, acctRowBtn, onbTitle;
    private LinearLayout onbBody;
    private boolean onbExpanded = false;
    private Button go, bottomBtn;
    private ScrollView logScroll;
    private boolean followTail = true;

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable poll = new Runnable() {
        public void run() { refresh(); h.postDelayed(this, 700); }
    };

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
        GREEN_BG = getColor(R.color.green_bg);
        DANGER = getColor(R.color.danger);
        BAD_BG = getColor(R.color.bad_bg);
        BAD_TEXT = getColor(R.color.bad_text);
        LOG_TEXT = getColor(R.color.log_text);
        STATUS_BAR = getColor(R.color.status_bar);
        NAV_BAR = getColor(R.color.nav_bar);
    }

    /** 深色下对话框也跟着系统走；浅色保持原来的浅色对话框，避免观感变化。 */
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

        // 跟随系统深浅色：uiMode 只用来决定状态栏图标深浅；配色由 values / values-night 自动切换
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

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setBackgroundColor(CARD);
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
        stats.setLineSpacing(dp(5), 1f);
        stats.setPadding(0, dp(10), 0, 0);
        stats.setText("↓ 0 B/s    ↑ 0 B/s    延迟 -- ms\n本次累计 ↓0 B  ↑0 B    掉线 0 次");
        sc.addView(stats);

        wifiLine = new TextView(this);
        wifiLine.setTextSize(12);
        wifiLine.setTextColor(GREEN_DARK);
        wifiLine.setPadding(0, dp(8), 0, 0);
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
                dialog()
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

        // ---------- 设置入口 ----------
        LinearLayout entryCard = card(body);
        LinearLayout entryRow = new LinearLayout(this);
        entryRow.setOrientation(LinearLayout.HORIZONTAL);
        entryRow.setGravity(Gravity.CENTER_VERTICAL);
        entryRow.setPadding(0, dp(2), 0, dp(2));
        TextView entryTitle = new TextView(this);
        entryTitle.setText("设置");
        entryTitle.setTextSize(15);
        entryTitle.setTypeface(Typeface.DEFAULT_BOLD);
        entryTitle.setTextColor(TEXT);
        entryRow.addView(entryTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView entryArrow = new TextView(this);
        entryArrow.setText("›");
        entryArrow.setTextSize(16);
        entryArrow.setTextColor(SUB);
        entryRow.addView(entryArrow);
        entryRow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(MainActivity.this, SettingsActivity.class));
            }
        });
        entryCard.addView(entryRow);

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
        logView.setTextColor(LOG_TEXT);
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
        if (!p.getBoolean("permIntro", false)) {
            p.edit().putBoolean("permIntro", true).apply();
            dialog()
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

        // 静默检查更新：12 小时内最多查一次；失败由 UpdateChecker 内部吞掉，不打扰用户
        long lastUpdateCheck = p.getLong("lastUpdateCheck", 0);
        long now = System.currentTimeMillis();
        if (now - lastUpdateCheck > 12L * 60 * 60 * 1000) {
            p.edit().putLong("lastUpdateCheck", now).apply();
            UpdateChecker.checkSilently(this);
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

    private void tint(android.view.View v) {
        try {
            if (v instanceof EditText) {
                EditText e = (EditText) v;
                e.setTextColor(TEXT);
                e.setHintTextColor(SUB);
                e.setBackgroundTintList(android.content.res.ColorStateList.valueOf(PRIMARY));
            } else if (v instanceof CheckBox) {
                ((CheckBox) v).setButtonTintList(android.content.res.ColorStateList.valueOf(PRIMARY));
            }
        } catch (Throwable t) { }
    }

    /** 对话框里的下拉项：跟随深浅色手动上色，避免系统浅色主题把字色固定成深色。 */
    private View styleSpinnerItem(View v) {
        if (v instanceof TextView) {
            TextView t = (TextView) v;
            t.setTextColor(TEXT);
            t.setBackgroundColor(CARD);
        }
        return v;
    }

    // ---------------- 业务 ----------------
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
        // 下拉项用自定义配色：对话框在深色下是深色底，系统默认浅色字会看不清
        sp2.setAdapter(new android.widget.ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Windows（默认）", "Linux", "Android", "iOS", "macOS"}) {
            @Override public View getView(int position, View convertView, ViewGroup parent) {
                return styleSpinnerItem(super.getView(position, convertView, parent));
            }
            @Override public View getDropDownView(int position, View convertView, ViewGroup parent) {
                return styleSpinnerItem(super.getDropDownView(position, convertView, parent));
            }
        });
        sp2.setPopupBackgroundDrawable(new android.graphics.drawable.ColorDrawable(CARD));
        sp2.setBackgroundTintList(android.content.res.ColorStateList.valueOf(SUB));
        sp2.setSelection(Math.max(0, Math.min(4, p.getInt("chan", 1) - 1)));
        box.addView(sp2);

        dialog()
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
        pg.setColor(ok ? GREEN_BG : bad ? BAD_BG : SOFT);
        pg.setCornerRadius(dp(20));
        pill.setBackground(pg);
        pill.setTextColor(ok ? GREEN_DARK : bad ? BAD_TEXT : SUB);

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

    private String accountLabel() {
        String u = getSharedPreferences("esurf", MODE_PRIVATE).getString("user", "").trim();
        if (u.length() == 0) return "未设置账号 ▾";
        if (u.length() <= 7) return u + " ▾";
        return u.substring(0, 3) + "****" + u.substring(u.length() - 3) + " ▾";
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
    }
}
