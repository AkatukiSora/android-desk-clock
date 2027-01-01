package local.deskclock;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.admin.DevicePolicyManager;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONException;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class CalendarSyncPanel {
    static final int BATTERY_REQUEST = 621;
    private static final String LOG = "DeskClockCalendar";
    private static final String[] PERMISSIONS = {
            Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR
    };

    private final Activity activity;
    private final InternetState internet;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final BroadcastReceiver packagesChanged = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            Uri data = intent.getData();
            if (data != null && IcsRelease.PACKAGE.equals(data.getSchemeSpecificPart())) {
                refresh();
                if (!Intent.ACTION_PACKAGE_REMOVED.equals(intent.getAction())
                        && pendingSetupVersion != 0 && dialog != null && dialog.isShowing()) {
                    PackageInfo info = IcsRelease.installed(activity, PackageManager.GET_SIGNING_CERTIFICATES);
                    if (info != null && info.getLongVersionCode() == pendingSetupVersion
                            && IcsRelease.isFdroidBuild(info)) {
                        pendingSetupVersion = 0;
                        startSetup();
                    }
                }
            }
        }
    };

    private AlertDialog dialog;
    private TextView status;
    private Button setup;
    private Button subscriptions;
    private long pendingSetupVersion;
    private boolean busy;
    private boolean closed;

    CalendarSyncPanel(Activity activity, InternetState internet) {
        this.activity = activity;
        this.internet = internet;
        IntentFilter changes = new IntentFilter();
        changes.addAction(Intent.ACTION_PACKAGE_ADDED);
        changes.addAction(Intent.ACTION_PACKAGE_REPLACED);
        changes.addAction(Intent.ACTION_PACKAGE_REMOVED);
        changes.addDataScheme("package");
        activity.registerReceiver(packagesChanged, changes);
    }

    void close() {
        closed = true;
        activity.unregisterReceiver(packagesChanged);
        worker.shutdownNow();
    }

    void show() {
        LinearLayout controls = DeskStyle.column(activity);
        int inset = DeskStyle.dp(activity, 20);
        controls.setPaddingRelative(inset, DeskStyle.dp(activity, 4), inset, inset);
        TextView description = DeskStyle.text(controls, 15, DeskStyle.TEXT);
        description.setText("ICSx⁵で非公開iCal URLを購読すると、Androidのカレンダーに同期されます。"
                + "複数のURLを登録できます。URLはICSx⁵に入力してください。");
        status = DeskStyle.text(controls, 14, DeskStyle.MUTED);
        status.setPaddingRelative(0, DeskStyle.dp(activity, 12), 0, DeskStyle.dp(activity, 4));
        setup = button(controls, "セットアップ／アップデート", this::setupOrUpdate);
        subscriptions = button(controls, "購読設定を開く", this::openSubscriptions);
        button(controls, "Android側の設定を見る", () ->
                openExternal(new Intent(Settings.ACTION_SYNC_SETTINGS)));
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(controls);
        dialog = new AlertDialog.Builder(activity)
                .setTitle("カレンダー連携 · ICSx⁵")
                .setView(scroll)
                .setPositiveButton("閉じる", null)
                .show();
        dialog.setOnDismissListener(ignored -> pendingSetupVersion = 0);
        refresh();
    }

    void refresh() {
        if (closed || dialog == null || !dialog.isShowing()) {
            return;
        }
        PackageInfo info = IcsRelease.installed(activity, PackageManager.GET_SIGNING_CERTIFICATES);
        boolean installed = info != null;
        setup.setEnabled(!busy);
        subscriptions.setEnabled(installed);
        String heading = installed ? "インストール済み · " + info.versionName : "ICSx⁵未インストール";
        if (installed) {
            boolean fdroid = IcsRelease.isFdroidBuild(info);
            boolean granted = hasCalendarPermissions();
            boolean exempt = isBatteryExempt();
            heading += "\nカレンダー権限: " + (granted ? "許可済み" : "要設定")
                    + "　電池の最適化: " + (exempt ? "対象外" : "対象");
            if (!fdroid) {
                heading += "\n別の配布元でインストールされています。更新には元の配布元を使ってください。";
            }
        }
        status.setText(heading + (busy ? "\nF-Droidと通信中…" : ""));
    }

    private Button button(LinearLayout controls, String label, Runnable action) {
        Button button = DeskStyle.button(activity, label, action);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = DeskStyle.dp(activity, 8);
        controls.addView(button, params);
        return button;
    }

    private void setupOrUpdate() {
        pendingSetupVersion = 0;
        PackageInfo info = IcsRelease.installed(activity, PackageManager.GET_SIGNING_CERTIFICATES);
        boolean installed = info != null;
        if (!ClockAdmin.isOwner(activity) || (installed && !IcsRelease.isFdroidBuild(info))) {
            if (installed) {
                startSetup();
            } else {
                openExternal(new Intent(Intent.ACTION_VIEW, Uri.parse(IcsRelease.LISTING)));
            }
            return;
        }
        if (installed && !internet.isReady()) {
            if (hasCalendarPermissions() && isBatteryExempt()) {
                toast("セットアップ済みです。アップデートの確認にはネット接続が必要です");
            } else {
                startSetup();
            }
            return;
        }
        if (!startRequest()) {
            return;
        }
        worker.execute(() -> {
            try {
                IcsRelease release = IcsRelease.check(activity);
                finish(() -> {
                    if (release == null) {
                        if (hasCalendarPermissions() && isBatteryExempt()) {
                            toast("セットアップ済みです。新しいアップデートはありません");
                        } else {
                            startSetup();
                        }
                        return;
                    }
                    new AlertDialog.Builder(activity).setTitle("ICSx⁵ " + release.versionName)
                            .setMessage(installed ? "新版があります。F-Droidからダウンロードし、署名を確認して更新します。"
                                    : "F-Droidからダウンロードし、署名を確認してインストールします。")
                            .setPositiveButton(installed ? "アップデートする" : "インストールする",
                                    (d, which) -> install(release))
                            .setNegativeButton(installed ? "更新せず設定" : "キャンセル", (d, which) -> {
                                if (installed) {
                                    startSetup();
                                }
                            })
                            .show();
                });
            } catch (IOException | JSONException e) {
                Log.w(LOG, "Could not check F-Droid for ICSx5", e);
                finish(() -> {
                    toast(installed ? "アップデートを確認できませんでした" : "F-Droidの配布情報を取得できませんでした");
                    if (installed && (!hasCalendarPermissions() || !isBatteryExempt())) {
                        startSetup();
                    }
                });
            }
        });
    }

    private void install(IcsRelease release) {
        if (!startRequest()) {
            return;
        }
        pendingSetupVersion = release.versionCode;
        worker.execute(() -> {
            try {
                release.install(activity);
                finish(() -> toast("Androidにインストールを要求しました"));
            } catch (IOException | SecurityException | IllegalStateException | IllegalArgumentException e) {
                Log.w(LOG, "Could not install ICSx5", e);
                finish(() -> {
                    pendingSetupVersion = 0;
                    toast("ICSx⁵をインストールできませんでした");
                });
            }
        });
    }

    private boolean startRequest() {
        if (busy) {
            return false;
        }
        if (!internet.isReady()) {
            toast("インターネットに接続してから確認してください");
            return false;
        }
        busy = true;
        refresh();
        return true;
    }

    private void finish(Runnable result) {
        activity.runOnUiThread(() -> {
            busy = false;
            refresh();
            if (!closed && dialog != null && dialog.isShowing() && !activity.isFinishing()) {
                result.run();
            }
        });
    }

    private boolean hasCalendarPermissions() {
        for (String permission : PERMISSIONS) {
            if (activity.getPackageManager().checkPermission(permission, IcsRelease.PACKAGE)
                    != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
    }

    private void startSetup() {
        if (hasCalendarPermissions()) {
            requestBatteryExemption();
            return;
        }
        PackageInfo info = IcsRelease.installed(activity, PackageManager.GET_SIGNING_CERTIFICATES);
        if (info == null) {
            refresh();
            return;
        }
        if (!ClockAdmin.isOwner(activity) || !IcsRelease.isFdroidBuild(info)) {
            promptForPermissionInIcs();
            return;
        }
        new AlertDialog.Builder(activity).setTitle("ICSx⁵のセットアップ")
                .setMessage("予定を端末に同期するため、ICSx⁵にカレンダーの読み取りと書き込みを許可します。"
                        + "電池の最適化は、必要な場合に続けて確認できます。")
                .setPositiveButton("続ける", (d, which) -> grantPermissions())
                .setNegativeButton("キャンセル", null)
                .show();
    }

    private void grantPermissions() {
        DevicePolicyManager policy = ClockAdmin.manager(activity);
        try {
            for (String permission : PERMISSIONS) {
                if (activity.getPackageManager().checkPermission(permission, IcsRelease.PACKAGE)
                        != PackageManager.PERMISSION_GRANTED) {
                    policy.setPermissionGrantState(ClockAdmin.component(activity), IcsRelease.PACKAGE,
                            permission, DevicePolicyManager.PERMISSION_GRANT_STATE_GRANTED);
                }
            }
        } catch (SecurityException | IllegalArgumentException e) {
            Log.w(LOG, "Could not grant ICSx5 calendar permissions", e);
        }
        refresh();
        if (hasCalendarPermissions()) {
            requestBatteryExemption();
        } else {
            promptForPermissionInIcs();
        }
    }

    private void promptForPermissionInIcs() {
        new AlertDialog.Builder(activity).setTitle("ICSx⁵のセットアップ")
                .setMessage("ICSx⁵でカレンダーへのアクセスを許可してから、このセットアップをもう一度開いてください。")
                .setPositiveButton("ICSx⁵を開く", (d, which) -> openSubscriptions())
                .setNegativeButton("閉じる", null)
                .show();
    }

    private boolean isBatteryExempt() {
        return activity.getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(IcsRelease.PACKAGE);
    }

    private void requestBatteryExemption() {
        if (isBatteryExempt()) {
            toast("ICSx⁵のセットアップは完了しています");
            return;
        }
        if (locked()) {
            return;
        }
        Intent prompt = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                Uri.fromParts("package", IcsRelease.PACKAGE, null));
        try {
            activity.startActivityForResult(prompt, BATTERY_REQUEST);
        } catch (ActivityNotFoundException | SecurityException e) {
            Log.w(LOG, "Could not show the ICSx5 battery exemption prompt", e);
            toast("この端末では電池の最適化を変更できません。カレンダーはそのまま使えます");
        }
    }

    void onBatteryResult() {
        refresh();
        toast(isBatteryExempt() ? "ICSx⁵のセットアップが完了しました"
                : "電池の最適化は変更されていません。カレンダーはそのまま使えます");
    }

    private void openSubscriptions() {
        Intent launch = activity.getPackageManager().getLaunchIntentForPackage(IcsRelease.PACKAGE);
        if (launch != null) {
            openExternal(launch);
        } else {
            toast("ICSx⁵の設定画面を開けませんでした");
            refresh();
        }
    }

    private void openExternal(Intent intent) {
        if (locked()) {
            return;
        }
        try {
            activity.startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            toast("この端末では設定画面を開けません");
        }
    }

    private boolean locked() {
        boolean locked = activity.getSystemService(ActivityManager.class).getLockTaskModeState()
                != ActivityManager.LOCK_TASK_MODE_NONE;
        if (locked) {
            toast("設定の「端末管理」で画面固定を解除してください");
        }
        return locked;
    }

    private void toast(String text) {
        Toast.makeText(activity, text, Toast.LENGTH_LONG).show();
    }
}
