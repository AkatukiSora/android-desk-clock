package local.deskclock;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;

import javax.net.ssl.HttpsURLConnection;

final class IcsRelease {
    static final String PACKAGE = "at.bitfire.icsdroid";
    static final String LISTING = "https://f-droid.org/packages/" + PACKAGE + "/";
    private static final String REPOSITORY = "https://f-droid.org";
    // Per-package certificate from f-droid.org/repo/signer-index.json, not the repository signing key.
    private static final String SIGNER = "6fa77c06ff23d17c01886fdf4b289367b63ee5fa327b93b9b08cd658ce83f568";
    private static final int MAX_APK_BYTES = 64 * 1024 * 1024;

    final long versionCode;
    final String versionName;

    private IcsRelease(long versionCode, String versionName) {
        this.versionCode = versionCode;
        this.versionName = versionName;
    }

    static PackageInfo installed(Context context, int flags) {
        try {
            return context.getPackageManager().getPackageInfo(PACKAGE, flags);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
    }

    static IcsRelease check(Context context) throws IOException, JSONException {
        PackageInfo installed = installed(context, PackageManager.GET_SIGNING_CERTIFICATES);
        if (installed != null && !isFdroidBuild(installed)) {
            throw new IOException("Installed ICSx5 was not signed by F-Droid");
        }
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        download("/api/v1/packages/" + PACKAGE, body, 128 * 1024, 30_000);
        JSONObject details = new JSONObject(new String(body.toByteArray(), StandardCharsets.UTF_8));
        long suggested = details.getLong("suggestedVersionCode");
        if (!PACKAGE.equals(details.getString("packageName")) || suggested <= 0) {
            throw new IOException("Unexpected F-Droid package information");
        }
        if (installed != null && installed.getLongVersionCode() >= suggested) {
            return null;
        }
        JSONArray versions = details.getJSONArray("packages");
        for (int i = 0; i < versions.length(); i++) {
            JSONObject version = versions.getJSONObject(i);
            if (version.getLong("versionCode") == suggested) {
                return new IcsRelease(suggested, version.getString("versionName"));
            }
        }
        throw new IOException("F-Droid recommended version is missing");
    }

    void install(Context context) throws IOException {
        File apk = File.createTempFile("icsx5-", ".apk", context.getCacheDir());
        try {
            try (OutputStream output = new FileOutputStream(apk)) {
                download("/repo/" + PACKAGE + "_" + versionCode + ".apk", output, MAX_APK_BYTES, 120_000);
            }
            PackageInfo candidate = context.getPackageManager().getPackageArchiveInfo(
                    apk.getPath(), PackageManager.GET_SIGNING_CERTIFICATES);
            if (candidate == null || !PACKAGE.equals(candidate.packageName)
                    || candidate.getLongVersionCode() != versionCode || !versionName.equals(candidate.versionName)
                    || candidate.applicationInfo.minSdkVersion > Build.VERSION.SDK_INT || !isFdroidBuild(candidate)) {
                throw new IOException("ICSx5 APK package, version, SDK or signer did not match");
            }
            PackageInfo existing = installed(context, PackageManager.GET_SIGNING_CERTIFICATES);
            if (existing != null && (!isFdroidBuild(existing) || existing.getLongVersionCode() >= versionCode)) {
                throw new IOException("ICSx5 was already installed or uses a different signer");
            }
            ApkInstall.submit(context, apk, PACKAGE, UpdateResult.ICS_INSTALL);
        } finally {
            apk.delete();
        }
    }

    static boolean isFdroidBuild(PackageInfo info) {
        if (info.signingInfo == null) {
            return false;
        }
        Signature[] signers = info.signingInfo.getApkContentsSigners();
        if (signers.length != 1) {
            return false;
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(signers[0].toByteArray());
            StringBuilder hex = new StringBuilder();
            for (byte value : digest) {
                hex.append(String.format(Locale.ROOT, "%02x", value & 0xff));
            }
            return SIGNER.contentEquals(hex);
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    private static void download(String path, OutputStream output, int limit, long timeout) throws IOException {
        HttpsURLConnection connection = (HttpsURLConnection) new URL(REPOSITORY + path).openConnection();
        connection.setConnectTimeout(10_000);
        connection.setReadTimeout(12_000);
        connection.setInstanceFollowRedirects(false);
        long deadline = SystemClock.elapsedRealtime() + timeout;
        try {
            int status = connection.getResponseCode();
            if (status != 200) {
                throw new IOException("F-Droid HTTP " + status);
            }
            try (InputStream input = connection.getInputStream()) {
                int total = 0;
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    total += count;
                    if (total > limit || SystemClock.elapsedRealtime() >= deadline
                            || Thread.currentThread().isInterrupted()) {
                        throw new IOException("F-Droid download size or time limit exceeded, or cancelled");
                    }
                    output.write(buffer, 0, count);
                }
            }
        } finally {
            connection.disconnect();
        }
    }
}
