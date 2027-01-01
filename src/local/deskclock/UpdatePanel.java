package local.deskclock;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.util.Log;
import android.widget.Toast;

import org.json.JSONException;
import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class UpdatePanel {
    private static final String ROM_PAGE = "https://sourceforge.net/projects/retiredtab/files/Nexus%207%202013/22.2/";
    private static final String ROM_FEED = "https://sourceforge.net/projects/retiredtab/rss?path=/Nexus%207%202013/22.2";
    private static final Pattern ROM_ZIP = Pattern.compile(
            "/Nexus 7 2013/22\\.2/(lineage-22\\.2-([0-9]{8})-UNOFFICIAL-flo\\.zip)");
    private static final String LOG = "DeskClockUpdate";

    private final Activity activity;
    private final InternetState internet;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private boolean busy;
    private boolean closed;

    UpdatePanel(Activity activity, InternetState internet) {
        this.activity = activity;
        this.internet = internet;
    }

    void close() {
        closed = true;
        worker.shutdownNow();
    }

    void show() {
        boolean flo = "flo".equals(Build.DEVICE) && Build.DISPLAY.startsWith("lineage_flo-")
                && Build.VERSION.SDK_INT == 35;
        AlertDialog.Builder dialog = new AlertDialog.Builder(activity)
                .setTitle("更新")
                .setMessage("アプリは GitHub Releases から更新します。Nexus 7 の ROM は配布元から確認します。")
                .setPositiveButton("アプリを確認", (d, which) -> checkApp())
                .setNegativeButton("閉じる", null);
        if (flo) {
            dialog.setNeutralButton("ROMを確認", (d, which) -> checkRom());
        }
        dialog.show();
    }

    private boolean startCheck() {
        if (busy) {
            toast("更新を処理中です");
            return false;
        }
        if (!internet.isReady()) {
            toast("インターネットに接続してから確認してください");
            return false;
        }
        busy = true;
        return true;
    }

    private void checkApp() {
        if (!startCheck()) {
            return;
        }
        toast("アプリの更新を確認しています…");
        worker.execute(() -> {
            try {
                AppRelease release = AppRelease.check(activity);
                finish(() -> showAppResult(release));
            } catch (IOException | JSONException | PackageManager.NameNotFoundException e) {
                failed("アプリの更新を確認できませんでした", e);
            }
        });
    }

    private void showAppResult(AppRelease release) {
        if (release == null) {
            message("アプリの更新", "インストールできる新しいバージョンはありません。");
            return;
        }
        boolean owner = ClockAdmin.isOwner(activity);
        new AlertDialog.Builder(activity)
                .setTitle("アプリの更新 · " + release.tag)
                .setMessage(owner ? "ダウンロードして署名を確認し、置き時計を更新します。"
                        : "アプリ内でインストールするには Device Owner の設定が必要です。")
                .setPositiveButton(owner ? "ダウンロードして更新" : null, (d, which) -> install(release))
                .setNegativeButton("閉じる", null)
                .show();
    }

    private void install(AppRelease release) {
        if (!startCheck()) {
            return;
        }
        toast("ダウンロードと署名確認を開始します…");
        worker.execute(() -> {
            try {
                release.install(activity);
                finish(() -> toast("Androidにインストールを要求しました"));
            } catch (IOException | PackageManager.NameNotFoundException | IllegalStateException
                     | SecurityException | IllegalArgumentException e) {
                failed("更新をインストールできませんでした", e);
            }
        });
    }

    private void checkRom() {
        if (!startCheck()) {
            return;
        }
        toast("ROMの配布状況を確認しています…");
        worker.execute(() -> {
            try {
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
                LocalDate installed = Instant.ofEpochMilli(Build.TIME).atOffset(ZoneOffset.UTC).toLocalDate();
                String result = (latestDate.isAfter(installed)
                        ? "端末のビルド日より新しい配布ファイルがあります。" : "端末のビルド日より新しい配布ファイルはありません。")
                        + "\n端末のビルド日 (UTC): " + installed + "\n最新の配布: " + latest;
                finish(() -> showRomResult(result));
            } catch (IOException | XmlPullParserException | java.time.DateTimeException | IllegalArgumentException e) {
                Log.w(LOG, "ROM release check failed", e);
                finish(() -> showRomResult("ROMの配布状況を取得できませんでした。"));
            }
        });
    }

    private void showRomResult(String result) {
        new AlertDialog.Builder(activity)
                .setTitle("Nexus 7 の ROM · flo")
                .setMessage(result + "\n\nこのROMはOTA非対応です。配布元の手順とSHA-256を確認し、TWRPから更新してください。")
                .setPositiveButton("配布元を開く", (d, which) -> {
                    try {
                        activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(ROM_PAGE)));
                    } catch (ActivityNotFoundException | SecurityException e) {
                        message("ROMの配布元", ROM_PAGE);
                    }
                })
                .setNegativeButton("閉じる", null)
                .show();
    }

    private void finish(Runnable result) {
        activity.runOnUiThread(() -> {
            busy = false;
            if (!closed && !activity.isFinishing()) {
                result.run();
            }
        });
    }

    private void failed(String text, Exception error) {
        Log.w(LOG, text, error);
        finish(() -> message("更新", text));
    }

    private void message(String title, String text) {
        new AlertDialog.Builder(activity).setTitle(title).setMessage(text)
                .setPositiveButton("閉じる", null).show();
    }

    private void toast(String text) {
        Toast.makeText(activity, text, Toast.LENGTH_SHORT).show();
    }
}
