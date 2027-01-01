package local.deskclock;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;

final class BuildVersion {
    private static final String RELEASE_PACKAGE = "dev.sora_lab.deskclock";

    static boolean isRelease(Context context) {
        return RELEASE_PACKAGE.equals(context.getPackageName());
    }

    static String name(Context context) {
        try {
            String version = context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName;
            return version.startsWith("pr.") ? version : "v" + version;
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    static void showPreviewNotice(Activity activity) {
        String packageName = activity.getPackageName();
        String prefix = RELEASE_PACKAGE + ".pr";
        if (!packageName.startsWith(prefix)) {
            return;
        }
        String number = packageName.substring(prefix.length());
        SharedPreferences preferences = ClockSchedule.preferences(activity);
        if (number.equals(preferences.getString("hidden_preview_pr", ""))) {
            return;
        }
        new AlertDialog.Builder(activity)
                .setTitle("PRプレビュー版 · PR #" + number)
                .setMessage("動作確認用のビルドです。\n\nバージョン: " + name(activity))
                .setNegativeButton("次から表示しない", (dialog, which) ->
                        preferences.edit().putString("hidden_preview_pr", number).apply())
                .setPositiveButton("続ける", null)
                .show();
    }
}
