package local.deskclock;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;

public final class ClockActivity extends Activity {
    private WeatherPanel weather;
    private AgendaPanel agenda;
    private NewsPanel news;
    private InternetState internet;
    private CalendarSyncPanel calendarSync;
    private UpdatePanel updates;
    private ClockSettings settings;
    private ClockFace face;
    private final SharedPreferences.OnSharedPreferenceChangeListener updateChanged =
            (preferences, key) -> refreshUpdateBadge();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!ClockDeviceSetup.isRetiring(this)) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        internet = new InternetState(this);
        updates = new UpdatePanel(this, internet);
        face = new ClockFace(this, () -> settings.show(), updates::show);
        weather = new WeatherPanel(this, face.information, internet);
        calendarSync = new CalendarSyncPanel(this, internet);
        agenda = new AgendaPanel(this, face.information, calendarSync);
        news = new NewsPanel(this, face.information, internet);
        settings = new ClockSettings(this, weather, agenda, news, updates);
        settings.applyBrightness();
        setContentView(face);
        ClockSchedule.update(this);
        UpdateCheckJob.schedule(this);
        if (ClockDeviceSetup.isRetiring(this)) {
            settings.showDevice();
        } else {
            BuildVersion.showPreviewNotice(this);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideSystemBars();
        calendarSync.refresh();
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
        UpdateCatalog.preferences(this).registerOnSharedPreferenceChangeListener(updateChanged);
        refreshUpdateBadge();
    }

    @Override
    protected void onStop() {
        UpdateCatalog.preferences(this).unregisterOnSharedPreferenceChangeListener(updateChanged);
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
        calendarSync.close();
        news.close();
        updates.close();
        super.onDestroy();
    }

    private void refreshUpdateBadge() {
        face.showUpdate(updates.hasUpdate());
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request == AgendaPanel.READ_REQUEST || request == AgendaPanel.WRITE_REQUEST) {
            agenda.onPermissionResult(request, results.length > 0
                    && results[0] == PackageManager.PERMISSION_GRANTED);
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == CalendarSyncPanel.BATTERY_REQUEST) {
            calendarSync.onBatteryResult();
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
}
