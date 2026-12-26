package local.deskclock;

import android.app.admin.DeviceAdminReceiver;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;

public final class ClockAdmin extends DeviceAdminReceiver {
    static ComponentName component(Context context) {
        return new ComponentName(context, ClockAdmin.class);
    }

    static DevicePolicyManager manager(Context context) {
        return context.getSystemService(DevicePolicyManager.class);
    }

    static boolean isOwner(Context context) {
        return manager(context).isDeviceOwnerApp(context.getPackageName());
    }
}
