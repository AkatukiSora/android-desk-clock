package local.deskclock;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.method.LinkMovementMethod;
import android.text.style.URLSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class WeatherPanel {
    private static final long UPDATE_MS = 30 * 60_000L;
    private static final long RETRY_MS = 5 * 60_000L;
    private static final DateTimeFormatter UPDATED = DateTimeFormatter.ofPattern("M/d HH:mm", Locale.JAPAN);
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("H:mm", Locale.JAPAN);
    private static final int ACCENT = 0xfff5dbab;
    private static final int SECONDARY = 0xffad9a7a;

    private final Activity activity;
    private final InternetState internet;
    private final SharedPreferences preferences;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Runnable update = this::refresh;
    private final TextView conditions;
    private final TextView forecast;
    private final TextView status;

    private WeatherApi.Place place;
    private WeatherApi.Place loadingPlace;
    private WeatherApi.Snapshot snapshot;
    private long updatedAt;
    private long retryAt;
    private boolean visible;
    private boolean closed;
    private boolean manualPending;

    WeatherPanel(Activity activity, LinearLayout parent, InternetState internet) {
        this.activity = activity;
        this.internet = internet;
        preferences = activity.getSharedPreferences("weather", Context.MODE_PRIVATE);
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER);
        panel.setPadding(dp(22), dp(14), dp(22), 0);
        conditions = line(panel, 26, ACCENT);
        conditions.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        forecast = line(panel, 19, ACCENT);
        status = line(panel, 14, SECONDARY);
        status.setLinkTextColor(ACCENT);
        status.setMovementMethod(LinkMovementMethod.getInstance());
        parent.addView(panel, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        restore();
        render();
    }

    private TextView line(LinearLayout panel, int size, int color) {
        TextView text = new TextView(activity);
        text.setTextSize(size);
        text.setTextColor(color);
        text.setGravity(Gravity.CENTER);
        text.setMaxLines(2);
        text.setEllipsize(TextUtils.TruncateAt.END);
        panel.addView(text, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return text;
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    void start() {
        visible = true;
        refresh();
    }

    void stop() {
        visible = false;
        main.removeCallbacks(update);
    }

    void close() {
        stop();
        closed = true;
        worker.shutdownNow();
    }

    private void restore() {
        String label = preferences.getString("label", "");
        if (label.isEmpty()) {
            return;
        }
        try {
            place = new WeatherApi.Place(label,
                    Double.parseDouble(preferences.getString("latitude", "")),
                    Double.parseDouble(preferences.getString("longitude", "")));
            String cached = preferences.getString("forecast", "");
            if (!cached.isEmpty()) {
                snapshot = new WeatherApi.Snapshot(new JSONObject(cached));
                updatedAt = preferences.getLong("updated_at", 0);
            }
        } catch (JSONException | IllegalArgumentException | DateTimeException ignored) {
            // A bad cache must not prevent the clock from starting.
        }
    }

    private void refresh() {
        refresh(false);
    }

    void refreshNow() {
        manualPending = true;
        refresh(true);
    }

    void networkChanged() {
        refresh(internet.isReady() && retryAt > 0);
    }

    boolean hasLocation() {
        return place != null;
    }

    private void refresh(boolean force) {
        main.removeCallbacks(update);
        render();
        if (!visible || place == null || loadingPlace == place) {
            return;
        }
        if (!internet.isReady()) {
            if (snapshot != null) {
                schedule(snapshot.millisUntilNextHour(Instant.now()));
            }
            return;
        }
        force |= manualPending;
        long age = System.currentTimeMillis() - updatedAt;
        if (!force && snapshot != null && snapshot.dayIndex(Instant.now()) >= 0
                && age >= 0 && age < UPDATE_MS && retryAt == 0) {
            schedule(UPDATE_MS - age);
            return;
        }
        long retryIn = retryAt - SystemClock.elapsedRealtime();
        if (!force && retryIn > 0) {
            schedule(retryIn);
            return;
        }

        WeatherApi.Place requested = place;
        manualPending = false;
        loadingPlace = requested;
        worker.execute(() -> {
            try {
                JSONObject data = WeatherApi.forecast(requested);
                WeatherApi.Snapshot fetched = new WeatherApi.Snapshot(data);
                main.post(() -> finish(requested, fetched, data));
            } catch (IOException | JSONException | DateTimeException e) {
                main.post(() -> finish(requested, null, null));
            }
        });
        render();
    }

    private void schedule(long delay) {
        if (snapshot != null) {
            delay = Math.min(delay, snapshot.millisUntilNextHour(Instant.now()));
        }
        main.postDelayed(update, delay);
    }

    private void finish(WeatherApi.Place requested, WeatherApi.Snapshot fetched, JSONObject data) {
        if (closed || requested != place) {
            return;
        }
        loadingPlace = null;
        if (fetched != null) {
            snapshot = fetched;
            updatedAt = System.currentTimeMillis();
            retryAt = 0;
            preferences.edit().putString("forecast", data.toString())
                    .putLong("updated_at", updatedAt).apply();
        } else {
            retryAt = SystemClock.elapsedRealtime() + RETRY_MS;
        }
        refresh();
    }

    void showLocationPicker() {
        EditText input = new EditText(activity);
        input.setHint("例：東京、札幌、Osaka");
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        LinearLayout content = new LinearLayout(activity);
        content.setPadding(dp(22), 0, dp(22), 0);
        content.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("天気の地域")
                .setMessage(place == null ? "地名を検索してください" : "現在の設定： " + place.label)
                .setView(content)
                .setPositiveButton("検索", null)
                .setNegativeButton("閉じる", null)
                .setNeutralButton(place == null ? null : "天気を非表示", (d, which) -> select(null))
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String query = input.getText().toString().trim();
            if (query.length() < 2 || query.length() > 120) {
                input.setError("地名を2〜120文字で入力してください");
                return;
            }
            if (!internet.isReady()) {
                dialog.setMessage("インターネットへの接続を待っています。接続後に検索してください。");
                return;
            }
            view.setEnabled(false);
            dialog.setMessage("検索中…");
            worker.execute(() -> {
                try {
                    List<WeatherApi.Place> places = WeatherApi.search(query);
                    main.post(() -> showResults(dialog, places));
                } catch (IOException | JSONException e) {
                    main.post(() -> {
                        if (!closed && dialog.isShowing()) {
                            dialog.setMessage("検索できませんでした。ネット接続を確認してください。");
                            view.setEnabled(true);
                        }
                    });
                }
            });
        });
    }

    private void showResults(AlertDialog search, List<WeatherApi.Place> places) {
        if (closed || !search.isShowing()) {
            return;
        }
        if (places.isEmpty()) {
            search.setMessage("候補がありません。別の表記で検索してください。");
            search.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
            return;
        }
        String[] labels = new String[places.size()];
        for (int i = 0; i < places.size(); i++) {
            labels[i] = places.get(i).label;
        }
        new AlertDialog.Builder(activity)
                .setTitle("地域を選択")
                .setItems(labels, (dialog, index) -> {
                    search.dismiss();
                    select(places.get(index));
                })
                .setNegativeButton("戻る", null)
                .show();
        search.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
        search.setMessage("地名を検索してください");
    }

    private void select(WeatherApi.Place selected) {
        place = selected;
        loadingPlace = null;
        snapshot = null;
        updatedAt = 0;
        retryAt = 0;
        manualPending = false;
        SharedPreferences.Editor editor = preferences.edit().clear();
        if (selected != null) {
            editor.putString("label", selected.label)
                    .putString("latitude", Double.toString(selected.latitude))
                    .putString("longitude", Double.toString(selected.longitude));
            Toast.makeText(activity, selected.label, Toast.LENGTH_SHORT).show();
        }
        editor.apply();
        refresh();
    }

    private void render() {
        conditions.setVisibility(place == null ? View.GONE : View.VISIBLE);
        forecast.setVisibility(snapshot == null ? View.GONE : View.VISIBLE);
        if (place == null) {
            status.setText("長押し → 天気の地域を設定");
            return;
        }
        if (snapshot == null) {
            conditions.setText(place.label);
            attribution(!internet.isReady() ? "ネット接続待ち"
                    : retryAt > 0 && loadingPlace == null ? "天気を取得できませんでした" : "天気を取得中…");
            return;
        }

        Instant now = Instant.now();
        boolean old = now.toEpochMilli() - updatedAt >= UPDATE_MS
                || now.toEpochMilli() < updatedAt || retryAt > 0;
        JSONObject current = snapshot.current;
        conditions.setText(weatherName(current.optInt("weather_code", -1))
                + "   " + value(current.optDouble("temperature_2m"), "°C")
                + "   湿度 " + value(current.optDouble("relative_humidity_2m"), "%"));
        int today = snapshot.dayIndex(now);
        int rain = snapshot.nextThreeHours(now);
        String todayText = today < 0 ? "今日の予報は未取得"
                : "今日 " + value(snapshot.dayValue("temperature_2m_min", today), "°C")
                + "〜" + value(snapshot.dayValue("temperature_2m_max", today), "°C")
                + "   降水（最大）" + value(snapshot.dayValue("precipitation_probability_max", today), "%");
        ZonedDateTime wetHour = snapshot.nextPrecipitation(now);
        String precipitation = "";
        if (wetHour != null) {
            if (!wetHour.toInstant().isAfter(now)) {
                precipitation = "\nこの時間帯に降水見込み";
            } else {
                String day = wetHour.toLocalDate().equals(now.atZone(wetHour.getZone()).toLocalDate())
                        ? "" : "明日 ";
                precipitation = "\n" + day + HOUR.format(wetHour) + "ごろから降水見込み";
            }
        }
        forecast.setText(todayText + (rain < 0 ? "" : "   今後3時間 " + rain + "%") + precipitation);
        String timestamp = UPDATED.withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(updatedAt));
        String freshness = !internet.isReady() ? "ネット接続待ち · 前回 "
                : retryAt > 0 ? "通信エラー · 前回 " : old || today < 0 ? "前回 " : "更新 ";
        attribution(place.label + " · " + freshness + timestamp);
    }

    private void attribution(String text) {
        SpannableString attribution = new SpannableString(text + " · Open-Meteo");
        attribution.setSpan(new URLSpan("https://open-meteo.com/en/licence"),
                text.length() + 3, attribution.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        status.setText(attribution);
    }

    private static String value(double number, String unit) {
        return Double.isFinite(number) ? Math.round(number) + unit : "—";
    }

    private static String weatherName(int code) {
        switch (code) {
            case 0: return "快晴";
            case 1: return "晴れ";
            case 2: return "晴れ時々曇り";
            case 3: return "曇り";
            case 45: case 48: return "霧";
            case 51: case 53: case 55: case 56: case 57: return "霧雨";
            case 61: case 63: case 65: case 66: case 67: return "雨";
            case 71: case 73: case 75: case 77: case 85: case 86: return "雪";
            case 80: case 81: case 82: return "にわか雨";
            case 95: case 96: case 99: return "雷雨";
            default: return "天気不明";
        }
    }
}
