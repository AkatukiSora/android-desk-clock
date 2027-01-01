package local.deskclock;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.database.SQLException;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.CalendarContract;
import android.text.InputFilter;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class AgendaPanel {
    static final int READ_REQUEST = 610;
    static final int WRITE_REQUEST = 611;

    private static final long REQUERY_MS = 15 * 60_000L;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("M/d(E)", Locale.JAPAN);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.JAPAN);

    private final Activity activity;
    private final CalendarSyncPanel sync;
    private final SharedPreferences preferences;
    private final CalendarStore store;
    private final LinearLayout section;
    private final TextView nextTitle;
    private final TextView nextTime;
    private final TextView allDaySummary;
    private final Button todayButton;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Runnable tick = () -> refresh(false);
    private final ContentObserver observer = new ContentObserver(main) {
        @Override
        public void onChange(boolean selfChange) {
            refresh(true);
        }
    };

    private boolean visible;
    private boolean observing;
    private boolean closed;
    private boolean querying;
    private boolean refreshPending;
    private boolean readFailed;
    private long queriedAt = -REQUERY_MS;
    private long localCalendarId = -1;
    private CalendarStore.Agenda agenda;

    AgendaPanel(Activity activity, LinearLayout display, CalendarSyncPanel sync) {
        this.activity = activity;
        this.sync = sync;
        preferences = activity.getSharedPreferences("agenda", Context.MODE_PRIVATE);
        store = new CalendarStore(activity);
        section = DeskStyle.section(display, "次の予定", true);
        LinearLayout next = DeskStyle.column(activity);
        next.setMinimumHeight(dp(48));
        section.addView(next, new LinearLayout.LayoutParams(-1, -2));
        nextTitle = eventTitle(next, 21);
        nextTime = DeskStyle.text(next, 15, DeskStyle.MUTED);
        next.setOnClickListener(view -> {
            Instant now = Instant.now();
            CalendarStore.Agenda current = currentAgenda(now);
            showEntry(current == null ? null : current.next(now));
        });

        LinearLayout.LayoutParams buttonSize = new LinearLayout.LayoutParams(-1, -2);
        buttonSize.topMargin = dp(12);
        todayButton = DeskStyle.button(activity, "", DeskStyle.BACKGROUND, this::showToday);
        section.addView(todayButton, buttonSize);
        allDaySummary = DeskStyle.text(section, 14, DeskStyle.MUTED);
        allDaySummary.setPaddingRelative(0, dp(8), 0, 0);
        allDaySummary.setMaxLines(2);
        allDaySummary.setEllipsize(TextUtils.TruncateAt.END);
        render(Instant.now());
    }

    private int dp(int value) {
        return DeskStyle.dp(activity, value);
    }

    void start() {
        visible = true;
        listen();
        refresh(true);
    }

    void stop() {
        visible = false;
        listen();
        main.removeCallbacks(tick);
    }

    void close() {
        stop();
        closed = true;
        worker.shutdownNow();
    }

    private boolean has(String permission) {
        return activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean enabled() {
        return preferences.getBoolean("visible", false);
    }

    private void listen() {
        boolean shouldObserve = visible && enabled() && has(Manifest.permission.READ_CALENDAR);
        if (observing == shouldObserve) {
            return;
        }
        if (shouldObserve) {
            activity.getContentResolver().registerContentObserver(CalendarContract.CONTENT_URI, true, observer);
        } else {
            activity.getContentResolver().unregisterContentObserver(observer);
        }
        observing = shouldObserve;
    }

    private void enable(boolean enabled) {
        preferences.edit().putBoolean("visible", enabled).apply();
        if (!enabled) {
            agenda = null;
            readFailed = false;
            queriedAt = -REQUERY_MS;
        }
        listen();
        refresh(true);
    }

    private void refresh(boolean force) {
        main.removeCallbacks(tick);
        Instant now = Instant.now();
        render(now);
        if (!visible || !enabled() || !has(Manifest.permission.READ_CALENDAR)) {
            return;
        }
        long elapsed = SystemClock.elapsedRealtime() - queriedAt;
        boolean dayChanged = agenda != null && currentAgenda(now) == null;
        if (force || dayChanged || elapsed >= REQUERY_MS) {
            if (querying) {
                refreshPending |= force;
            } else {
                querying = true;
                worker.execute(() -> read(now));
            }
        }
        main.postDelayed(tick, 60_000 - Math.floorMod(now.toEpochMilli(), 60_000));
    }

    private void read(Instant now) {
        CalendarStore.Agenda snapshot = null;
        long calendarId = -1;
        boolean failed = false;
        try {
            snapshot = store.agenda(now, ZoneId.systemDefault());
            calendarId = store.localCalendarId();
        } catch (SecurityException | SQLException | IllegalArgumentException | IllegalStateException e) {
            failed = true;
        }
        CalendarStore.Agenda result = snapshot;
        long owned = calendarId;
        boolean error = failed;
        main.post(() -> {
            if (closed) {
                return;
            }
            querying = false;
            boolean repeat = refreshPending;
            refreshPending = false;
            queriedAt = SystemClock.elapsedRealtime();
            if (enabled()) {
                agenda = result;
                localCalendarId = owned;
                readFailed = error;
            }
            refresh(repeat);
        });
    }

    private CalendarStore.Agenda currentAgenda(Instant now) {
        return agenda != null && agenda.matches(now, ZoneId.systemDefault()) ? agenda : null;
    }

    private void render(Instant now) {
        section.setVisibility(enabled() ? View.VISIBLE : View.GONE);
        if (!enabled()) {
            return;
        }
        CalendarStore.Agenda current = currentAgenda(now);
        boolean readable = has(Manifest.permission.READ_CALENDAR);
        boolean available = readable && !readFailed && current != null;
        todayButton.setVisibility(available ? View.VISIBLE : View.GONE);
        if (!available) {
            nextTime.setVisibility(View.GONE);
            allDaySummary.setVisibility(View.GONE);
            if (!readable) {
                nextTitle.setText("予定の表示にはカレンダーの許可が必要です");
            } else {
                nextTitle.setText(readFailed ? "カレンダーを読み込めませんでした" : "カレンダーを読込中…");
            }
            return;
        }

        showNext(nextTitle, nextTime, current.next(now), now);
        todayButton.setText("今日の一覧を開く · " + current.today.size() + "件");
        int allDay = 0;
        for (CalendarStore.Entry entry : current.today) {
            if (entry.allDay) {
                allDay++;
            }
        }
        allDaySummary.setVisibility(allDay == 0 ? View.GONE : View.VISIBLE);
        if (allDay > 0) {
            allDaySummary.setText("終日 " + allDay + "件 · " + title(current.today.get(0)));
        }
    }

    private TextView eventTitle(LinearLayout parent, int size) {
        TextView view = DeskStyle.text(parent, size, DeskStyle.TEXT);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setMaxLines(2);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    private void showNext(TextView name, TextView timing, CalendarStore.Entry entry, Instant now) {
        name.setText(entry == null ? "次の予定はありません" : title(entry));
        timing.setVisibility(entry == null ? View.GONE : View.VISIBLE);
        if (entry != null) {
            timing.setText(when(entry, now));
        }
    }

    private String title(CalendarStore.Entry entry) {
        return TextUtils.isEmpty(entry.title) ? "タイトルなし" : entry.title;
    }

    private String when(CalendarStore.Entry entry, Instant now) {
        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = now.atZone(zone).toLocalDate();
        LocalDate date = entry.displayDate(today, zone);
        String day = date.equals(today) ? "" : DATE.format(date) + " ";
        if (entry.allDay) {
            return day + "終日";
        }
        String time = day + TIME.withZone(zone).format(entry.start);
        if (!entry.start.isAfter(now)) {
            return timeRange(entry, today, zone);
        }
        long minutes = Math.max(0, (Duration.between(now, entry.start).getSeconds() + 59) / 60);
        if (minutes < 60) {
            return time + "（あと" + minutes + "分）";
        }
        if (minutes < 24 * 60) {
            return time + "（あと" + minutes / 60 + "時間" + minutes % 60 + "分）";
        }
        return time + "（あと" + minutes / (24 * 60) + "日）";
    }

    void showSettings() {
        boolean displaying = enabled() && has(Manifest.permission.READ_CALENDAR);
        LinearLayout controls = DeskStyle.column(activity);
        controls.setPaddingRelative(dp(20), dp(4), dp(20), dp(8));
        TextView description = DeskStyle.text(controls, 15, DeskStyle.TEXT);
        description.setText("Androidのカレンダーから今日と次の予定を表示します。置き時計で追加した予定は端末内に保存されます。");
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("カレンダー")
                .setView(controls)
                .setPositiveButton(displaying ? "予定を追加" : "予定を表示", (window, which) -> {
                    if (displaying) {
                        addWithPermission();
                    } else if (has(Manifest.permission.READ_CALENDAR)) {
                        enable(true);
                    } else {
                        activity.requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, READ_REQUEST);
                    }
                })
                .setNeutralButton(enabled() ? "予定を非表示" : null, (window, which) -> enable(false))
                .setNegativeButton("閉じる", null)
                .create();
        Button connection = DeskStyle.button(activity, "ICSx⁵で同期を設定", () -> {
            dialog.dismiss();
            sync.show();
        });
        LinearLayout.LayoutParams connectionSize = new LinearLayout.LayoutParams(-1, -2);
        connectionSize.topMargin = dp(12);
        controls.addView(connection, connectionSize);
        dialog.show();
    }

    void onPermissionResult(int request, boolean granted) {
        if (!granted) {
            toast("カレンダーの許可がありません");
        } else if (request == READ_REQUEST) {
            enable(true);
        } else if (request == WRITE_REQUEST) {
            showAdd();
        }
    }

    private void addWithPermission() {
        if (has(Manifest.permission.WRITE_CALENDAR)) {
            showAdd();
        } else {
            activity.requestPermissions(new String[]{Manifest.permission.WRITE_CALENDAR}, WRITE_REQUEST);
        }
    }

    private void showAdd() {
        EditText input = new EditText(activity);
        input.setSingleLine(true);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(120)});
        input.setHint("予定のタイトル");

        LinearLayout controls = new LinearLayout(activity);
        controls.setOrientation(LinearLayout.VERTICAL);
        controls.setPadding(dp(22), 0, dp(22), 0);
        controls.addView(input);

        LocalDateTime initial = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES).plusMinutes(30);
        LocalDate[] date = {initial.toLocalDate()};
        LocalTime[] time = {initial.toLocalTime()};
        Button when = new Button(activity);
        when.setText(DATE.format(date[0]) + "   " + TIME.format(time[0]));
        controls.addView(when);
        when.setOnClickListener(view -> new DatePickerDialog(activity, (picker, year, month, day) -> {
            date[0] = LocalDate.of(year, month + 1, day);
            when.setText(DATE.format(date[0]) + "   " + TIME.format(time[0]));
            new TimePickerDialog(activity, (clock, hour, minute) -> {
                time[0] = LocalTime.of(hour, minute);
                when.setText(DATE.format(date[0]) + "   " + TIME.format(time[0]));
            }, time[0].getHour(), time[0].getMinute(), true).show();
        }, date[0].getYear(), date[0].getMonthValue() - 1, date[0].getDayOfMonth()).show());

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("予定を追加")
                .setMessage("端末内の「置き時計」カレンダーに保存します。所要時間は1時間です。")
                .setView(controls)
                .setPositiveButton("保存", null)
                .setNegativeButton("キャンセル", null)
                .create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            String value = input.getText().toString().trim();
            if (value.isEmpty()) {
                input.setError("タイトルを入力してください");
                return;
            }
            ZoneId zone = ZoneId.systemDefault();
            LocalDateTime local = LocalDateTime.of(date[0], time[0]);
            Instant start = local.atZone(zone).toInstant();
            if (zone.getRules().getValidOffsets(local).isEmpty() || !start.isAfter(Instant.now())) {
                toast("開始時刻を確認してください");
                return;
            }
            view.setEnabled(false);
            worker.execute(() -> {
                try {
                    store.add(value, start, zone);
                    main.post(() -> {
                        if (!closed) {
                            dialog.dismiss();
                            refresh(true);
                            toast("予定を追加しました");
                        }
                    });
                } catch (SecurityException | SQLException | IllegalArgumentException | IllegalStateException e) {
                    main.post(() -> {
                        if (!closed && dialog.isShowing()) {
                            view.setEnabled(true);
                            toast("予定を保存できませんでした");
                        }
                    });
                }
            });
        });
    }

    private String timeRange(CalendarStore.Entry entry, LocalDate date, ZoneId zone) {
        if (entry.allDay) {
            return "終日";
        }
        return dayTime(entry.start, date, zone) + "–" + dayTime(entry.end, date, zone);
    }

    private String dayTime(Instant instant, LocalDate date, ZoneId zone) {
        LocalDate day = instant.atZone(zone).toLocalDate();
        return (day.equals(date) ? "" : DATE.format(day) + " ") + TIME.withZone(zone).format(instant);
    }

    private void showToday() {
        Instant now = Instant.now();
        CalendarStore.Agenda current = currentAgenda(now);
        if (current == null || !has(Manifest.permission.READ_CALENDAR)) {
            showSettings();
            return;
        }
        AlertDialog.Builder dialog = new AlertDialog.Builder(activity)
                .setPositiveButton("閉じる", null);
        LinearLayout header = DeskStyle.column(dialog.getContext());
        header.setPaddingRelative(dp(24), dp(4), dp(24), dp(4));
        LinearLayout next = DeskStyle.section(header, "次の予定", true);
        TextView title = eventTitle(next, 18);
        TextView timing = DeskStyle.text(next, 14, DeskStyle.MUTED);
        showNext(title, timing, current.next(now), now);
        TextView listTitle = DeskStyle.text(header, 15, DeskStyle.TEXT);
        listTitle.setPaddingRelative(0, dp(12), 0, 0);
        listTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        listTitle.setAccessibilityHeading(true);
        listTitle.setText("今日の一覧 · " + current.today.size() + "件");
        dialog.setCustomTitle(header);

        if (current.today.isEmpty()) {
            dialog.setMessage("今日の予定はありません");
            dialog.show();
            return;
        }
        TodayList items = new TodayList(todayRows(current, now));
        dialog.setAdapter(items, (window, which) -> showEntry(items.getItem(which).entry));
        AlertDialog listDialog = dialog.show();
        listDialog.getListView().setScrollbarFadingEnabled(false);
    }

    private List<TodayRow> todayRows(CalendarStore.Agenda current, Instant now) {
        EnumMap<TodayGroup, List<CalendarStore.Entry>> groups = new EnumMap<>(TodayGroup.class);
        for (CalendarStore.Entry entry : current.today) {
            groups.computeIfAbsent(TodayGroup.of(entry, now), group -> new ArrayList<>()).add(entry);
        }
        List<TodayRow> rows = new ArrayList<>();
        for (TodayGroup group : TodayGroup.values()) {
            List<CalendarStore.Entry> entries = groups.get(group);
            if (entries == null) {
                continue;
            }
            rows.add(new TodayRow(group.label + " · " + entries.size() + "件", null, DeskStyle.ACCENT));
            for (CalendarStore.Entry entry : entries) {
                int color = group == TodayGroup.FINISHED ? DeskStyle.MUTED : DeskStyle.TEXT;
                rows.add(new TodayRow(todayLabel(entry, current), entry, color));
            }
        }
        return rows;
    }

    private CharSequence todayLabel(CalendarStore.Entry entry, CalendarStore.Agenda current) {
        String name = title(entry);
        if (entry.allDay) {
            return name;
        }
        SpannableString label = new SpannableString(name + "\n" + timeRange(entry, current.date, current.zone));
        int start = name.length() + 1;
        label.setSpan(new RelativeSizeSpan(0.8f), start, label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        label.setSpan(new ForegroundColorSpan(DeskStyle.MUTED), start, label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return label;
    }

    private enum TodayGroup {
        IN_PROGRESS("進行中"),
        UPCOMING("これから"),
        ALL_DAY("終日"),
        FINISHED("終了");

        final String label;

        TodayGroup(String label) {
            this.label = label;
        }

        static TodayGroup of(CalendarStore.Entry entry, Instant now) {
            if (entry.allDay) {
                return ALL_DAY;
            }
            if (entry.start.isAfter(now)) {
                return UPCOMING;
            }
            return entry.end.isAfter(now) ? IN_PROGRESS : FINISHED;
        }
    }

    private static final class TodayRow {
        final CharSequence text;
        final CalendarStore.Entry entry;
        final int color;

        TodayRow(CharSequence text, CalendarStore.Entry entry, int color) {
            this.text = text;
            this.entry = entry;
            this.color = color;
        }
    }

    private final class TodayList extends ArrayAdapter<TodayRow> {
        TodayList(List<TodayRow> rows) {
            super(activity, android.R.layout.simple_list_item_1, rows);
        }

        @Override
        public boolean areAllItemsEnabled() {
            return false;
        }

        @Override
        public boolean isEnabled(int position) {
            return getItem(position).entry != null;
        }

        @Override
        public View getView(int position, View recycled, ViewGroup parent) {
            TextView view = recycled == null ? new TextView(parent.getContext()) : (TextView) recycled;
            TodayRow item = getItem(position);
            boolean heading = item.entry == null;
            view.setAccessibilityHeading(heading);
            view.setTypeface(Typeface.DEFAULT, heading ? Typeface.BOLD : Typeface.NORMAL);
            view.setTextSize(heading ? 13 : 18);
            view.setTextColor(item.color);
            view.setPaddingRelative(dp(24), dp(heading ? 14 : 8), dp(24), dp(heading ? 4 : 8));
            view.setMinHeight(heading ? 0 : dp(48));
            view.setText(item.text);
            return view;
        }
    }

    private void showEntry(CalendarStore.Entry entry) {
        if (entry == null || !has(Manifest.permission.READ_CALENDAR)) {
            showSettings();
            return;
        }
        AlertDialog.Builder dialog = new AlertDialog.Builder(activity)
                .setTitle(title(entry))
                .setMessage(when(entry, Instant.now()))
                .setPositiveButton("閉じる", null);
        if (entry.calendarId == localCalendarId && has(Manifest.permission.WRITE_CALENDAR)) {
            dialog.setNeutralButton("予定を削除", (panel, which) -> new AlertDialog.Builder(activity)
                    .setMessage("この予定を端末内のカレンダーから削除しますか？")
                    .setNegativeButton("キャンセル", null)
                    .setPositiveButton("削除する", (confirm, button) -> remove(entry))
                    .show());
        }
        dialog.show();
    }

    private void remove(CalendarStore.Entry entry) {
        worker.execute(() -> {
            boolean deleted;
            try {
                deleted = store.removeLocal(entry);
            } catch (SecurityException | SQLException | IllegalArgumentException | IllegalStateException e) {
                deleted = false;
            }
            boolean success = deleted;
            main.post(() -> {
                if (!closed) {
                    refresh(true);
                    toast(success ? "予定を削除しました" : "予定を削除できませんでした");
                }
            });
        });
    }

    private void toast(String text) {
        Toast.makeText(activity, text, Toast.LENGTH_SHORT).show();
    }
}
