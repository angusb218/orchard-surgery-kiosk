package com.orchardsurgery.kiosk;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Downloads and installs a newer version of the app from GitHub.
 *
 * As device owner the app may install its own updates without asking anyone.
 * Android only accepts the update if it is signed with the same key as the
 * installed app, so nobody else can push a fake version.
 */
final class Updater {
    private static final String TAG = "OrchardKioskUpdate";

    interface Callback {
        /** Called on the main thread. done is true for the last message of a check. */
        void onUpdateStatus(String message, boolean done);
    }

    /** Lets the install-result receiver report back to the screen, if it's open. */
    static volatile Callback resultListener;

    private final Context ctx;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile boolean busy = false;

    Updater(Context context) {
        ctx = context.getApplicationContext();
    }

    boolean isBusy() { return busy; }

    static long installedVersionCode(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return versionCode(pi);
        } catch (PackageManager.NameNotFoundException e) {
            return 0;
        }
    }

    static String installedVersionName(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "?";
        }
    }

    @SuppressWarnings("deprecation")
    private static long versionCode(PackageInfo pi) {
        return Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
    }

    /** Checks GitHub and installs a newer version if there is one. Runs in the background. */
    void checkAndInstall(final Callback cb) {
        if (busy) {
            post(cb, "An update check is already running.", true);
            return;
        }
        busy = true;
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    checkThenInstall(cb);
                } catch (Exception e) {
                    Log.w(TAG, "update failed", e);
                    post(cb, "Update failed: " + e.getMessage(), true);
                } finally {
                    busy = false;
                }
            }
        }, "updater").start();
    }

    private void checkThenInstall(Callback cb) throws Exception {
        post(cb, "Checking for updates…", false);
        String stamp = "?t=" + System.currentTimeMillis();
        JSONObject latest = new JSONObject(new String(
                fetch(Config.UPDATE_VERSION_URL + stamp), "UTF-8"));
        long latestCode = latest.getLong("versionCode");
        String latestName = latest.optString("versionName", String.valueOf(latestCode));
        long current = installedVersionCode(ctx);
        if (latestCode <= current) {
            post(cb, "The app is up to date (version " + installedVersionName(ctx) + ").", true);
            return;
        }

        post(cb, "Downloading version " + latestName + "…", false);
        File apk = new File(ctx.getCacheDir(), "update.apk");
        OutputStream out = new FileOutputStream(apk);
        try {
            out.write(fetch(Config.UPDATE_APK_URL + stamp));
        } finally {
            out.close();
        }

        // Make sure the download really is a newer copy of this app before installing.
        PackageInfo info = ctx.getPackageManager().getPackageArchiveInfo(apk.getPath(), 0);
        if (info == null || !ctx.getPackageName().equals(info.packageName)) {
            throw new IOException("the downloaded file isn't this app");
        }
        if (versionCode(info) <= current) {
            post(cb, "GitHub hasn't finished publishing version " + latestName
                    + " yet. Try again in a few minutes.", true);
            return;
        }

        post(cb, "Installing version " + latestName + ". The app will restart in a moment.", false);
        install(apk);
    }

    private void install(File apk) throws IOException {
        PackageInstaller installer = ctx.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(ctx.getPackageName());
        if (Build.VERSION.SDK_INT >= 31) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        }
        int id = installer.createSession(params);
        PackageInstaller.Session session = installer.openSession(id);
        try {
            OutputStream out = session.openWrite("app.apk", 0, apk.length());
            InputStream in = new FileInputStream(apk);
            try {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                session.fsync(out);
            } finally {
                in.close();
                out.close();
            }
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
            PendingIntent result = PendingIntent.getBroadcast(ctx, id,
                    new Intent(ctx, UpdateStatusReceiver.class), flags);
            session.commit(result.getIntentSender());
        } catch (IOException | RuntimeException e) {
            session.abandon();
            throw e;
        } finally {
            session.close();
        }
    }

    private static byte[] fetch(String address) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        try {
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setUseCaches(false);
            c.setRequestProperty("Cache-Control", "no-cache");
            int code = c.getResponseCode();
            if (code != 200) throw new IOException("the server answered " + code);
            InputStream in = c.getInputStream();
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] b = new byte[65536];
            int n;
            while ((n = in.read(b)) > 0) buf.write(b, 0, n);
            in.close();
            return buf.toByteArray();
        } finally {
            c.disconnect();
        }
    }

    private void post(final Callback cb, final String msg, final boolean done) {
        Log.i(TAG, msg);
        if (cb == null) return;
        ui.post(new Runnable() {
            @Override public void run() { cb.onUpdateStatus(msg, done); }
        });
    }
}
