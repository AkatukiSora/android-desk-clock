package local.deskclock;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.util.Log;
import android.widget.Toast;

import org.json.JSONException;
import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class UpdatePanel {
    private static final DateTimeFormatter CHECKED = DateTimeFormatter.ofPattern("M/d HH:mm");
    private static final String LOG = "DeskClockUpdate";

    private final Activity activity;
    private final InternetState internet;
    private final SharedPreferences results;
    private final long installed;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private boolean busy;
    private boolean closed;

    UpdatePanel(Activity activity, InternetState internet) {
        this.activity = activity;
        this.internet = internet;
        results = UpdateCatalog.preferences(activity);
        try {
            installed = activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0)
                    .getLongVersionCode();
        } catch (PackageManager.NameNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    void close() {
        closed = true;
        worker.shutdownNow();
    }

    boolean hasUpdate() {
        return hasAppUpdate() || hasRomUpdate();
    }

    private boolean hasAppUpdate() {
        return results.getLong("app_version", 0) > installed;
    }

    private boolean hasRomUpdate() {
        return UpdateCatalog.supportsRom() && results.getLong("rom_date", 0)
                > UpdateCatalog.installedRomDate().toEpochDay();
    }

    private String checked(String key, String status) {
        long time = results.getLong(key, 0);
        if (time == 0) {
            return internet.isReady() ? "確認前" : "ネット接続待ち";
        }
        String when = CHECKED.withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(time));
        return status + " · 最終確認 " + when;
    }

    void show() {
        boolean flo = UpdateCatalog.supportsRom();
        boolean release = BuildVersion.isRelease(activity);
        String app = hasAppUpdate() ? results.getString("app_tag", "") + " を利用できます" : "新しい更新なし";
        String text = "およそ1日1回、接続時に自動で確認します。インストールは手動です。"
                + "\n\nアプリ： " + (release ? checked("app_checked", app) : "検証版は配布元から手動で更新");
        if (flo) {
            text += "\nROM： " + checked("rom_checked", hasRomUpdate()
                    ? "新しい配布あり" : "新しい配布なし");
        }
        AlertDialog.Builder dialog = new AlertDialog.Builder(activity)
                .setTitle("更新")
                .setMessage(text)
                .setNegativeButton("閉じる", null);
        if (release) {
            dialog.setPositiveButton("アプリを確認", (d, which) -> checkApp());
        }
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
                AppRelease release = UpdateCatalog.checkApp(activity);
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
                String result = UpdateCatalog.checkRom(activity);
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
                        activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(UpdateCatalog.ROM_PAGE)));
                    } catch (ActivityNotFoundException | SecurityException e) {
                        message("ROMの配布元", UpdateCatalog.ROM_PAGE);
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
