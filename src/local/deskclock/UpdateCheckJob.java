package local.deskclock;

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONException;
import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.time.DateTimeException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

public final class UpdateCheckJob extends JobService {
    private static final int DAILY = 401;
    private static final int FIRST = 402;
    private static final long DAY = TimeUnit.DAYS.toMillis(1);
    private static final String LOG = "DeskClockUpdate";
    private final Map<Integer, Thread> workers = new HashMap<>();
    private final Handler main = new Handler(Looper.getMainLooper());

    static void cancel(Context context) {
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        scheduler.cancel(DAILY);
        scheduler.cancel(FIRST);
    }

    static void schedule(Context context) {
        if (ClockDeviceSetup.isRetiring(context)) {
            return;
        }
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler.getPendingJob(DAILY) == null) {
            enqueue(scheduler, request(context, DAILY).setPeriodic(DAY, TimeUnit.HOURS.toMillis(2)).build());
        }
        SharedPreferences results = UpdateCatalog.preferences(context);
        boolean unchecked = results.getLong("app_checked", 0) == 0
                || (UpdateCatalog.supportsRom() && results.getLong("rom_checked", 0) == 0);
        if (unchecked && scheduler.getPendingJob(FIRST) == null) {
            enqueue(scheduler, request(context, FIRST).setMinimumLatency(5_000).build());
        }
    }

    private static JobInfo.Builder request(Context context, int id) {
        return new JobInfo.Builder(id, new ComponentName(context, UpdateCheckJob.class))
                .setPersisted(true)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setBackoffCriteria(TimeUnit.MINUTES.toMillis(id == FIRST ? 2 : 60),
                        JobInfo.BACKOFF_POLICY_EXPONENTIAL);
    }

    private static void enqueue(JobScheduler scheduler, JobInfo job) {
        if (scheduler.schedule(job) != JobScheduler.RESULT_SUCCESS) {
            Log.w(LOG, "Could not schedule update check " + job.getId());
        }
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        if (ClockDeviceSetup.isRetiring(this)) {
            return false;
        }
        Thread thread = new Thread(() -> {
            Thread running = Thread.currentThread();
            boolean retry = !check();
            main.post(() -> {
                if (workers.get(params.getJobId()) == running) {
                    workers.remove(params.getJobId());
                    jobFinished(params, retry);
                }
            });
        }, "DeskClock-update-check");
        workers.put(params.getJobId(), thread);
        thread.start();
        return true;
    }

    private boolean check() {
        ConnectivityManager connectivity = getSystemService(ConnectivityManager.class);
        Network network = connectivity.getActiveNetwork();
        if (network == null || !InternetState.isInternet(connectivity.getNetworkCapabilities(network))) {
            return false;
        }
        SharedPreferences results = UpdateCatalog.preferences(this);
        long now = System.currentTimeMillis();
        boolean success = true;
        if (due(now, results.getLong("app_checked", 0))) {
            try {
                UpdateCatalog.checkApp(this);
            } catch (IOException | JSONException | PackageManager.NameNotFoundException e) {
                Log.w(LOG, "Automatic app check failed", e);
                success = false;
            }
        }
        if (Thread.currentThread().isInterrupted()) {
            return false;
        }
        if (UpdateCatalog.supportsRom() && due(now, results.getLong("rom_checked", 0))) {
            try {
                UpdateCatalog.checkRom(this);
            } catch (IOException | XmlPullParserException | DateTimeException | IllegalArgumentException e) {
                Log.w(LOG, "Automatic ROM check failed", e);
                success = false;
            }
        }
        return success;
    }

    private static boolean due(long now, long checked) {
        // Allow the periodic job's execution window without doing two near-identical checks.
        return checked == 0 || now < checked || now - checked >= TimeUnit.HOURS.toMillis(20);
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        Thread thread = workers.remove(params.getJobId());
        if (thread != null) {
            thread.interrupt();
        }
        return true;
    }
}
