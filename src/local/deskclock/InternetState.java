package local.deskclock;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;

final class InternetState {
    private final ConnectivityManager manager;
    private ConnectivityManager.NetworkCallback callback;
    private Network network;
    private boolean ready;

    InternetState(Context context) {
        manager = context.getSystemService(ConnectivityManager.class);
    }

    boolean isReady() {
        return ready;
    }

    void start(Runnable changed) {
        callback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onCapabilitiesChanged(Network current, NetworkCapabilities capabilities) {
                if (callback == this) {
                    network = current;
                    update(isInternet(capabilities), changed);
                }
            }

            @Override
            public void onLost(Network lost) {
                if (callback == this && lost.equals(network)) {
                    network = null;
                    update(false, changed);
                }
            }
        };
        manager.registerDefaultNetworkCallback(callback, new Handler(Looper.getMainLooper()));
        network = manager.getActiveNetwork();
        ready = network != null && isInternet(manager.getNetworkCapabilities(network));
    }

    void stop() {
        manager.unregisterNetworkCallback(callback);
        callback = null;
        network = null;
        ready = false;
    }

    private static boolean isInternet(NetworkCapabilities capabilities) {
        return capabilities != null && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
    }

    private void update(boolean available, Runnable changed) {
        if (ready != available) {
            ready = available;
            changed.run();
        }
    }
}
