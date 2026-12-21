package com.orchardsurgery.kiosk;

import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.UserManager;
import android.provider.Settings;
import android.util.Log;

/** The device-owner settings that make the tablet a kiosk. */
final class KioskPolicies {
    private KioskPolicies() {}

    static boolean isDeviceOwner(Context c) {
        DevicePolicyManager dpm = (DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE);
        return dpm != null && dpm.isDeviceOwnerApp(c.getPackageName());
    }

    static void apply(Context c, boolean locked) {
        if (!isDeviceOwner(c)) return;
        DevicePolicyManager dpm = (DevicePolicyManager) c.getSystemService(Context.DEVICE_POLICY_SERVICE);
        ComponentName admin = new ComponentName(c, KioskAdminReceiver.class);
        try {
            dpm.setLockTaskPackages(admin, new String[]{c.getPackageName()});
            if (Build.VERSION.SDK_INT >= 28) {
                // No home, recent apps, notifications or power menu; keep the battery/Wi-Fi icons.
                dpm.setLockTaskFeatures(admin, DevicePolicyManager.LOCK_TASK_FEATURE_SYSTEM_INFO);
            }
            IntentFilter home = new IntentFilter(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            home.addCategory(Intent.CATEGORY_DEFAULT);
            dpm.addPersistentPreferredActivity(admin, home, new ComponentName(c, KioskActivity.class));
            dpm.setKeyguardDisabled(admin, true);
            dpm.setStatusBarDisabled(admin, locked);
            dpm.setGlobalSetting(admin, Settings.Global.STAY_ON_WHILE_PLUGGED_IN, "7");
            dpm.addUserRestriction(admin, UserManager.DISALLOW_SAFE_BOOT);
            dpm.addUserRestriction(admin, UserManager.DISALLOW_ADD_USER);
        } catch (RuntimeException e) {
            Log.w("OrchardKiosk", "could not apply kiosk settings", e);
        }
    }

    /** Opens the kiosk screen (used straight after QR-code setup). */
    static void launch(Context c) {
        c.startActivity(new Intent(c, KioskActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
