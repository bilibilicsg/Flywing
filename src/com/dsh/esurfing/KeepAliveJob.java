package com.dsh.esurfing;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

public class KeepAliveJob extends JobService {
    @Override public boolean onStartJob(JobParameters p) {
        try {
            SharedPreferences sp = getSharedPreferences("esurf", MODE_PRIVATE);
            if (sp.getBoolean("shouldRun", false)
                    && sp.getString("user", "").length() > 0
                    && !EsurfService.alive()) {
                EsurfService.log("[兜底] 定时检查发现服务未运行，重新拉起");
                EsurfService.launch(this);
            }
        } catch (Throwable t) {
            EsurfService.log("[兜底] 检查失败: " + t);
        }
        return false;
    }

    @Override public boolean onStopJob(JobParameters p) { return true; }

    public static void schedule(Context c) {
        try {
            if (Build.VERSION.SDK_INT < 21) return;
            android.app.job.JobScheduler js =
                (android.app.job.JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            android.app.job.JobInfo job = new android.app.job.JobInfo.Builder(1001,
                    new android.content.ComponentName(c, KeepAliveJob.class))
                .setPeriodic(15 * 60 * 1000L)
                .setPersisted(true)
                .build();
            js.schedule(job);
        } catch (Throwable t) {
            EsurfService.log("[兜底] 任务调度失败: " + t);
        }
    }
}
