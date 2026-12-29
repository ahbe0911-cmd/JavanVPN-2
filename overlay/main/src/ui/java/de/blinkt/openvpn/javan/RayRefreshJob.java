// SPDX-License-Identifier: GPL-2.0-only
package de.blinkt.openvpn.javan;

import android.app.job.*;
import android.content.*;
import android.os.*;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Runs in the UI process; all storage/network work is delegated to the serialized Xray provider. */
public final class RayRefreshJob extends JobService {
    private static final int PERIODIC = 0x4a5601;
    private static final int OPEN = 0x4a5602;
    private static final String PREFS = "ray_subscription";
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Set<JobParameters> running = new HashSet<>();
    private final Handler main = new Handler(Looper.getMainLooper());

    static int hours(Context c) {
        int value = c.getSharedPreferences(PREFS, MODE_PRIVATE).getInt("hours", 6);
        return RaySubscription.validHours(value) ? value : 6;
    }
    static void setHours(Context c, int hours) {
        if (!RaySubscription.validHours(hours)) throw new IllegalArgumentException();
        c.getSharedPreferences(PREFS, MODE_PRIVATE).edit().putInt("hours", hours).apply();
        schedule(c, true);
    }

    static void schedule(Context c, boolean opening) {
        JobScheduler scheduler = c.getSystemService(JobScheduler.class);
        if (scheduler == null) return;
        int hours = hours(c);
        if (hours == 0) {
            scheduler.cancel(PERIODIC);
            scheduler.cancel(OPEN);
            return;
        }
        ComponentName service = new ComponentName(c, RayRefreshJob.class);
        long interval = hours * RaySubscription.HOUR;
        JobInfo existing = scheduler.getPendingJob(PERIODIC);
        if (existing == null || existing.getIntervalMillis() != interval) {
            scheduler.schedule(new JobInfo.Builder(PERIODIC, service)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(interval).setPersisted(true).build());
        }
        if (opening && scheduler.getPendingJob(OPEN) == null)
            scheduler.schedule(new JobInfo.Builder(OPEN, service)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build());
    }

    @Override public boolean onStartJob(JobParameters params) {
        synchronized (running) { running.add(params); }
        worker.execute(() -> {
            try {
                synchronized (running) { if (!running.contains(params)) return; }
                int hours = hours(this);
                if (hours != 0) {
                    Bundle args = new Bundle();
                    args.putInt("hours", hours);
                    args.putBoolean("opening", params.getJobId() == OPEN);
                    getContentResolver().call(RayProvider.uri(this), "refresh", null, args);
                }
            } catch (RuntimeException ignored) {
                // Never log subscription URLs or credentials; retry at the next scheduled interval.
            } finally {
                main.post(() -> {
                    synchronized (running) {
                        if (running.remove(params)) jobFinished(params, false);
                    }
                });
            }
        });
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) {
        synchronized (running) { running.remove(params); }
        return hours(this) != 0;
    }

    @Override public void onDestroy() {
        synchronized (running) { running.clear(); }
        worker.shutdownNow();
        super.onDestroy();
    }
}
