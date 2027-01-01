package local.deskclock;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.HttpsURLConnection;

final class AppRelease {
    private static final String REPO = "AkatukiSora/android-desk-clock";
    private static final String API = "https://api.github.com/repos/" + REPO + "/releases/latest";
    private static final Pattern APK = Pattern.compile("desk-clock-([1-9][0-9]{0,9})\\.apk");
    private static final Pattern TAG = Pattern.compile("v[0-9]+(?:\\.[0-9]+){1,2}");
    private static final int MAX_APK_BYTES = 16 * 1024 * 1024;
    // PendingIntent.FLAG_MUTABLE, added after our compile SDK (28).
    private static final int FLAG_MUTABLE = 1 << 25;

    final String tag;
    final long version;
    private final URL url;
    private final long size;
    private final String digest;

    private AppRelease(String tag, long version, URL url, long size, String digest) {
        this.tag = tag;
        this.version = version;
        this.url = url;
        this.size = size;
        this.digest = digest;
    }

    static AppRelease check(Context context) throws IOException, JSONException, PackageManager.NameNotFoundException {
        URL endpoint = new URL(API);
        HttpsURLConnection connection = open(endpoint);
        JSONObject release;
        try {
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            int status = connection.getResponseCode();
            if (status == 404) {
                return null;
            }
            if (status != 200) {
                throw new IOException("Release HTTP " + status);
            }
            try (InputStream input = connection.getInputStream()) {
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                copy(input, body, 256 * 1024);
                release = new JSONObject(new String(body.toByteArray(), StandardCharsets.UTF_8));
            }
        } finally {
            connection.disconnect();
        }
        String tag = release.getString("tag_name");
        if (!TAG.matcher(tag).matches()) {
            throw new IOException("Unexpected release tag");
        }
        long installed = installed(context, 0).getLongVersionCode();
        JSONArray assets = release.getJSONArray("assets");
        AppRelease update = null;
        boolean hasApk = false;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            String name = asset.getString("name");
            Matcher match = APK.matcher(name);
            if (!match.matches()) {
                continue;
            }
            hasApk = true;
            long version = Long.parseLong(match.group(1));
            if (version <= installed || (update != null && version <= update.version)) {
                continue;
            }
            long size = asset.getLong("size");
            String digest = asset.getString("digest");
            String expected = "https://github.com/" + REPO + "/releases/download/" + tag + "/" + name;
            if (size <= 0 || size > MAX_APK_BYTES || !digest.matches("sha256:[0-9a-f]{64}")
                    || !expected.equals(asset.getString("browser_download_url"))) {
                throw new IOException("Invalid release APK metadata");
            }
            update = new AppRelease(tag, version, new URL(expected), size, digest.substring(7));
        }
        if (!hasApk) {
            throw new IOException("Release has no desk clock APK");
        }
        return update;
    }

    void install(Context context) throws IOException, PackageManager.NameNotFoundException {
        File apk = File.createTempFile("desk-clock-", ".apk", context.getCacheDir());
        try {
            download(apk);
            verifyApk(context, apk);
            submit(context, apk);
        } finally {
            apk.delete();
        }
    }

    private void download(File apk) throws IOException {
        URL current = url;
        for (int redirects = 0; redirects <= 3; redirects++) {
            String host = current.getHost();
            if (!"https".equals(current.getProtocol()) || current.getUserInfo() != null
                    || (current.getPort() != -1 && current.getPort() != 443)
                    || (!"github.com".equals(host) && !"release-assets.githubusercontent.com".equals(host)
                    && !"objects.githubusercontent.com".equals(host))) {
                throw new IOException("Unexpected download host");
            }
            HttpsURLConnection connection = open(current);
            try {
                int status = connection.getResponseCode();
                if (status == 200) {
                    MessageDigest hash = sha256();
                    try (InputStream input = connection.getInputStream();
                         DigestOutputStream output = new DigestOutputStream(new FileOutputStream(apk), hash)) {
                        if (copy(input, output, size) != size) {
                            throw new IOException("Incomplete APK");
                        }
                    }
                    StringBuilder actual = new StringBuilder();
                    for (byte value : hash.digest()) {
                        actual.append(String.format(Locale.ROOT, "%02x", value & 0xff));
                    }
                    if (!digest.contentEquals(actual)) {
                        throw new IOException("APK checksum mismatch");
                    }
                    return;
                }
                String location = connection.getHeaderField("Location");
                if (location == null || (status != 301 && status != 302 && status != 303
                        && status != 307 && status != 308)) {
                    throw new IOException("APK HTTP " + status);
                }
                current = new URL(current, location);
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("Too many APK redirects");
    }

    private void verifyApk(Context context, File apk) throws IOException, PackageManager.NameNotFoundException {
        int flags = PackageManager.GET_SIGNING_CERTIFICATES;
        PackageInfo existing = installed(context, flags);
        PackageInfo candidate = context.getPackageManager().getPackageArchiveInfo(apk.getPath(), flags);
        if (candidate == null || !context.getPackageName().equals(candidate.packageName)
                || candidate.getLongVersionCode() != version || version <= existing.getLongVersionCode()
                || !tag.substring(1).equals(candidate.versionName)
                || candidate.signingInfo == null || existing.signingInfo == null) {
            throw new IOException("APK package, version or signature is invalid");
        }
        Signature[] signers = existing.signingInfo.getApkContentsSigners();
        if (signers.length != 1 || !Arrays.equals(signers, candidate.signingInfo.getApkContentsSigners())) {
            throw new IOException("APK signing certificate does not match");
        }
    }

    private static void submit(Context context, File apk) throws IOException {
        if (!ClockAdmin.isOwner(context)) {
            throw new SecurityException("Device owner required");
        }
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        if (!installer.getMySessions().isEmpty()) {
            throw new IOException("An installation session already exists");
        }
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(context.getPackageName());
        params.setSize(apk.length());
        int id = installer.createSession(params);
        boolean committed = false;
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (InputStream input = new FileInputStream(apk);
                 OutputStream output = session.openWrite("base.apk", 0, apk.length())) {
                copy(input, output, apk.length());
                session.fsync(output);
            }
            Intent result = new Intent(context, UpdateResult.class);
            // PackageInstaller supplies the result as fill-in extras, so this explicit intent must be mutable.
            int mutable = android.os.Build.VERSION.SDK_INT >= 31 ? FLAG_MUTABLE : 0;
            PendingIntent callback = PendingIntent.getBroadcast(context, id, result, mutable);
            session.commit(callback.getIntentSender());
            committed = true;
        } finally {
            if (!committed) {
                installer.abandonSession(id);
            }
        }
    }

    private static PackageInfo installed(Context context, int flags) throws PackageManager.NameNotFoundException {
        return context.getPackageManager().getPackageInfo(context.getPackageName(), flags);
    }

    private static HttpsURLConnection open(URL url) throws IOException {
        HttpsURLConnection connection = (HttpsURLConnection) url.openConnection();
        connection.setConnectTimeout(8_000);
        connection.setReadTimeout(8_000);
        connection.setInstanceFollowRedirects(false);
        return connection;
    }

    private static long copy(InputStream input, OutputStream output, long limit) throws IOException {
        long deadline = SystemClock.elapsedRealtime() + 30_000;
        long total = 0;
        byte[] buffer = new byte[8192];
        int count;
        while ((count = input.read(buffer)) != -1) {
            total += count;
            if (total > limit || SystemClock.elapsedRealtime() >= deadline) {
                throw new IOException("Release size or time limit exceeded");
            }
            output.write(buffer, 0, count);
        }
        return total;
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }
}
