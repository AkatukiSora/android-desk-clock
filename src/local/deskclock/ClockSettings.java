package local.deskclock;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.provider.Settings;
import android.util.Log;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

final class ClockSettings {
    private static final String BRIGHTNESS = "brightness";
    private final Activity activity;
    private final WeatherPanel weather;
    private final AgendaPanel agenda;
    private final NewsPanel news;
    private final UpdatePanel updates;

    ClockSettings(Activity activity, WeatherPanel weather, AgendaPanel agenda, NewsPanel news, UpdatePanel updates) {
        this.activity = activity;
        this.weather = weather;
        this.agenda = agenda;
        this.news = news;
        this.updates = updates;
    }

    void applyBrightness() {
        applyBrightness(ClockSchedule.preferences(activity).getInt(BRIGHTNESS, 18));
    }

    void show() {
        new AlertDialog.Builder(activity)
                .setTitle("置き時計の設定")
                .setItems(new String[]{"画面・電源", "表示する情報", "端末管理", "更新", "バージョン情報"}, (dialog, which) -> {
                    switch (which) {
                        case 0: showScreen(); break;
                        case 1: showInformation(); break;
                        case 2: showDevice(); break;
                        case 3: updates.show(); break;
                        case 4: new AlertDialog.Builder(activity)
                                .setTitle("バージョン情報")
                                .setMessage(BuildVersion.name(activity) + "\n" + activity.getPackageName())
                                .setPositiveButton("閉じる", null)
                                .show(); break;
                        default: break;
                    }
                })
                .setNegativeButton("閉じる", null)
                .show();
    }

    private void showScreen() {
        boolean retiring = ClockDeviceSetup.isRetiring(activity);
        boolean owner = !retiring && ClockAdmin.isOwner(activity);
        boolean admin = !retiring && ClockAdmin.manager(activity).isAdminActive(ClockAdmin.component(activity));
        LinearLayout controls = DeskStyle.column(activity);
        AlertDialog panel = dialog("画面・電源", controls);
        TextView label = DeskStyle.text(controls, 16, DeskStyle.TEXT);
        label.setText("時計画面の明るさ");
        SeekBar brightness = new SeekBar(activity);
        brightness.setContentDescription("時計画面の明るさ");
        brightness.setMax(95);
        brightness.setProgress(ClockSchedule.preferences(activity).getInt(BRIGHTNESS, 18) - 5);
        brightness.setProgressTintList(ColorStateList.valueOf(DeskStyle.ACCENT));
        brightness.setMinimumHeight(dp(48));
        brightness.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            private boolean dragging;

            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) {
                    applyBrightness(progress + 5);
                    if (!dragging) {
                        saveBrightness(progress + 5);
                    }
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
                dragging = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                dragging = false;
                saveBrightness(bar.getProgress() + 5);
            }
        });
        controls.addView(brightness);
        if (owner) {
            Switch night = new Switch(activity);
            night.setMinHeight(dp(48));
            night.setText("時刻指定で消灯・点灯");
            night.setChecked(ClockSchedule.preferences(activity).getBoolean(ClockSchedule.NIGHT, false));
            night.setOnCheckedChangeListener((button, checked) -> {
                ClockSchedule.preferences(activity).edit().putBoolean(ClockSchedule.NIGHT, checked).apply();
                ClockSchedule.update(activity);
            });
            controls.addView(night);
            addTimeButton(controls, "消灯", ClockSchedule.BEDTIME);
            addTimeButton(controls, "点灯", ClockSchedule.WAKE_TIME);
        }
        add(controls, "今すぐ消灯", admin, () -> sleep(panel, false));
        add(controls, "45秒の消灯テスト", owner, () -> sleep(panel, true));
        panel.show();
    }

    private void showInformation() {
        LinearLayout controls = DeskStyle.column(activity);
        AlertDialog panel = dialog("表示する情報", controls);
        add(controls, "天気の地域を設定", true, () -> {
            panel.dismiss();
            weather.showLocationPicker();
        });
        add(controls, "天気を更新", weather.hasLocation(), () -> {
            panel.dismiss();
            weather.refreshNow();
        });
        add(controls, "カレンダー", true, () -> {
            panel.dismiss();
            agenda.showSettings();
        });
        add(controls, "RSSニュース", true, () -> {
            panel.dismiss();
            news.showSettings();
        });
        panel.show();
    }

    private void showDevice() {
        boolean retiring = ClockDeviceSetup.isRetiring(activity);
        boolean owner = ClockAdmin.isOwner(activity) && !retiring;
        boolean locked = activity.getSystemService(ActivityManager.class).getLockTaskModeState()
                == ActivityManager.LOCK_TASK_MODE_LOCKED;
        LinearLayout controls = DeskStyle.column(activity);
        AlertDialog panel = dialog("端末管理", controls);
        if (owner) {
            add(controls, "時計をホームに設定", true, () -> {
                panel.dismiss();
                setAsHome();
                showDevice();
            });
        } else if (!retiring) {
            add(controls, "ホーム設定を開く", !locked,
                    () -> openSystemSettings(new Intent(Settings.ACTION_HOME_SETTINGS)));
        }
        if (!retiring && ClockDeviceSetup.hasHomeSetup(activity)) {
            add(controls, "ホーム設定を解除", true, () -> {
                panel.dismiss();
                releaseHome();
            });
        } else if (!retiring && ClockDeviceSetup.needsPowerReview(activity)) {
            add(controls, "給電中の画面設定を見直す", !locked, this::openPowerSettings);
        }
        add(controls, locked ? "画面固定を解除" : "画面を固定", owner, () -> {
            panel.dismiss();
            if (locked) {
                activity.stopLockTask();
            } else {
                ClockDeviceSetup.startKiosk(activity);
            }
        });
        add(controls, "Android設定", !locked, () -> activity.startActivity(new Intent(Settings.ACTION_SETTINGS)));
        add(controls, "再起動", owner, () -> new AlertDialog.Builder(activity)
                .setMessage("端末を再起動しますか？")
                .setNegativeButton("キャンセル", null)
                .setPositiveButton("再起動する", (dialog, which) ->
                        ClockAdmin.manager(activity).reboot(ClockAdmin.component(activity)))
                .show());
        add(controls, retiring ? "退役手順を続ける" : "置き時計の運用を終了", true, () -> {
            panel.dismiss();
            if (retiring) {
                showRetirement();
            } else {
                confirmRetirement();
            }
        });
        panel.show();
    }

    private void releaseHome() {
        try {
            if (activity.getSystemService(ActivityManager.class).getLockTaskModeState()
                    != ActivityManager.LOCK_TASK_MODE_NONE) {
                activity.stopLockTask();
            }
            if (ClockAdmin.isOwner(activity)) {
                ClockDeviceSetup.releaseHome(activity);
            }
            new AlertDialog.Builder(activity)
                    .setTitle("ホームアプリを選ぶ")
                    .setMessage("Android設定で、今後使うホームアプリを選んでください。"
                            + (ClockDeviceSetup.needsPowerReview(activity)
                            ? "\n給電中の画面設定は「端末管理」から見直せます。" : ""))
                    .setNegativeButton("閉じる", null)
                    .setPositiveButton("ホーム設定を開く", (dialog, which) ->
                            openSystemSettings(new Intent(Settings.ACTION_HOME_SETTINGS)))
                    .show();
        } catch (SecurityException | IllegalStateException error) {
            Log.w("DeskClock", "Could not release clock home", error);
            toast("ホーム設定を解除できませんでした。端末管理からやり直してください");
        }
    }

    private void confirmRetirement() {
        new AlertDialog.Builder(activity)
                .setTitle("置き時計の運用を終了")
                .setMessage("端末の設定を戻したあと、端末管理を解除します。"
                        + "時計アプリを残すか、アンインストールするかを選んでください。")
                .setNegativeButton("キャンセル", null)
                .setNeutralButton("削除する", (dialog, which) -> prepareRetirement(true))
                .setPositiveButton("アプリを残す", (dialog, which) -> prepareRetirement(false))
                .show();
    }

    private void prepareRetirement(boolean uninstall) {
        try {
            ClockDeviceSetup.chooseRetirement(activity, uninstall);
            ClockDeviceSetup.prepareRetirement(activity);
            showRetirement();
        } catch (SecurityException | IllegalStateException error) {
            Log.w("DeskClock", "Could not prepare retirement", error);
            showRetirementError("端末の設定を戻せませんでした", () -> prepareRetirement(uninstall));
        }
    }

    private void showRetirement() {
        boolean uninstall = ClockDeviceSetup.wantsUninstall(activity);
        if (!ClockDeviceSetup.isRetirementPrepared(activity)) {
            showRetirementError("端末設定の復元が完了していません", () -> prepareRetirement(uninstall));
        } else if (ClockDeviceSetup.isHome(activity)) {
            showRetirementStep("ホームアプリを選び直す",
                    "Android設定で時計以外のホームアプリを選び、戻って「次へ」を押してください。",
                    Settings.ACTION_HOME_SETTINGS, () -> {
                        if (ClockDeviceSetup.isHome(activity)) {
                            toast("引き続き時計がホームです。Android 設定で別のホームを選んでください");
                        }
                        showRetirement();
                    });
        } else if (ClockDeviceSetup.needsScreenLockReview(activity)) {
            showRetirementStep("画面ロックを確認する",
                    "時計による画面ロックの無効化は解除しました。必要なら PIN などを設定し、"
                    + "今の設定でよければ「次へ」を押してください。",
                    Settings.ACTION_SECURITY_SETTINGS,
                    () -> acknowledgeRetirementStep(() -> ClockDeviceSetup.acknowledgeScreenLock(activity)));
        } else if (ClockDeviceSetup.needsPowerReview(activity)) {
            showRetirementStep("給電中の画面設定を確認する",
                    "変更前の値が分かりません。必要なら開発者向けオプションで"
                    + "「充電中は画面をスリープにしない」を設定してください。"
                    + "今の設定でよければ「次へ」を押してください。",
                    Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS,
                    () -> acknowledgeRetirementStep(() -> ClockDeviceSetup.acknowledgePowerSetting(activity)));
        } else {
            finishRetirement(uninstall);
        }
    }

    private void showRetirementStep(String title, String message, String settingsAction, Runnable next) {
        AlertDialog step = new AlertDialog.Builder(activity)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton("あとで", null)
                .setNeutralButton("設定を開く", null)
                .setPositiveButton("次へ", (dialog, which) -> next.run())
                .show();
        // Keep the current step visible when the user returns from Android Settings.
        step.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(view ->
                openSystemSettings(new Intent(settingsAction)));
    }

    private void acknowledgeRetirementStep(Runnable acknowledge) {
        try {
            acknowledge.run();
            showRetirement();
        } catch (IllegalStateException error) {
            Log.w("DeskClock", "Could not save the retirement step", error);
            showRetirementError("確認した設定を記録できませんでした", () -> acknowledgeRetirementStep(acknowledge));
        }
    }

    private void finishRetirement(boolean uninstall) {
        if (ClockDeviceSetup.isHome(activity)) {
            showRetirement();
            return;
        }
        try {
            ClockDeviceSetup.releaseAdministration(activity);
        } catch (SecurityException | IllegalStateException error) {
            Log.w("DeskClock", "Could not release device administration", error);
            showRetirementError("端末管理を解除できませんでした", () -> finishRetirement(uninstall));
            return;
        }

        if (ClockDeviceSetup.hasAdmin(activity)) {
            AlertDialog waiting = new AlertDialog.Builder(activity)
                    .setTitle("端末管理を解除しています")
                    .setMessage("Androidが管理者の登録を解除するまでお待ちください。")
                    .setNegativeButton("閉じる", null)
                    .show();
            waitForAdminRemoval(uninstall, waiting, 20);
        } else {
            completeRetirement(uninstall);
        }
    }

    private void waitForAdminRemoval(boolean uninstall, AlertDialog waiting, int remainingChecks) {
        // The owner record and the active-admin record can disappear at different times.
        activity.getWindow().getDecorView().postDelayed(() -> {
            if (activity.isDestroyed() || activity.isFinishing() || !waiting.isShowing()) {
                return;
            }
            if (!ClockDeviceSetup.hasAdmin(activity)) {
                waiting.dismiss();
                completeRetirement(uninstall);
            } else if (remainingChecks > 1) {
                waitForAdminRemoval(uninstall, waiting, remainingChecks - 1);
            } else {
                waiting.dismiss();
                showRetirementError("端末管理の解除をまだ確認できません", () -> finishRetirement(uninstall));
            }
        }, 250);
    }

    private void completeRetirement(boolean uninstall) {
        if (uninstall) {
            new AlertDialog.Builder(activity)
                    .setTitle("置き時計をアンインストール")
                    .setMessage("Android の確認を閉じた場合は、ここからもう一度開けます。")
                    .setNegativeButton("あとで", null)
                    .setNeutralButton("アプリを残す", (dialog, which) -> completeRetirement(false))
                    .setPositiveButton("アンインストール", (dialog, which) -> openUninstall())
                    .show();
            openUninstall();
            return;
        }
        try {
            ClockDeviceSetup.keepClockApp(activity);
            activity.recreate();
            toast("運用を終了しました。時計アプリは残っています");
        } catch (IllegalStateException error) {
            Log.w("DeskClock", "Could not finish retirement", error);
            showRetirementError("退役を完了できませんでした", () -> completeRetirement(false));
        }
    }

    private void openUninstall() {
        Uri app = Uri.fromParts("package", activity.getPackageName(), null);
        try {
            activity.startActivity(new Intent(Intent.ACTION_DELETE, app));
        } catch (ActivityNotFoundException | SecurityException error) {
            toast("アプリ情報からアンインストールしてください");
            openSystemSettings(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app));
        }
    }

    private void showRetirementError(String title, Runnable retry) {
        new AlertDialog.Builder(activity)
                .setTitle(title)
                .setMessage("再試行してください。端末管理を解除できない場合は、"
                        + "必要なデータを控えてから Android設定で端末を初期化してください。")
                .setNegativeButton("閉じる", null)
                .setNeutralButton("Android設定", (dialog, which) ->
                        openSystemSettings(new Intent(Settings.ACTION_SETTINGS)))
                .setPositiveButton("再試行", (dialog, which) -> retry.run())
                .show();
    }

    private void openPowerSettings() {
        new AlertDialog.Builder(activity)
                .setTitle("給電中の画面設定")
                .setMessage("変更前の値が分かりません。必要に応じて、Androidの開発者向けオプションで"
                        + "「充電中は画面をスリープにしない」を設定してください。")
                .setNegativeButton("閉じる", null)
                .setPositiveButton("設定を開く", (dialog, which) ->
                        openSystemSettings(new Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)))
                .show();
    }

    private void openSystemSettings(Intent target) {
        try {
            activity.startActivity(target);
        } catch (ActivityNotFoundException error) {
            activity.startActivity(new Intent(Settings.ACTION_SETTINGS));
        }
    }

    private AlertDialog dialog(String title, LinearLayout controls) {
        int inset = dp(20);
        controls.setPaddingRelative(inset, dp(4), inset, dp(8));
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(controls);
        return new AlertDialog.Builder(activity).setTitle(title).setView(scroll)
                .setNegativeButton("設定に戻る", (dialog, which) -> show())
                .setPositiveButton("閉じる", null).create();
    }

    private Button add(LinearLayout controls, String label, boolean enabled, Runnable action) {
        Button button = DeskStyle.button(activity, label, action);
        button.setEnabled(enabled);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(8);
        controls.addView(button, params);
        return button;
    }

    private void addTimeButton(LinearLayout controls, String label, String key) {
        Button button = add(controls, scheduleLabel(label, key), true, () -> {});
        button.setOnClickListener(view -> {
            int minute = ClockSchedule.minute(activity, key);
            new TimePickerDialog(activity, (picker, hour, pickedMinute) -> {
                int selected = hour * 60 + pickedMinute;
                String other = ClockSchedule.BEDTIME.equals(key) ? ClockSchedule.WAKE_TIME : ClockSchedule.BEDTIME;
                if (selected == ClockSchedule.minute(activity, other)) {
                    toast("消灯と点灯は別の時刻にしてください");
                    return;
                }
                ClockSchedule.preferences(activity).edit().putInt(key, selected).apply();
                button.setText(scheduleLabel(label, key));
                ClockSchedule.update(activity);
            }, minute / 60, minute % 60, true).show();
        });
    }

    private String scheduleLabel(String label, String key) {
        int minute = ClockSchedule.minute(activity, key);
        return String.format(Locale.ROOT, "%s %02d:%02d", label, minute / 60, minute % 60);
    }

    private void applyBrightness(int percent) {
        WindowManager.LayoutParams attributes = activity.getWindow().getAttributes();
        attributes.screenBrightness = percent / 100f;
        activity.getWindow().setAttributes(attributes);
    }

    private void saveBrightness(int percent) {
        ClockSchedule.preferences(activity).edit().putInt(BRIGHTNESS, percent).apply();
    }

    private void sleep(AlertDialog panel, boolean test) {
        panel.dismiss();
        if (test) {
            ClockSchedule.scheduleTestWake(activity);
        } else {
            ClockSchedule.cancelTestWake(activity);
        }
        ClockAdmin.manager(activity).lockNow();
    }

    private void setAsHome() {
        try {
            boolean keyguardDisabled = ClockDeviceSetup.setAsHome(activity);
            toast(keyguardDisabled ? "時計をホームに設定しました"
                    : "ホームに設定済み。画面ロックは Android 設定で確認してください");
        } catch (SecurityException | IllegalStateException error) {
            Log.w("DeskClock", "Could not set clock home", error);
            toast("ホーム設定を完了できませんでした");
        }
    }

    private void toast(String text) {
        Toast.makeText(activity, text, Toast.LENGTH_SHORT).show();
    }

    private int dp(int value) {
        return DeskStyle.dp(activity, value);
    }
}
