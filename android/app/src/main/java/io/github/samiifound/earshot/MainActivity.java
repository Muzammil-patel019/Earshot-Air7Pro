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
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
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
    private static int stops; // of the page, by Android. After two it goes on without 3D
    private boolean pageReady;
    private EarshotApp.Done cameraAnswer;
    private final Map<String, String> sent = new HashMap<>();
    private int top;
    private int bottom;

    @Override
    @SuppressLint("SetJavaScriptEnabled") // it only ever loads the app's own files
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        app = EarshotApp.of(this);

        page = new WebView(this);
        page.setBackgroundColor(getColor(isLight() ? R.color.background_light : R.color.background_dark));
        page.setOverScrollMode(View.OVER_SCROLL_NEVER);
        page.setVerticalScrollBarEnabled(false);
        page.getSettings().setJavaScriptEnabled(true);
        page.getSettings().setAllowFileAccess(false);
        page.getSettings().setAllowContentAccess(false);
        page.getSettings().setTextZoom(
                Math.min(130, Math.round(getResources().getConfiguration().fontScale * 100)));
        page.setWebViewClient(new AppFiles());
        page.setWebChromeClient(new Camera());
        page.addJavascriptInterface(new Bridge(), "EarshotAndroid");
        setContentView(page);
        drawBehindBars();
        applyTheme();
        page.loadUrl("https://" + HOST + "/index.html" + (stops > 1 ? "?flat" : ""));
    }

    @Override
    protected void onStart() {
        super.onStart();
        page.resumeTimers();
        app.watch(this);
        app.setOpen(true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        page.onResume();
        app.outputs.refreshPaired();
        onChanged(); // a permission or Bluetooth may have changed meanwhile
    }

    @Override
    protected void onPause() {
        page.onPause();
        super.onPause();
    }

    @Override
    protected void onStop() {
        app.unwatch(this);
        app.setOpen(false);
        page.pauseTimers();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        page.destroy();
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
        page.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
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

    private boolean isLight() {
        String choice = app.themeChoice();
        if (!choice.equals("auto")) return choice.equals("light");
        int night = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return night != Configuration.UI_MODE_NIGHT_YES;
    }

    @SuppressWarnings("deprecation") // the replacement needs Android 11
    private void applyTheme() {
        boolean light = isLight();
        page.setBackgroundColor(getColor(light ? R.color.background_light : R.color.background_dark));
        View decor = getWindow().getDecorView();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            int bars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            decor.getWindowInsetsController().setSystemBarsAppearance(light ? bars : 0, bars);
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

        /** Android may stop a hidden page to free memory. Without this it would close the app too. */
        @Override
        public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
            pageReady = false;
            stops++;
            recreate();
            return true;
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            pageReady = true;
            sent.clear();
            applyTheme();
            sendInsets();
            onChanged();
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
        @JavascriptInterface
        public void call(final int id, final String method, final String arguments) {
            runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        handle(method, new JSONArray(arguments), new EarshotApp.Done() {
                            @Override
                            public void done(boolean ok) {
                                MainActivity.this.run("window.__answer(" + id + "," + ok + ")");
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

    private void open(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            run("BudsApp.showToast(\"Couldn't open it on this phone.\")");
        }
    }
}
