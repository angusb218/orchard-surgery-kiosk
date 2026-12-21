# Orchard Surgery demo tablet (kiosk app)

An Android app that locks a tablet to the Orchard Surgery website and the online
appointment form, for showing patients how to use them.

## What it does

- **Two big buttons at the top: "Our Website" and "Book an Appointment".** Each press
  throws the browser away and starts a fresh one. Cookies, cache, site storage, saved
  form data, history and sign-ins are all wiped. There is also a **Back** button.
- **Only the two sites can be opened.** Any other link, including NHS 111, Facebook,
  phone or email links, downloads and file uploads, is refused with a short message.
- **NHS login and SystmOnline/Airmid sign-in can't be used.** On the live form (checked
  in December 2026) these are the **"Continue to NHS login"** and **"Continue with
  SystmOnline"** buttons. This is done in three ways:
  1. On the page, those buttons, and anything else that mentions NHS login or Airmid,
     are greyed out, marked "(not available on this tablet)", and ignore taps. Patients
     see: *"Signing in (NHS login, SystmOnline or Airmid) isn't available on this demo
     tablet. Please carry on with the form without logging in."*
  2. If a tap gets through anyway, the app refuses to open NHS login, Airmid, or the
     form's own SystmOnline sign-in page (`systmonline.tpp-uk.com/2/Login`).
  3. Background requests to those services are also refused.
- **Real submissions are allowed.** Patients can send a genuine request through the
  form, so reception should know that requests may come from the demo tablet.
- **Inactivity reset after 5 minutes.** After 4½ minutes untouched, an "Are you still
  there?" message appears. If nobody responds, the screen is wiped and returns to the
  website. Typing on the keyboard counts as activity.
- **Automatic Wi-Fi sign-in.** Every 30 seconds the app checks in the background that
  the internet really works. When the NHS Wi-Fi signs the tablet out, the app opens
  the Wi-Fi sign-in page in a hidden browser, ticks the tick box, presses **Sign in**
  and checks again. Patients normally see nothing. If a page fails to load in the
  meantime, they see "Connecting to the internet…" and the page reloads by itself
  once the tablet is back online. If signing in keeps failing, a yellow banner asks
  patients to fetch a member of staff.
- **NHS App button (optional):** once the NHS App is installed, an **📱 NHS App** button
  opens the real NHS App inside the lock, so you can demonstrate it with your test
  patient. See **The NHS App button** below.
- **Updates itself:** every night at about 2am, or on demand from the staff menu,
  it installs any newer version published on GitHub.
- **Privacy:** screenshots are blocked, Android autofill is switched off inside the
  app, and nothing is saved between sessions.

## Staff menu

Hold down the small **"Orchard Surgery"** label at the top right for **5 seconds**,
then enter the PIN. **The default PIN is `2468`. Change it straight away from the menu.**

The menu shows the internet status, the last automatic Wi-Fi sign-in, the app version
and the last update check, and lets staff:

- unlock the tablet (leave kiosk mode) and lock it again. The lock also **turns back on
  by itself 5 minutes after unlocking**, with a one-minute warning, even if staff are in
  Settings at the time.
- open Wi-Fi settings
- show the Wi-Fi sign-in page and sign in by hand
- retry the automatic Wi-Fi sign-in
- clear everything now
- **check for updates** (and install one straight away if there is one)
- NHS App: install it, allow its "Back" button, and sign it out and wipe its data
- change the staff PIN
- remove device owner (needed before uninstalling)

**To turn the lock back on early:** press the Home button to get back to the kiosk, open
the staff menu and tap **Turn kiosk lock back on**. Restarting the tablet also turns it
back on.

## The NHS App button

The kiosk can open the real NHS App so you can demonstrate it, for example with your
test patient. The NHS App runs inside the kiosk lock:

- The NHS App is the only other app that can open. Links in it that would open a web
  browser, phone or email do nothing.
- A floating **◀ Back to Orchard Surgery** button sits over the NHS App, near the
  bottom. The tablet's Home button also returns to the kiosk.
- **After 5 minutes untouched**, the button counts down for the last 30 seconds, then
  the tablet returns to the kiosk and wipes the browser, the same as elsewhere.
- **Every time someone returns to the kiosk, the NHS App is closed, which signs it
  out.** This protects patients: if someone signs out the test patient and signs in
  with their own NHS login, their record isn't left open for the next person. The
  catch is that **staff sign the test patient in again for each demonstration**, which
  may include a security code sent to the test patient's phone or email. To keep it
  signed in between demos, set `NHS_APP_CLOSE_ON_RETURN = false` in `Config.java`.
- **Staff menu → NHS App: sign out and wipe its data** clears everything the NHS App has
  stored, for example after a patient has signed in as themselves.

**Setting it up (once):**

1. Add a Google account so the Play Store works (step 9 of the computer method). Use a
   practice account, not a personal one.
2. Staff menu → **NHS App: install from the Play Store**, and install it. Press Home to
   return to the kiosk. The **📱 NHS App** button now appears in the top bar.
3. Staff menu → **NHS App: allow the 'Back to Orchard Surgery' button**. Switch on
   **Allow permission**, then press Home. Without this, patients can still get back with
   the Home button, but the kiosk can't tell whether they are still using the NHS App,
   so it returns to the kiosk after 15 minutes regardless.
4. Staff menu → **Turn kiosk lock back on**.
5. Test it: tap **📱 NHS App**, sign in as the test patient, try the floating button and
   the Home button, and leave it untouched for 5 minutes.

**Check during testing:** if signing in to the NHS App on the tablet tries to open a web
browser and nothing happens, the lock is blocking it. In that case, add the browser's
package name (Chrome is `com.android.chrome`) to `EXTRA_LOCK_TASK_PACKAGES` in
`Config.java`. Be aware this lets patients reach that browser from inside the NHS App.

## Setting up the tablet with a QR code (no computer needed)

This is the easiest way to set up the full kiosk lock. A freshly reset tablet scans a QR
code, downloads the app and locks itself to it.

**Ready to use:**

- **Setup QR code:** [`download/setup-qr.png`](download/setup-qr.png). Show it on any
  screen or print it.
- **The app it downloads:**
  `https://raw.githubusercontent.com/angusb218/orchard-surgery-kiosk/main/download/OrchardKiosk.apk`

![Setup QR code](download/setup-qr.png)

**You also need a Wi-Fi network without a sign-in page** for the few minutes of setup,
such as a phone's hotspot. The NHS Wi-Fi sign-in page would stop the download. To have
the tablet join a hotspot by itself, make a private copy of the QR code that includes
its name and password, and don't upload that copy:
```bash
python3 make-setup-qr.py https://raw.githubusercontent.com/angusb218/orchard-surgery-kiosk/main/download/OrchardKiosk.apk "Hotspot name" "password"
```

Steps:

1. **Before resetting, remove any Google account** from the tablet (*Settings → Accounts
   and backup → Manage accounts*). Otherwise, after the reset, the tablet will demand
   that account's password ("Factory Reset Protection").
2. **Factory reset:** *Settings → General management → Reset → Factory data reset*.
3. On the first **Welcome** screen, **tap the same spot 6 times quickly**. A QR code
   scanner opens. (If the tablet asks to connect to Wi-Fi first, connect to the hotspot.)
4. **Scan `setup-qr.png`.** Follow the screens. The tablet says it belongs to your
   organisation, downloads the app and finishes setting up.
5. The tablet opens straight into the kiosk app. Use the staff menu to change the PIN
   from the default `2468`.
6. **Connect to the NHS Wi-Fi:** staff menu → **Open Wi-Fi settings**, choose the NHS
   network, sign in on its page once, then staff menu → **Turn kiosk lock back on**. From
   now on the app signs itself back in.
7. Do the **Samsung tidy-up**, **browser engine updates** and **Wi-Fi tips** from steps 4
   and 9 of the computer method below. Use staff menu → **Unlock tablet** to reach
   Settings, then turn the lock back on.

The QR code always installs the newest published version, and stays valid for every
update. See **Updating the app** below.

If the 6 taps don't open a scanner, or the setup reports an error, use the computer
method below instead.

## Setting up the tablet with a computer (Samsung Galaxy Tab A7 Lite, about 30 minutes)

You need a computer with the Android `adb` tool
([Platform Tools](https://developer.android.com/tools/releases/platform-tools)) and a
USB-C data cable. On Windows, also install Samsung's
[Android USB Driver](https://developer.samsung.com/android-usb-driver) so the computer
can see the tablet. The app works on any Android version the A7 Lite runs (11 or newer).
Menu names below are from Samsung's One UI and can differ slightly between versions.

1. **Before resetting, remove any Google account** from the tablet (*Settings → Accounts
   and backup → Manage accounts*). If you don't, after the reset the tablet will demand
   that account's password ("Factory Reset Protection").
2. **Factory reset:** *Settings → General management → Reset → Factory data reset*.
3. **First-time setup:** connect to the NHS Wi-Fi (sign in on its page when asked). Tap
   **Skip** for the Google account and **Skip** for the Samsung account. Don't add any
   account, because Android refuses step 6 if one is on the tablet.
4. **Samsung tidy-up** (all optional, but recommended):
   - **Keyboard privacy:** *Settings → General management → Samsung Keyboard settings*.
     Turn off **Predictive text**, then use *Reset to default settings → Erase
     personalised predictions*. This stops the keyboard learning and suggesting names or
     medical words that patients have typed.
   - **Wi-Fi:** *Settings → Connections → Wi-Fi*, tap the cog next to the NHS network
     and make sure **Auto reconnect** is on. If the tablet has a SIM slot (LTE model),
     go to *⋮ → Intelligent Wi-Fi* and turn off **Switch to mobile data**.
   - **Battery:** the app keeps the screen on, so keep the tablet on a charger or stand.
     If *Settings → Battery → More battery settings* has **Protect battery** (limits
     charging to 85%), turn it on; it extends battery life on an always-plugged tablet.
   - **Updates:** run *Settings → Software update* now, while it's easy.
5. **Turn on USB debugging:** go to *Settings → About tablet → Software information* and
   tap **Build number** 7 times. Then go to *Settings → Developer options* and turn on
   **USB debugging**. Connect the cable and tap **Allow** on the tablet when asked.
6. On the computer, run:
   ```bash
   adb install OrchardKiosk.apk
   ```
   ```bash
   adb shell dpm set-device-owner com.orchardsurgery.kiosk/.KioskAdminReceiver
   ```
   The second command should say `Success: Device owner set`. If it says there are
   already accounts on the device, check *Settings → Accounts and backup → Manage
   accounts*, remove what is there, and try again.
7. Open **Orchard Surgery Demo** from the apps screen. From now on it is the tablet's
   home screen, starts when the tablet switches on, and can't be left without the staff
   PIN. The home and recent-apps buttons, the notification shade and the power menu are
   disabled, and the screen stays on while the tablet is charging.
8. Change the staff PIN from the staff menu (the default is `2468`).
9. **Keep the built-in browser engine updated (recommended).** The pages are shown by
   Android's built-in browser engine ("Android System WebView"), which updates through
   the Play Store, and the Play Store needs a Google account. Now that the app is set up,
   you can safely add one:
   - Staff menu → **Unlock tablet**.
   - Open *Settings → Accounts and backup → Manage accounts → Add account → Google*, and
     sign in with a practice account (not a personal one; check your IT policy).
   - Open Play Store → profile picture → *Settings → Network preferences → Auto-update
     apps → Over Wi-Fi only*.
   - Staff menu → **Turn kiosk lock back on** (or restart the tablet).
10. (Optional) Turn off USB debugging in *Developer options*. You'll need it again to
   install app updates.

**Screen orientation:** the top bar fits upright or sideways. Held upright, the Back
button shrinks to an arrow and the button text gets smaller. To fix the screen one way,
set the rotation in the quick settings before step 7.

**Quick trial without a factory reset:** install the app (step 6, first command only)
and open it. The tablet should offer to pin the app; leaving it then needs the tablet's
own PIN. If it doesn't offer, turn on *Settings → Security and privacy → More security
settings → Pin app* (called *Biometrics and security → Other security settings → Pin
windows* on older versions) and open the app again. This is weaker than the full lock,
and Samsung's own Wi-Fi sign-in page can still pop up over it, but it's fine for trying
the app out.

## Updating the app

Updates are automatic from start to finish:

1. **Change the code on GitHub**, for example by editing `src/com/orchardsurgery/kiosk/Config.java`
   with the ✏️ button on the GitHub website and committing to `main`.
2. **GitHub builds it** (the *Actions* tab, "Build and publish app", takes about two
   minutes). It signs the app with your key, checks the signature matches the one the
   tablets were set up with, and publishes it to `download/` with a new version number.
3. **The tablet installs it**, either:
   - **every night at about 2am**, by itself, if it's switched on, connected to the
     internet and nobody is using it (the tablet stays on while charging, so leave it
     on charge overnight), or
   - **straight away**: staff menu → **Check for updates**.

   Installing takes a few seconds. The app closes, updates and reopens by itself.
   Android only accepts an update signed with the same key as the installed app, so
   nobody else can push a fake version.

If the tablet is off at 2am, it checks the following night. The staff menu shows the
result of the last check.

**Computer fallback:** with the tablet connected by USB, run:
```bash
adb install -r download/OrchardKiosk.apk
```

### Automatic builds: one-time setup

GitHub needs a copy of the signing key to sign the builds. It's kept as an encrypted
"secret" that nobody can read back, not even you, and is never in the public files.

1. On GitHub, open the repository's **Settings → Secrets and variables → Actions →
   New repository secret**.
2. Name: `KIOSK_KEYSTORE_BASE64`. Secret: paste the entire contents of
   `orchard-kiosk.keystore.base64.txt` (the signing key written out as text).
3. Click **Add secret**, then open the **Actions** tab → **Build and publish app** →
   **Run workflow** to check it works.

Until the secret is added, the build is skipped with a warning. Nothing breaks.

**Keep your own copy of `orchard-kiosk.keystore` somewhere safe too.** GitHub won't give
the secret back. Without the key, no update can be installed over the existing app, and
each tablet would need a factory reset and a new QR code.

## Removing the app

Use **Staff menu → Remove device owner**, then uninstall the app as normal.

## Checking it on the real sites (do this before patients use it)

The blocking was written without access to the live pages, so check it on the tablet:

1. Tap **Book an Appointment** and go through the form. Confirm that the NHS login and
   Airmid options are greyed out and that tapping them shows the message.
2. Go through the website. If a genuine page of the surgery site shows "This tablet
   can only show the Orchard Surgery website…", add its address to `ALLOWED_HOSTS` in
   `Config.java` and rebuild.
3. **Wi-Fi test:** in Wi-Fi settings, forget the NHS Wi-Fi network and reconnect, which
   brings the sign-in page back. Open the app and check that it signs itself back in
   within about a minute. The staff menu shows what it pressed. If it pressed the wrong
   thing or nothing, change `PORTAL_BUTTON_PATTERNS` in `Config.java`.

If something needs fine-tuning, set `ALLOW_REMOTE_DEBUGGING = true` in `Config.java`.
Then open `chrome://inspect` in Chrome on a computer connected by USB to see the
tablet's pages. Set it back to `false` afterwards.

## Changing settings

Everything adjustable is in `src/com/orchardsurgery/kiosk/Config.java`, with comments:
the addresses, allowed sites, blocked words, the 5-minute timeout, Wi-Fi check timing,
sign-in button words, the default PIN and the patient messages.

## Building

On Ubuntu 24.04, install the tools:
```bash
sudo apt install openjdk-17-jdk aapt android-framework-res dalvik-exchange apksigner zipalign
```
Then build:
```bash
./build.sh
```
This produces `OrchardKiosk.apk` and copies it, with `version.json`, to `download/`. The
version number is the number of commits in the repository, so every new build is
newer than the last. The first build downloads the Android API 34 class library from
Maven Central. You only need this for building on your own computer; GitHub normally
does it for you (see **Updating the app**).

**The signing key is not in this repository, on purpose.** Put your saved copy at
`signing/orchard-kiosk.keystore` before building. If it's missing, the build makes a new
key, and an app built with a new key can't update tablets already set up, and won't
match the QR code. To start again with a new key, run `make-setup-qr.py` again and
reset the tablets.

## Limits worth knowing

- If TPP renames or restyles the login buttons, the on-screen greying may stop matching
  (the settings are `BLOCKED_BUTTON_SELECTOR` and `BLOCKED_BUTTON_PATTERN`). The address blocking still stops NHS login and Airmid from opening.
- If the NHS Wi-Fi sign-in page changes a lot (for example, it starts asking for an
  email address), automatic sign-in may stop working. The yellow banner will then ask
  for staff, who can sign in from the staff menu.
- The "NHS 111 online" and "NHS website" links on the form are refused like any other site.
- Outside the hours when the surgery accepts requests, the form itself says the service
  is unavailable. That message comes from the surgery's settings, not from this app.
- Anything a patient sends through the form is a real request to the practice.
