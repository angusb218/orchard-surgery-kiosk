package com.orchardsurgery.kiosk;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.UserManager;
import android.provider.Settings;
import android.text.InputType;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.DownloadListener;
import android.webkit.GeolocationPermissions;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.SslErrorHandler;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebStorage;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebViewDatabase;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.regex.Pattern;

public class KioskActivity extends Activity implements PortalWatcher.Listener {
    private static final String TAG = "OrchardKiosk";

    private static final int NHS_BLUE = 0xFF005EB8;
    private static final int NHS_DARK_BLUE = 0xFF003087;
    private static final int NHS_GREEN = 0xFF007F3B;
    private static final int NHS_DARK_GREY = 0xFF425563;
    private static final int NHS_PALE_GREY = 0xFFE8EDEE;
    private static final int NHS_WARM_YELLOW = 0xFFFFB81C;
    private static final int NHS_TEXT = 0xFF212B32;

    private static final Pattern BLOCKED_PAGE = Pattern.compile(Config.BLOCKED_PAGE_URL_PATTERN);

    private enum Verdict { ALLOW, LOGIN, EXTERNAL, APP_LINK }

    /** Kept in memory only, so a restart always puts the kiosk lock back on. */
    private static boolean kioskSuspended = false;
    private static long suspendedAt = 0;
    private boolean relockWarned = false;
    private boolean resumed = false;

    // NHS App
    private NhsAppOverlay nhsOverlay;
    private boolean nhsAppOpen = false;
    private long nhsLaunchedAt = 0;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private DevicePolicyManager dpm;
    private ComponentName admin;
    private SharedPreferences prefs;

    private FrameLayout webHolder;
    private FrameLayout portalHolder;
    private WebView webView;
    private int webGeneration = 0;

    private LinearLayout offlineOverlay;
    private TextView offlineText;
    private LinearLayout idleWarning;
    private TextView idleWarningText;
    private TextView problemBanner;
    private TextView messageView;

    // Inactivity
    private long lastInteraction = SystemClock.elapsedRealtime();
    private boolean dirty = false;

    // Connectivity
    private PortalWatcher watcher;
    private Updater updater;
    private PortalWatcher.State netState = PortalWatcher.State.UNKNOWN;
    private long problemSince = 0;
    private String failedUrl = null;

    // Automatic Wi-Fi sign-in
    private WebView portalView;
    private boolean portalActive = false;
    private long portalStartedAt = 0;
    private int portalPageRuns = 0;
    private int portalFailures = 0;
    private long nextPortalAttemptAt = 0;
    private String lastPortalUrl = null;
    private String lastPortalReport = "none yet";
    private long lastPortalSuccessAt = 0;
    private boolean processBound = false;

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        dpm = (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
        admin = new ComponentName(this, KioskAdminReceiver.class);
        prefs = getSharedPreferences("kiosk", MODE_PRIVATE);

        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                // No screenshots or app-switcher thumbnails of what patients type.
                | WindowManager.LayoutParams.FLAG_SECURE);
        WebView.setWebContentsDebuggingEnabled(Config.ALLOW_REMOTE_DEBUGGING);

        buildUi();
        watcher = new PortalWatcher(this, this);
        watcher.start();
        updater = new Updater(this);
        nhsOverlay = new NhsAppOverlay(this);
        Updater.resultListener = new Updater.Callback() {
            @Override public void onUpdateStatus(String message, boolean done) { showMessage(message); }
        };
        resetTo(Config.WEBSITE_URL);
        ui.post(idleTick);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (nhsAppOpen) returnFromNhsApp(false);   // came back with the Home button
        enterKiosk();
        hideSystemBars();
        refreshNhsButton();
        watcher.checkNow();
    }

    @Override
    protected void onPause() {
        resumed = false;
        super.onPause();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars();
    }

    @Override
    protected void onDestroy() {
        Updater.resultListener = null;
        nhsOverlay.hide();
        ui.removeCallbacksAndMessages(null);
        watcher.stop();
        stopPortalSignIn(false);
        if (webView != null) {
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        noteActivity();
        return super.dispatchTouchEvent(ev);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        noteActivity();
        return super.dispatchKeyEvent(event);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        // Otherwise do nothing: the kiosk must not close.
    }

    // ------------------------------------------------------------------ screen

    private Button backButton, siteButton, apptButton, nhsButton;
    private TextView staffLabel;

    @Override
    public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        sizeTopBar(c.screenWidthDp);
    }

    /**
     * Fits the top bar to the screen. On a small tablet held upright (e.g. a Galaxy
     * Tab A7 Lite, about 530-600dp wide) the buttons get smaller text and the Back
     * button becomes just an arrow; held sideways or on a bigger tablet they are full size.
     */
    private void sizeTopBar(int widthDp) {
        boolean withNhs = nhsButton != null && nhsButton.getVisibility() == View.VISIBLE;
        boolean compact = widthDp < (withNhs ? 900 : 760);
        int h = dp(compact ? 76 : 84);
        float sp = compact ? (withNhs ? 17 : 19) : (withNhs ? 22 : 24);
        backButton.setText(compact ? "◀" : "◀  Back");
        backButton.setContentDescription("Back");
        siteButton.setText(compact ? "🏠 Our Website" : "🏠  Our Website");
        apptButton.setText(compact ? "📅 Book an Appointment" : "📅  Book an Appointment");
        nhsButton.setText(compact ? "📱 NHS App" : "📱  NHS App");
        for (Button b : new Button[]{backButton, siteButton, apptButton, nhsButton}) {
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, b == backButton && compact ? 26 : sp);
            b.setMinHeight(h);
            b.setMaxLines(2);
            b.setPadding(dp(compact ? 6 : 12), dp(4), dp(compact ? 6 : 12), dp(4));
        }
        staffLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, compact ? 11 : 14);

        int m = dp(compact ? 3 : 4);
        LinearLayout.LayoutParams lpBack = new LinearLayout.LayoutParams(dp(compact ? 72 : 160), h);
        LinearLayout.LayoutParams lpSite = new LinearLayout.LayoutParams(0, h, 1f);
        LinearLayout.LayoutParams lpAppt = new LinearLayout.LayoutParams(0, h, 1.25f);
        LinearLayout.LayoutParams lpNhs = new LinearLayout.LayoutParams(0, h, 0.85f);
        LinearLayout.LayoutParams lpStaff = new LinearLayout.LayoutParams(dp(compact ? 60 : 96), h);
        for (LinearLayout.LayoutParams lp : new LinearLayout.LayoutParams[]{lpBack, lpSite, lpAppt, lpNhs}) {
            lp.setMargins(m, 0, m, 0);
        }
        backButton.setLayoutParams(lpBack);
        siteButton.setLayoutParams(lpSite);
        apptButton.setLayoutParams(lpAppt);
        nhsButton.setLayoutParams(lpNhs);
        staffLabel.setLayoutParams(lpStaff);
    }

    private int dp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics());
    }

    private Button bigButton(String label, int color) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setMinHeight(dp(84));
        b.setPadding(dp(12), dp(8), dp(12), dp(8));
        b.setStateListAnimator(null);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(14));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x55FFFFFF), shape, null));
        return b;
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(NHS_PALE_GREY);
        bar.setPadding(dp(6), dp(6), dp(6), dp(6));

        Button back = bigButton("◀  Back", NHS_DARK_GREY);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (webView != null && webView.canGoBack()) webView.goBack();
            }
        });
        Button site = bigButton("🏠  Our Website", NHS_BLUE);
        site.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { resetTo(Config.WEBSITE_URL); }
        });
        Button appt = bigButton("📅  Book an Appointment", NHS_GREEN);
        appt.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { resetTo(Config.APPOINTMENT_URL); }
        });

        TextView staff = new TextView(this);
        staff.setText("Orchard\nSurgery");
        staff.setTextColor(NHS_DARK_GREY);
        staff.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        staff.setGravity(Gravity.CENTER);
        staff.setOnTouchListener(new StaffHold());

        Button nhs = bigButton("📱  NHS App", NHS_DARK_BLUE);
        nhs.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openNhsApp(); }
        });

        backButton = back;
        siteButton = site;
        apptButton = appt;
        nhsButton = nhs;
        staffLabel = staff;
        bar.addView(back);
        bar.addView(site);
        bar.addView(appt);
        bar.addView(nhs);
        bar.addView(staff);
        refreshNhsButton();
        sizeTopBar(getResources().getConfiguration().screenWidthDp);
        root.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // The hidden Wi-Fi sign-in page sits underneath the real page.
        portalHolder = new FrameLayout(this);
        portalHolder.setAlpha(0f);
        content.addView(portalHolder, matchParent());
        webHolder = new FrameLayout(this);
        webHolder.setBackgroundColor(Color.WHITE);
        content.addView(webHolder, matchParent());

        // "Connecting..." cover shown if a page can't load.
        offlineOverlay = new LinearLayout(this);
        offlineOverlay.setOrientation(LinearLayout.VERTICAL);
        offlineOverlay.setGravity(Gravity.CENTER);
        offlineOverlay.setBackgroundColor(Color.WHITE);
        offlineOverlay.setClickable(true);
        TextView offlineTitle = text("Connecting to the internet…", 30, NHS_TEXT, true);
        offlineText = text("", 22, NHS_DARK_GREY, false);
        offlineOverlay.addView(offlineTitle);
        offlineOverlay.addView(offlineText);
        offlineText.setPadding(dp(32), dp(16), dp(32), 0);
        offlineOverlay.setVisibility(View.GONE);
        content.addView(offlineOverlay, matchParent());

        // "Are you still there?" card.
        idleWarning = new LinearLayout(this);
        idleWarning.setOrientation(LinearLayout.VERTICAL);
        idleWarning.setGravity(Gravity.CENTER);
        idleWarning.setBackgroundColor(0xCC000000);
        idleWarning.setClickable(true);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setPadding(dp(40), dp(32), dp(40), dp(32));
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(Color.WHITE);
        cardBg.setCornerRadius(dp(18));
        card.setBackground(cardBg);
        card.addView(text("Are you still there?", 32, NHS_TEXT, true));
        idleWarningText = text("", 22, NHS_DARK_GREY, false);
        idleWarningText.setPadding(0, dp(12), 0, dp(24));
        card.addView(idleWarningText);
        Button still = bigButton("I'm still here", NHS_BLUE);
        still.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { noteActivity(); }
        });
        card.addView(still, new LinearLayout.LayoutParams(dp(320), dp(84)));
        idleWarning.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        idleWarning.setVisibility(View.GONE);
        content.addView(idleWarning, matchParent());

        // Yellow "ask staff" banner for lasting connection problems.
        problemBanner = text("", 20, NHS_TEXT, true);
        problemBanner.setBackgroundColor(NHS_WARM_YELLOW);
        problemBanner.setPadding(dp(16), dp(12), dp(16), dp(12));
        problemBanner.setVisibility(View.GONE);
        content.addView(problemBanner, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));

        // Short messages, e.g. "NHS login isn't available".
        messageView = text("", 22, Color.WHITE, false);
        GradientDrawable msgBg = new GradientDrawable();
        msgBg.setColor(0xEE212B32);
        msgBg.setCornerRadius(dp(14));
        messageView.setBackground(msgBg);
        messageView.setPadding(dp(28), dp(20), dp(28), dp(20));
        messageView.setVisibility(View.GONE);
        FrameLayout.LayoutParams msgLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        msgLp.setMargins(dp(32), 0, dp(32), dp(40));
        content.addView(messageView, msgLp);

        setContentView(root);
    }

    private static FrameLayout.LayoutParams matchParent() {
        return new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private final Runnable hideMessage = new Runnable() {
        @Override public void run() { messageView.setVisibility(View.GONE); }
    };

    private void showMessage(String msg) {
        messageView.setText(msg);
        messageView.setVisibility(View.VISIBLE);
        ui.removeCallbacks(hideMessage);
        ui.postDelayed(hideMessage, 5000);
    }

    @SuppressWarnings("deprecation")
    private void hideSystemBars() {
        if (kioskSuspended) {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
            return;
        }
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    // ------------------------------------------------------------------ the browser

    /** Throws the old browser away, wipes everything it stored, and opens url fresh. */
    private void resetTo(final String url) {
        dirty = false;
        lastInteraction = SystemClock.elapsedRealtime();
        idleWarning.setVisibility(View.GONE);
        offlineOverlay.setVisibility(View.GONE);
        failedUrl = null;
        final int gen = ++webGeneration;

        WebView old = webView;
        webView = null;
        if (old != null) {
            old.stopLoading();
            old.clearHistory();
            old.clearCache(true);
            old.clearFormData();
            old.clearMatches();
            old.clearSslPreferences();
            webHolder.removeView(old);
            old.destroy();
        }
        WebStorage.getInstance().deleteAllData();
        GeolocationPermissions.getInstance().clearAll();
        WebViewDatabase db = WebViewDatabase.getInstance(this);
        db.clearHttpAuthUsernamePassword();
        clearLegacyFormData(db);

        CookieManager.getInstance().removeAllCookies(new ValueCallback<Boolean>() {
            @Override public void onReceiveValue(Boolean ok) {
                CookieManager.getInstance().flush();
                if (gen != webGeneration || isDestroyed()) return;
                WebView w = createWebView();
                w.clearCache(true);
                webView = w;
                webHolder.addView(w, matchParent());
                w.loadUrl(url);
            }
        });
    }

    @SuppressWarnings("deprecation")
    private static void clearLegacyFormData(WebViewDatabase db) {
        db.clearFormData();
    }

    @SuppressWarnings("deprecation")
    private WebView createWebView() {
        final WebView w = new WebView(this);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setGeolocationEnabled(false);
        s.setSupportMultipleWindows(false);   // "open in new window" links stay in this view
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setSaveFormData(false);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSafeBrowsingEnabled(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);

        // Never let Android's autofill offer or save what patients type.
        w.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        // No long-press menus (copy/share/search/open link).
        w.setLongClickable(false);
        w.setHapticFeedbackEnabled(false);
        w.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) { return true; }
        });

        w.addJavascriptInterface(new KioskBridge(), "KioskBridge");
        w.setDownloadListener(new DownloadListener() {
            @Override public void onDownloadStart(String u, String ua, String cd, String mt, long len) {
                showMessage(Config.MSG_DOWNLOAD_BLOCKED);
            }
        });
        w.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb,
                                                       FileChooserParams p) {
                cb.onReceiveValue(null);
                showMessage("Attaching files isn't available on this tablet.");
                return true;
            }
            @Override public void onGeolocationPermissionsShowPrompt(String origin,
                                                                     GeolocationPermissions.Callback cb) {
                cb.invoke(origin, false, false);
            }
            @Override public void onPermissionRequest(PermissionRequest request) {
                request.deny();
            }
            @Override public boolean onCreateWindow(WebView v, boolean dialog, boolean user,
                                                    android.os.Message msg) {
                return false;
            }
        });
        w.setWebViewClient(new MainClient());
        return w;
    }

    private static boolean hostMatches(String host, String[] list) {
        for (String h : list) {
            if (host.equals(h) || host.endsWith("." + h)) return true;
        }
        return false;
    }

    private static boolean isBlockedHost(String host) {
        if (hostMatches(host, Config.BLOCKED_HOSTS)) return true;
        for (String word : Config.BLOCKED_HOST_WORDS) {
            if (host.contains(word)) return true;
        }
        return false;
    }

    private static Verdict classify(Uri uri, boolean isPage) {
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
        if (scheme.equals("about") || scheme.equals("data") || scheme.equals("blob")
                || scheme.equals("javascript")) {
            return Verdict.ALLOW;
        }
        if (!scheme.equals("http") && !scheme.equals("https")) return Verdict.APP_LINK;
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase();
        if (isBlockedHost(host)) return Verdict.LOGIN;
        if (isPage && BLOCKED_PAGE.matcher(uri.toString()).find()) return Verdict.LOGIN;
        if (isPage && !hostMatches(host, Config.ALLOWED_HOSTS)) return Verdict.EXTERNAL;
        return Verdict.ALLOW;
    }

    private static String messageFor(Verdict v) {
        switch (v) {
            case LOGIN: return Config.MSG_LOGIN_BLOCKED;
            case APP_LINK: return Config.MSG_APP_LINK_BLOCKED;
            default: return Config.MSG_EXTERNAL_BLOCKED;
        }
    }

    private void showMessageFromAnyThread(final String msg) {
        ui.post(new Runnable() { @Override public void run() { showMessage(msg); } });
    }

    private final class MainClient extends WebViewClient {
        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest req) {
            Verdict v = classify(req.getUrl(), true);
            if (v == Verdict.ALLOW) return false;
            showMessage(messageFor(v));
            return true;
        }

        /** Second safety net: catches form posts and background requests too. Runs off the main thread. */
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest req) {
            Verdict v = classify(req.getUrl(), req.isForMainFrame());
            if (v == Verdict.ALLOW) return null;
            showMessageFromAnyThread(messageFor(v));
            if (req.isForMainFrame()) {
                byte[] html = Scripts.blockedPage(messageFor(v)).getBytes(StandardCharsets.UTF_8);
                return new WebResourceResponse("text/html", "utf-8", 200, "OK",
                        Collections.<String, String>emptyMap(), new ByteArrayInputStream(html));
            }
            return new WebResourceResponse("text/plain", "utf-8", 403, "Blocked",
                    Collections.<String, String>emptyMap(), new ByteArrayInputStream(new byte[0]));
        }

        @Override
        public void onPageCommitVisible(WebView view, String url) {
            view.evaluateJavascript(Scripts.blocker(), null);
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            view.evaluateJavascript(Scripts.blocker(), null);
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest req, WebResourceError err) {
            if (view != webView || !req.isForMainFrame()) return;
            Log.i(TAG, "page failed: " + err.getErrorCode() + " " + err.getDescription());
            showOffline(req.getUrl().toString());
        }

        @Override
        public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
            handler.cancel();
            // A Wi-Fi sign-in page getting in the way of an https page looks like this.
            Uri u = Uri.parse(error.getUrl());
            if (view == webView && u.getHost() != null
                    && hostMatches(u.getHost().toLowerCase(), Config.ALLOWED_HOSTS)) {
                showOffline(error.getUrl());
            }
        }

        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            if (view == webView) {
                webHolder.removeView(view);
                view.destroy();
                webView = null;
                resetTo(Config.WEBSITE_URL);
            }
            return true;
        }
    }

    /** Called by the page script. */
    public final class KioskBridge {
        @JavascriptInterface public void blocked() { showMessageFromAnyThread(Config.MSG_LOGIN_BLOCKED); }
        @JavascriptInterface public void activity() {
            ui.post(new Runnable() { @Override public void run() { noteActivity(); } });
        }
    }

    // ------------------------------------------------------------------ inactivity

    private void noteActivity() {
        lastInteraction = SystemClock.elapsedRealtime();
        dirty = true;
        if (idleWarning != null && idleWarning.getVisibility() == View.VISIBLE) {
            idleWarning.setVisibility(View.GONE);
        }
    }

    private final Runnable idleTick = new Runnable() {
        @Override public void run() {
            long idle = SystemClock.elapsedRealtime() - lastInteraction;
            if (nhsAppOpen) {
                nhsAppTick(idle);
            } else if (dirty) {
                if (idle >= Config.IDLE_RESET_MS) {
                    resetTo(Config.WEBSITE_URL);
                    showMessage(Config.MSG_IDLE_RESET);
                } else if (idle >= Config.IDLE_RESET_MS - Config.IDLE_WARNING_MS) {
                    long secs = (Config.IDLE_RESET_MS - idle + 999) / 1000;
                    idleWarningText.setText("To protect your privacy this screen will be cleared in "
                            + secs + " second" + (secs == 1 ? "" : "s") + ".");
                    idleWarning.setVisibility(View.VISIBLE);
                }
            }
            updateProblemBanner();
            autoRelockTick();
            maybeNightlyUpdate();
            ui.postDelayed(this, 1000);
        }
    };

    // ------------------------------------------------------------------ NHS App

    private boolean nhsAppInstalled() {
        return getPackageManager().getLaunchIntentForPackage(Config.NHS_APP_PACKAGE) != null;
    }

    private void refreshNhsButton() {
        if (nhsButton == null) return;
        int want = Config.SHOW_NHS_APP_BUTTON && nhsAppInstalled() ? View.VISIBLE : View.GONE;
        if (nhsButton.getVisibility() != want) {
            nhsButton.setVisibility(want);
            sizeTopBar(getResources().getConfiguration().screenWidthDp);
        }
    }

    private void openNhsApp() {
        Intent launch = getPackageManager().getLaunchIntentForPackage(Config.NHS_APP_PACKAGE);
        if (launch == null) {
            showMessage("The NHS App isn't installed on this tablet.");
            refreshNhsButton();
            return;
        }
        nhsAppOpen = true;
        nhsLaunchedAt = SystemClock.elapsedRealtime();
        lastInteraction = nhsLaunchedAt;
        idleWarning.setVisibility(View.GONE);
        nhsOverlay.show(new NhsAppOverlay.Listener() {
            @Override public void onBackTapped() { returnFromNhsApp(false); }
            @Override public void onScreenTouched() {
                lastInteraction = SystemClock.elapsedRealtime();
                nhsOverlay.setCountdown(null);
            }
        });
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(launch);
        } catch (RuntimeException e) {
            nhsAppOpen = false;
            nhsOverlay.hide();
            showMessage("The NHS App couldn't be opened.");
        }
    }

    /** While the NHS App is open: return to the kiosk after 5 minutes untouched. */
    private void nhsAppTick(long idle) {
        long now = SystemClock.elapsedRealtime();
        if (nhsOverlay.isShowing()) {
            if (idle >= Config.IDLE_RESET_MS) {
                returnFromNhsApp(true);
            } else if (idle >= Config.IDLE_RESET_MS - Config.IDLE_WARNING_MS) {
                long secs = (Config.IDLE_RESET_MS - idle + 999) / 1000;
                nhsOverlay.setCountdown("Closing in " + secs + "s. Touch the screen to stay.");
            }
        } else if (now - nhsLaunchedAt >= Config.NHS_APP_MAX_MS_WITHOUT_OVERLAY) {
            returnFromNhsApp(true);
        }
    }

    private void returnFromNhsApp(boolean idle) {
        if (!nhsAppOpen) return;
        nhsAppOpen = false;
        nhsOverlay.hide();
        if (!resumed) {
            startActivity(new Intent(this, KioskActivity.class).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
        }
        if (idle) {
            resetTo(Config.WEBSITE_URL);
            showMessage(Config.MSG_IDLE_RESET);
        } else {
            lastInteraction = SystemClock.elapsedRealtime();
        }
        // Once the NHS App is in the background, close it (this signs it out).
        ui.postDelayed(new Runnable() {
            @Override public void run() { endNhsAppSession(Config.NHS_APP_WIPE_DATA_ON_RETURN); }
        }, 1500);
    }

    private void endNhsAppSession(boolean wipe) {
        if (nhsAppOpen) return;
        if (Config.NHS_APP_CLOSE_ON_RETURN || wipe) {
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            am.killBackgroundProcesses(Config.NHS_APP_PACKAGE);
        }
        if (wipe) wipeNhsAppData(false);
    }

    private void wipeNhsAppData(final boolean announce) {
        if (Build.VERSION.SDK_INT < 28 || !isDeviceOwner()) {
            if (announce) showMessage("Only possible when the app is device owner.");
            return;
        }
        try {
            dpm.clearApplicationUserData(admin, Config.NHS_APP_PACKAGE, getMainExecutor(),
                    new DevicePolicyManager.OnClearApplicationUserDataListener() {
                        @Override public void onApplicationUserDataCleared(String pkg, boolean ok) {
                            if (announce) showMessage(ok ? "The NHS App has been signed out and wiped."
                                    : "The NHS App couldn't be wiped.");
                        }
                    });
        } catch (RuntimeException e) {
            if (announce) showMessage("The NHS App couldn't be wiped: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ auto relock

    /** Puts the kiosk lock back on by itself AUTO_RELOCK_MS after staff unlocked it. */
    private void autoRelockTick() {
        if (!kioskSuspended || !isDeviceOwner()) return;
        long left = Config.AUTO_RELOCK_MS - (SystemClock.elapsedRealtime() - suspendedAt);
        if (left <= 60_000 && left > 0 && !relockWarned) {
            relockWarned = true;
            android.widget.Toast.makeText(getApplicationContext(),
                    "The kiosk lock turns back on in 1 minute.", android.widget.Toast.LENGTH_LONG).show();
        }
        if (left > 0) return;
        kioskSuspended = false;
        relockWarned = false;
        if (resumed) {
            resumeKiosk();
        } else {
            // Bring the kiosk back over Settings or whatever staff had open; onResume locks it.
            startActivity(new Intent(this, KioskActivity.class).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT));
        }
        showMessage("The kiosk lock has turned back on.");
    }

    // ------------------------------------------------------------------ updates

    /** Once a night, from NIGHTLY_UPDATE_HOUR, while nobody is using the tablet. */
    private void maybeNightlyUpdate() {
        java.util.Calendar now = java.util.Calendar.getInstance();
        int hour = now.get(java.util.Calendar.HOUR_OF_DAY);
        if (hour < Config.NIGHTLY_UPDATE_HOUR || hour >= Config.NIGHTLY_UPDATE_HOUR + 4) return;
        int day = now.get(java.util.Calendar.YEAR) * 1000 + now.get(java.util.Calendar.DAY_OF_YEAR);
        if (prefs.getInt("last_nightly_update_day", -1) == day) return;
        if (dirty || netState != PortalWatcher.State.ONLINE || updater.isBusy()) return;
        prefs.edit().putInt("last_nightly_update_day", day).apply();
        updater.checkAndInstall(new Updater.Callback() {
            @Override public void onUpdateStatus(String message, boolean done) {
                if (done) {
                    prefs.edit().putString("last_update_result",
                            "Nightly check " + android.text.format.DateFormat.format("dd MMM HH:mm",
                                    System.currentTimeMillis()) + ": " + message).apply();
                }
            }
        });
    }

    private void checkForUpdatesNow() {
        updater.checkAndInstall(new Updater.Callback() {
            @Override public void onUpdateStatus(String message, boolean done) {
                showMessage(message);
                if (done) prefs.edit().putString("last_update_result", message).apply();
            }
        });
    }

    // ------------------------------------------------------------------ connectivity

    private void showOffline(String url) {
        failedUrl = url;
        updateOfflineText();
        offlineOverlay.setVisibility(View.VISIBLE);
        watcher.checkNow();
    }

    private void updateOfflineText() {
        String t;
        switch (netState) {
            case PORTAL: t = "Signing the tablet back in to the Wi-Fi. This usually takes a few seconds."; break;
            case NO_WIFI: t = "Waiting for the Wi-Fi connection."; break;
            default: t = "Waiting for the internet connection.";
        }
        offlineText.setText(t);
    }

    private void updateProblemBanner() {
        boolean problem = netState != PortalWatcher.State.ONLINE
                && netState != PortalWatcher.State.UNKNOWN && problemSince > 0
                && SystemClock.elapsedRealtime() - problemSince > Config.PROBLEM_BANNER_AFTER_MS;
        if (problem) {
            problemBanner.setText("The tablet can't reach the internet and is trying to reconnect. "
                    + "If this carries on, please ask a member of staff.");
            problemBanner.setVisibility(View.VISIBLE);
        } else {
            problemBanner.setVisibility(View.GONE);
        }
    }

    @Override
    public void onConnectivityState(PortalWatcher.State state, String portalUrl) {
        if (isDestroyed()) return;
        if (state == PortalWatcher.State.ONLINE) {
            problemSince = 0;
        } else if (problemSince == 0) {
            problemSince = SystemClock.elapsedRealtime();
        }
        netState = state;

        switch (state) {
            case ONLINE:
                if (portalActive) {
                    lastPortalSuccessAt = System.currentTimeMillis();
                    Log.i(TAG, "Wi-Fi sign-in succeeded");
                }
                stopPortalSignIn(true);
                if (offlineOverlay.getVisibility() == View.VISIBLE) {
                    offlineOverlay.setVisibility(View.GONE);
                    if (webView != null) {
                        if (failedUrl != null) webView.loadUrl(failedUrl); else webView.reload();
                    }
                    failedUrl = null;
                }
                break;
            case PORTAL:
                lastPortalUrl = portalUrl;
                maybeStartPortalSignIn(portalUrl);
                break;
            default:
                stopPortalSignIn(false);
        }
        updateOfflineText();
        updateProblemBanner();
    }

    private void maybeStartPortalSignIn(String url) {
        long now = SystemClock.elapsedRealtime();
        if (portalActive) {
            if (now - portalStartedAt < Config.PORTAL_ATTEMPT_TIMEOUT_MS) return; // still trying
            Log.w(TAG, "Wi-Fi sign-in attempt timed out");
            stopPortalSignIn(false);
            portalFailures++;
            nextPortalAttemptAt = now + Math.min(portalFailures * 30_000L, 5 * 60_000L);
            return;
        }
        if (now < nextPortalAttemptAt) return;

        portalActive = true;
        portalStartedAt = now;
        portalPageRuns = 0;
        // Make sure the sign-in traffic goes over the Wi-Fi.
        Network wifi = watcher.findWifi();
        if (wifi != null) {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            processBound = cm.bindProcessToNetwork(wifi);
        }
        portalView = createPortalView(false);
        portalHolder.addView(portalView, matchParent());
        Log.i(TAG, "Wi-Fi signed out; signing in via " + url);
        portalView.loadUrl(url != null ? url : Config.PORTAL_TRIGGER_URL);
    }

    private void stopPortalSignIn(boolean success) {
        if (portalView != null) {
            portalView.stopLoading();
            portalHolder.removeView(portalView);
            portalView.destroy();
            portalView = null;
        }
        if (processBound) {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
            cm.bindProcessToNetwork(null);
            processBound = false;
        }
        portalActive = false;
        if (success) {
            portalFailures = 0;
            nextPortalAttemptAt = 0;
        }
    }

    /** A browser for the Wi-Fi sign-in page: hidden and automatic, or shown to staff. */
    @SuppressWarnings("deprecation")
    private WebView createPortalView(final boolean forStaff) {
        final WebView w = new WebView(this);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setSupportMultipleWindows(false);
        s.setSaveFormData(false);
        w.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        if (!forStaff) w.addJavascriptInterface(new PortalBridge(), "PortalBridge");
        w.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                String scheme = r.getUrl().getScheme();
                return !("http".equals(scheme) || "https".equals(scheme));
            }
            @Override public void onPageFinished(WebView v, String url) {
                if (forStaff || v != portalView) return;
                if (portalPageRuns++ >= 8) return;
                // Give pages that build themselves with scripts a moment first.
                ui.postDelayed(new Runnable() {
                    @Override public void run() {
                        if (w == portalView) w.evaluateJavascript(Scripts.portalAutoSignIn(), null);
                    }
                }, 1500);
                watcher.checkSoon(8000);
            }
            @Override public void onReceivedSslError(WebView v, SslErrorHandler h, SslError e) {
                h.cancel();
            }
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                if (v == portalView) stopPortalSignIn(false);
                return true;
            }
        });
        return w;
    }

    public final class PortalBridge {
        @JavascriptInterface public void report(final String msg) {
            ui.post(new Runnable() {
                @Override public void run() {
                    lastPortalReport = msg;
                    Log.i(TAG, "Wi-Fi sign-in page: " + msg);
                    watcher.checkSoon(4000);
                }
            });
        }
    }

    // ------------------------------------------------------------------ kiosk lock

    private boolean isDeviceOwner() {
        return dpm != null && dpm.isDeviceOwnerApp(getPackageName());
    }

    private void enterKiosk() {
        if (kioskSuspended) return;
        applyOwnerPolicies(true);
        ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        if (am.getLockTaskModeState() == ActivityManager.LOCK_TASK_MODE_NONE) {
            try {
                // As device owner this locks silently; otherwise Android asks to pin the screen.
                startLockTask();
            } catch (RuntimeException e) {
                Log.w(TAG, "could not lock the screen", e);
            }
        }
    }

    private void applyOwnerPolicies(boolean locked) {
        KioskPolicies.apply(this, locked);
    }

    private void suspendKiosk() {
        kioskSuspended = true;
        suspendedAt = SystemClock.elapsedRealtime();
        relockWarned = false;
        if (isDeviceOwner()) {
            try { dpm.setStatusBarDisabled(admin, false); } catch (RuntimeException ignored) {}
        }
        try { stopLockTask(); } catch (RuntimeException ignored) {}
        hideSystemBars();
    }

    private void resumeKiosk() {
        kioskSuspended = false;
        enterKiosk();
        hideSystemBars();
    }

    private void removeDeviceOwner() {
        suspendKiosk();
        try {
            dpm.clearPackagePersistentPreferredActivities(admin, getPackageName());
            dpm.setLockTaskPackages(admin, new String[0]);
            dpm.setKeyguardDisabled(admin, false);
            dpm.setStatusBarDisabled(admin, false);
            dpm.clearUserRestriction(admin, UserManager.DISALLOW_SAFE_BOOT);
            dpm.clearUserRestriction(admin, UserManager.DISALLOW_ADD_USER);
            clearOwner();
            showMessage("Device owner removed. The app can now be uninstalled normally.");
        } catch (RuntimeException e) {
            showMessage("Couldn't remove device owner: " + e.getMessage());
        }
    }

    @SuppressWarnings("deprecation")
    private void clearOwner() {
        dpm.clearDeviceOwnerApp(getPackageName());
    }

    // ------------------------------------------------------------------ staff menu

    /** Opens the PIN prompt after the label has been held down for a while. */
    private final class StaffHold implements View.OnTouchListener {
        private final Runnable open = new Runnable() {
            @Override public void run() { askForPin(); }
        };
        @Override public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    ui.postDelayed(open, Config.STAFF_HOLD_MS);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    ui.removeCallbacks(open);
                    return true;
                default:
                    return true;
            }
        }
    }

    private String staffPin() {
        return prefs.getString("staff_pin", Config.DEFAULT_STAFF_PIN);
    }

    private EditText pinField() {
        EditText e = new EditText(this);
        e.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        e.setGravity(Gravity.CENTER);
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        return e;
    }

    private void askForPin() {
        final EditText pin = pinField();
        new AlertDialog.Builder(this)
                .setTitle("Staff PIN")
                .setView(pin)
                .setPositiveButton("OK", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (pin.getText().toString().equals(staffPin())) showStaffMenu();
                        else showMessage("Incorrect PIN");
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private String statusSummary() {
        long ago = (SystemClock.elapsedRealtime() - watcher.getLastCheckAt()) / 1000;
        String wifi;
        switch (netState) {
            case ONLINE: wifi = "online"; break;
            case PORTAL: wifi = "signed out (sign-in page showing)"; break;
            case NO_WIFI: wifi = "not connected to Wi-Fi"; break;
            case OFFLINE: wifi = "connected, but no internet"; break;
            default: wifi = "checking…";
        }
        ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        String lock;
        switch (am.getLockTaskModeState()) {
            case ActivityManager.LOCK_TASK_MODE_LOCKED: lock = "full kiosk lock"; break;
            case ActivityManager.LOCK_TASK_MODE_PINNED: lock = "screen pinning"; break;
            default: lock = "OFF";
        }
        return "Internet: " + wifi + " (checked " + ago + "s ago)\n"
                + "Last automatic Wi-Fi sign-in: "
                + (lastPortalSuccessAt == 0 ? "none since app started"
                        : android.text.format.DateFormat.format("dd MMM HH:mm", lastPortalSuccessAt)) + "\n"
                + "Last sign-in page action: " + lastPortalReport + "\n"
                + "Screen lock: " + lock + (isDeviceOwner() ? " (device owner)" : " (not device owner)") + "\n"
                + "NHS App: " + (nhsAppInstalled() ? "installed" : "not installed")
                + "; 'Back' button over it: " + (NhsAppOverlay.allowed(this) ? "allowed" : "NOT allowed yet") + "\n"
                + (kioskSuspended && isDeviceOwner() ? "Kiosk lock turns back on in "
                        + Math.max(0, (Config.AUTO_RELOCK_MS - (SystemClock.elapsedRealtime() - suspendedAt)) / 60000 + 1)
                        + " min\n" : "")
                + "App version: " + Updater.installedVersionName(this) + ". Last update check: "
                + prefs.getString("last_update_result", "none yet");
    }

    private void showStaffMenu() {
        final String UNLOCK = "Unlock tablet (locks again after "
                + (Config.AUTO_RELOCK_MS / 60000) + " minutes)";
        final String RELOCK = "Turn kiosk lock back on";
        final String WIFI = "Open Wi-Fi settings";
        final String PORTAL = "Show Wi-Fi sign-in page";
        final String RETRY = "Retry automatic Wi-Fi sign-in now";
        final String CLEAR = "Clear everything now";
        final String UPDATE = "Check for updates";
        final String NHS_INSTALL = "NHS App: install from the Play Store";
        final String NHS_ALLOW = "NHS App: allow the 'Back to Orchard Surgery' button (one-time)";
        final String NHS_WIPE = "NHS App: sign out and wipe its data";
        final String PIN = "Change staff PIN";
        final String REMOVE = "Remove device owner (before uninstalling)";
        final java.util.List<String> list = new java.util.ArrayList<String>();
        list.add(kioskSuspended ? RELOCK : UNLOCK);
        list.add(WIFI);
        list.add(PORTAL);
        list.add(RETRY);
        list.add(CLEAR);
        list.add(UPDATE);
        if (Config.SHOW_NHS_APP_BUTTON) {
            if (!nhsAppInstalled()) list.add(NHS_INSTALL);
            if (!NhsAppOverlay.allowed(this)) list.add(NHS_ALLOW);
            if (nhsAppInstalled()) list.add(NHS_WIPE);
        }
        list.add(PIN);
        list.add(REMOVE);
        final String[] items = list.toArray(new String[0]);
        TextView header = text("Staff menu", 24, NHS_TEXT, true);
        header.setGravity(Gravity.START);
        header.setPadding(dp(24), dp(20), dp(24), dp(4));
        TextView status = text(statusSummary(), 16, NHS_DARK_GREY, false);
        status.setGravity(Gravity.START);
        status.setPadding(dp(24), 0, dp(24), dp(12));
        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        titleBox.addView(header);
        titleBox.addView(status);
        new AlertDialog.Builder(this)
                .setCustomTitle(titleBox)
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        String choice = items[which];
                        if (choice.equals(UNLOCK)) {
                            suspendKiosk();
                            showMessage("Kiosk lock off. It turns back on by itself after "
                                    + (Config.AUTO_RELOCK_MS / 60000) + " minutes.");
                        } else if (choice.equals(RELOCK)) {
                            resumeKiosk();
                        } else if (choice.equals(WIFI)) {
                            suspendKiosk();
                            startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                        } else if (choice.equals(PORTAL)) {
                            showPortalForStaff();
                        } else if (choice.equals(RETRY)) {
                            stopPortalSignIn(false);
                            nextPortalAttemptAt = 0;
                            portalFailures = 0;
                            if (netState == PortalWatcher.State.PORTAL) maybeStartPortalSignIn(lastPortalUrl);
                            watcher.checkNow();
                            showMessage("Checking the Wi-Fi…");
                        } else if (choice.equals(CLEAR)) {
                            resetTo(Config.WEBSITE_URL);
                        } else if (choice.equals(UPDATE)) {
                            checkForUpdatesNow();
                        } else if (choice.equals(NHS_INSTALL)) {
                            suspendKiosk();
                            try {
                                startActivity(new Intent(Intent.ACTION_VIEW,
                                        Uri.parse("market://details?id=" + Config.NHS_APP_PACKAGE))
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                            } catch (RuntimeException e) {
                                showMessage("The Play Store isn't available. Add a Google account first.");
                            }
                        } else if (choice.equals(NHS_ALLOW)) {
                            suspendKiosk();
                            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:" + getPackageName()))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                            showMessage("Switch on 'Allow permission', then press Home.");
                        } else if (choice.equals(NHS_WIPE)) {
                            wipeNhsAppData(true);
                        } else if (choice.equals(PIN)) {
                            changePin();
                        } else if (choice.equals(REMOVE)) {
                            confirmRemoveOwner();
                        }
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void showPortalForStaff() {
        final Dialog dialog = new Dialog(this, android.R.style.Theme_Material_Light_NoActionBar);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(NHS_PALE_GREY);
        bar.setPadding(dp(12), dp(8), dp(12), dp(8));
        TextView title = text("Wi-Fi sign-in page (staff)", 22, NHS_TEXT, true);
        title.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        bar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button close = bigButton("Close", NHS_DARK_GREY);
        bar.addView(close, new LinearLayout.LayoutParams(dp(180), dp(72)));
        box.addView(bar);
        final WebView w = createPortalView(true);
        box.addView(w, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        dialog.setContentView(box);
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dialog.dismiss(); }
        });
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface d) {
                w.destroy();
                watcher.checkNow();
            }
        });
        dialog.show();
        w.loadUrl(lastPortalUrl != null ? lastPortalUrl : Config.PORTAL_TRIGGER_URL);
    }

    private void changePin() {
        final EditText pin = pinField();
        new AlertDialog.Builder(this)
                .setTitle("New staff PIN (at least 4 digits)")
                .setView(pin)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        String p = pin.getText().toString();
                        if (p.length() < 4) {
                            showMessage("PIN not changed: it must be at least 4 digits.");
                        } else {
                            prefs.edit().putString("staff_pin", p).apply();
                            showMessage("Staff PIN changed.");
                        }
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmRemoveOwner() {
        if (!isDeviceOwner()) {
            showMessage("This app isn't the device owner.");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("Remove device owner?")
                .setMessage("The tablet will stop being locked to this app. You would need to factory "
                        + "reset the tablet to set full kiosk mode up again.")
                .setPositiveButton("Remove", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) { removeDeviceOwner(); }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }
}
