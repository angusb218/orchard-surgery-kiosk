package com.orchardsurgery.kiosk;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.util.Log;

/** Receives the result of installing an update. */
public class UpdateStatusReceiver extends BroadcastReceiver {
    @Override
    @SuppressWarnings("deprecation")
    public void onReceive(Context context, Intent intent) {
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        String detail = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
        Log.i("OrchardKioskUpdate", "install status " + status + " " + detail);
        String message;
        switch (status) {
            case PackageInstaller.STATUS_PENDING_USER_ACTION:
                // Only happens if the app isn't device owner: Android asks staff to confirm.
                Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                if (confirm != null) {
                    confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    context.startActivity(confirm);
                }
                return;
            case PackageInstaller.STATUS_SUCCESS:
                // Normally never seen: the app restarts as soon as the update is in place.
                message = "Update installed.";
                break;
            default:
                message = "The update couldn't be installed"
                        + (detail != null ? ": " + detail : ".");
        }
        context.getSharedPreferences("kiosk", Context.MODE_PRIVATE).edit()
                .putString("last_update_result", message).apply();
        Updater.Callback l = Updater.resultListener;
        if (l != null) l.onUpdateStatus(message, true);
    }
}
