package com.orchardsurgery.kiosk;

/**
 * Everything you are likely to want to change lives here.
 * After editing, rebuild with ./build.sh and reinstall the APK.
 */
final class Config {
    private Config() {}

    // ---------------------------------------------------------------- pages

    /** Start page, loaded by the "Our Website" button and after an inactivity reset. */
    static final String WEBSITE_URL = "https://www.orchardsurgery-horsham.nhs.uk/";

    /** Loaded by the "Book an Appointment" button. */
    static final String APPOINTMENT_URL =
            "https://systmonline.tpp-uk.com/2/OnlineConsultation?OrgId=H82036";

    /**
     * Sites patients may move between. A host is allowed if it equals one of
     * these or ends with "." + one of these (so subdomains are included).
     * Anything else is refused with a message. Images, fonts and scripts that
     * the pages load in the background are not restricted, only the page itself.
     * If testing shows a genuine part of either site lives on another address,
     * add it here.
     */
    static final String[] ALLOWED_HOSTS = {
            "orchardsurgery-horsham.nhs.uk",
            "systmonline.tpp-uk.com",
    };

    // ------------------------------------------------------- login blocking

    /** Any request at all (page, script, image...) to these hosts is refused. */
    static final String[] BLOCKED_HOSTS = {
            "login.nhs.uk",         // NHS login: auth.login.nhs.uk, access.login.nhs.uk, ...
    };

    /** Any host containing one of these words is refused. */
    static final String[] BLOCKED_HOST_WORDS = {
            "airmid",
    };

    /**
     * A page address matching this (even on an allowed site) is refused,
     * in case the form routes its login buttons through its own address first.
     */
    static final String BLOCKED_PAGE_URL_PATTERN =
            "(?i)(nhs[-_ ]?login|airmid|systmonline\\.tpp-uk\\.com/\\d+/Login(\\?|$|/))";

    /**
     * On-screen buttons, links and options whose text, label, picture text, id
     * or link address matches this are greyed out and ignore taps.
     * (JavaScript regular expression.)
     */
    static final String BLOCKED_BUTTON_PATTERN = "nhs\\s*-?\\s*login|airmid";

    /**
     * Elements blocked by their page markup (CSS selector). As of December 2026 the
     * appointment form's login buttons are "Continue to NHS login" (.nhslogin-button)
     * and "Continue with SystmOnline" (.systmonlinelogin-button, which leads to the
     * SystmOnline / Airmid sign-in).
     */
    static final String BLOCKED_BUTTON_SELECTOR =
            ".nhslogin-button, .systmonlinelogin-button, [class*=airmid], [class*=Airmid]";

    /**
     * Forms whose full submit address matches this are blocked
     * (NHS login, Airmid, and the form's own SystmOnline "Login" page).
     */
    static final String BLOCKED_FORM_ACTION_PATTERN =
            "login\\.nhs\\.uk|airmid|/Login(\\?|$)";

    // ------------------------------------------------------------ inactivity

    /** Clear everything and go back to the website after this long untouched. */
    static final long IDLE_RESET_MS = 5 * 60 * 1000;

    /** Show an "Are you still there?" warning this long before the reset. */
    static final long IDLE_WARNING_MS = 30 * 1000;

    // ------------------------------------------------------- Wi-Fi sign-in

    /**
     * Small addresses that reply "204 No Content" when the internet works.
     * If a Wi-Fi sign-in page is in the way, it answers instead, which is how
     * the tablet knows it has been signed out.
     */
    static final String[] PROBE_URLS = {
            "http://connectivitycheck.gstatic.com/generate_204",
            "http://www.google.com/gen_204",
    };

    /** Opened to bring up the Wi-Fi sign-in page if its address isn't known. */
    static final String PORTAL_TRIGGER_URL = "http://neverssl.com/";

    /** How often to check the internet while everything is working. */
    static final long ONLINE_CHECK_MS = 30 * 1000;

    /** How often to check while there is a problem. */
    static final long PROBLEM_CHECK_MS = 10 * 1000;

    static final int PROBE_TIMEOUT_MS = 6000;

    /** Give up on one automatic sign-in attempt after this long. */
    static final long PORTAL_ATTEMPT_TIMEOUT_MS = 60 * 1000;

    /**
     * Words to look for on the Wi-Fi sign-in page's button, best match first.
     * (JavaScript regular expressions, case is ignored.)
     */
    static final String[] PORTAL_BUTTON_PATTERNS = {
            "sign\\s*-?\\s*in",
            "connect",
            "log\\s*-?\\s*in",
            "get online",
            "go online",
            "start browsing",
            "accept",
            "agree",
            "continue",
            "submit",
    };

    /** Buttons never to press on the Wi-Fi page. */
    static final String PORTAL_AVOID_PATTERN =
            "disconnect|decline|disagree|cancel|forgot|register|create account|sign\\s*up|help";

    /** Tick boxes never to tick on the Wi-Fi page (marketing opt-ins and the like). */
    static final String PORTAL_CHECKBOX_AVOID_PATTERN =
            "market|offer|newsletter|promot|partner|email me|contact me|remember";

    /** Show a "please ask staff" banner after this long without internet. */
    static final long PROBLEM_BANNER_AFTER_MS = 45 * 1000;

    // --------------------------------------------------------------- NHS App

    /**
     * Show an "NHS App" button that opens the real NHS App inside the kiosk lock.
     * The button only appears once the NHS App is installed on the tablet.
     */
    static final boolean SHOW_NHS_APP_BUTTON = true;

    /** The NHS App's Android package name (from its Play Store address). */
    static final String NHS_APP_PACKAGE = "com.nhs.online.nhsonline";

    /**
     * Close the NHS App every time someone goes back to the kiosk, which signs it out.
     * This stops anyone who signs in with their own NHS login from leaving their
     * record open for the next person. The catch is that staff sign the test patient
     * in again for each demonstration. Set to false to keep it open between demos.
     */
    static final boolean NHS_APP_CLOSE_ON_RETURN = true;

    /**
     * Also wipe all the NHS App's stored data on the way back (the strongest privacy
     * option; staff then sign in from scratch every time).
     */
    static final boolean NHS_APP_WIPE_DATA_ON_RETURN = false;

    /**
     * If the "Back to Orchard Surgery" button permission hasn't been given, the kiosk
     * can't see touches in the NHS App, so it returns after this long instead.
     */
    static final long NHS_APP_MAX_MS_WITHOUT_OVERLAY = 15 * 60 * 1000;

    /**
     * Other apps allowed to open from inside the NHS App while locked. Leave empty
     * unless testing shows the NHS App needs one (for example a browser for signing
     * in). Anything listed here can be used freely by patients.
     */
    static final String[] EXTRA_LOCK_TASK_PACKAGES = {};

    // --------------------------------------------------------------- updates

    /** Where new versions are published (GitHub builds them; see .github/workflows). */
    static final String UPDATE_APK_URL =
            "https://raw.githubusercontent.com/angusb218/orchard-surgery-kiosk/main/download/OrchardKiosk.apk";
    static final String UPDATE_VERSION_URL =
            "https://raw.githubusercontent.com/angusb218/orchard-surgery-kiosk/main/download/version.json";

    /**
     * Check for an update every night between this hour and 4 hours later
     * (24-hour clock), once a night, and only while nobody is using the tablet.
     */
    static final int NIGHTLY_UPDATE_HOUR = 2;

    // ----------------------------------------------------------------- staff

    /** After staff unlock the tablet, the kiosk lock comes back on by itself after this long. */
    static final long AUTO_RELOCK_MS = 5 * 60 * 1000;

    /** PIN for the staff menu until staff change it (the staff menu can change it). */
    static final String DEFAULT_STAFF_PIN = "2468";

    /** Hold the "Orchard Surgery" label at the top right this long for the staff menu. */
    static final long STAFF_HOLD_MS = 5000;

    /**
     * Lets a computer inspect the pages over USB (chrome://inspect) to fine-tune
     * the blocking. Leave false on the tablet patients use.
     */
    static final boolean ALLOW_REMOTE_DEBUGGING = false;

    // ------------------------------------------------------------- messages

    static final String MSG_LOGIN_BLOCKED =
            "Signing in (NHS login, SystmOnline or Airmid) isn't available on this demo tablet. "
            + "Please carry on with the form without logging in.";
    static final String MSG_EXTERNAL_BLOCKED =
            "This tablet can only show the Orchard Surgery website and appointment form.";
    static final String MSG_APP_LINK_BLOCKED =
            "Phone, email and app links can't be opened on this tablet.";
    static final String MSG_DOWNLOAD_BLOCKED = "Downloads aren't available on this tablet.";
    static final String MSG_IDLE_RESET = "The screen was cleared to protect your privacy.";
}
