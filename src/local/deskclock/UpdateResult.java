package local.deskclock;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.PowerManager;
import android.util.Log;
import android.widget.Toast;

public final class UpdateResult extends BroadcastReceiver {
    static final String ICS_INSTALL = "local.deskclock.ICS_INSTALL";

    @Override
    public void onReceive(Context context, Intent intent) {
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        boolean companion = ICS_INSTALL.equals(intent.getAction());
        if (status == PackageInstaller.STATUS_SUCCESS) {
            if (!companion && context.getSystemService(PowerManager.class).isInteractive()) {
                // Replacing the home app can briefly uncover the previous activity.
                context.startActivity(new Intent(context, ClockActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
            Toast.makeText(context, companion ? "ICSx⁵をインストールしました" : "置き時計を更新しました",
                    Toast.LENGTH_LONG).show();
            return;
        }
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            int id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1);
            if (id >= 0) {
                try {
                    context.getPackageManager().getPackageInstaller().abandonSession(id);
                } catch (IllegalStateException | SecurityException ignored) {
                    // The system may already have closed the session.
                }
            }
        }
        Log.w("DeskClockUpdate", "Install status: " + status + " "
                + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
        Toast.makeText(context, companion ? "ICSx⁵をインストールできませんでした"
                : "更新をインストールできませんでした", Toast.LENGTH_LONG).show();
    }
}
