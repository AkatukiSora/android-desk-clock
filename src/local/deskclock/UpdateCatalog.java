package local.deskclock;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

import org.json.JSONException;
import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class UpdateCatalog {
    static final String ROM_PAGE = "https://sourceforge.net/projects/retiredtab/files/Nexus%207%202013/22.2/";
    private static final String ROM_FEED = "https://sourceforge.net/projects/retiredtab/rss?path=/Nexus%207%202013/22.2";
    private static final Pattern ROM_ZIP = Pattern.compile(
            "/Nexus 7 2013/22\\.2/(lineage-22\\.2-([0-9]{8})-UNOFFICIAL-flo\\.zip)");

    static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("updates", Context.MODE_PRIVATE);
    }

    static boolean supportsRom() {
        return "flo".equals(Build.DEVICE) && Build.DISPLAY.startsWith("lineage_flo-")
                && Build.VERSION.SDK_INT == 35;
    }

    static LocalDate installedRomDate() {
        return Instant.ofEpochMilli(Build.TIME).atOffset(ZoneOffset.UTC).toLocalDate();
    }

    static synchronized AppRelease checkApp(Context context)
            throws IOException, JSONException, PackageManager.NameNotFoundException {
        AppRelease release = AppRelease.check(context);
        if (!Thread.currentThread().isInterrupted()) {
            preferences(context).edit().putLong("app_checked", System.currentTimeMillis())
                    .putLong("app_version", release == null ? 0 : release.version)
                    .putString("app_tag", release == null ? "" : release.tag).apply();
        }
        return release;
    }

    static synchronized String checkRom(Context context) throws IOException, XmlPullParserException {
        String latest = "";
        LocalDate latestDate = LocalDate.MIN;
        for (String title : NewsFeed.fetch(NewsFeed.source(ROM_FEED), 30)) {
            Matcher match = ROM_ZIP.matcher(title);
            if (match.matches()) {
                LocalDate date = LocalDate.parse(match.group(2), DateTimeFormatter.BASIC_ISO_DATE);
                if (date.isAfter(latestDate)) {
                    latest = match.group(1);
                    latestDate = date;
                }
            }
        }
        if (latest.isEmpty()) {
            throw new IOException("No flo build in the release feed");
        }
        boolean available = latestDate.isAfter(installedRomDate());
        if (!Thread.currentThread().isInterrupted()) {
            preferences(context).edit().putLong("rom_checked", System.currentTimeMillis())
                    .putLong("rom_date", latestDate.toEpochDay()).apply();
        }
        return (available ? "新しい配布ファイルがあります。" : "新しい配布ファイルはありません。")
                + "\n端末のビルド日 (UTC): " + installedRomDate() + "\n最新の配布: " + latest;
    }
}
