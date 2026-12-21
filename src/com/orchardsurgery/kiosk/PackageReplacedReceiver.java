package com.orchardsurgery.kiosk;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Reopens the kiosk straight after the app has updated itself. */
public class PackageReplacedReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction())) return;
        context.getSharedPreferences("kiosk", Context.MODE_PRIVATE).edit()
                .putString("last_update_result", "Updated to version "
                        + Updater.installedVersionName(context) + ".").apply();
        KioskPolicies.apply(context, true);
        KioskPolicies.launch(context);
    }
}
