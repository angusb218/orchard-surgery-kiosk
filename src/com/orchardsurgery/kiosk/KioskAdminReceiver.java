package com.orchardsurgery.kiosk;

import android.app.admin.DeviceAdminReceiver;
import android.content.Context;
import android.content.Intent;

/** Needed so the app can be made "device owner", which unlocks full kiosk mode. */
public class KioskAdminReceiver extends DeviceAdminReceiver {
    /** QR-code setup has finished (this is the signal on Android 8-11). */
    @Override
    public void onProfileProvisioningComplete(Context context, Intent intent) {
        KioskPolicies.apply(context, true);
        KioskPolicies.launch(context);
    }
}
