package local.deskclock;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.app.admin.DevicePolicyManager;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

public final class ClockActivity extends Activity {
    private static final String BRIGHTNESS = "brightness";
    private static final int DISPLAY_COLOR = 0xfff5dbab;
    private WeatherPanel weather;
    private AgendaPanel agenda;
    private NewsPanel news;
    private InternetState internet;
    private UpdatePanel updates;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        applyBrightness(ClockSchedule.preferences(this).getInt(BRIGHTNESS, 18));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        LinearLayout display = new LinearLayout(this);
        display.setOrientation(LinearLayout.VERTICAL);
        display.setGravity(Gravity.CENTER);
        display.setBackgroundColor(Color.BLACK);
        display.setContentDescription("時計。長押しで設定");
        display.setOnLongClickListener(view -> {
            showControls();
            return true;
        });

        TextClock time = clock("HH:mm", DISPLAY_COLOR);
        time.setAutoSizeTextTypeUniformWithConfiguration(28, 192, 2, TypedValue.COMPLEX_UNIT_SP);
        display.addView(time, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(192)));
        TextClock date = clock("M月d日  EEEE", 0xffad9a7a);
        date.setTextSize(24);
        display.addView(date);
        internet = new InternetState(this);
        weather = new WeatherPanel(this, display, internet);
        agenda = new AgendaPanel(this, display);
        news = new NewsPanel(this, display, internet);
        updates = new UpdatePanel(this, internet);
        setContentView(display);
        ClockSchedule.update(this);
    }

    private TextClock clock(String format, int color) {
        TextClock clock = new TextClock(this);
        clock.setFormat12Hour(format);
        clock.setFormat24Hour(format);
        clock.setGravity(Gravity.CENTER);
        clock.setTextColor(color);
        clock.setIncludeFontPadding(false);
        clock.setDuplicateParentStateEnabled(true);
        return clock;
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideSystemBars();
    }

    @Override
    protected void onStart() {
        super.onStart();
        internet.start(() -> {
            weather.networkChanged();
            news.networkChanged();
        });
        weather.start();
        agenda.start();
        news.start();
    }

    @Override
    protected void onStop() {
        weather.stop();
        agenda.stop();
        news.stop();
        internet.stop();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        weather.close();
        agenda.close();
        news.close();
        updates.close();
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == AgendaPanel.READ_REQUEST || request == AgendaPanel.WRITE_REQUEST) {
            agenda.onPermissionResult(request, results.length > 0
                    && results[0] == android.content.pm.PackageManager.PERMISSION_GRANTED);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) {
            hideSystemBars();
        }
    }

    private void hideSystemBars() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    private void applyBrightness(int percent) {
        WindowManager.LayoutParams attributes = getWindow().getAttributes();
        attributes.screenBrightness = percent / 100f;
        getWindow().setAttributes(attributes);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void showControls() {
        boolean owner = ClockAdmin.isOwner(this);
        boolean admin = ClockAdmin.manager(this).isAdminActive(ClockAdmin.component(this));
        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.VERTICAL);
        controls.setPadding(dp(20), 0, dp(20), 0);

        AlertDialog panel = new AlertDialog.Builder(this)
                .setTitle(owner ? "置き時計 · 端末管理中" : "置き時計")
                .setView(controls)
                .setPositiveButton("閉じる", null)
                .create();
        TextView brightnessLabel = new TextView(this);
        brightnessLabel.setText("時計画面の明るさ");
        controls.addView(brightnessLabel);
        SeekBar brightness = new SeekBar(this);
        brightness.setMax(95);
        brightness.setProgress(ClockSchedule.preferences(this).getInt(BRIGHTNESS, 18) - 5);
        brightness.setProgressTintList(ColorStateList.valueOf(DISPLAY_COLOR));
        brightness.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (fromUser) {
                    applyBrightness(progress + 5);
                }
            }

            @Override public void onStartTrackingTouch(SeekBar bar) {}

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                ClockSchedule.preferences(ClockActivity.this).edit()
                        .putInt(BRIGHTNESS, bar.getProgress() + 5).apply();
            }
        });
        controls.addView(brightness);
        if (owner) {
            Switch night = new Switch(this);
            night.setText("時刻指定で消灯・点灯");
            night.setChecked(ClockSchedule.preferences(this).getBoolean(ClockSchedule.NIGHT, false));
            night.setOnCheckedChangeListener((button, checked) -> {
                ClockSchedule.preferences(this).edit().putBoolean(ClockSchedule.NIGHT, checked).apply();
                ClockSchedule.update(this);
            });
            controls.addView(night);
            LinearLayout times = new LinearLayout(this);
            addTimeButton(times, "消灯", ClockSchedule.BEDTIME);
            addTimeButton(times, "点灯", ClockSchedule.WAKE_TIME);
            controls.addView(times);
        }

        LinearLayout power = new LinearLayout(this);
        addButton(power, "今すぐ消灯", admin, () -> sleep(panel, false));
        addButton(power, "45秒の消灯テスト", owner, () -> sleep(panel, true));
        addButton(power, "再起動", owner, () -> new AlertDialog.Builder(this)
                .setMessage("端末を再起動しますか？")
                .setNegativeButton("キャンセル", null)
                .setPositiveButton("再起動する", (dialog, which) ->
                        ClockAdmin.manager(this).reboot(ClockAdmin.component(this)))
                .show());
        controls.addView(power);

        LinearLayout system = new LinearLayout(this);
        boolean locked = getSystemService(ActivityManager.class).getLockTaskModeState()
                == ActivityManager.LOCK_TASK_MODE_LOCKED;
        addButton(system, "時計をホームに設定", owner, this::setAsHome);
        addButton(system, locked ? "画面固定を解除" : "画面を固定", owner, () -> {
            panel.dismiss();
            if (locked) {
                stopLockTask();
            } else {
                ClockAdmin.manager(this).setLockTaskPackages(ClockAdmin.component(this),
                        new String[]{getPackageName()});
                startLockTask();
            }
        });
        addButton(system, "Android設定", !locked,
                () -> startActivity(new Intent(Settings.ACTION_SETTINGS)));
        controls.addView(system);

        LinearLayout information = new LinearLayout(this);
        addButton(information, "天気の地域を設定", true, () -> {
            panel.dismiss();
            weather.showLocationPicker();
        });
        addButton(information, "天気を更新", weather.hasLocation(), () -> {
            panel.dismiss();
            weather.refreshNow();
        });
        addButton(information, "カレンダー", true, () -> {
            panel.dismiss();
            agenda.showSettings();
        });
        addButton(information, "RSSニュース", true, () -> {
            panel.dismiss();
            news.showSettings();
        });
        controls.addView(information);
        LinearLayout maintenance = new LinearLayout(this);
        addButton(maintenance, "更新", true, () -> {
            panel.dismiss();
            updates.show();
        });
        controls.addView(maintenance);
        panel.show();
    }

    private void addTimeButton(LinearLayout row, String label, String key) {
        Button button = addButton(row, scheduleLabel(label, key), true, null);
        button.setOnClickListener(view -> {
            int minute = ClockSchedule.minute(this, key);
            new TimePickerDialog(this, (picker, hour, pickedMinute) -> {
                int selected = hour * 60 + pickedMinute;
                String other = ClockSchedule.BEDTIME.equals(key) ? ClockSchedule.WAKE_TIME : ClockSchedule.BEDTIME;
                if (selected == ClockSchedule.minute(this, other)) {
                    Toast.makeText(this, "消灯と点灯は別の時刻にしてください", Toast.LENGTH_SHORT).show();
                    return;
                }
                ClockSchedule.preferences(this).edit().putInt(key, selected).apply();
                button.setText(scheduleLabel(label, key));
                ClockSchedule.update(this);
            }, minute / 60, minute % 60, true).show();
        });
    }

    private String scheduleLabel(String label, String key) {
        int minute = ClockSchedule.minute(this, key);
        return String.format(Locale.ROOT, "%s %02d:%02d", label, minute / 60, minute % 60);
    }

    private Button addButton(LinearLayout row, String label, boolean enabled, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setEnabled(enabled);
        if (action != null) {
            button.setOnClickListener(view -> action.run());
        }
        row.addView(button, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        return button;
    }

    private void sleep(AlertDialog panel, boolean test) {
        panel.dismiss();
        if (test) {
            ClockSchedule.scheduleTestWake(this);
        } else {
            ClockSchedule.cancelTestWake(this);
        }
        ClockAdmin.manager(this).lockNow();
    }

    private void setAsHome() {
        DevicePolicyManager policy = ClockAdmin.manager(this);
        IntentFilter filter = new IntentFilter(Intent.ACTION_MAIN);
        filter.addCategory(Intent.CATEGORY_HOME);
        filter.addCategory(Intent.CATEGORY_DEFAULT);
        policy.addPersistentPreferredActivity(ClockAdmin.component(this), filter, getComponentName());
        policy.setGlobalSetting(ClockAdmin.component(this), Settings.Global.STAY_ON_WHILE_PLUGGED_IN, "0");
        boolean keyguardDisabled = policy.setKeyguardDisabled(ClockAdmin.component(this), true);
        Toast.makeText(this, keyguardDisabled ? "時計をホームに設定しました"
                : "ホームに設定済み。画面ロックは Android 設定で確認してください", Toast.LENGTH_LONG).show();
    }
}
