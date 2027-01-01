package local.deskclock;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.KeyguardManager;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.provider.Settings;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class ClockDeviceSetup {
    private static final String HOME_CONFIGURED = "device_home_configured";
    private static final String PREVIOUS_STAY_AWAKE = "device_previous_stay_awake";
    private static final String REVIEW_STAY_AWAKE = "device_review_stay_awake";
    private static final String UNINSTALL_ON_RETIREMENT = "device_retirement_uninstall";
    private static final String RETIREMENT_PREPARED = "device_retirement_prepared";
    private static final String REVIEW_SCREEN_LOCK = "device_retirement_review_screen_lock";
    private static final String STAY_AWAKE = Settings.Global.STAY_ON_WHILE_PLUGGED_IN;

    private ClockDeviceSetup() {
    }

    static boolean isHome(Activity activity) {
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo handler = activity.getPackageManager().resolveActivity(home, 0);
        return handler != null && handler.activityInfo != null
                && activity.getPackageName().equals(handler.activityInfo.packageName);
    }

    static boolean hasHomeSetup(Activity activity) {
        return preferences(activity).getBoolean(HOME_CONFIGURED, false) || isHome(activity);
    }

    static boolean isRetiring(Context context) {
        return preferences(context).contains(UNINSTALL_ON_RETIREMENT);
    }

    static boolean needsPowerReview(Context context) {
        return preferences(context).getBoolean(REVIEW_STAY_AWAKE, false)
                && "0".equals(readStayAwake(context));
    }

    static boolean setAsHome(Activity activity) {
        DevicePolicyManager policy = ClockAdmin.manager(activity);
        ComponentName admin = ClockAdmin.component(activity);
        SharedPreferences prefs = preferences(activity);
        if (!prefs.getBoolean(HOME_CONFIGURED, false)) {
            SharedPreferences.Editor saved = prefs.edit().putBoolean(HOME_CONFIGURED, true);
            String previous = readStayAwake(activity);
            // An existing clock home on v2.0.0 may already have overwritten this setting.
            if (previous != null && (!"0".equals(previous)
                    || (!isHome(activity) && !needsPowerReview(activity)))) {
                saved.putString(PREVIOUS_STAY_AWAKE, previous);
            }
            save(saved);
        }
        IntentFilter filter = new IntentFilter(Intent.ACTION_MAIN);
        filter.addCategory(Intent.CATEGORY_HOME);
        filter.addCategory(Intent.CATEGORY_DEFAULT);
        policy.addPersistentPreferredActivity(admin, filter, activity.getComponentName());
        policy.setGlobalSetting(admin, STAY_AWAKE, "0");
        return policy.setKeyguardDisabled(admin, true);
    }

    static void releaseHome(Activity activity) {
        DevicePolicyManager policy = ClockAdmin.manager(activity);
        ComponentName admin = ClockAdmin.component(activity);
        SharedPreferences prefs = preferences(activity);
        if (hasHomeSetup(activity)) {
            String previous = prefs.getString(PREVIOUS_STAY_AWAKE, null);
            boolean clocksSettingIsStillApplied = "0".equals(readStayAwake(activity));
            save(prefs.edit().putBoolean(REVIEW_STAY_AWAKE, clocksSettingIsStillApplied && previous == null));
            if (clocksSettingIsStillApplied && previous != null) {
                policy.setGlobalSetting(admin, STAY_AWAKE, previous);
            }
            policy.setKeyguardDisabled(admin, false);
            policy.clearPackagePersistentPreferredActivities(admin, activity.getPackageName());
            save(prefs.edit().remove(HOME_CONFIGURED).remove(PREVIOUS_STAY_AWAKE));
        }
    }

    static void startKiosk(Activity activity) {
        DevicePolicyManager policy = ClockAdmin.manager(activity);
        ComponentName admin = ClockAdmin.component(activity);
        List<String> packages = new ArrayList<>(Arrays.asList(policy.getLockTaskPackages(admin)));
        if (!packages.contains(activity.getPackageName())) {
            packages.add(activity.getPackageName());
            policy.setLockTaskPackages(admin, packages.toArray(new String[0]));
        }
        activity.startLockTask();
    }

    static boolean needsScreenLockReview(Context context) {
        return preferences(context).getBoolean(REVIEW_SCREEN_LOCK, false)
                && !context.getSystemService(KeyguardManager.class).isDeviceSecure();
    }

    static void acknowledgeScreenLock(Context context) {
        save(preferences(context).edit().remove(REVIEW_SCREEN_LOCK));
    }

    static void acknowledgePowerSetting(Context context) {
        save(preferences(context).edit().remove(REVIEW_STAY_AWAKE));
    }

    static boolean wantsUninstall(Context context) {
        return preferences(context).getBoolean(UNINSTALL_ON_RETIREMENT, false);
    }

    static boolean isRetirementPrepared(Context context) {
        return preferences(context).getBoolean(RETIREMENT_PREPARED, false);
    }

    static void chooseRetirement(Activity activity, boolean uninstall) {
        save(preferences(activity).edit().putBoolean(UNINSTALL_ON_RETIREMENT, uninstall));
    }

    static void prepareRetirement(Activity activity) {
        activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ClockSchedule.update(activity);
        ClockSchedule.cancelTestWake(activity);
        UpdateCheckJob.cancel(activity);
        if (ClockAdmin.isOwner(activity)) {
            if (activity.getSystemService(ActivityManager.class).getLockTaskModeState()
                    != ActivityManager.LOCK_TASK_MODE_NONE) {
                activity.stopLockTask();
            }
            DevicePolicyManager policy = ClockAdmin.manager(activity);
            ComponentName admin = ClockAdmin.component(activity);
            List<String> packages = new ArrayList<>(Arrays.asList(policy.getLockTaskPackages(admin)));
            if (packages.remove(activity.getPackageName())) {
                policy.setLockTaskPackages(admin, packages.toArray(new String[0]));
            }
            if (hasHomeSetup(activity)) {
                save(preferences(activity).edit().putBoolean(REVIEW_SCREEN_LOCK, true));
            }
            releaseHome(activity);
        }
        save(preferences(activity).edit().putBoolean(RETIREMENT_PREPARED, true));
    }

    static boolean hasAdmin(Activity activity) {
        return ClockAdmin.isOwner(activity)
                || ClockAdmin.manager(activity).isAdminActive(ClockAdmin.component(activity));
    }

    @SuppressWarnings("deprecation")
    static void releaseAdministration(Activity activity) {
        if (!isRetirementPrepared(activity) || isHome(activity)) {
            throw new IllegalStateException("Finish restoring device settings before removing administration");
        }
        DevicePolicyManager policy = ClockAdmin.manager(activity);
        ComponentName admin = ClockAdmin.component(activity);
        if (ClockAdmin.isOwner(activity)) {
            // Some builds can refuse non-wipe removal. Check the state before proceeding.
            policy.clearDeviceOwnerApp(activity.getPackageName());
        } else if (policy.isAdminActive(admin)) {
            policy.removeActiveAdmin(admin);
        }
    }

    static void keepClockApp(Activity activity) {
        save(preferences(activity).edit().remove(RETIREMENT_PREPARED).remove(UNINSTALL_ON_RETIREMENT)
                .remove(REVIEW_SCREEN_LOCK));
    }

    private static SharedPreferences preferences(Context context) {
        return ClockSchedule.preferences(context);
    }

    private static String readStayAwake(Context context) {
        return Settings.Global.getString(context.getContentResolver(), STAY_AWAKE);
    }

    private static void save(SharedPreferences.Editor editor) {
        if (!editor.commit()) {
            throw new IllegalStateException("Could not save device setup");
        }
    }
}
