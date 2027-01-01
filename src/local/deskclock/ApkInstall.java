package local.deskclock;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

final class ApkInstall {
    // PendingIntent.FLAG_MUTABLE, added after our compile SDK (28).
    private static final int FLAG_MUTABLE = 1 << 25;

    static synchronized void submit(Context context, File apk, String packageName, String resultAction)
            throws IOException {
        if (!ClockAdmin.isOwner(context)) {
            throw new SecurityException("Device owner required");
        }
        PackageInstaller installer = context.getPackageManager().getPackageInstaller();
        if (!installer.getMySessions().isEmpty()) {
            throw new IOException("An installation session already exists");
        }
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(packageName);
        params.setSize(apk.length());
        int id = installer.createSession(params);
        boolean committed = false;
        try (PackageInstaller.Session session = installer.openSession(id)) {
            try (InputStream input = new FileInputStream(apk);
                 OutputStream output = session.openWrite("base.apk", 0, apk.length())) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (Thread.currentThread().isInterrupted()) {
                        throw new IOException("Installation cancelled");
                    }
                    output.write(buffer, 0, count);
                }
                session.fsync(output);
            }
            Intent result = new Intent(context, UpdateResult.class).setAction(resultAction);
            // The system supplies the result as fill-in extras on this explicit intent.
            int flags = Build.VERSION.SDK_INT >= 31 ? FLAG_MUTABLE : 0;
            PendingIntent callback = PendingIntent.getBroadcast(context, id, result, flags);
            session.commit(callback.getIntentSender());
            committed = true;
        } finally {
            if (!committed) {
                installer.abandonSession(id);
            }
        }
    }
}
