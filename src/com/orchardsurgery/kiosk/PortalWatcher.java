package com.orchardsurgery.kiosk;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Checks in the background whether the internet really works, or whether the
 * Wi-Fi has signed the tablet out and is showing its sign-in page instead.
 */
final class PortalWatcher {
    private static final String TAG = "PortalWatcher";

    enum State { UNKNOWN, ONLINE, PORTAL, OFFLINE, NO_WIFI }

    interface Listener {
        /** Called on the main thread. portalUrl is set when state is PORTAL. */
        void onConnectivityState(State state, String portalUrl);
    }

    private final ConnectivityManager cm;
    private final Listener listener;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private HandlerThread thread;
    private Handler bg;
    private volatile State state = State.UNKNOWN;
    private volatile long lastCheckAt = 0;

    private final Runnable probeTask = new Runnable() {
        @Override public void run() {
            try {
                probeOnce();
            } catch (Throwable t) {
                Log.w(TAG, "probe failed", t);
            }
            if (bg != null) {
                bg.removeCallbacks(this);
                bg.postDelayed(this, state == State.ONLINE
                        ? Config.ONLINE_CHECK_MS : Config.PROBLEM_CHECK_MS);
            }
        }
    };

    private final ConnectivityManager.NetworkCallback callback =
            new ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(Network n) { checkSoon(1500); }
                @Override public void onLost(Network n) { checkSoon(500); }
                @Override public void onCapabilitiesChanged(Network n, NetworkCapabilities c) {
                    checkSoon(1500);
                }
            };

    PortalWatcher(Context context, Listener listener) {
        this.cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        this.listener = listener;
    }

    State getState() { return state; }
    long getLastCheckAt() { return lastCheckAt; }

    void start() {
        if (thread != null) return;
        thread = new HandlerThread("portal-watcher");
        thread.start();
        bg = new Handler(thread.getLooper());
        try {
            cm.registerNetworkCallback(new NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), callback);
        } catch (RuntimeException e) {
            Log.w(TAG, "could not watch Wi-Fi changes", e);
        }
        bg.post(probeTask);
    }

    void stop() {
        try { cm.unregisterNetworkCallback(callback); } catch (RuntimeException ignored) {}
        if (thread != null) thread.quitSafely();
        thread = null;
        bg = null;
    }

    void checkNow() { checkSoon(0); }

    void checkSoon(long delayMs) {
        Handler h = bg;
        if (h == null) return;
        h.removeCallbacks(probeTask);
        h.postDelayed(probeTask, delayMs);
    }

    /** The Wi-Fi network, even if Android hasn't confirmed it reaches the internet. */
    Network findWifi() {
        for (Network n : cm.getAllNetworks()) {
            NetworkCapabilities c = cm.getNetworkCapabilities(n);
            if (c != null && c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return n;
        }
        return null;
    }

    private void probeOnce() {
        Network wifi = findWifi();
        Network net = wifi != null ? wifi : cm.getActiveNetwork();
        if (net == null) {
            report(State.NO_WIFI, null);
            return;
        }
        Result r = null;
        for (String url : Config.PROBE_URLS) {
            r = probe(net, url);
            if (r.state != State.OFFLINE) break;
        }
        if (r.state == State.OFFLINE) {
            // Android may already know it's a sign-in page even if our check timed out.
            NetworkCapabilities c = cm.getNetworkCapabilities(net);
            if (c != null && c.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)) {
                r = new Result(State.PORTAL, Config.PORTAL_TRIGGER_URL);
            }
        }
        report(r.state, r.portalUrl);
    }

    private static final class Result {
        final State state;
        final String portalUrl;
        Result(State s, String u) { state = s; portalUrl = u; }
    }

    private static Result probe(Network net, String probeUrl) {
        HttpURLConnection c = null;
        try {
            URL url = new URL(probeUrl);
            c = (HttpURLConnection) net.openConnection(url);
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(Config.PROBE_TIMEOUT_MS);
            c.setReadTimeout(Config.PROBE_TIMEOUT_MS);
            c.setUseCaches(false);
            c.setRequestProperty("Cache-Control", "no-cache");
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) OrchardKiosk");
            int code = c.getResponseCode();
            if (code == 204) return new Result(State.ONLINE, null);
            if (code >= 300 && code < 400) {
                String loc = c.getHeaderField("Location");
                if (loc == null || loc.isEmpty()) return new Result(State.PORTAL, probeUrl);
                return new Result(State.PORTAL, new URL(url, loc).toString());
            }
            if (code == 200) {
                // Some networks turn "204" into an empty "200": that still means online.
                InputStream in = c.getInputStream();
                int b = in.read();
                in.close();
                if (b == -1) return new Result(State.ONLINE, null);
            }
            // Something else answered instead of the real address: a sign-in page.
            return new Result(State.PORTAL, probeUrl);
        } catch (IOException e) {
            return new Result(State.OFFLINE, null);
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private void report(final State s, final String portalUrl) {
        state = s;
        lastCheckAt = SystemClock.elapsedRealtime();
        ui.post(new Runnable() {
            @Override public void run() { listener.onConnectivityState(s, portalUrl); }
        });
    }
}
