#!/usr/bin/env python3
"""Makes the QR code that sets up a factory-reset tablet with no computer or adb.

Usage:
  python3 make-setup-qr.py APK_DOWNLOAD_URL [WIFI_NAME WIFI_PASSWORD]

The published download address is:
  https://raw.githubusercontent.com/angusb218/orchard-surgery-kiosk/main/download/OrchardKiosk.apk

APK_DOWNLOAD_URL must be an https address that downloads OrchardKiosk.apk directly.
The Wi-Fi details are optional. Use a network WITHOUT a sign-in page (for example a
phone hotspot), because the tablet must download the app during setup.
Writes download/setup-qr.png and download/setup-qr.json.
"""
import base64, hashlib, json, os, subprocess, sys, zipfile

import qrcode

here = os.path.dirname(os.path.abspath(__file__))
apk = os.path.join(here, "download", "OrchardKiosk.apk")
if len(sys.argv) not in (2, 4) or not sys.argv[1].startswith("https://"):
    sys.exit(__doc__)

# Fingerprint of the certificate the APK is signed with (stays the same for every update).
out = subprocess.run(["apksigner", "verify", "--print-certs", apk],
                     capture_output=True, text=True, check=True).stdout
hexdigest = next(l.split(":")[-1].strip() for l in out.splitlines()
                 if "certificate SHA-256 digest" in l)
checksum = base64.urlsafe_b64encode(bytes.fromhex(hexdigest)).decode().rstrip("=")

cfg = {
    "android.app.extra.PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME":
        "com.orchardsurgery.kiosk/com.orchardsurgery.kiosk.KioskAdminReceiver",
    "android.app.extra.PROVISIONING_DEVICE_ADMIN_PACKAGE_DOWNLOAD_LOCATION": sys.argv[1],
    "android.app.extra.PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM": checksum,
    # Keep Play Store etc., so the built-in browser engine (WebView) can still update.
    "android.app.extra.PROVISIONING_LEAVE_ALL_SYSTEM_APPS_ENABLED": True,
}
if len(sys.argv) == 4:
    cfg["android.app.extra.PROVISIONING_WIFI_SSID"] = sys.argv[2]
    cfg["android.app.extra.PROVISIONING_WIFI_PASSWORD"] = sys.argv[3]
    cfg["android.app.extra.PROVISIONING_WIFI_SECURITY_TYPE"] = "WPA"

text = json.dumps(cfg, indent=1)
open(os.path.join(here, "download", "setup-qr.json"), "w").write(text)
qrcode.make(text, box_size=8, border=4).save(os.path.join(here, "download", "setup-qr.png"))
print(text)
print("\nWrote download/setup-qr.png")
