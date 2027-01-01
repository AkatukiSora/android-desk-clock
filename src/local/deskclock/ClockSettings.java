package local.deskclock;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.app.admin.DevicePolicyManager;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.provider.Settings;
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
        boolean owner = ClockAdmin.isOwner(activity);
        boolean admin = ClockAdmin.manager(activity).isAdminActive(ClockAdmin.component(activity));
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
        boolean owner = ClockAdmin.isOwner(activity);
        boolean locked = activity.getSystemService(ActivityManager.class).getLockTaskModeState()
                == ActivityManager.LOCK_TASK_MODE_LOCKED;
        LinearLayout controls = DeskStyle.column(activity);
        AlertDialog panel = dialog("端末管理", controls);
        add(controls, "時計をホームに設定", owner, this::setAsHome);
        add(controls, locked ? "画面固定を解除" : "画面を固定", owner, () -> {
            panel.dismiss();
            if (locked) {
                activity.stopLockTask();
            } else {
                ClockAdmin.manager(activity).setLockTaskPackages(ClockAdmin.component(activity),
                        new String[]{activity.getPackageName()});
                activity.startLockTask();
            }
        });
        add(controls, "Android設定", !locked, () -> activity.startActivity(new Intent(Settings.ACTION_SETTINGS)));
        add(controls, "再起動", owner, () -> new AlertDialog.Builder(activity)
                .setMessage("端末を再起動しますか？")
                .setNegativeButton("キャンセル", null)
                .setPositiveButton("再起動する", (dialog, which) ->
                        ClockAdmin.manager(activity).reboot(ClockAdmin.component(activity)))
                .show());
        panel.show();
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
        DevicePolicyManager policy = ClockAdmin.manager(activity);
        IntentFilter filter = new IntentFilter(Intent.ACTION_MAIN);
        filter.addCategory(Intent.CATEGORY_HOME);
        filter.addCategory(Intent.CATEGORY_DEFAULT);
        policy.addPersistentPreferredActivity(ClockAdmin.component(activity), filter, activity.getComponentName());
        policy.setGlobalSetting(ClockAdmin.component(activity), Settings.Global.STAY_ON_WHILE_PLUGGED_IN, "0");
        boolean keyguardDisabled = policy.setKeyguardDisabled(ClockAdmin.component(activity), true);
        toast(keyguardDisabled ? "時計をホームに設定しました"
                : "ホームに設定済み。画面ロックは Android 設定で確認してください");
    }

    private void toast(String text) {
        Toast.makeText(activity, text, Toast.LENGTH_SHORT).show();
    }

    private int dp(int value) {
        return DeskStyle.dp(activity, value);
    }
}
