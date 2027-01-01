package local.deskclock;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.net.URI;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class NewsPanel {
    private static final long UPDATE_MS = 30 * 60_000L;
    private static final long RETRY_MS = 5 * 60_000L;
    private static final DateTimeFormatter UPDATED = DateTimeFormatter.ofPattern("M/d HH:mm", Locale.JAPAN);

    private final Activity activity;
    private final InternetState internet;
    private final SharedPreferences preferences;
    private final LinearLayout panel;
    private final TextView first;
    private final TextView second;
    private final TextView status;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Runnable update = () -> refresh(false);

    private URI source;
    private List<String> titles = Collections.emptyList();
    private long updatedAt;
    private long retryAt;
    private int sourceVersion;
    private boolean loading;
    private boolean visible;
    private boolean closed;
    private boolean manualPending;

    NewsPanel(Activity activity, LinearLayout display, InternetState internet) {
        this.activity = activity;
        this.internet = internet;
        preferences = activity.getSharedPreferences("news", Context.MODE_PRIVATE);
        panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(24), dp(14), dp(24), 0);
        first = line(18, 0xfff5dbab);
        second = line(18, 0xfff5dbab);
        status = line(14, 0xffad9a7a);
        display.addView(panel);

        String url = preferences.getString("url", "");
        if (!url.isEmpty()) {
            try {
                source = NewsFeed.source(url);
                updatedAt = preferences.getLong("updated_at", 0);
                String firstSaved = preferences.getString("first", "");
                String secondSaved = preferences.getString("second", "");
                titles = firstSaved.isEmpty() ? Collections.emptyList()
                        : secondSaved.isEmpty() ? Collections.singletonList(firstSaved)
                        : Arrays.asList(firstSaved, secondSaved);
            } catch (IllegalArgumentException ignored) {
                // An invalid saved URL must not prevent the clock from opening.
            }
        }
        render();
    }

    private TextView line(int size, int color) {
        TextView text = new TextView(activity);
        text.setTextSize(size);
        text.setTextColor(color);
        text.setGravity(Gravity.CENTER);
        text.setMaxLines(1);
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
        refresh(false);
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

    void networkChanged() {
        refresh(internet.isReady() && retryAt > 0);
    }

    private void refresh(boolean force) {
        main.removeCallbacks(update);
        render();
        if (!visible || source == null || loading || !internet.isReady()) {
            return;
        }
        force |= manualPending;
        long age = System.currentTimeMillis() - updatedAt;
        long wait = retryAt > 0 ? retryAt - SystemClock.elapsedRealtime() : 0;
        if (retryAt == 0 && updatedAt > 0 && age >= 0 && age < UPDATE_MS) {
            wait = UPDATE_MS - age;
        }
        if (!force && wait > 0) {
            main.postDelayed(update, wait);
            return;
        }

        URI requested = source;
        int version = sourceVersion;
        manualPending = false;
        loading = true;
        worker.execute(() -> {
            try {
                List<String> fetched = NewsFeed.fetch(requested);
                main.post(() -> finish(version, fetched));
            } catch (IOException | XmlPullParserException | IllegalArgumentException e) {
                main.post(() -> finish(version, null));
            }
        });
        render();
    }

    private void finish(int version, List<String> fetched) {
        if (closed) {
            return;
        }
        loading = false;
        if (version == sourceVersion) {
            if (fetched == null) {
                retryAt = SystemClock.elapsedRealtime() + RETRY_MS;
            } else {
                titles = fetched;
                updatedAt = System.currentTimeMillis();
                retryAt = 0;
                preferences.edit().putLong("updated_at", updatedAt)
                        .putString("first", titles.isEmpty() ? "" : titles.get(0))
                        .putString("second", titles.size() < 2 ? "" : titles.get(1)).apply();
            }
        }
        refresh(false);
    }

    private void render() {
        panel.setVisibility(source == null ? View.GONE : View.VISIBLE);
        if (source == null) {
            return;
        }
        setHeadline(first, 0);
        setHeadline(second, 1);
        String detail;
        if (updatedAt > 0) {
            long age = System.currentTimeMillis() - updatedAt;
            String time = UPDATED.withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(updatedAt));
            String freshness = !internet.isReady() ? "ネット接続待ち · 前回 "
                    : retryAt > 0 ? "取得エラー · 前回 " :
                    age < 0 || age >= UPDATE_MS ? "前回 " : "更新 ";
            detail = (titles.isEmpty() ? "見出しなし · " : "") + freshness + time;
        } else {
            detail = !internet.isReady() ? "ネット接続待ち"
                    : retryAt > 0 && !loading ? "ニュースを取得できませんでした" : "ニュースを取得中…";
        }
        status.setText("RSS · " + source.getHost() + " · " + detail);
    }

    private void setHeadline(TextView view, int index) {
        boolean present = titles.size() > index;
        view.setVisibility(present ? View.VISIBLE : View.GONE);
        if (present) {
            view.setText(titles.get(index));
        }
    }

    void showSettings() {
        EditText input = new EditText(activity);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setHint("https://example.org/feed.xml");
        if (source != null) {
            input.setText(source.toString());
        }
        LinearLayout content = new LinearLayout(activity);
        content.setPadding(dp(22), 0, dp(22), 0);
        content.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("RSSニュース")
                .setMessage("RSSまたはAtomの配信URLを入力してください。同じURLを保存すると手動で更新します。")
                .setView(content)
                .setPositiveButton("保存・更新", null)
                .setNeutralButton(source == null ? null : "ニュースを非表示", (d, which) -> select(null))
                .setNegativeButton("閉じる", null)
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            try {
                select(NewsFeed.source(input.getText().toString().trim()));
                dialog.dismiss();
            } catch (IllegalArgumentException e) {
                input.setError("有効なHTTPSの配信URLを入力してください");
            }
        });
    }

    private void select(URI selected) {
        if (selected == null || !selected.equals(source)) {
            source = selected;
            sourceVersion++;
            updatedAt = 0;
            retryAt = 0;
            titles = Collections.emptyList();
            SharedPreferences.Editor editor = preferences.edit().clear();
            if (selected != null) {
                editor.putString("url", selected.toString());
            }
            editor.apply();
        }
        manualPending = selected != null;
        refresh(true);
    }
}
