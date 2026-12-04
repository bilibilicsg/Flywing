package com.dsh.esurfing;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 检查更新 → 询问 → 下载 → 拉起安装器；失败引导去 GitHub */
public class UpdateChecker {
    static final String API = "https://api.github.com/repos/bilibilicsg/Flywing/releases/latest";
    static final String PAGE = "https://github.com/bilibilicsg/Flywing/releases/latest";

    private static final Handler UI = new Handler(Looper.getMainLooper());

    /** 静默检查：有新版本才弹窗，失败不打扰用户 */
    public static void checkSilently(final Activity act) {
        new Thread(new Runnable() {
            public void run() {
                final String tag;
                final String url;
                try {
                    Info i = fetch();
                    tag = i.tag;
                    url = i.url;
                } catch (Throwable t) {
                    return;
                }
                final int cmp = compare(tag, versionName(act));
                if (cmp > 0) {
                    UI.post(new Runnable() {
                        public void run() { ask(act, tag, url); }
                    });
                }
            }
        }).start();
    }

    /** 手动检查：无论有没有更新都给反馈 */
    public static void checkManually(final Activity act) {
        Toast.makeText(act, "正在检查更新…", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            public void run() {
                final String tag;
                final String url;
                try {
                    Info i = fetch();
                    tag = i.tag;
                    url = i.url;
                } catch (Throwable t) {
                    UI.post(new Runnable() {
                        public void run() { fail(act, "检查失败：无法连接到 GitHub"); }
                    });
                    return;
                }
                final int cmp = compare(tag, versionName(act));
                UI.post(new Runnable() {
                    public void run() {
                        if (cmp > 0) ask(act, tag, url);
                        else Toast.makeText(act, "已是最新版本（v" + versionName(act) + "）", Toast.LENGTH_LONG).show();
                    }
                });
            }
        }).start();
    }

    private static final class Info { String tag; String url; }

    private static Info fetch() throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(API).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        c.setRequestProperty("Accept", "application/vnd.github+json");
        c.setRequestProperty("User-Agent", "Flywing-Updater");
        try {
            if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
            StringBuilder sb = new StringBuilder();
            InputStream in = c.getInputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) sb.append(new String(b, 0, n, "UTF-8"));
            in.close();
            String json = sb.toString();
            Info i = new Info();
            Matcher tm = Pattern.compile("\"tag_name\"\\s*:\\s*\"([^\"]+)\"").matcher(json);
            if (!tm.find()) throw new Exception("no tag");
            i.tag = tm.group(1);
            Matcher um = Pattern.compile("\"browser_download_url\"\\s*:\\s*\"([^\"]+\\.apk)\"").matcher(json);
            i.url = um.find() ? um.group(1) : null;
            return i;
        } finally {
            c.disconnect();
        }
    }

    private static String versionName(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; }
        catch (Throwable t) { return "0"; }
    }

    /** 版本比较：远端 > 本地返回正数 */
    static int compare(String remote, String local) {
        int[] a = nums(remote), b = nums(local);
        for (int k = 0; k < Math.max(a.length, b.length); k++) {
            int x = k < a.length ? a[k] : 0;
            int y = k < b.length ? b[k] : 0;
            if (x != y) return x > y ? 1 : -1;
        }
        return 0;
    }

    private static int[] nums(String v) {
        String s = v.replaceAll("[^0-9.]", "");
        if (s.length() == 0) return new int[0];
        String[] parts = s.split("\\.");
        int[] out = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try { out[i] = Integer.parseInt(parts[i]); } catch (Throwable t) { out[i] = 0; }
        }
        return out;
    }

    private static void ask(final Activity act, final String tag, final String url) {
        if (act.isFinishing()) return;
        new AlertDialog.Builder(act)
            .setTitle("发现新版本 " + tag)
            .setMessage("当前版本 v" + versionName(act) + "，是否现在更新？\n\n"
                    + "下载完成后会直接弹出安装程序。")
            .setPositiveButton("立即更新", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { download(act, tag, url); }
            })
            .setNegativeButton("稍后", null)
            .show();
    }

    private static void download(final Activity act, final String tag, final String url) {
        if (url == null) { fail(act, "该版本没有可下载的 APK"); return; }
        final File out = new File(act.getFilesDir(), "update-" + tag.replaceAll("[^0-9A-Za-z._-]", "_") + ".apk");
        if (out.exists()) out.delete();

        final ProgressBar bar = new ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        final TextView txt = new TextView(act);
        txt.setTextSize(12);
        txt.setText("0%");
        final android.widget.LinearLayout box = new android.widget.LinearLayout(act);
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        int pad = (int) (20 * act.getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, 0);
        box.addView(txt);
        box.addView(bar);

        final boolean[] canceled = {false};
        final AlertDialog dlg = new AlertDialog.Builder(act)
            .setTitle("正在下载 " + tag)
            .setView(box)
            .setNegativeButton("取消", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) { canceled[0] = true; }
            })
            .setCancelable(false)
            .show();

        new Thread(new Runnable() {
            public void run() {
                HttpURLConnection c = null;
                FileOutputStream fos = null;
                try {
                    c = (HttpURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(30000);
                    c.setRequestProperty("User-Agent", "Flywing-Updater");
                    c.setInstanceFollowRedirects(true);
                    int code = c.getResponseCode();
                    if (code != 200) throw new Exception("HTTP " + code);
                    final int total = c.getContentLength();
                    InputStream in = c.getInputStream();
                    fos = new FileOutputStream(out);
                    byte[] buf = new byte[16384];
                    int n;
                    long got = 0;
                    int lastPct = -1;
                    while ((n = in.read(buf)) > 0) {
                        if (canceled[0]) throw new Exception("用户取消");
                        fos.write(buf, 0, n);
                        got += n;
                        if (total > 0) {
                            final int pct = (int) (got * 100 / total);
                            if (pct != lastPct) {
                                lastPct = pct;
                                final long gotNow = got;
                                UI.post(new Runnable() {
                                    public void run() {
                                        bar.setProgress(pct);
                                        txt.setText(pct + "%  (" + human(gotNow) + " / " + human(total) + ")");
                                    }
                                });
                            }
                        }
                    }
                    fos.flush();
                    fos.close();
                    fos = null;
                    if (total > 0 && got < total) throw new Exception("下载不完整");
                    UI.post(new Runnable() {
                        public void run() {
                            dlg.dismiss();
                            install(act, out);
                        }
                    });
                } catch (final Throwable t) {
                    try { if (fos != null) fos.close(); } catch (Throwable e) { }
                    if (out.exists()) out.delete();
                    UI.post(new Runnable() {
                        public void run() {
                            dlg.dismiss();
                            fail(act, "下载失败：" + t.getMessage());
                        }
                    });
                } finally {
                    if (c != null) c.disconnect();
                }
            }
        }).start();
    }

    private static String human(long b) {
        if (b < 1024) return b + " B";
        if (b < 1048576) return String.format(java.util.Locale.US, "%.0f KB", b / 1024.0);
        return String.format(java.util.Locale.US, "%.1f MB", b / 1048576.0);
    }

    private static void install(Activity act, File apk) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(ApkProvider.uriFor(apk), "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            act.startActivity(i);
        } catch (Throwable t) {
            fail(act, "无法拉起安装程序：" + t.getMessage());
        }
    }

    private static void fail(final Activity act, String msg) {
        if (act.isFinishing()) return;
        new AlertDialog.Builder(act)
            .setTitle("更新失败")
            .setMessage(msg + "\n\n可以到 GitHub Releases 手动下载安装包。")
            .setPositiveButton("打开 GitHub", new DialogInterface.OnClickListener() {
                public void onClick(DialogInterface d, int w) {
                    try {
                        act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(PAGE)));
                    } catch (Throwable t) { }
                }
            })
            .setNegativeButton("关闭", null)
            .show();
    }
}
