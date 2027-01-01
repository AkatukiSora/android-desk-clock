package local.deskclock;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;
import android.provider.CalendarContract.Calendars;
import android.provider.CalendarContract.Events;
import android.provider.CalendarContract.Instances;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class CalendarStore {
    private static final String LOCAL_CALENDAR = "deskclock";

    static final class Entry {
        final long id;
        final long calendarId;
        final String title;
        final Instant start;
        final Instant end;
        final boolean allDay;

        Entry(Cursor cursor) {
            id = cursor.getLong(0);
            calendarId = cursor.getLong(1);
            title = cursor.getString(2);
            start = Instant.ofEpochMilli(cursor.getLong(3));
            end = Instant.ofEpochMilli(cursor.getLong(4));
            allDay = cursor.getInt(5) != 0;
        }

        LocalDate date(ZoneId zone) {
            return start.atZone(allDay ? ZoneOffset.UTC : zone).toLocalDate();
        }

        LocalDate displayDate(LocalDate today, ZoneId zone) {
            LocalDate date = date(zone);
            return allDay && date.isBefore(today) ? today : date;
        }
    }

    static final class Agenda {
        final LocalDate date;
        final ZoneId zone;
        final List<Entry> today;
        final Entry upcoming;

        Agenda(LocalDate date, ZoneId zone, List<Entry> today, Entry upcoming) {
            this.date = date;
            this.zone = zone;
            this.today = today;
            this.upcoming = upcoming;
        }

        boolean matches(Instant now, ZoneId currentZone) {
            return zone.equals(currentZone) && date.equals(now.atZone(currentZone).toLocalDate());
        }

        Entry next(Instant now) {
            for (Entry entry : today) {
                if (!entry.allDay && entry.start.isAfter(now)) {
                    return entry;
                }
            }
            return upcoming;
        }
    }

    private final ContentResolver resolver;
    private final String account;

    CalendarStore(Context context) {
        resolver = context.getContentResolver();
        account = context.getPackageName();
    }

    Agenda agenda(Instant now, ZoneId zone) {
        LocalDate today = now.atZone(zone).toLocalDate();
        LocalDate tomorrow = today.plusDays(1);
        LocalDate horizon = today.plusDays(7);
        Instant todayStart = today.atStartOfDay(zone).toInstant();
        Instant tomorrowStart = tomorrow.atStartOfDay(zone).toInstant();
        // Timed events use local-day boundaries; all-day instances use UTC calendar dates.
        long from = Math.min(todayStart.toEpochMilli(), today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli());
        long until = Math.max(horizon.atStartOfDay(zone).toInstant().toEpochMilli(),
                horizon.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli());
        String[] columns = {Instances.EVENT_ID, Instances.CALENDAR_ID, Instances.TITLE,
                Instances.BEGIN, Instances.END, Instances.ALL_DAY, Instances.STATUS};
        List<Entry> entries = new ArrayList<>();
        Entry upcoming = null;
        try (Cursor cursor = Instances.query(resolver, columns, from, until)) {
            if (cursor == null) {
                throw new IllegalStateException("Calendar provider unavailable");
            }
            while (cursor.moveToNext()) {
                if (cursor.getInt(6) == Events.STATUS_CANCELED) {
                    continue;
                }
                Entry entry = new Entry(cursor);
                LocalDate date = entry.date(zone);
                boolean overlapsToday = entry.allDay
                        ? !date.isAfter(today) && entry.end.atZone(ZoneOffset.UTC).toLocalDate().isAfter(today)
                        : entry.start.isBefore(tomorrowStart)
                            && (!entry.start.isBefore(todayStart) || entry.end.isAfter(todayStart));
                if (overlapsToday) {
                    entries.add(entry);
                } else if (date.isAfter(today) && date.isBefore(horizon)
                        && (upcoming == null || earlier(entry, upcoming, zone))) {
                    upcoming = entry;
                }
            }
        }
        entries.sort(Comparator.comparing((Entry entry) -> !entry.allDay)
                .thenComparing(entry -> entry.start).thenComparingLong(entry -> entry.id));
        return new Agenda(today, zone, entries, upcoming);
    }

    private boolean earlier(Entry candidate, Entry current, ZoneId zone) {
        int day = candidate.date(zone).compareTo(current.date(zone));
        if (day != 0) {
            return day < 0;
        }
        if (candidate.allDay != current.allDay) {
            return !candidate.allDay;
        }
        return candidate.start.isBefore(current.start);
    }

    long localCalendarId() {
        try (Cursor cursor = resolver.query(Calendars.CONTENT_URI, new String[]{Calendars._ID},
                Calendars.ACCOUNT_NAME + "=? AND " + Calendars.ACCOUNT_TYPE + "=? AND " + Calendars.NAME + "=?",
                new String[]{account, CalendarContract.ACCOUNT_TYPE_LOCAL, LOCAL_CALENDAR}, null)) {
            if (cursor == null) {
                throw new IllegalStateException("Calendar provider unavailable");
            }
            return cursor.moveToFirst() ? cursor.getLong(0) : -1;
        }
    }

    private long localCalendar(ZoneId zone) {
        long existing = localCalendarId();
        if (existing >= 0) {
            return existing;
        }
        Uri local = Calendars.CONTENT_URI.buildUpon()
                .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
                .appendQueryParameter(Calendars.ACCOUNT_NAME, account)
                .appendQueryParameter(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
                .build();
        ContentValues values = new ContentValues();
        values.put(Calendars.ACCOUNT_NAME, account);
        values.put(Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL);
        values.put(Calendars.NAME, LOCAL_CALENDAR);
        values.put(Calendars.CALENDAR_DISPLAY_NAME, "置き時計");
        values.put(Calendars.CALENDAR_COLOR, 0xffbc884c);
        values.put(Calendars.CALENDAR_ACCESS_LEVEL, Calendars.CAL_ACCESS_OWNER);
        values.put(Calendars.OWNER_ACCOUNT, account);
        values.put(Calendars.VISIBLE, 1);
        values.put(Calendars.SYNC_EVENTS, 1);
        values.put(Calendars.CALENDAR_TIME_ZONE, zone.getId());
        return ContentUris.parseId(requireUri(resolver.insert(local, values)));
    }

    void add(String title, Instant start, ZoneId zone) {
        ContentValues values = new ContentValues();
        values.put(Events.CALENDAR_ID, localCalendar(zone));
        values.put(Events.TITLE, title);
        values.put(Events.DTSTART, start.toEpochMilli());
        values.put(Events.DTEND, start.plusSeconds(3600).toEpochMilli());
        values.put(Events.EVENT_TIMEZONE, zone.getId());
        requireUri(resolver.insert(Events.CONTENT_URI, values));
    }

    boolean removeLocal(Entry entry) {
        if (entry.calendarId != localCalendarId()) {
            return false;
        }
        return resolver.delete(Events.CONTENT_URI, Events._ID + "=? AND " + Events.CALENDAR_ID + "=?",
                new String[]{Long.toString(entry.id), Long.toString(entry.calendarId)}) == 1;
    }

    private Uri requireUri(Uri uri) {
        if (uri == null) {
            throw new IllegalStateException("Calendar provider did not save the item");
        }
        return uri;
    }
}
