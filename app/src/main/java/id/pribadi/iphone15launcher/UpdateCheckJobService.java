package id.pribadi.iphone15launcher;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;

/**
 * Lightweight periodic background job (every 6 hours) to check GitHub Releases
 * for newer APKs, download them silently when allowed, and prepare installation.
 * Uses zero foreground services and zero persistent notifications.
 */
public class UpdateCheckJobService extends JobService {

    private static final int JOB_ID = 15021;
    private static final long INTERVAL_MS = 6L * 60L * 60L * 1000L; // 6 hours

    static void schedule(Context ctx) {
        if (ctx == null) return;
        try {
            JobScheduler scheduler = (JobScheduler) ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (scheduler == null) return;

            int netType = GitHubAutoUpdater.isWifiOnly(ctx)
                    ? JobInfo.NETWORK_TYPE_UNMETERED
                    : JobInfo.NETWORK_TYPE_ANY;

            JobInfo info = new JobInfo.Builder(
                    JOB_ID, new ComponentName(ctx.getApplicationContext(), UpdateCheckJobService.class))
                    .setRequiredNetworkType(netType)
                    .setPeriodic(INTERVAL_MS)
                    .setPersisted(false)
                    .build();
            scheduler.schedule(info);
        } catch (Exception ignored) {
        }
    }

    static void cancel(Context ctx) {
        if (ctx == null) return;
        try {
            JobScheduler scheduler = (JobScheduler) ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (scheduler != null) {
                scheduler.cancel(JOB_ID);
            }
        } catch (Exception ignored) {
        }
    }

    @Override
    public boolean onStartJob(final JobParameters params) {
        if (!GitHubAutoUpdater.isAutoUpdateEnabled(this)) {
            return false;
        }
        GitHubAutoUpdater.checkAndUpdate(
                this,
                false,
                true,
                false,
                new GitHubAutoUpdater.JobDoneCallback() {
                    @Override
                    public void onDone() {
                        try {
                            jobFinished(params, false);
                        } catch (Exception ignored) {
                        }
                    }
                });
        return true; // Async work continues on GitHubAutoUpdater executor
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true; // Reschedule cleanly if system interrupts during network wait
    }
}
