package local.deskclock;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import java.time.LocalTime;
import java.time.ZonedDateTime;

public final class ClockSchedule extends BroadcastReceiver {
    static final String NIGHT = "night_enabled";
    static final String BEDTIME = "bedtime";
    static final String WAKE_TIME = "wake_time";
    private static final String SLEEP = "local.deskclock.SLEEP";
    private static final String WAKE = "local.deskclock.WAKE";
    private static final String TEST_WAKE = "local.deskclock.TEST_WAKE";

    static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("clock", Context.MODE_PRIVATE);
    }

    static int minute(Context context, String key) {
        return preferences(context).getInt(key, BEDTIME.equals(key) ? 23 * 60 : 7 * 60);
    }

    private static PendingIntent operation(Context context, String action) {
        Intent intent = new Intent(context, ClockSchedule.class).setAction(action);
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE);
    }

    static void update(Context context) {
        AlarmManager alarms = context.getSystemService(AlarmManager.class);
        int sleep = minute(context, BEDTIME);
        int wake = minute(context, WAKE_TIME);
        if (ClockDeviceSetup.isRetiring(context) || !ClockAdmin.isOwner(context)
                || !preferences(context).getBoolean(NIGHT, false) || sleep == wake) {
            alarms.cancel(operation(context, SLEEP));
            alarms.cancel(operation(context, WAKE));
            return;
        }

        ZonedDateTime now = ZonedDateTime.now();
        alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next(now, sleep),
                operation(context, SLEEP));
        alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next(now, wake),
                operation(context, WAKE));
    }

    private static long next(ZonedDateTime now, int minute) {
        LocalTime time = LocalTime.of(minute / 60, minute % 60);
        ZonedDateTime next = now.toLocalDate().atTime(time).atZone(now.getZone());
        if (!next.isAfter(now)) {
            next = now.toLocalDate().plusDays(1).atTime(time).atZone(now.getZone());
        }
        return next.toInstant().toEpochMilli();
    }

    static void scheduleTestWake(Context context) {
        context.getSystemService(AlarmManager.class).setExactAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 45_000,
                operation(context, TEST_WAKE));
    }

    static void cancelTestWake(Context context) {
        context.getSystemService(AlarmManager.class).cancel(operation(context, TEST_WAKE));
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        String action = intent.getAction();
        update(context);
        if (ClockDeviceSetup.isRetiring(context)) {
            return;
        }
        if (TEST_WAKE.equals(action)) {
            showClock(context);
            return;
        }
        if (!ClockAdmin.isOwner(context) || !preferences(context).getBoolean(NIGHT, false)
                || minute(context, BEDTIME) == minute(context, WAKE_TIME)) {
            return;
        }

        if (SLEEP.equals(action)) {
            Log.i("DeskClock", "Scheduled display sleep");
            ClockAdmin.manager(context).lockNow();
        } else if (WAKE.equals(action)) {
            showClock(context);
        }
    }

    @SuppressWarnings("deprecation") // Android 9 did not turn on the screen for the existing Home task.
    private static void showClock(Context context) {
        Log.i("DeskClock", "Scheduled display wake");
        PowerManager power = context.getSystemService(PowerManager.class);
        PowerManager.WakeLock screen = power.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "DeskClock:scheduledWake");
        screen.acquire(5_000);
        Intent intent = new Intent(context, ClockActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
    }
}
