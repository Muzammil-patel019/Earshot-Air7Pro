package io.github.samiifound.earshot;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.StatusBarManager;
import android.appwidget.AppWidgetManager;
import android.bluetooth.BluetoothAdapter;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.ValueCallback;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** The app's screen: a web page from the app itself, and the methods that page can call. */
public class MainActivity extends Activity implements EarshotApp.Watcher {
    // Reserved for this use, so it can never be a real site.
    private static final String HOST = "appassets.androidplatform.net";
    private static final int ASK_PERMISSIONS = 1;
    private static final int ASK_LOCATION = 2;
    private static final int ASK_CAMERA = 3;
    private static final Map<String, String> TYPES = new HashMap<>();

    static {
        TYPES.put("html", "text/html");
        TYPES.put("css", "text/css");
        TYPES.put("js", "text/javascript");
        TYPES.put("png", "image/png");
        TYPES.put("webp", "image/webp");
        TYPES.put("woff2", "font/woff2");
        TYPES.put("bin", "application/octet-stream");
    }

    private EarshotApp app;
    private WebView page;
    private FrameLayout root;
    private View startup;
    private TextView status;
    private boolean flat;
    private boolean resumed;
    private static final int START_LIMIT_MS = 15000;
    private final Runnable load = () -> loadPage(false);
    private final Runnable timeout = () -> recover(page, "timeout");
    private OfflineTranslation offline;
    private boolean pageReady;
    private String pendingTab;
    private String widgetTab(Intent intent) {
        if (BudsWidget.STATS.equals(intent.getAction())) return "listening";
        if (BudsWidget.DEVICES.equals(intent.getAction())) return "devices";
        return BudsWidget.SOUND.equals(intent.getAction()) ? "noise_control" : null;
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        pendingTab = widgetTab(intent);
        showWidgetTab();
    }

    private void showWidgetTab() {
        if (pendingTab==null || !pageReady) return;
        run("BudsApp.navigateTo("+JSONObject.quote(pendingTab)+")");
        pendingTab=null;
    }
    private EarshotApp.Done cameraAnswer;
    private final Map<String, String> sent = new HashMap<>();
    private int top;
    private int bottom;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        app = EarshotApp.of(this);
        pendingTab = savedInstanceState == null ? widgetTab(getIntent()) : null;
        setContentView(R.layout.launch);
        root = findViewById(R.id.root);
        startup = findViewById(R.id.startup);
        status = findViewById(R.id.start_status);
        findViewById(R.id.start_retry).setOnClickListener(v -> loadPage(false));
        findViewById(R.id.start_bluetooth).setOnClickListener(v ->
                open(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)));
        drawBehindBars();
        applyTheme();
        // Let Android draw a native frame before starting the WebView provider.
        root.postOnAnimation(() -> root.post(load));
    }

    @SuppressLint("SetJavaScriptEnabled") // it only ever loads the app's own files
    private void loadPage(boolean without3d) {
        if (isDestroyed() || isFinishing()) return;
        discardPage();
        flat = without3d;
        startup.setVisibility(View.VISIBLE);
        status.setText(flat ? R.string.launch_flat : R.string.launching);
        findViewById(R.id.start_actions).setVisibility(View.GONE);
        try {
            page = new WebView(this);
            page.setBackgroundColor(background());
            page.setOverScrollMode(View.OVER_SCROLL_NEVER);
            page.setVerticalScrollBarEnabled(false);
            page.getSettings().setJavaScriptEnabled(true);
            page.getSettings().setAllowFileAccess(false);
            page.getSettings().setAllowContentAccess(false);
            page.getSettings().setCacheMode(android.webkit.WebSettings.LOAD_NO_CACHE);
            page.getSettings().setTextZoom(
                    Math.min(130, Math.round(getResources().getConfiguration().fontScale * 100)));
            page.setWebViewClient(new AppFiles());
            page.setWebChromeClient(new Camera());
            page.addJavascriptInterface(new Bridge(page), "EarshotAndroid");
            root.addView(page, 0, new FrameLayout.LayoutParams(-1, -1));
            if (resumed) root.postDelayed(timeout, START_LIMIT_MS);
            page.loadUrl("https://" + HOST + "/index.html" + (flat ? "?flat" : ""));
        } catch (RuntimeException unavailable) {
            android.util.Log.e("Earshot", "Cannot start WebView", unavailable);
            showFailure();
        }
    }

    private void discardPage() {
        root.removeCallbacks(timeout);
        pageReady = false;
        WebView old = page;
        page = null;
        if (old != null) {
            root.removeView(old);
            old.destroy();
        }
    }

    private void recover(WebView failed, String reason) {
        if (failed == null || failed != page || isDestroyed() || isFinishing()) return;
        android.util.Log.w("Earshot", "WebView startup: " + reason + ", flat=" + flat);
        if (flat) showFailure();
        else loadPage(true);
    }

    private void showFailure() {
        discardPage();
        startup.setVisibility(View.VISIBLE);
        status.setText(R.string.launch_failed);
        findViewById(R.id.start_actions).setVisibility(View.VISIBLE);
    }

    @Override
    protected void onStart() {
        super.onStart();
        app.watch(this);
        app.setOpen(true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        if (page != null) {
            page.onResume();
            if (startup.getVisibility() == View.VISIBLE) root.postDelayed(timeout, START_LIMIT_MS);
        }
        app.outputs.refreshPaired();
        onChanged(); // a permission or Bluetooth may have changed meanwhile
    }

    @Override
    protected void onPause() {
        // Permission dialogs can pause the activity for as long as the user needs.
        resumed = false;
        app.pauseAmbient();
        root.removeCallbacks(timeout);
        if (page != null) page.onPause();
        super.onPause();
    }

    @Override
    protected void onStop() {
        app.unwatch(this);
        app.setOpen(false);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (offline != null) offline.close();
        root.removeCallbacks(load);
        discardPage();
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration changed) {
        super.onConfigurationChanged(changed);
        applyTheme();
    }

    @Override
    @SuppressWarnings("deprecation") // the replacement needs Android 13
    public void onBackPressed() {
        if (!pageReady) {
            moveTaskToBack(true);
            return;
        }
        page.evaluateJavascript("window.__back?.()", new ValueCallback<String>() {
            @Override
            public void onReceiveValue(String handled) {
                if (!"true".equals(handled)) moveTaskToBack(true);
            }
        });
    }

    // Look

    @SuppressWarnings("deprecation") // the replacements need Android 11
    private void drawBehindBars() {
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            getWindow().setNavigationBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            getWindow().setDecorFitsSystemWindows(false);
        }
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View view, WindowInsets insets) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    int bars = WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout();
                    top = insets.getInsets(bars).top;
                    bottom = insets.getInsets(bars | WindowInsets.Type.ime()).bottom;
                } else {
                    top = insets.getSystemWindowInsetTop();
                    bottom = insets.getSystemWindowInsetBottom();
                }
                sendInsets();
                return insets;
            }
        });
    }

    private void sendInsets() {
        float density = getResources().getDisplayMetrics().density;
        run("window.__insets?.(" + Math.round(top / density) + "," + Math.round(bottom / density) + ")");
    }

    private int background() {
        return getColor(isLight() ? R.color.background_light : R.color.background_dark);
    }

    private boolean isLight() {
        String choice = app.themeChoice();
        if (!choice.equals("auto")) return choice.equals("light");
        int night = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return night != Configuration.UI_MODE_NIGHT_YES;
    }

    @SuppressWarnings("deprecation") // the replacement needs Android 11
    private void applyTheme() {
        boolean light = isLight();
        if (page != null) page.setBackgroundColor(background());
        startup.setBackgroundColor(background());
        int foreground = light ? Color.BLACK : Color.WHITE;
        status.setTextColor(foreground);
        ((TextView) findViewById(R.id.start_title)).setTextColor(foreground);
        View decor = getWindow().getDecorView();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            int bars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            WindowInsetsController controller = decor.getWindowInsetsController();
            if (controller != null) controller.setSystemBarsAppearance(light ? bars : 0, bars);
        } else {
            decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | (light ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
                            | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0));
        }
        run("window.__applyTheme?.({mode:'" + (light ? "Light" : "Dark") + "',override:'"
                + app.themeChoice() + "'})");
    }

    // The page

    private void run(String script) {
        if (pageReady) page.evaluateJavascript(script, null);
    }

    /** Sends the page only what has changed since the last time. */
    @Override
    public void onChanged() {
        if (!pageReady) return;
        JSONObject state = app.snapshot();
        JSONObject news = new JSONObject();
        try {
            for (Iterator<String> keys = state.keys(); keys.hasNext(); ) {
                String key = keys.next();
                String value = String.valueOf(state.get(key));
                if (!value.equals(sent.put(key, value))) news.put(key, state.get(key));
            }
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        if (news.length() > 0) run("window.__budsUpdate(" + news + ")");
    }

    /** Serves the page from the app's own files. Nothing is ever fetched from the internet. */
    private final class AppFiles extends WebViewClient {
        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            Uri address = request.getUrl();
            String path = address.getPath();
            if (!HOST.equals(address.getHost()) || path == null) {
                return new WebResourceResponse("text/plain", "utf-8", null);
            }
            String type = TYPES.get(path.substring(path.lastIndexOf('.') + 1));
            boolean isText = type != null && type.startsWith("text/");
            try {
                return new WebResourceResponse(
                        type, isText ? "utf-8" : null, getAssets().open("web" + path));
            } catch (IOException e) {
                return new WebResourceResponse("text/plain", "utf-8", null);
            }
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            return true; // the page never leaves itself; links go through Bridge
        }

        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            recover(view, "renderer exited");
            return true;
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            if (request.isForMainFrame()) root.post(() -> recover(view, "main page unavailable"));
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            if (page != view || pageReady) return;
            pageReady = true;
            sent.clear();
            applyTheme();
            sendInsets();
            onChanged();
            // A completed navigation alone says nothing about JS startup or the first painted frame.
            view.evaluateJavascript("window.__earshotStarted === true", ok -> {
                if (view != page) return;
                if (!"true".equals(ok)) {
                    recover(view, "initial render failed");
                    return;
                }
                view.postVisualStateCallback(1, new WebView.VisualStateCallback() {
                    @Override public void onComplete(long requestId) {
                        if (view != page) return;
                        root.removeCallbacks(timeout);
                        startup.setVisibility(View.GONE);
                        run("window.__enableModels()");
                        showWidgetTab();
                    }
                });
            });
        }
    }

    /** Lets the page use the camera to scan the code, once someone has allowed it. */
    private final class Camera extends WebChromeClient {
        /** Nothing, instead of the grey play button that shows before the first picture. */
        @Override
        public Bitmap getDefaultVideoPoster() {
            return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888);
        }

        @Override
        public void onPermissionRequest(PermissionRequest request) {
            String[] camera = {PermissionRequest.RESOURCE_VIDEO_CAPTURE};
            boolean ours = HOST.equals(request.getOrigin().getHost());
            boolean onlyCamera = Arrays.equals(camera, request.getResources());
            if (ours && onlyCamera && mayUseCamera()) request.grant(camera);
            else request.deny();
        }
    }

    private boolean mayUseCamera() {
        return checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private void allowCamera(EarshotApp.Done done) {
        if (mayUseCamera()) {
            done.done(true);
            return;
        }
        cameraAnswer = done;
        requestPermissions(new String[] {Manifest.permission.CAMERA}, ASK_CAMERA);
    }

    // What the page can call

    private final class Bridge {
        private final WebView owner;
        Bridge(WebView owner) { this.owner = owner; }

        @JavascriptInterface
        public void call(final int id, final String method, final String arguments) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (owner != page) return;
                    try {
                        handle(method, new JSONArray(arguments), new EarshotApp.Done() {
                            @Override
                            public void done(boolean ok) {
                                if (owner == page) MainActivity.this.run("window.__answer(" + id + "," + ok + ")");
                            }
                        });
                    } catch (JSONException | IllegalArgumentException e) {
                        MainActivity.this.run("window.__answer(" + id + ",false)");
                    }
                }
            });
        }
    }

    private void handle(String method, JSONArray arguments, EarshotApp.Done done)
            throws JSONException {
        switch (method) {
            case "set_anc_mode":
                app.setNoise(arguments.getString(0), done);
                return;
            case "set_anc_cycle":
                app.setNoiseCycle(arguments.getInt(0), done);
                return;
            case "set_gesture":
                app.setGesture(arguments.getString(0), arguments.getString(1), arguments.getInt(2), done);
                return;
            case "output_select":
                done.done(app.outputs.choose(arguments.getInt(0)));
                return;
            case "refresh_outputs":
                app.outputs.refreshPaired();
                break;
            case "connect_paired":
                if (!app.outputs.preferPaired(arguments.getInt(0))) {
                    done.done(false);
                    return;
                }
                open(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
                break;
            case "switch_playback":
                if (Build.VERSION.SDK_INT >= 34) {
                    try {
                        if (android.media.MediaRouter2.getInstance(this).showSystemOutputSwitcher()) break;
                    } catch (RuntimeException unavailable) {
                        // Some phone builds only provide their Bluetooth settings.
                    }
                }
                open(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
                break;
            case "standard_battery":
                done.done(app.readStandardBattery());
                return;
            case "ambient":
                done.done(resumed && app.ambient(arguments.getInt(0), arguments.getInt(1),
                        arguments.optBoolean(2), arguments.optInt(3), arguments.optInt(4)));
                return;
            case "ambient_mix":
                done.done(app.mix(arguments.getInt(0), arguments.getInt(1)));
                return;
            case "offline_translation":
                if (offline == null) offline = new OfflineTranslation();
                done.done(offline.start(arguments.getString(0), arguments.getString(1),
                        arguments.getString(2), arguments.getBoolean(3),
                        text -> run("window.receiveTranslation?.(" + JSONObject.quote(text) + ")")));
                return;
            case "translate":
                String phrase = arguments.getString(0).trim();
                if (phrase.length() > 1000) { done.done(false); return; }
                Intent translator = phrase.isEmpty()
                        ? getPackageManager().getLaunchIntentForPackage("com.google.android.apps.translate")
                        : new Intent("android.intent.action.TRANSLATE").setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, phrase);
                if (!phrase.isEmpty() && translator.resolveActivity(getPackageManager()) == null) {
                    translator = new Intent(Intent.ACTION_SEND).setType("text/plain")
                            .setPackage("com.google.android.apps.translate").putExtra(Intent.EXTRA_TEXT, phrase);
                }
                if (translator == null || translator.resolveActivity(getPackageManager()) == null) {
                    done.done(false);
                    return;
                }
                open(translator);
                break;
            case "check_channel":
                app.checkChannel(arguments.getBoolean(0), done);
                return;
            case "media_key":
                done.done(app.mediaKey(arguments.getString(0)));
                return;
            case "open_bluetooth":
                open(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
                break;
            case "realme_link":
                Intent companion = getPackageManager().getLaunchIntentForPackage("com.realme.link");
                if (companion != null) {
                    app.releaseForCompanion();
                    open(companion);
                } else {
                    open(new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=com.realme.link")));
                }
                break;
            case "fit_test":
                app.fitTest(arguments.getBoolean(0), done);
                return;
            case "edit_preset":
                app.editPreset(arguments.getString(0), arguments.getInt(1), arguments.getString(2), done);
                return;
            case "bass_level":
                app.bassLevel(arguments.getInt(0), done);
                return;
            case "factory_eq":
                app.factoryEq(arguments.getInt(0), done);
                return;
            case "set_switch":
                app.setSwitch(arguments.getString(0), arguments.getBoolean(1), done);
                return;
            case "refresh_touch_controls":
                app.refreshGestures();
                break;
            case "set_touch_lock":
                app.setTouchLock(arguments.getBoolean(0), done);
                return;
            case "auto_history":
                if (app.backups.external()) app.backupDocument(null);
                else {
                    Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("text/plain")
                            .addCategory(Intent.CATEGORY_OPENABLE)
                            .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                            .putExtra(Intent.EXTRA_TITLE, "Earshot-auto.txt");
                    try { startActivityForResult(create, AUTO_HISTORY); }
                    catch (RuntimeException e) { historyMessage("File picker unavailable"); }
                }
                break;
            case "recover_history":
                app.backups.recoverLocal(this::confirmHistory);
                break;
            case "save_all":
            case "read_all":
                boolean saving=method.equals("save_all");
                Intent file=new Intent(saving?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain");
                if (saving) file.putExtra(Intent.EXTRA_TITLE,"Earshot-4-backup.txt");
                startActivityForResult(file,saving?SAVE_ALL:READ_ALL);
                break;
            case "backup_listening":
            case "restore_listening":
                pickHistory(method.equals("backup_listening"));
                break;
            case "refresh_listening":
                onChanged();
                break;
            case "add_widget":
                done.done(addWidget());
                return;
            case "open_map":
                openMap();
                break;
            case "check_link":
                app.checkLink(done);
                return;
            case "refresh_details":
                app.refreshDetails();
                break;
            case "refresh_connections":
                app.refreshDevices();
                break;
            case "look_at_connections":
                app.lookAtDevices();
                break;
            case "check_for_update":
                app.updates().check(done);
                return;
            case "copy_connection":
                app.copyConnection();
                break;
            case "copy_crash":
                app.copyCrash();
                break;
            case "forget_crash":
                app.forgetCrash();
                break;
            case "install_update":
                app.updates().install();
                break;
            case "device_action":
                app.deviceAction(arguments.getString(0), arguments.getInt(1));
                break;
            case "reconnect":
                app.reconnect();
                break;
            case "set_eq_on_buds":
                app.setEqOnBuds(arguments.getBoolean(0), done);
                return;
            case "start_hearing_test":
                done.done(app.testHearing(true));
                return;
            case "stop_hearing_test":
                app.testHearing(false);
                break;
            case "daily":
                done.done(app.schedule(arguments.getInt(0),arguments.getInt(1),arguments.getString(2)));
                return;
            case "automation":
                done.done(app.configureAutomation(arguments.getInt(0), arguments.getString(1), arguments.getInt(2)));
                return;
            case "alert_settings":
                open(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
                break;
            case "phone_tuning":
                done.done(app.tunePhone(arguments.getInt(0), arguments.getJSONArray(1),
                        arguments.getBoolean(2), arguments.getInt(3), arguments.getInt(4)));
                return;
            case "set_hearing":
                app.setHearing(arguments.optJSONObject(0), arguments.getBoolean(1));
                break;
            case "is_worn":
                app.askWorn(done);
                return;
            case "ring_buds":
                app.ring(arguments.getBoolean(0), done);
                return;
            case "allow_camera":
                allowCamera(done);
                return;
            case "sync_with":
                app.syncWith(arguments.getString(0), done);
                return;
            case "stop_sync":
                app.stopSync();
                break;
            case "set_reminder_hour":
                app.setReminderHour(arguments.getInt(0));
                break;
            case "curve_memory":
                done.done(app.curveMemory(arguments.getInt(0), arguments.getInt(1), arguments.getBoolean(2)));
                return;
            case "battery_option":
                done.done(app.batteryOption(arguments.getInt(0), arguments.getString(1), arguments.getBoolean(2)));
                return;
            case "set_alert_level":
                done.done(app.setAlertLevel(arguments.getInt(0), arguments.getInt(1)));
                return;
            case "set_eq":
                app.setEqualizer(arguments.getString(0), arguments.getJSONArray(1));
                break;
            case "set_device_name":
                app.setDeviceName(arguments.getString(0));
                break;
            case "set_bud_color":
                app.setBudColor(arguments.isNull(0) ? null : arguments.getString(0));
                break;
            case "set_theme_override":
                app.setThemeChoice(arguments.getString(0));
                applyTheme();
                break;
            case "set_option":
                app.setOption(arguments.getString(0), arguments.getBoolean(1));
                break;
            case "add_tile":
                addTile(done);
                return;
            case "fix":
                fix(arguments.getString(0));
                break;
            case "open_website":
                open(new Intent(Intent.ACTION_VIEW, Uri.parse(getString(R.string.website))));
                break;
            default:
                throw new IllegalArgumentException(method);
        }
        done.done(true);
    }

    // Permissions and other things the app needs first

    @SuppressLint("MissingPermission") // "bluetooth" is only offered once that permission is there
    private void fix(String missing) {
        if (missing.equals("permission")) {
            List<String> permissions = new ArrayList<>();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                permissions.add(Manifest.permission.BLUETOOTH_CONNECT);
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                permissions.add(Manifest.permission.POST_NOTIFICATIONS);
            }
            requestPermissions(permissions.toArray(new String[0]), ASK_PERMISSIONS);
        } else if (missing.equals("location")) {
            askLocation();
        } else if (missing.equals("bluetooth")) {
            open(new Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE));
        } else {
            open(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
        }
    }

    /** First the position itself. From Android 11 "all the time" has to be a second question. */
    private void askLocation() {
        List<String> permissions = new ArrayList<>();
        boolean first = !app.lastSeen().mayLocate();
        if (first) {
            permissions.add(Manifest.permission.ACCESS_FINE_LOCATION);
            permissions.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q
                || (Build.VERSION.SDK_INT > Build.VERSION_CODES.Q && !first)) {
            permissions.add(Manifest.permission.ACCESS_BACKGROUND_LOCATION);
        }
        if (!permissions.isEmpty()) {
            requestPermissions(permissions.toArray(new String[0]), ASK_LOCATION);
        }
    }

    private void openMap() {
        JSONObject seen = app.lastSeen().get();
        if (seen == null || !seen.has("latitude")) return;
        String place = seen.optDouble("latitude") + "," + seen.optDouble("longitude");
        open(new Intent(Intent.ACTION_VIEW, Uri.parse(
                "geo:" + place + "?q=" + place + "(" + getString(R.string.map_label) + ")")));
    }

    private boolean addWidget() {
        AppWidgetManager widgets = getSystemService(AppWidgetManager.class);
        return widgets != null && widgets.isRequestPinAppWidgetSupported()
                && widgets.requestPinAppWidget(new ComponentName(this, BudsWidget.class), null, null);
    }

    private void openAppSettings() {
        open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", getPackageName(), null)));
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        if (request == ASK_CAMERA && cameraAnswer != null) {
            cameraAnswer.done(mayUseCamera());
            cameraAnswer = null;
        }
        for (int i = 0; i < permissions.length; i++) {
            if (!permissions[i].equals(Manifest.permission.BLUETOOTH_CONNECT)) continue;
            app.outputs.refreshPaired();
            if (results[i] == PackageManager.PERMISSION_GRANTED) {
                app.reconnect();
            } else if (!shouldShowRequestPermissionRationale(permissions[i])) {
                // Android won't ask again, so the only way left is the app's own settings.
                openAppSettings();
            }
        }
        if (request == ASK_LOCATION && results.length > 0 && !app.lastSeen().mayLocateAlways()) {
            String last = permissions[permissions.length - 1];
            boolean refused = results[results.length - 1] != PackageManager.PERMISSION_GRANTED;
            if (refused && !shouldShowRequestPermissionRationale(last)) openAppSettings();
        }
        onChanged();
    }

    private void addTile(final EarshotApp.Done done) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            done.done(false);
            return;
        }
        getSystemService(StatusBarManager.class).requestAddTileService(
                new ComponentName(this, NoiseTile.class), getString(R.string.tile),
                Icon.createWithResource(this, R.drawable.ic_mark), getMainExecutor(),
                new java.util.function.Consumer<Integer>() {
                    @Override
                    public void accept(Integer result) {
                        done.done(result < 1000); // from 1000 up they are errors
                    }
                });
    }

    private static final int SAVE_HISTORY = 51, READ_HISTORY = 52, AUTO_HISTORY = 53, SAVE_ALL=54, READ_ALL=55;

    private void pickHistory(boolean save) {
        Intent intent = new Intent(save ? Intent.ACTION_CREATE_DOCUMENT : Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain");
        if (save) intent.putExtra(Intent.EXTRA_TITLE, "Earshot-listening.txt");
        try {
            startActivityForResult(intent, save ? SAVE_HISTORY : READ_HISTORY);
        } catch (RuntimeException unavailable) {
            historyMessage("File picker unavailable");
        }
    }

    private void historyMessage(String text) {
        android.widget.Toast.makeText(getApplicationContext(), text, android.widget.Toast.LENGTH_LONG).show();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if ((request != SAVE_HISTORY && request != READ_HISTORY && request != AUTO_HISTORY && request != SAVE_ALL && request != READ_ALL) || result != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        if (uri == null || !"content".equals(uri.getScheme())) return;
        if (request == AUTO_HISTORY) {
            try {
                getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                app.backupDocument(uri);
                historyMessage("Automatic file selected");
            } catch (SecurityException e) { historyMessage("Choose a folder that allows ongoing access"); }
            return;
        }
        String snapshot = request == SAVE_HISTORY || request == SAVE_ALL ? app.backupListening() : null;
        new Thread(() -> {
            try {
                if (snapshot != null) {
                    // Validate the entire snapshot before asking the provider to truncate a file.
                    String payload = request == SAVE_ALL ? PortableBackup.encode(
                            getSharedPreferences("earshot", MODE_PRIVATE).getAll(), snapshot) : snapshot;
                    if (request == SAVE_HISTORY) ListeningLog.parseBackup(payload);
                    byte[] encoded = payload.getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    try (java.io.OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                        if (out == null) throw new IOException();
                        out.write(encoded);
                    }
                    runOnUiThread(() -> historyMessage(request==SAVE_ALL?"Portable backup saved":"Listening history saved"));
                    return;
                }
                java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
                try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
                    byte[] buffer = new byte[8192];
                    for (int n; (n = in.read(buffer)) != -1;) {
                        if (bytes.size() + n > (request==READ_ALL?PortableBackup.LIMIT:4*1024*1024)) throw new IOException();
                        bytes.write(buffer, 0, n);
                    }
                }
                if (request==READ_ALL) {
                    PortableBackup file=new PortableBackup(bytes.toString("UTF-8"));
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        new android.app.AlertDialog.Builder(this).setTitle("Restore Earshot settings?")
                            .setMessage("This merges listening history and replaces saved settings, EQ, schedules and battery charts from the file. Only restore your own backup.")
                            .setNegativeButton("Cancel",null).setPositiveButton("Restore",(dialog,which)->{
                                try { app.importPortable(file); applyTheme(); historyMessage("Backup restored"); }
                                catch (JSONException invalid) { historyMessage("Invalid settings"); }
                            }).show();
                    });
                    return;
                }
                ListeningLog backup = ListeningLog.parseBackup(bytes.toString("UTF-8"));
                runOnUiThread(() -> confirmHistory(backup));
            } catch (IOException | RuntimeException | JSONException error) {
                runOnUiThread(() -> historyMessage(snapshot == null
                        ? "Cannot read this Earshot backup. History unchanged." : "Could not save backup"));
            }
        }, "EarshotHistory").start();
    }

    private void confirmHistory(ListeningLog backup) {
        if (isFinishing() || isDestroyed()) return;
        if (backup == null) { historyMessage("No readable automatic backup yet"); return; }
        new android.app.AlertDialog.Builder(this).setTitle("Merge listening history?")
                .setMessage("Existing days are kept. For overlapping playback totals, the higher value in each mode wins.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Merge", (dialog, which) -> {
                    app.restoreListening(backup);
                    historyMessage("Listening history merged");
                }).show();
    }

    private void open(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            run("BudsApp.showToast(\"Couldn't open it on this phone.\")");
        }
    }
}
