package com.orchardsurgery.kiosk;

import android.app.Activity;
import android.os.Bundle;

/**
 * Run by Android at the end of QR-code setup (Android 12+): applies the kiosk settings,
 * including making this app the home screen, so the tablet opens straight into it.
 */
public class PolicyComplianceActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        KioskPolicies.apply(this, true);
        setResult(RESULT_OK);
        finish();
    }
}
