package io.github.samiifound.earshot;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Application;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.AudioAttributes;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.format.DateFormat;
import android.util.Log;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** What the app knows about the earbuds, shared by the screen, the notification and the tile. */
public class EarshotApp extends Application implements Link.Listener {
    static final String STATUS_CHANNEL = "status";
    static final String ALERT_CHANNEL = "alerts";
    private static final int ALERT_LOW = 2;
    private static final int ALERT_AWAY = 3;
    private static final int ALERT_CHARGE = 4;
    private static final int ALERT_CASE = 5, ALERT_READY = 6;
    private static final int VERY_LOW = 10;
    private static final long AWAY_AFTER = 15000;
    // The buds report a changed level themselves. This is only in case that got lost.
    private static final long BATTERY_EVERY = 120000;
    private static final long BATTERY_EVERY_CLOSED = 900000;
    private static final long LISTEN_EVERY = 10000;
    private static final long LISTEN_EVERY_CLOSED = 30000;
    private static final long LONGEST_SONG_GAP = 900000; // between two looks, while the phone dozes
    private static final long ASK_WORN_EVERY = 20000;
    private static final long ASK_WORN_EVERY_CLOSED = 180000;
    private static final long LONGEST_DOZE = 3 * 3600 * 1000;
    private static final long WANTED_TIME = 20000;
    private static final long RING_TIME = 30000;
    private static final long EQ_EVERY = 4000;
    private static final long DAY = 86400000;
    private static final List<String> ANSWERS_ONLY = Arrays.asList("worn", "eqChanged");
    static final List<String> OPTIONS =
            Arrays.asList("background", "lowAlert", "awayAlert", "lastSeenOn", "reminder", "welcomed", "matchFinish", "connectionCard", "waveMotion");
    private static final List<String> OFF_AT_FIRST =
            Arrays.asList("awayAlert", "lastSeenOn", "welcomed", "waveMotion");

    interface Watcher {
        void onChanged();
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Watcher> watchers = new ArrayList<>();
    private final Equalizer equalizer = new Equalizer();
    private SavedSettings saved;
    private LastCrash diagnostics;
    private String crashReport; // null once it has been dealt with
    private BluetoothAdapter adapter;
    private TimeLeft timeLeft;
    private ListeningLog listening;
    HistoryBackup backups;
    void backupDocument(android.net.Uri uri) { backups.setDocument(uri, listening); }
    private LastSeen lastSeen;
    private Map<String, Integer> touchLock; // while on, the gestures to put back
    private boolean lockChanging;
    private long listenedAt;
    private boolean wasPlaying;
    private long wornAt; // when they were last known to be in an ear, or 0
    private long askedWornAt; // or when they last played sound
    private Updates updates;
    private String wantedNoise; // chosen on the widget before the buds were there
    private long wantedAt;
    private boolean ringing;
    private int sendingCurves; // meanwhile the buds may still report the one they had
    private boolean testingHearing;
    private boolean noRoomForEq;
    private SyncData sync;
    private SyncServer server;
    private String serverKey;
    private WifiManager.MulticastLock hearsQuestions;
    private Link link;
    AudioOutputs outputs;
    private boolean standard() { return !connected && outputs != null && outputs.current() != null; }
    private long lastAudioTick;
    private String playbackPair;

    boolean sleeping() { return session.armed(); }

    boolean backgroundAudio() {
        return standard() && option("background");
    }

    private void scheduleAudio() {
        main.removeCallbacks(countAudio);
        lastAudioTick = SystemClock.elapsedRealtime();
        if (!standard() || (!open && !backgroundAudio())) return;
        if (open && option("background")) StatusService.start(this);
        main.postDelayed(countAudio, open ? 5000 : 15000);
    }
    private final Runnable countAudio = new Runnable() {
        @Override public void run() {
            long now = SystemClock.elapsedRealtime();
            long elapsed = now - lastAudioTick;
            lastAudioTick = now;
            if (standard() && (open || backgroundAudio()) && elapsed > 0 && elapsed < 45000 && isPlaying()) {
                boolean savedNow = listening.add(elapsed / 1000f, "OFF", new Battery(), dateOf(new Date()), playbackPair);
                if (savedNow && server != null) server.tellNews();
                if (open) changed();
            }
            if (standard() && (open || backgroundAudio())) main.postDelayed(this, open ? 5000 : 15000);
        }
    };
    private AmbientPlayer ambient;
    private boolean ambientError;
    private boolean ambientBackground;
    boolean ambientInBackground() { return ambient != null && ambientBackground; }
    void pauseAmbient() { if (!ambientBackground) stopAmbient(); }
    boolean mix(int layer, int percent) {
        if (ambient == null || layer<0 || layer>5 || percent<0 || percent>100) return false;
        ambient.mix(layer, percent);
        return true;
    }

    void stopAmbient() {
        if (ambient != null) ambient.cancel();
    }

    boolean ambient(int route, int scene) { return ambient(route,scene,false,0,0); }

    boolean ambient(int route, int scene, boolean background, int layer, int percent) {
        if (scene == 0) { stopAmbient(); return true; }
        AudioManager audio = getSystemService(AudioManager.class);
        AudioDeviceInfo target = outputs.current();
        if (scene < 1 || scene > 5 || route != profileSession || target == null || !open
                || ambient != null || channelCheck != null || testingHearing || fitRunning || ringing
                || audio.getMode() != AudioManager.MODE_NORMAL || audio.isMusicActive()
                || audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) return false;
        AmbientPlayer player = new AmbientPlayer(scene, target, audio);
        ambient = player;
        ambientError = false;
        ambientBackground = background;
        mix(layer,percent);
        if (background) {
            try { startForegroundService(new Intent(this,MindFlowService.class)); }
            catch (RuntimeException unavailable) { ambient=null; ambientBackground=false; return false; }
        }
        new Thread(() -> {
            boolean ok = false;
            try { ok = player.play(); }
            finally {
                boolean failed = !ok;
                main.post(() -> {
                    ambient = null;
                    ambientBackground = false;
                    ambientError = failed && open && route == profileSession;
                    changed();
                });
            }
        }, "Earshot ambient").start();
        changed();
        return true;
    }

    void checkChannel(boolean right, Done done) {
        AudioDeviceInfo target = outputs.current();
        AudioManager audio = getSystemService(AudioManager.class);
        if (!open || ambient != null || target == null || channelCheck != null || ringing || testingHearing || fitRunning
                || audio.getMode() != AudioManager.MODE_NORMAL || audio.isMusicActive()
                || audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) {
            done.done(false);
            return;
        }
        ChannelCheck check = new ChannelCheck();
        channelCheck = check;
        new Thread(() -> {
            boolean played = check.play(target, right);
            main.post(() -> {
                channelCheck = null;
                done.done(played);
            });
        }, "stereo check").start();
    }

    boolean mediaKey(String op) {
        try {
            boolean ok = outputs.key(op);
            main.postDelayed(this::changed, 175);
            return ok;
        } catch (RuntimeException e) { return false; }
    }
    boolean readStandardBattery() {
        boolean ok = outputs.readBattery(adapter);
        changed();
        return ok;
    }
    void releaseForCompanion() {
        link.suspended = true;
        link.route(outputs.current());
    }
    // The address stays in native preferences. A session number lets the UI
    // discard stale setup and connection events without exposing the address.
    private String profile;
    private int profileSession;
    private BatteryHistory history;
    private boolean readyArmed;
    private Battery earlyReport;
    private String pref(String name) {
        return profile == null ? name : profile + "." + name;
    }
    private void selectProfile() {
        String next = outputs.finishKey();
        if (java.util.Objects.equals(next, profile)) return;
        profile = next;
        timeLeft.reset();
        loadSchedules();
        playbackPair = next == null ? null : java.util.UUID.nameUUIDFromBytes(
                next.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        profileSession++;
        earlyReport = null;
        readyArmed = false;
        history = profile == null ? null : new BatteryHistory(
                saved.getString(pref("battery_history"), ""), System.currentTimeMillis());
        alertedAt = 100;
        if (profile != null && !saved.contains(pref("initialized"))) {
            SharedPreferences.Editor edit = saved.edit();
            // Preserve the previous shared setup as a starting point on upgrade.
            for (String name : Arrays.asList("eq_preset", "eq_gains", "eq_custom", "last_cancelling")) {
                String old = saved.getString(name, null);
                if (old != null) edit.putString(pref(name), old);
            }
            edit.putBoolean(pref("initialized"), true).apply();
        }
        lastCancelling = saved.getString(pref("last_cancelling"), "ANC_MAX");
    }
    private boolean wornBeforeControlLoss;

    private final ListeningSession session = new ListeningSession();
    private boolean gameOwned, gamePending, gameFailed;
    private String automaticTone = "";
    private final Runnable automate = this::evaluateAutomation;
    private final AlarmManager.OnAlarmListener timerWake = this::evaluateAutomation;

    private boolean rule(String key) {
        return profile != null && saved.getBoolean(pref(key), false);
    }

    private int breakMinutes() {
        return profile == null ? 0 : saved.getInt(pref("break_minutes"), 0);
    }

    private void stopAutomation() {
        main.removeCallbacks(automate);
        if (session.armed()) setDeadline(0);
        session.reset();
        automaticTone = "";
        gameOwned = gamePending = gameFailed = false;
    }

    private void setDeadline(int minutes) {
        session.timer(SystemClock.elapsedRealtime(), minutes);
        try {
            AlarmManager alarms = getSystemService(AlarmManager.class);
            alarms.cancel(timerWake);
            if (minutes > 0) alarms.set(AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    SystemClock.elapsedRealtime() + minutes * ListeningSession.MINUTE,
                    "Earshot sleep", timerWake, main);
        } catch (RuntimeException ignored) { /* The elapsed-time callback remains active. */ }
    }

    boolean configureAutomation(int route, String name, int value) {
        if (route != profileSession || profile == null || outputs.current() == null) return false;
        switch (name) {
            case "sleep":
                if (!Arrays.asList(0, 5, 15, 30, 45, 60, 90, 120).contains(value)) return false;
                setDeadline(value);
                if (value > 0) StatusService.start(this);
                break;
            case "break_minutes":
                if (!Arrays.asList(0, 30, 45, 60, 90, 120).contains(value)) return false;
                saved.edit().putInt(pref(name), value).apply();
                session.resetBreak();
                break;
            case "auto_game":
                if (value == 1 && (!noiseReady() || !controls.containsKey("gameMode"))) return false;
                gameFailed = false;
                // fall through
            case "auto_sound":
                if (value != 0 && value != 1) return false;
                saved.edit().putBoolean(pref(name), value == 1).apply();
                break;
            default: return false;
        }
        evaluateAutomation();
        changed();
        return true;
    }

    // Public Android playback metadata only. No package names or usage access.
    private String audioKind(AudioManager audio) {
        String kind = "";
        try {
            for (android.media.AudioPlaybackConfiguration player : audio.getActivePlaybackConfigurations()) {
                AudioAttributes a = player.getAudioAttributes();
                if (a.getUsage() == AudioAttributes.USAGE_GAME) return "Gaming";
                if (a.getUsage() != AudioAttributes.USAGE_MEDIA) continue;
                switch (a.getContentType()) {
                    case AudioAttributes.CONTENT_TYPE_MOVIE: kind = "Movies"; break;
                    case AudioAttributes.CONTENT_TYPE_SPEECH: kind = "Podcast"; break;
                    case AudioAttributes.CONTENT_TYPE_MUSIC: if (kind.isEmpty()) kind = "Music"; break;
                    default: break;
                }
            }
        } catch (RuntimeException unavailable) { return ""; }
        return kind;
    }

    private void matchGame(boolean wanted) {
        if (gamePending || !noiseReady() || link.discovering() || checkingLink || testingHearing
                || fitRunning || ringing || !controls.containsKey("gameMode")) return;
        boolean on = Boolean.TRUE.equals(controls.get("gameMode"));
        if (!wanted && !gameOwned) { gameFailed = false; return; }
        if (!wanted && !on) { gameOwned = gameFailed = false; return; }
        if (wanted == on || gameFailed) return;
        int route = profileSession;
        gamePending = true;
        writeSwitch("gameMode", wanted, ok -> {
            if (route != profileSession || !gamePending) return;
            gamePending = false;
            gameFailed = !ok;
            if (ok) gameOwned = wanted;
            evaluateAutomation();
        });
    }

    private final DailyProfile[] schedules = new DailyProfile[3];
    private DailyProfile scheduled;
    private String previousNoise, ownedNoise;
    private boolean noiseReported, schedulePending, scheduleOverride, scheduleFailed;
    private int noiseEpoch;

    private void resetScheduleNoise() {
        previousNoise = ownedNoise = null;
        // The socket can drop while the same output and daily rule remain active.
        // Discard in-flight writes, but keep the user's override until the rule changes.
        schedulePending = scheduleFailed = false;
        noiseEpoch++;
    }

    private void loadSchedules() {
        scheduled = null;
        scheduleOverride = false;
        resetScheduleNoise();
        for (int i=0;i<schedules.length;i++) {
            schedules[i] = null;
            String text=saved.getString(pref("daily_"+i),"");
            if (!text.isEmpty()) try { schedules[i]=new DailyProfile(text); }
            catch (JSONException invalid) { /* Ignore only this slot. */ }
        }
    }

    boolean schedule(int route, int slot, String json) {
        if (profile==null || route!=profileSession || slot<0 || slot>=3 || json.length()>2048) return false;
        try { schedules[slot]=json.isEmpty()?null:new DailyProfile(json); }
        catch (JSONException invalid) { return false; }
        saved.edit().putString(pref("daily_"+slot),json).apply();
        evaluateAutomation();
        changed();
        return true;
    }

    private void evaluateSchedule(boolean enabled) {
        java.util.Calendar now=java.util.Calendar.getInstance();
        int minute=60*now.get(java.util.Calendar.HOUR_OF_DAY)+now.get(java.util.Calendar.MINUTE);
        DailyProfile active=null;
        if (enabled) for (DailyProfile rule:schedules)
            if (rule!=null && rule.includes(minute)) { active=rule; break; }
        if (scheduled!=active) {
            scheduled=active;
            scheduleOverride=scheduleFailed=false;
            applyEqualizer();
            changed();
        }
        if (schedulePending || scheduleOverride || scheduleFailed || !noiseReported || !noiseReady()
                || link.discovering() || fitRunning || testingHearing || checkingLink || ringing) return;
        if (ownedNoise!=null && !mode.equals(ownedNoise)) {
            // A hardware or companion-app change also takes precedence.
            previousNoise=ownedNoise=null;
            scheduleOverride=true;
            changed();
            return;
        }
        boolean restore=active==null || active.noise.isEmpty();
        String target = restore ? previousNoise : supportedNoise(active.noise);
        if (target == null) {
            ownedNoise = null;
            return;
        }
        if (mode.equals(target)) {
            if (restore) {
                previousNoise = ownedNoise = null;
            } else if (ownedNoise == null) {
                // Observe later manual changes even when no initial write was necessary.
                // Leave previousNoise unset so there is nothing to undo at window end.
                ownedNoise = mode;
                changed();
            }
            return;
        }
        if (previousNoise==null) previousNoise=mode;
        int token=++noiseEpoch;
        schedulePending=true;
        writeNoise(target,true,ok -> {
            if (token!=noiseEpoch) return;
            schedulePending=false;
            scheduleFailed=!ok;
            if (ok && !restore) ownedNoise=mode;
            else previousNoise=ownedNoise=null;
            changed();
        });
    }

    private void evaluateAutomation() {
        main.removeCallbacks(automate);
        if (outputs == null || outputs.current() == null || profile == null) return;
        long now = SystemClock.elapsedRealtime();
        boolean enabled = open || option("background");
        evaluateSchedule(enabled);
        boolean sounds = enabled && rule("auto_sound"), games = enabled && rule("auto_game");
        int interval = enabled ? breakMinutes() : 0;
        boolean armed = session.armed();
        AudioManager audio = getSystemService(AudioManager.class);
        boolean media = (armed || sounds || games || interval > 0) && !testingHearing && !ringing && !fitRunning && channelCheck == null
                && audio.getMode() == AudioManager.MODE_NORMAL && audio.isMusicActive();
        boolean expired = session.expire(now);
        if (armed && !session.armed()) setDeadline(0);
        if (expired && ambient != null) stopAmbient();
        else if (expired && media) {
            try { outputs.key("pause"); } catch (RuntimeException ignored) {}
        }
        if (session.breakDue(now, media && !expired, interval))
            alert(7, "Time for a listening break", "You’ve listened for about " + interval + " minutes. Rest your ears for a few minutes.");
        String kind = session.classify(media && (sounds || games) ? audioKind(audio) : "", now, sounds || games);
        boolean refresh = !kind.equals(session.category) || (armed && !session.armed());
        session.category = kind;
        String tone = sounds ? kind : "";
        int fade = media ? session.fade(now) : 0;
        if (!automaticTone.equals(tone) || session.attenuation != fade) {
            session.attenuation = fade;
            automaticTone = tone;
            applyEqualizer();
            refresh = true;
        }
        matchGame(games && kind.equals("Gaming"));
        if (refresh) changed();
        if (!option("background") && !session.armed()) StatusService.stop();
        if ((enabled && (schedules[0]!=null || schedules[1]!=null || schedules[2]!=null)) || scheduled!=null || previousNoise!=null || sounds || games || interval > 0 || session.armed() || (gameOwned && !gameFailed && noiseReady())) {
            long delay = sounds || games ? 3500 : 10000;
            if (session.armed()) delay = Math.min(delay, session.remaining(now) <= 31000 ? 1000 : session.remaining(now)-30000);
            main.postDelayed(automate, Math.max(100, delay));
        }
    }

    private void outputChanged() {
        if (outputs == null) return;
        selectProfile();
        if (link.output != outputs.current() && !link.rebind(outputs.current())) {
            if (channelCheck != null) channelCheck.cancel();
            if (link.output != null && outputs.current() == null) {
                if (option("lastSeenOn")) lastSeen.remember();
                boolean worn = connected ? battery.isBeingWorn() : wornBeforeControlLoss;
                if (worn && !open && option("awayAlert")) main.postDelayed(alertAway, AWAY_AFTER);
            }
            if (outputs.current() != null) main.removeCallbacks(alertAway);
            stopAmbient();
            ambientError = false;
            stopAutomation();
            lastAudioTick = SystemClock.elapsedRealtime();
            wantedNoise = null;
            earlyReport = null;
            link.route(outputs.current());
            if (connected) onLink(false);
            wornBeforeControlLoss = false;
            scheduleAudio();
            // The link worker checks permissions and bonded devices off the launch thread.
            if (outputs.current() != null && (open || option("background"))) link.wake();
            if (outputs.current() == null) testingHearing = false;
            main.post(automate);
            applyEqualizer();
        }
        changed();
    }
    private volatile boolean open; // the app is on screen

    private boolean connected;
    private String mode = "OFF";
    private String lastCancelling = "ANC_MAX";
    private Battery battery = new Battery();
    private final Map<String, Object> controls = new LinkedHashMap<>();
    private final Map<String, Integer> gestures = new LinkedHashMap<>();
    private final Map<String, String> firmware = new LinkedHashMap<>();
    private List<Protocol.Device> devices = Collections.emptyList();
    private List<Protocol.Preset> devicePresets;
    private Integer hardwareEq;
    private String linkReport;
    private boolean checkingLink;
    private int checkGeneration;
    private ChannelCheck channelCheck;
    private String equalizerStatus = "off";
    private int alertedAt = 100; // the level of the last low-battery alert

    static EarshotApp of(Context context) {
        return (EarshotApp) context.getApplicationContext();
    }

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        diagnostics = new LastCrash(base);
        diagnostics.watch();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        saved = new SavedSettings(getSharedPreferences("earshot", MODE_PRIVATE));
        crashReport = diagnostics.report(this, saved);
        lastCancelling = saved.getString("last_cancelling", lastCancelling);
        BluetoothManager manager = getSystemService(BluetoothManager.class);
        adapter = manager == null ? null : manager.getAdapter();
        link = new Link(adapter, this);
        diagnostics.track(link);
        timeLeft = new TimeLeft(new TimeLeft.Store() {
            @Override
            public float load(String key, float fallback) {
                return saved.getFloat(pref("drain_" + key), fallback);
            }

            @Override
            public void save(String key, float value) {
                saved.edit().putFloat(pref("drain_" + key), value).apply();
            }
        });

        backups = new HistoryBackup(this, this::changed);
        listening = new ListeningLog(new ListeningLog.Store() {
            @Override
            public String load() {
                return saved.getString("listening", "");
            }

            @Override
            public void save(String text) {
                saved.edit().putString("listening", text).apply();
                backups.save(listening, false);
            }
        });
        backups.save(listening, true);
        updates = new Updates(this, getString(R.string.version), new Runnable() {
            @Override
            public void run() {
                changed();
            }
        });
        lastSeen = new LastSeen(this, saved, new Runnable() {
            @Override
            public void run() {
                changed();
            }
        });
        sync = new SyncData(new SyncData.Store() {
            @Override
            public String load() {
                return saved.getString("sync", "");
            }

            @Override
            public void save(String text) {
                saved.edit().putString("sync", text).apply();
            }
        });
        planReminder();

        NotificationManager notifications = getSystemService(NotificationManager.class);
        NotificationChannel status = new NotificationChannel(STATUS_CHANNEL,
                getString(R.string.channel_status), NotificationManager.IMPORTANCE_LOW);
        status.setShowBadge(false);
        notifications.createNotificationChannel(status);
        notifications.createNotificationChannel(new NotificationChannel(ALERT_CHANNEL,
                getString(R.string.channel_alerts), NotificationManager.IMPORTANCE_DEFAULT));
        main.postDelayed(askBattery, BATTERY_EVERY);

        // The rest of the Bluetooth news is in the manifest. Android only sends these to a running app.
        IntentFilter news = new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED);
        news.addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED);
        registerReceiver(new BluetoothReceiver(), news);
        diagnostics.stage("audio routes");
        outputs = new AudioOutputs(this, this::outputChanged);
        outputs.refresh();
    }

    private final Runnable askBattery = new Runnable() {
        @Override
        public void run() {
            if (connected) ask(link.protocol.askBattery());
            main.postDelayed(this, open ? BATTERY_EVERY : BATTERY_EVERY_CLOSED);
        }
    };

    /** Counts the time in an ear, and listening time while sound plays through the earbuds. */
    private final Runnable listen = new Runnable() {
        @Override
        public void run() {
            long now = SystemClock.elapsedRealtime();
            long passed = now - listenedAt;
            listenedAt = now;
            if (!connected) return;
            boolean playing = isPlaying();
            // The phone may doze between two looks while the music goes on.
            long longest = playing && wasPlaying ? LONGEST_SONG_GAP : LISTEN_EVERY_CLOSED * 3;
            wasPlaying = playing;
            if (playing && passed < longest) {
                String date = dateOf(new Date());
                if (listening.add(passed / 1000f, mode, battery, date, playbackPair)) {
                    if (server != null) server.tellNews();
                    if (open) changed();
                }
            } else {
                listening.pause();
            }
            long patience = open ? ASK_WORN_EVERY : ASK_WORN_EVERY_CLOSED;
            if (playing) wear();
            else if (now - askedWornAt >= patience) lookIfWorn();
            main.postDelayed(this, open ? LISTEN_EVERY : LISTEN_EVERY_CLOSED);
        }
    };

    private void lookIfWorn() {
        askedWornAt = SystemClock.elapsedRealtime();
        link.submit(new Link.Job() {
            @Override
            boolean run() {
                // Buds that don't say count as worn: in the case they would disconnect.
                Protocol.Message answer = link.ask(link.protocol.askWorn(), Protocol.WORN);
                return answer == null || !Boolean.FALSE.equals(answer.values.get("worn"));
            }

            @Override
            void done(boolean worn) {
                if (!connected) return;
                if (worn) wear();
                else wornAt = 0;
            }
        });
    }

    /** They are in an ear now. If they were at the last look too, so were they in between. */
    private void wear() {
        long now = System.currentTimeMillis();
        boolean goesOn = wornAt > 0 && now >= wornAt && now - wornAt < LONGEST_DOZE;
        boolean news = listening.wear(goesOn ? wornAt : now, now);
        wornAt = now;
        askedWornAt = SystemClock.elapsedRealtime();
        if (news && server != null) server.tellNews();
    }

    private boolean isPlaying() {
        return getSystemService(AudioManager.class).isMusicActive() && playsToEarbuds();
    }

    private boolean playsToEarbuds() {
        AudioManager audio = getSystemService(AudioManager.class);
        for (AudioDeviceInfo output : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            if (AudioOutputs.wireless(output)) return true;
        }
        return false;
    }

    // Watching

    void watch(Watcher watcher) {
        watchers.add(watcher);
    }

    void unwatch(Watcher watcher) {
        watchers.remove(watcher);
    }

    private void changed() {
        for (Watcher watcher : new ArrayList<>(watchers)) watcher.onChanged();
        BudsWidget.refresh(this);
    }

    void setOpen(boolean isOpen) {
        open = isOpen;
        if (!open) pauseAmbient();
        if (!open && channelCheck != null) channelCheck.cancel();
        main.removeCallbacks(countAudio);
        if (open) {
            link.suspended = false;
            outputs.refresh();
        } else {
            if (standard()) listening.pause();
            listening.save();
            backups.save(listening, true);
        }
        scheduleAudio();
        if (open) {
            connect();
            updates.checkSometimes();
            for (Runnable look : Arrays.asList(listen, askBattery)) { // more often from now on
                main.removeCallbacks(look);
                main.post(look);
            }
            askEqualizer.run();
        } else {
            if (testingHearing) testHearing(false);
            if (fitRunning) fitTest(false, null);
            if (!option("background")) link.drop();
        }
        listenForSync();
        main.post(automate);
        changed();
    }

    // Connection

    /** What stops the app from connecting: "permission", "bluetooth", "pairing" or null. */
    String missing() {
        if (adapter == null) return "unsupported";
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                        != PackageManager.PERMISSION_GRANTED) return "permission";
        if (!adapter.isEnabled()) return "bluetooth";
        return outputs == null || outputs.current() == null ? "pairing" : null;
    }

    @Override
    public boolean mayConnect() {
        return (open || option("background")) && missing() == null && link.findBuds() != null;
    }

    @Override
    public boolean isWaiting() {
        return open;
    }

    void connect() {
        if (!connected) link.wake();
    }

    void reconnect() {
        link.drop();
        if (connected) onLink(false);
        link.restart();
        changed();
    }

    /** Bluetooth news from Android, also while the app is closed. */
    void onBluetooth(String action, BluetoothDevice device) {
        if (BluetoothDevice.ACTION_BOND_STATE_CHANGED.equals(action)
                || BluetoothAdapter.ACTION_STATE_CHANGED.equals(action)) outputs.refreshPaired();
        if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(action)) {
            boolean isBuds = missing() == null && device != null && device.equals(link.findBuds());
            if (!isBuds || link.isConnected() || link.paused()) return;
            if (!open && !option("background")) return;
            if (option("background")) StatusService.start(this);
            link.wake();
        } else if (BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(action)) {
            if (!link.isCurrent(device)) return;
            // They were switched off or sent to another device. Trying again would pull them back.
            if (!open) link.rest();
            link.lostClassic();
        } else {
            if (open && missing() == null) link.wake();
            changed();
        }
    }

    @Override
    public void onLink(boolean isConnected) {
        if (!isConnected) earlyReport = null;
        if (!isConnected) { timeLeft.reset(); noiseReported=false; resetScheduleNoise(); }
        if (connected == isConnected) { changed(); return; }
        diagnostics.stage(isConnected ? "control link connected" : "control link closed");
        connected = isConnected;
        scheduleAudio();
        if (!connected) readyArmed = false;
        if (connected) {
            // Some buds send battery during discovery, before profile verification.
            if (earlyReport != null) {
                recordBattery(earlyReport);
                earlyReport = null;
            }
            touchLock = loadTouchLock();
            lastSeen.stop();
            listenedAt = SystemClock.elapsedRealtime();
            wornAt = 0;
            askedWornAt = 0; // so the first look asks
            main.removeCallbacks(listen);
            main.postDelayed(listen, LISTEN_EVERY);
            boolean isFresh = SystemClock.elapsedRealtime() - wantedAt < WANTED_TIME;
            if (wantedNoise != null && isFresh) setNoise(wantedNoise, null);
            wantedNoise = null;
            main.removeCallbacks(alertAway);
            getSystemService(NotificationManager.class).cancel(ALERT_AWAY);
            if (option("background")) StatusService.start(this);
            if (link.protocol.model.air()) {
                for (int i = 1; i <= 3; i++) main.postDelayed(askGesturesAgain, (link.recovering() ? 8000 : 0) + i * 5000);
            }
        } else {
            main.removeCallbacks(askGesturesAgain);
            main.removeCallbacks(listen);
            if (wornAt > 0) wear();
            wornAt = 0;
            wasPlaying = false;
            listening.pause();
            listening.save();
            // A control socket failure does not mean the user left their earbuds behind.
            wornBeforeControlLoss = outputs.current() != null && battery.isBeingWorn();
            battery = new Battery();
            touchLock = null;
            gestures.clear();
            devicePresets = null;
            hardwareEq = null;
            linkReport = null;
            checkGeneration++;
            checkingLink = false;
            devices = Collections.emptyList();
            ringing = false;
            main.removeCallbacks(stopRinging);
            fitRunning = false;
            fitResult = 0;
            main.removeCallbacks(fitTimeout);
            controls.clear();
            mode = "OFF";
            firmware.clear();
            alertedAt = 100;
        }
        applyEqualizer();
        listenForSync();
        main.post(automate);
        changed();
    }

    /** The buds sometimes leave the first question about touch controls unanswered. */
    private final Runnable askGesturesAgain = new Runnable() {
        @Override
        public void run() {
            if (gestures.isEmpty() && !checkingLink) refreshGestures();
        }
    };

    @Override
    public void onMessage(Protocol.Message message) {
        diagnostics.stage("control reply 0x" + Integer.toHexString(message.command));
        Map<String, Object> values = message.values;
        for (Map.Entry<String, Object> entry : values.entrySet()) {
            Object value = entry.getValue();
            if (entry.getKey().equals("fitResult") || entry.getKey().equals("fitInterrupted")) {
                if (fitRunning) {
                    fitRunning = false;
                    main.removeCallbacks(fitTimeout);
                    fitResult = value instanceof Integer ? (Integer) value : 0;
                    if (fitResult == 0) fitResult = -1;
                }
            }
            else if (value instanceof Battery) setBattery((Battery) value);
            else if (value instanceof String) setMode((String) value);
            else if (entry.getKey().equals("gestures")) setGestures(castGestures(value));
            else if (entry.getKey().equals("firmware")) firmware.putAll(castFirmware(value));
            else if (entry.getKey().equals("devices")) devices = castDevices(value);
            else if (entry.getKey().equals("eqId")) hardwareEq = (Integer) value;
            else if (entry.getKey().equals("eqPresets")) {
                devicePresets = BudsEqualizer.cast(value);
                for (Protocol.Preset preset : devicePresets) if (preset.selected) hardwareEq = preset.id;
                if (!checkingLink) onPresets(devicePresets);
            }
            else if (ANSWERS_ONLY.contains(entry.getKey())) continue;
            else controls.put(entry.getKey(), value);
        }
        if (values.containsKey("canEq")) {
            saved.edit().putBoolean("can_eq", (Boolean) values.get("canEq")).apply();
        }
        changed();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Integer> castGestures(Object value) {
        return (Map<String, Integer>) value;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> castFirmware(Object value) {
        return (Map<String, String>) value;
    }

    @SuppressWarnings("unchecked")
    private static List<Protocol.Device> castDevices(Object value) {
        return (List<Protocol.Device>) value;
    }

    private void setMode(String next) {
        mode = next;
        noiseReported = true;
        if (!mode.startsWith("ANC_")) return;
        lastCancelling = mode;
        saved.edit().putString(pref("last_cancelling"), mode).apply();
    }

    // Settings on the earbuds. `done` hears whether they were accepted.

    interface Done {
        void done(boolean ok);
    }

    private void ask(final byte[]... messages) {
        link.submit(new Link.Job() {
            @Override
            boolean run() {
                for (byte[] message : messages) link.query(message);
                return true;
            }
        });
    }

    void refreshGestures() {
        ask(link.protocol.askGestures(), link.protocol.askNoiseCycle());
    }

    /** An earbud in the closed case doesn't report its firmware, so this asks again. */
    void refreshDetails() {
        if (!connected) { connect(); return; }
        Protocol p = link.protocol;
        ask(p.askFirmware(), p.askColor(), p.askBattery());
        if (!link.verified()) return;
        ask(p.askFeatures(), p.askNoise());
        if (p.model.supports("inEar")) ask(p.askWorn());
        if (p.model.factory()) ask(p.askEqualizer());
        if (p.model.customEq()) ask(p.askPresets());
    }

    /** On-demand read-only checks. A reply must decode and match the current request. */
    void checkLink(final Done done) {
        if (!connected || !link.verified() || checkingLink || ringing || fitRunning || testingHearing) {
            done.done(false);
            return;
        }
        final int generation = ++checkGeneration;
        checkingLink = true;
        linkReport = null;
        changed();
        link.submit(new Link.Job() {
            private String results;

            @Override boolean run() {
                results = new BluetoothCheck(link::ask).run(link.protocol);
                return link.isConnected();
            }

            @Override void done(boolean ok) {
                if (generation != checkGeneration) {
                    done.done(false);
                    return;
                }
                if (ok) linkReport = results;
                checkingLink = false;
                done.done(ok);
                changed();
            }
        });
    }

    void refreshDevices() {
        ask(link.protocol.askFeatures(), link.protocol.askDevices());
    }

    /** The quick question, for a page that is on screen. */
    void lookAtDevices() {
        ask(link.protocol.askDevices());
    }

    void setNoise(final String requested, final Done done) {
        if (scheduled!=null || previousNoise!=null) {
            resetScheduleNoise();
            scheduleOverride=true;
        }
        writeNoise(requested,false,done);
    }

    private String supportedNoise(String requested) {
        return link.protocol.model == Models.WIRELESS3 && requested.startsWith("ANC_")
                ? "ANC_MAX" : requested;
    }

    private void writeNoise(final String requested, boolean automatic, final Done done) {
        final String next = supportedNoise(requested);
        link.submit(new Link.Job() {
            @Override
            boolean run() {
                if (!link.writeForReadback(link.protocol.setNoise(next))) return false;
                Protocol.Message actual = link.ask(link.protocol.askNoise(), Protocol.NOISE);
                return actual != null && next.equals(actual.values.get("ancMode"));
            }

            @Override
            void done(boolean ok) {
                if (ok) {
                    setMode(next);
                    if (!automatic) saved.edit().putString(link.devicePref("preferred_noise"), next).apply();
                }
                if (done != null) done.done(ok);
                changed();
            }
        });
    }

    /** For the widget: connects first if it has to. */
    void setNoiseSoon(String next) {
        if (connected) {
            setNoise(next, null);
            return;
        }
        wantedNoise = next;
        wantedAt = SystemClock.elapsedRealtime();
        connect();
    }

    /** Cancelling, then transparency, then off. */
    void nextNoise() {
        if (mode.startsWith("ANC_")) setNoise("TRANSPARENCY", null);
        else setNoise(mode.equals("TRANSPARENCY") ? "OFF" : lastCancelling, null);
    }

    void setSwitch(final String requested, final boolean on, final Done done) {
        if ("gameMode".equals(requested)) {
            if (gamePending) { done.done(false); return; }
            gameOwned = gameFailed = false;
            if (rule("auto_game")) saved.edit().putBoolean(pref("auto_game"), false).apply();
        }
        writeSwitch(requested, on, done);
    }

    private void writeSwitch(final String requested, final boolean on, final Done done) {
        final String name = requested.equals("volumeEnhancer")
                && (link.protocol.model == Models.AIR7_PRO || !controls.containsKey("volumeEnhancer"))
                ? "voiceEnhancement" : requested;
        if (!connected || !link.protocol.model.supports(name) || !controls.containsKey(name)) {
            done.done(false);
            return;
        }
        link.submit(new Link.Job() {
            @Override
            boolean run() {
                Protocol p = link.protocol;
                if (!link.writeForReadback(p.setSwitch(name, on))) return false;
                if (name.equals("spatialAudio") && !link.writeForReadback(p.spatialType(on))) return false;
                if (name.equals("volumeEnhancer")) {
                    Protocol.Message level = link.ask(p.askVolumeEnhancer(), Protocol.VOLUME_ENHANCER);
                    return level != null && Boolean.valueOf(on).equals(level.values.get(name));
                }
                Protocol.Message check = link.ask(p.askFeatures(), Protocol.FEATURES);
                return check != null && Boolean.valueOf(on).equals(check.values.get(name));
            }

            @Override
            void done(boolean ok) {
                if (ok) controls.put(name, on);
                if (ok && on && name.equals("dualEnabled")) lookAtDevices();
                done.done(ok);
                changed();
            }
        });
    }

    /** True only if the buds really stored it: they answer, then the setting is read back. */
    void setGesture(final String side, final String touch, final int action, final Done done) {
        final String key = side + ":" + touch;
        link.submit(new Link.Job() {
            @Override
            boolean run() {
                Protocol protocol = link.protocol;
                Protocol.Message answer =
                        link.ask(protocol.setGesture(side, touch, action), Protocol.GESTURE_SET);
                if (answer != null && answer.isRefusal()) return false;
                Protocol.Message stored = link.ask(protocol.askGestures(), Protocol.GESTURES);
                Object all = stored == null ? null : stored.values.get("gestures");
                if (all == null || !castGestures(all).containsKey(key)) return answer != null;
                return castGestures(all).get(key) == action;
            }

            @Override
            void done(boolean ok) {
                if (ok) {
                    gestures.put(key, action);
                    saved.edit().putInt(link.devicePref("preferred_" + key), action).apply();
                }
                done.done(ok);
                changed();
            }
        });
    }

    // Touch lock: every gesture set to nothing, and put back afterwards

    private void setGestures(Map<String, Integer> reported) {
        gestures.putAll(reported);
        if (touchLock == null || lockChanging) return;
        // Another device set a gesture meanwhile, so the lock is over.
        for (int action : reported.values()) if (action != 0) keepTouchLock(null);
    }

    private Map<String, Integer> loadTouchLock() {
        try {
            JSONObject kept = new JSONObject(saved.getString(link.devicePref("touch_lock"), "{}"));
            Map<String, Integer> actions = new LinkedHashMap<>();
            for (Iterator<String> keys = kept.keys(); keys.hasNext(); ) {
                String key = keys.next();
                actions.put(key, kept.getInt(key));
            }
            return actions.isEmpty() ? null : actions;
        } catch (JSONException e) {
            return null;
        }
    }

    private void keepTouchLock(Map<String, Integer> actions) {
        touchLock = actions;
        SharedPreferences.Editor edit = saved.edit();
        if (actions == null) edit.remove(link.devicePref("touch_lock")).apply();
        else edit.putString(link.devicePref("touch_lock"), new JSONObject(actions).toString()).apply();
    }

    /** Writes the gestures and reads them back. Only for jobs on the background thread. */
    private boolean writeGestures(Map<String, Integer> actions) {
        Protocol protocol = link.protocol;
        for (Map.Entry<String, Integer> entry : actions.entrySet()) {
            String[] key = entry.getKey().split(":");
            Protocol.Message answer = link.ask(
                    protocol.setGesture(key[0], key[1], entry.getValue()), Protocol.GESTURE_SET);
            if (answer != null && answer.isRefusal()) return false;
        }
        Protocol.Message stored = link.ask(protocol.askGestures(), Protocol.GESTURES);
        Object all = stored == null ? null : stored.values.get("gestures");
        return all != null && castGestures(all).entrySet().containsAll(actions.entrySet());
    }

    void setTouchLock(final boolean on, final Done done) {
        final Map<String, Integer> kept = new LinkedHashMap<>(on ? gestures : orEmpty(touchLock));
        kept.values().removeAll(Collections.singleton(0));
        if (kept.isEmpty() || (on && touchLock != null)) {
            done.done(!on);
            return;
        }
        final Map<String, Integer> wanted = new LinkedHashMap<>(kept);
        if (on) {
            keepTouchLock(new LinkedHashMap<>(gestures)); // first, so they can't be lost halfway
            for (Map.Entry<String, Integer> entry : wanted.entrySet()) entry.setValue(0);
        }
        lockChanging = true;
        link.submit(new Link.Job() {
            private boolean undone;

            @Override
            boolean run() {
                if (writeGestures(wanted)) return true;
                undone = on && writeGestures(kept);
                return false;
            }

            @Override
            void done(boolean ok) {
                lockChanging = false;
                if (ok) gestures.putAll(wanted);
                if (on ? undone : ok) keepTouchLock(null);
                done.done(ok);
                changed();
            }
        });
    }

    private static Map<String, Integer> orEmpty(Map<String, Integer> map) {
        return map == null ? Collections.<String, Integer>emptyMap() : map;
    }

    void setNoiseCycle(final int mask, final Done done) {
        link.submit(new Link.Job() {
            @Override
            boolean run() {
                Protocol protocol = link.protocol;
                Protocol.Message answer = link.ask(protocol.setNoiseCycle(mask), Protocol.NOISE_SET);
                if (answer != null && answer.isRefusal()) return false;
                Protocol.Message stored = link.ask(protocol.askNoiseCycle(), Protocol.NOISE);
                Object value = stored == null ? null : stored.values.get("ancCycleMask");
                return value == null ? answer != null : value.equals(mask);
            }

            @Override
            void done(boolean ok) {
                if (ok) controls.put("ancCycleMask", mask);
                done.done(ok);
                changed();
            }
        });
    }

    void deviceAction(final String code, final int action) {
        link.submit(new Link.Job() {
            @Override
            boolean run() {
                if (!link.send(link.protocol.deviceAction(code, action))) return false;
                SystemClock.sleep(300);
                return link.send(link.protocol.askDevices());
            }
        });
    }

    // Settings on this phone

    boolean option(String name) {
        return saved.getBoolean(optionKey(name), !OFF_AT_FIRST.contains(name));
    }

    private String optionKey(String name) {
        return name.equals("matchFinish") || name.equals("connectionCard") ? pref(name) : name;
    }

    void setOption(String name, boolean on) {
        if (!OPTIONS.contains(name)) return;
        saved.edit().putBoolean(optionKey(name), on).apply();
        if (name.equals("lastSeenOn") && !on) lastSeen.forget();
        if (name.equals("background")) {
            if (!on && !session.armed()) StatusService.stop();
            else if (connected) StatusService.start(this);
            scheduleAudio();
            main.post(automate);
        }
        if (name.equals("reminder")) planReminder();
        changed();
    }

    String deviceName() {
        if (standard()) return outputs.name();
        if (connected && link.protocol.model!=Models.AIR7_PRO) return outputs.name();
        return saved.getString("name", getString(R.string.buds_name));
    }

    void setDeviceName(String name) {
        String trimmed = name.trim();
        if (trimmed.isEmpty()) saved.edit().remove("name").apply();
        else saved.edit().putString("name", trimmed).apply();
        share("name", deviceName());
        changed();
    }

    String themeChoice() {
        return saved.getString("theme", "auto");
    }

    void setThemeChoice(String choice) {
        if (Arrays.asList("auto", "dark", "light").contains(choice)) {
            saved.edit().putString("theme", choice).apply();
        }
    }

    // Legacy colours belonged to the original Air 7 Pro picker.
    void setBudColor(String color) {
        String key = outputs.finishKey();
        if (key == null) {
            saved.edit().putString("color", color).apply();
            share("color", orNull(color));
        } else {
            saved.edit().putString(key, color).apply();
        }
        changed();
    }

    private JSONArray gains(String key) {
        try {
            JSONArray gains = new JSONArray(saved.getString(pref(key), "null"));
            if (gains.length() == Equalizer.POINTS_HZ.length) return gains;
        } catch (JSONException e) {
            return null; // nothing saved yet
        }
        return null;
    }

    // Sound: the equalizer here or on the buds, and the hearing profile

    // Curve memories live on the phone. Applying one is an explicit EQ action.
    boolean curveMemory(int session, int slot, boolean store) {
        if (profile == null || profileSession != session || slot < 0 || slot > 2) return false;
        String key = "curve_slot_" + slot;
        JSONArray values = gains(store ? "eq_gains" : key);
        if (values == null && store) values = new JSONArray(Arrays.asList(0,0,0,0,0,0));
        if (values == null) return false;
        for (int i = 0; i < values.length(); i++) {
            double v = values.optDouble(i, Double.NaN);
            if (!(v >= -6 && v <= 6)) return false;
        }
        if (store) {
            saved.edit().putString(pref(key), values.toString()).apply();
            changed();
        } else setEqualizer("Custom", values);
        return true;
    }

    int alertLevel() {
        int value = saved.getInt(pref("alert_level"), Battery.LOW);
        return value == 30 || value == 40 ? value : Battery.LOW;
    }

    boolean setAlertLevel(int session, int level) {
        if (profile == null || profileSession != session || (level != 20 && level != 30 && level != 40))
            return false;
        saved.edit().putInt(pref("alert_level"), level).apply();
        changed();
        return true;
    }

    void setEqualizer(String preset, JSONArray gains) {
        useEqualizer(preset, gains);
        share("eq", sharedEqualizer());
    }

    private void useEqualizer(String preset, JSONArray gains) {
        keepEqualizer(preset, gains);
        if (isEqOnBuds()) moveToBuds();
        applyEqualizer();
        changed();
    }

    private void keepEqualizer(String preset, JSONArray gains) {
        SharedPreferences.Editor edit = saved.edit();
        edit.putString(pref("eq_preset"), preset).putString(pref("eq_gains"), gains.toString());
        if (preset.equals("Custom")) edit.putString(pref("eq_custom"), gains.toString());
        edit.apply();
    }

    private float[] curve(String key) {
        float[] values = new float[Equalizer.POINTS_HZ.length];
        JSONArray gains = gains(key);
        for (int i = 0; gains != null && i < values.length; i++) {
            values[i] = (float) Math.max(-6, Math.min(6, gains.optDouble(i, 0)));
        }
        return values;
    }

    /**
     * Whether the buds do the work, so that this phone leaves the sound alone. That is the default,
     * until someone decides otherwise here or on another device.
     */
    private boolean isEqOnBuds() {
        if (!connected || !link.protocol.model.customEq()) return false;
        return saved.getBoolean(link.devicePref("eq_on_buds"),
                false);
    }

    private boolean isEqDecided() {
        return saved.contains(link.devicePref("eq_on_buds"));
    }

    private void moveToBuds() {
        final boolean first = !isEqDecided();
        if (!first) saved.edit().putBoolean(link.devicePref("eq_waiting"), true).apply();
        sendCurve(curve("eq_gains"), true, new Done() {
            @Override
            public void done(boolean ok) {
                if (ok || !first || !connected) return;
                noRoomForEq = true; // until the next start
                applyEqualizer();
            }
        });
    }

    /** The buds don't say when another device changes the curve. */
    private final Runnable askEqualizer = new Runnable() {
        @Override
        public void run() {
            main.removeCallbacks(this);
            if (!open) return;
            if (connected && !checkingLink && !link.discovering() && isEqOnBuds())
                ask(link.protocol.askPresets());
            main.postDelayed(this, EQ_EVERY);
        }
    };

    private float[] phoneTrim() {
        float[] values = new float[Equalizer.TRIM_HZ.length];
        try {
            JSONArray stored = new JSONArray(saved.getString(pref("phone_trim"), "[]"));
            for (int i = 0; i < values.length; i++) {
                double gain = stored.optDouble(i, 0);
                if (gain >= -6 && gain <= 6) values[i] = (float) gain;
            }
        } catch (JSONException ignored) {}
        return values;
    }

    private int strength(int ear) {
        return Math.max(0, Math.min(100, saved.getInt(pref("hearing_strength_" + ear), 100)));
    }

    boolean tunePhone(int session, JSONArray values, boolean on, int left, int right) {
        if (session != profileSession || profile == null || testingHearing || values.length() != 10
                || left < 0 || left > 100 || right < 0 || right > 100) return false;
        for (int i = 0; i < values.length(); i++) {
            double gain = values.optDouble(i, Double.NaN);
            if (!(gain >= -6 && gain <= 6)) return false;
        }
        saved.edit().putString(pref("phone_trim"), values.toString()).putBoolean(pref("trim_on"), on)
                .putInt(pref("hearing_strength_0"), left).putInt(pref("hearing_strength_1"), right).apply();
        applyEqualizer();
        changed();
        return true;
    }

    private void applyEqualizer() {
        boolean plain = testingHearing || isEqOnBuds();
        float[] values = plain ? new float[Equalizer.POINTS_HZ.length] : curve("eq_gains");
        float[] trim = scheduled==null ? ListeningSession.preset(automaticTone) : scheduled.trim;
        if (trim == null && saved.getBoolean(pref("trim_on"), false)) trim = phoneTrim();
        equalizerStatus = equalizer.apply(values, testingHearing ? null : trim,
                testingHearing ? null : hearingGains(), connected || standard(),
                testingHearing ? 0 : session.attenuation);
    }

    private void sendCurve(float[] gains, final boolean keep, final Done done) {
        if (!connected) {
            if (done != null) done.done(false);
            return;
        }
        final int[] whole = BudsEqualizer.whole(gains);
        sendingCurves++;
        link.submit(new Link.Job() {
            @Override
            boolean run() {
                Integer before = BudsEqualizer.before(link);
                if (before != null) saved.edit().putInt(link.devicePref("eq_before"), before).apply();
                return BudsEqualizer.store(link, whole);
            }

            @Override
            void done(boolean ok) {
                sendingCurves--;
                if (ok && keep) {
                    saved.edit().putBoolean(link.devicePref("eq_on_buds"), true)
                            .putBoolean(link.devicePref("eq_waiting"), false).apply();
                    applyEqualizer();
                }
                if (done != null) done.done(ok);
                changed();
            }
        });
    }

    void setEqOnBuds(boolean on, final Done done) {
        if (on) {
            sendCurve(curve("eq_gains"), true, done);
            return;
        }
        sendingCurves++;
        link.submit(new Link.Job() {
            @Override
            boolean run() {
                int before = saved.getInt(link.devicePref("eq_before"), BudsEqualizer.OWN_SOUND);
                return BudsEqualizer.restore(link, before);
            }

            @Override
            void done(boolean ok) {
                sendingCurves--;
                if (ok) {
                    saved.edit().putBoolean(link.devicePref("eq_on_buds"), false).remove(link.devicePref("eq_waiting")).apply();
                    applyEqualizer();
                }
                done.done(ok);
                changed();
            }
        });
    }

    /** News of the presets on the buds, also when another device changed them. */
    private void onPresets(List<Protocol.Preset> presets) {
        if (!connected || !link.protocol.model.customEq() || sendingCurves > 0 || testingHearing) return;
        Protocol.Preset ours = BudsEqualizer.ours(presets);
        boolean used = ours != null && ours.compatible(link.protocol.model) && ours.selected;
        if (!used && !isEqDecided()) {
            // A phone-side EQ on a previous output must not write a curve to new earbuds.
            saved.edit().putBoolean(link.devicePref("eq_on_buds"), false).apply();
            applyEqualizer();
            return;
        }
        if (isEqOnBuds() && saved.getBoolean(link.devicePref("eq_waiting"), false)) {
            moveToBuds();
            return;
        }
        if (used != isEqOnBuds() || !isEqDecided()) saved.edit().putBoolean(link.devicePref("eq_on_buds"), used).apply();
        if (used && !Arrays.equals(BudsEqualizer.whole(curve("eq_gains")), ours.gains)) {
            String preset = BudsEqualizer.presetOf(ours.gains);
            JSONArray gains = new JSONArray();
            for (int gain : ours.gains) gains.put(gain);
            keepEqualizer(preset, preset.equals("Custom") ? gains : presetGains(preset));
        }
        applyEqualizer();
    }

    private static JSONArray presetGains(String preset) {
        JSONArray gains = new JSONArray();
        for (float gain : Equalizer.PRESETS.get(preset)) gains.put(Double.valueOf(Math.round(gain * 2) / 2.0));
        return gains;
    }

    /** The profile from hearing.js and whether it is on. */
    private JSONObject hearing() {
        try {
            return new JSONObject(saved.getString("hearing", "{}"));
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    private float[][] hearingGains() {
        JSONObject profile = hearing().optJSONObject("profile");
        if (profile == null || !hearing().optBoolean("on")) return null;
        float[][] gains = new float[2][Equalizer.HEARING_HZ.length];
        for (int ear = 0; ear < 2; ear++) {
            JSONArray row = profile.optJSONArray(ear == 0 ? "left" : "right");
            if (row == null || row.length() != gains[ear].length) return null;
            for (int i = 0; i < gains[ear].length; i++) {
                gains[ear][i] = (float) Math.max(0, Math.min(6, row.optDouble(i, 0))) * strength(ear) / 100f;
            }
        }
        return gains;
    }

    void setHearing(JSONObject profile, boolean on) {
        useHearing(profile, on);
        share("hearing", hearing());
        changed();
    }

    private void useHearing(JSONObject profile, boolean on) {
        try {
            JSONObject hearing = new JSONObject().put("profile", orNull(profile)).put("on", on);
            saved.edit().putString("hearing", hearing.toString()).apply();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        applyEqualizer();
    }

    /** The test needs the plain sound. False if it doesn't go to the earbuds. */
    boolean testHearing(boolean on) {
        if (on && (ambient != null || channelCheck != null || fitRunning || ringing || !playsToEarbuds())) return false;
        testingHearing = on;
        applyEqualizer();
        if (isEqOnBuds()) {
            sendCurve(on ? new float[Equalizer.POINTS_HZ.length] : curve("eq_gains"), false, null);
        }
        return true;
    }

    private boolean fitRunning;
    private int fitResult;
    private final Runnable fitTimeout = new Runnable() {
        @Override public void run() {
            if (!fitRunning) return;
            fitTest(false, null);
            fitResult = -2;
            changed();
        }
    };

    void fitTest(final boolean start, final Done done) {
        if (start && (ambient != null || channelCheck != null || !connected || !link.protocol.model.fit() || fitRunning || ringing || testingHearing
                || battery.chargingLeft || battery.chargingRight)) {
            if (done != null) done.done(false);
            return;
        }
        main.removeCallbacks(fitTimeout);
        fitRunning = start;
        fitResult = 0;
        if (start) main.postDelayed(fitTimeout, 20000);
        changed();
        link.submit(new Link.Job() {
            @Override boolean run() {
                if (!start) return link.send(link.protocol.fit(false));
                Protocol.Message reply = link.ask(link.protocol.fit(true), Protocol.FIT_ACK);
                // Some firmware only reports the final result as a notification.
                return link.isConnected() && (reply == null || !reply.isRefusal());
            }
            @Override void done(boolean ok) {
                if (!ok && start && fitRunning) {
                    main.removeCallbacks(fitTimeout);
                    fitRunning = false;
                    fitResult = -1;
                    changed();
                }
                if (done != null) done.done(ok);
            }
        });
    }

    void bassLevel(final int level, final Done done) {
        if (!connected || !link.protocol.model.bassLevel() || !controls.containsKey("bassLevel")
                || level < -5 || level > 5) { done.done(false); return; }
        link.submit(new Link.Job() {
            @Override boolean run() {
                if (!link.writeForReadback(link.protocol.setBassLevel(level))) return false;
                Protocol.Message check = link.ask(link.protocol.build(0x0124), 0x8124);
                return check != null && Integer.valueOf(level).equals(check.values.get("bassLevel"));
            }
            @Override void done(boolean ok) { done.done(ok); }
        });
    }

    void editPreset(final String op, int id, String input, final Done done) {
        Models model = link.protocol.model;
        if (!connected || !model.customEq() || devicePresets == null || sendingCurves > 0 || testingHearing
                || !Arrays.asList("add", "select", "update", "rename", "delete").contains(op)) {
            done.done(false);
            return;
        }
        final Protocol.Preset shown = BudsEqualizer.find(devicePresets, id);
        boolean add = op.equals("add");
        if (!add && (shown == null || !shown.compatible(model) || shown.name.equals(BudsEqualizer.NAME))) {
            done.done(false);
            return;
        }
        boolean naming = add || op.equals("rename");
        final String name = naming ? input.trim() : shown.name;
        if (naming && (name.isEmpty() || name.getBytes(StandardCharsets.UTF_8).length > 24
                || name.equalsIgnoreCase(BudsEqualizer.NAME) || name.matches(".*[\\p{Cntrl}].*"))) {
            done.done(false);
            return;
        }
        final int[] gains = add || op.equals("update") ? BudsEqualizer.whole(curve("eq_gains")) : shown.gains;
        sendingCurves++;
        link.submit(new Link.Job() {
            @Override boolean run() {
                return BudsEqualizer.edit(link, op, shown, name, gains);
            }
            @Override void done(boolean ok) {
                sendingCurves--;
                if (ok && !op.equals("delete") && !op.equals("rename")) {
                    saved.edit().putBoolean(link.devicePref("eq_on_buds"), false)
                            .remove(link.devicePref("eq_waiting")).apply();
                    useEqualizer("Balanced", presetGains("Balanced"));
                }
                if (connected && link.protocol.model.customEq()) ask(link.protocol.askPresets());
                done.done(ok);
                changed();
            }
        });
    }

    void factoryEq(final int id, final Done done) {
        if (!connected || !link.protocol.model.factory() || id < 0 || id >= link.protocol.model.firstCustom() || sendingCurves > 0 || testingHearing) {
            done.done(false);
            return;
        }
        sendingCurves++;
        link.submit(new Link.Job() {
            @Override boolean run() {
                Protocol p = link.protocol;
                if (!link.writeForReadback(p.selectEqualizer(id))) return false;
                Protocol.Message current = link.ask(p.askEqualizer(), Protocol.EQ);
                return current != null && Integer.valueOf(id).equals(current.values.get("eqId"));
            }
            @Override void done(boolean ok) {
                sendingCurves--;
                if (ok) {
                    saved.edit().putBoolean(link.devicePref("eq_on_buds"), false).remove(link.devicePref("eq_waiting"))
                            .putInt(link.devicePref("eq_before"), id).apply();
                    if (link.protocol.model.customEq()) ask(link.protocol.askPresets());
                    useEqualizer("Balanced", presetGains("Balanced"));
                }
                done.done(ok);
                changed();
            }
        });
    }

    // Find my buds

    void askWorn(final Done done) {
        link.submit(new Link.Job() {
            @Override
            boolean run() {
                Protocol.Message answer = link.ask(link.protocol.askWorn(), Protocol.WORN);
                return answer == null || !Boolean.FALSE.equals(answer.values.get("worn"));
            }

            @Override
            void done(boolean worn) {
                done.done(worn);
            }
        });
    }

    /** Plays a loud sound on both. It stops by itself after a while. */
    void ring(final boolean on, final Done done) {
        if (on && (ambient != null || channelCheck != null || fitRunning || testingHearing)) {
            if (done != null) done.done(false);
            return;
        }
        main.removeCallbacks(stopRinging);
        link.submit(new Link.Job() {
            @Override
            boolean run() {
                return link.isAccepted(link.protocol.ring(on), Protocol.RING_SET);
            }

            @Override
            void done(boolean ok) {
                if (ok) ringing = on;
                if (ok && on) main.postDelayed(stopRinging, RING_TIME);
                if (done != null) done.done(ok);
                changed();
            }
        });
    }

    private final Runnable stopRinging = new Runnable() {
        @Override
        public void run() {
            ring(false, null);
        }
    };

    // Sync with the PC

    /** Someone changed a setting that the PC should have too. */
    private void share(String name, Object value) {
        sync.note(name, value, now());
        if (server != null) server.tellNews();
    }

    private static double now() {
        return System.currentTimeMillis() / 1000.0;
    }

    private JSONObject sharedEqualizer() {
        try {
            return new JSONObject()
                    .put("preset", saved.getString(pref("eq_preset"), "Balanced"))
                    .put("custom", orNull(gains("eq_custom")));
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Uses the code that the PC shows. False if it has a typing mistake. */
    void syncWith(final String code, final Done done) {
        new Thread("sync key") { // making the key takes a moment
            @Override
            public void run() {
                final byte[] key = Seal.keyOf(code);
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (key != null) beginSync(key);
                        done.done(key != null);
                    }
                });
            }
        }.start();
    }

    private void beginSync(byte[] key) {
        StringBuilder hex = new StringBuilder();
        for (byte part : key) hex.append(String.format("%02x", part));
        sync.begin(hex.toString());
        // Something that was chosen wins over something that was never touched.
        boolean chosen = !sharedEqualizer().optString("preset").equals("Balanced")
                || gains("eq_custom") != null;
        sync.note("name", deviceName(), saved.contains("name") ? 1 : 0);
        sync.note("color", orNull(saved.getString("color", null)), saved.contains("color") ? 1 : 0);
        sync.note("eq", sharedEqualizer(), chosen ? 1 : 0);
        sync.note("hearing", hearing(), hearing().isNull("profile") ? 0 : 1);
        listenForSync();
        changed();
    }

    void stopSync() {
        sync.begin(null);
        listenForSync();
        changed();
    }

    /** The PC does the asking. This phone only listens while the app is open, to save battery. */
    private void listenForSync() {
        final String key = sync.key();
        boolean wanted = key != null && open;
        if (wanted && server != null && server.isRunning() && key.equals(serverKey)) return;
        if (server != null) server.stop();
        server = null;
        serverKey = key;
        if (hearsQuestions == null && wanted) {
            WifiManager wifi = getSystemService(WifiManager.class);
            if (wifi != null) hearsQuestions = wifi.createMulticastLock("earshot");
            if (hearsQuestions != null) hearsQuestions.setReferenceCounted(false);
        }
        if (hearsQuestions != null && wanted) hearsQuestions.acquire();
        else if (hearsQuestions != null) hearsQuestions.release();
        if (!wanted) return;
        byte[] bytes = new byte[key.length() / 2];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) Integer.parseInt(key.substring(i * 2, i * 2 + 2), 16);
        }
        server = new SyncServer(bytes, SyncServer.PORT, new SyncServer.Exchange() {
            @Override
            public byte[] exchange(final byte[] received) {
                FutureTask<byte[]> task = new FutureTask<>(new Callable<byte[]>() {
                    @Override
                    public byte[] call() throws JSONException {
                        return onSync(new String(received, StandardCharsets.UTF_8));
                    }
                });
                main.post(task);
                try {
                    return task.get(4, TimeUnit.SECONDS);
                } catch (InterruptedException | ExecutionException | TimeoutException e) {
                    Log.w("Earshot", "Couldn't sync", e);
                    return null;
                }
            }

            @Override
            public void onLeft() {
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        changed();
                    }
                });
            }
        });
        server.start();
    }

    private byte[] onSync(String received) throws JSONException {
        if (sync.key() == null) return null;
        useSynced(sync.merge(new JSONObject(received), now()));
        JSONObject answer = sync.bundle(Build.MODEL, SyncData.log(listening));
        changed();
        return answer.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** Settings that were changed on the PC. */
    private void useSynced(JSONObject news) throws JSONException {
        if (!news.optString("name").trim().isEmpty()) {
            saved.edit().putString("name", news.getString("name")).apply();
        }
        if (news.has("color")) {
            String color = news.isNull("color") ? null : news.getString("color");
            saved.edit().putString("color", color).apply();
        }
        JSONObject shared = news.optJSONObject("eq");
        if (shared != null) {
            JSONArray custom = shared.optJSONArray("custom");
            if (custom != null && custom.length() == Equalizer.POINTS_HZ.length) {
                saved.edit().putString(pref("eq_custom"), custom.toString()).apply();
            }
            String preset = shared.optString("preset");
            JSONArray own = gains("eq_custom");
            if (Equalizer.PRESETS.containsKey(preset)) useEqualizer(preset, presetGains(preset));
            else if (preset.equals("Custom") && own != null) useEqualizer(preset, own);
        }
        JSONObject heard = news.optJSONObject("hearing");
        if (heard != null) useHearing(heard.optJSONObject("profile"), heard.optBoolean("on"));
    }

    private JSONObject syncForPages() throws JSONException {
        JSONObject partner = sync.partner();
        return new JSONObject()
                .put("code", JSONObject.NULL)
                .put("name", partner == null ? JSONObject.NULL : partner.get("name"))
                .put("time", partner == null ? JSONObject.NULL : partner.get("time"))
                .put("live", server != null && server.hasVisitor())
                .put("waiting", sync.key() != null && partner == null);
    }

    // Charge reminder

    private int reminderHour() {
        return saved.getInt("reminder_hour", ChargeReminder.HOURS[1]);
    }

    void setReminderHour(int hour) {
        saved.edit().putInt("reminder_hour", hour).apply();
        planReminder();
        changed();
    }

    private void planReminder() {
        AlarmManager alarms = getSystemService(AlarmManager.class);
        PendingIntent remind = PendingIntent.getBroadcast(this, 0,
                new Intent(this, ReminderReceiver.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        alarms.cancel(remind);
        if (!option("reminder")) return;
        Calendar next = Calendar.getInstance();
        next.set(Calendar.HOUR_OF_DAY, reminderHour());
        next.set(Calendar.MINUTE, 0);
        next.set(Calendar.SECOND, 0);
        if (next.getTimeInMillis() <= System.currentTimeMillis()) next.add(Calendar.DATE, 1);
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.getTimeInMillis(), remind);
    }

    /** Remembers the levels, because in the evening the buds are often put away. */
    private void keepLevels() {
        SharedPreferences.Editor edit = saved.edit();
        long time = System.currentTimeMillis();
        if (battery.lowest() != null) {
            edit.putInt("seen_buds", battery.lowest()).putLong("seen_buds_at", time);
        }
        if (battery.box != null) {
            int level = battery.chargingBox ? 100 : battery.box;
            edit.putInt("seen_case", level).putLong("seen_case_at", time);
            if (profile != null) edit.putInt(pref("case_level"), battery.box)
                    .putLong(pref("case_seen"), time);
        }
        edit.apply();
    }

    private Integer seenLevel(String part, long fresh) {
        long age = System.currentTimeMillis() - saved.getLong(part + "_at", 0);
        return age > fresh ? null : (Integer) saved.getInt(part, 0);
    }

    void remind() {
        planReminder();
        Integer level = seenLevel("seen_buds", DAY);
        if (level == null || !option("reminder")) return;
        Integer box = seenLevel("seen_case", 2 * DAY);
        Map<String, float[]> days = sync.withOthers("days", listening.days());
        float[] minutes = new float[ChargeReminder.LOOK_BACK];
        Calendar day = Calendar.getInstance();
        for (int i = 0; i < minutes.length; i++) {
            float[] row = days.get(dateOf(day.getTime()));
            if (row != null) minutes[i] = (row[0] + row[1] + row[2]) / 60;
            day.add(Calendar.DATE, -1);
        }
        float life = ChargeReminder.RATED_LIFE;
        for (float[] row : sync.withOthers("drain", listening.drain()).values()) {
            Integer measured = ListeningLog.life(row, true);
            if (measured == null) measured = ListeningLog.life(row, false);
            if (measured != null) life = measured; // the last month comes last
        }
        Float usual = ChargeReminder.usual(minutes);
        ChargeReminder.Advice advice = ChargeReminder.advice(level, box, life, usual);
        if (advice == ChargeReminder.Advice.NONE) return;
        String left = ChargeReminder.inWords(ChargeReminder.left(level, box, life));
        String text = box == null ? getString(R.string.charge_buds, level, left)
                : getString(R.string.charge_both, box, level, left);
        if (usual != null) {
            text += " " + getString(R.string.charge_usual, ChargeReminder.inWords(usual));
        }
        alert(ALERT_CHARGE, getString(advice == ChargeReminder.Advice.CHARGE_CASE
                ? R.string.charge_case_title : R.string.charge_buds_title), text);
    }

    private static String dateOf(Date date) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(date);
    }

    // Alerts

    boolean batteryOption(int session, String key, boolean on) {
        if (profile == null || session != profileSession || !noiseReady()) return false;
        if (!key.equals("caseAlert") && !key.equals("readyAlert")) return false;
        saved.edit().putBoolean(pref(key), on).apply();
        if (key.equals("readyAlert")) readyArmed = on && BatteryHistory.armReady(false, battery);
        changed();
        return true;
    }

    private void recordBattery(Battery b) {
        if (history == null || !noiseReady()) return;
        long now = System.currentTimeMillis();
        history.record(now, b);
        SharedPreferences.Editor edit = saved.edit().putString(pref("battery_history"), history.encode(now));
        boolean wasLow = saved.getBoolean(pref("case_latched"), false);
        boolean low = BatteryHistory.caseLow(wasLow, b);
        if (low && !wasLow && saved.getBoolean(pref("caseAlert"), false)) {
            alert(ALERT_CASE, deviceName(), "Case at " + b.box + "%. Charge the case soon.");
            edit.putBoolean(pref("case_latched"), true);
        } else if (!low && wasLow) edit.putBoolean(pref("case_latched"), false);
        if (saved.getBoolean(pref("readyAlert"), false)) {
            boolean armed = BatteryHistory.armReady(readyArmed, b);
            if (readyArmed && !armed && b.lowest() != null && b.lowest() >= 90)
                alert(ALERT_READY, deviceName(), "Both earbuds have reached at least 90%.");
            readyArmed = armed;
        }
        edit.apply();
    }

    private void setBattery(Battery next) {
        if (connected) recordBattery(next);
        else earlyReport = next;
        battery = next;
        keepLevels();
        Integer lowest = battery.lowest();
        if (lowest == null) return;
        if (battery.chargingLeft || battery.chargingRight || lowest > alertLevel()) {
            alertedAt = 100;
            return;
        }
        boolean isNews = alertedAt == 100 || (lowest <= VERY_LOW && alertedAt > VERY_LOW);
        if (!isNews || lowest == 0) return;
        alertedAt = lowest;
        if (!option("lowAlert")) return;
        Integer[] minutes = minutesLeft();
        Integer least = minutes[0] == null ? minutes[1]
                : minutes[1] == null ? minutes[0] : Integer.valueOf(Math.min(minutes[0], minutes[1]));
        String text = least == null ? getString(R.string.low_text)
                : getString(R.string.low_text_time, Math.max(5, Math.round(least / 5f) * 5));
        alert(ALERT_LOW, getString(R.string.low_title, deviceName(), lowest), text);
    }

    private final Runnable alertAway = new Runnable() {
        @Override
        public void run() {
            if (connected || standard() || adapter == null || !adapter.isEnabled()) return;
            Date lost = new Date(System.currentTimeMillis() - AWAY_AFTER);
            String time = DateFormat.getTimeFormat(EarshotApp.this).format(lost);
            alert(ALERT_AWAY, getString(R.string.away_title, deviceName()),
                    getString(R.string.away_text, time));
        }
    };

    private void alert(int id, String title, String text) {
        try {
            getSystemService(NotificationManager.class).notify(id,
                    new android.app.Notification.Builder(this, ALERT_CHANNEL)
                            .setSmallIcon(R.drawable.ic_mark)
                            .setColor(getColor(R.color.signal))
                            .setContentTitle(title)
                            .setContentText(text)
                            .setStyle(new android.app.Notification.BigTextStyle().bigText(text))
                            .setContentIntent(openApp())
                            .setAutoCancel(true)
                            .build());
        } catch (SecurityException e) {
            Log.i("Earshot", "Notifications aren't allowed");
        }
    }

    PendingIntent openApp() {
        return PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    // What the pages show. The names match `state` in state.js.

    String widgetStatus() {
        if (outputs == null || outputs.current() == null) return "Disconnected · Open Sound";
        String status = link.paused() ? "Controls paused" : link.recovering() && !connected
                ? "Restoring controls" : "Android audio";
        return outputs.name() + " · " + status + " ›";
    }

    int audioStatus() {
        if (outputs.current() == null) return R.string.status_disconnected;
        return link.paused() ? R.string.controls_paused : R.string.android_audio;
    }

    boolean noiseReady() {
        return connected && link.verified();
    }

    boolean isConnected() {
        return connected;
    }

    String mode() {
        return mode;
    }

    String lastCancelling() {
        return lastCancelling;
    }

    Battery battery() {
        return battery;
    }

    private Integer[] minutesLeft() {
        return timeLeft.update(connected, battery, mode, SystemClock.elapsedRealtime());
    }

    /** The last level the case reported, or null. */
    Integer caseLevel() {
        if (battery.box != null) return battery.box;
        int level = profile == null ? -1 : saved.getInt(pref("case_level"), -1);
        return level >= 0 && level <= 100 ? level : null;
    }

    long caseSeenAt() {
        return saved.getLong(pref("case_seen"), 0);
    }

    /** For someone who wants to report it. */
    void copyCrash() {
        if (crashReport != null) copyReport(crashReport);
    }

    void copyConnection() {
        StringBuilder report = new StringBuilder(diagnostics.header()).append(link.report());
        report.append("\n\nBluetooth check\n");
        if (!connected || !link.isConnected() || !link.verified()) {
            if (link.paused()) report.append("Retries paused. Close other earbud apps and tap Retry.");
            else if (link.quiet()) report.append("Verified profile, waiting before discovery");
            else report.append("No verified control connection");
        } else {
            report.append(String.format(Locale.ROOT, "Verified profile %06X\n", link.protocol.model.id));
            if (checkingLink) report.append("In progress");
            else if (linkReport == null) report.append("Not run on this connection");
            else report.append(linkReport);
            report.append("\n\n").append(BluetoothCheck.versions(firmware));
        }
        copyReport(report.toString());
    }

    private void copyReport(String report) {
        ClipData text = ClipData.newPlainText(getString(R.string.app_name), report);
        getSystemService(ClipboardManager.class).setPrimaryClip(text);
    }

    void forgetCrash() {
        crashReport = null;
        diagnostics.forget(saved);
        changed();
    }

    Updates updates() {
        return updates;
    }

    LastSeen lastSeen() {
        return lastSeen;
    }

    void importPortable(PortableBackup file) throws JSONException {
        SharedPreferences.Editor edit=saved.edit();
        file.apply(edit);
        edit.apply();
        timeLeft.reset();
        history=profile==null?null:new BatteryHistory(saved.getString(pref("battery_history"),""),System.currentTimeMillis());
        lastCancelling=saved.getString(pref("last_cancelling"),"ANC_MAX");
        loadSchedules();
        restoreListening(file.history);
        planReminder();
        evaluateAutomation();
        applyEqualizer();
        changed();
    }

    String backupListening() { return listening.backup(); }

    void restoreListening(ListeningLog backup) {
        listening.merge(backup);
        backups.save(listening, true);
        if (server != null) server.tellNews();
        changed();
    }

    /** Minutes, in the form listening.js reads. */
    private JSONObject listeningForPages() throws JSONException {
        JSONObject own = SyncData.log(listening);
        List<JSONObject> logs = sync.others();
        JSONArray devices = Stats.devices(own, logs);
        logs.add(own);
        JSONObject battery = new JSONObject();
        for (Map.Entry<String, float[]> month : sync.withOthers("drain", listening.drain()).entrySet()) {
            Integer noise = ListeningLog.life(month.getValue(), true);
            Integer off = ListeningLog.life(month.getValue(), false);
            if (noise == null && off == null) continue;
            battery.put(month.getKey(), new JSONObject().put("noise", orNull(noise)).put("off", orNull(off)));
        }
        JSONObject pair = new JSONObject();
        if (playbackPair != null) {
            Calendar day = Calendar.getInstance();
            for (int i = 0; i < 30; i++, day.add(Calendar.DATE, -1)) {
                String date = dateOf(day.getTime());
                pair.put(date, listening.pairMinutes(date, playbackPair));
            }
        }
        return new JSONObject().put("today", dateOf(new Date()))
                .put("lifetimeMinutes", listening.lifetimeMinutes()).put("pairPlayback", pair)
                .put("days", Stats.days(logs)).put("devices", devices).put("battery", battery);
    }

    private static Object orNull(Object value) {
        return value == null ? JSONObject.NULL : value;
    }

    JSONObject snapshot() {
        try {
            JSONObject state = new JSONObject(controls);
            outputs.describe(state);
            state.put("connected", connected || standard());
            state.put("standard", standard() || (connected && !link.verified()));
            state.put("vendor", connected);
            state.put("controlsPaused", link.paused());
            state.put("controlRecovery", standard() && link.recovering());
            state.put("candidate", Models.candidate(outputs.name()));
            state.put("productId", orNull(connected ? link.productId() : null));
            Models model = connected ? link.protocol.model : Models.OTHER;
            state.put("hardwareName", model.label);
            state.put("fitAvailable", model.fit());
            state.put("factoryAvailable", model.factory());
            state.put("airControls", model.air());
            state.put("hasAnc", connected && link.verified());
            for (String key : Protocol.SWITCHES.values()) {
                if (!model.supports(key) || !controls.containsKey(key)) state.put(key, JSONObject.NULL);
            }
            // BudsLink maps 09 to volume. Earshot uses 09 for voice on firmware
            // that separately reports a dedicated volume setting via 0110.
            if (!model.supports("volumeEnhancer")) state.put("volumeEnhancer", JSONObject.NULL);
            if (model == Models.AIR7_PRO ||
                    (!controls.containsKey("volumeEnhancer") && model.supports("volumeEnhancer"))) {
                state.put("volumeEnhancer", orNull(controls.get("voiceEnhancement")));
                state.put("voiceEnhancement", JSONObject.NULL);
            }
            state.put("checkingLink", checkingLink);
            state.put("linkReport", orNull(linkReport));
            state.put("hardwareEq", orNull(hardwareEq));
            state.put("bassLevel", orNull(model.bassLevel() ? controls.get("bassLevel") : null));
            state.put("wornLeft", orNull(controls.get("wornLeft")));
            state.put("wornRight", orNull(controls.get("wornRight")));
            state.put("touchSide", orNull(controls.get("touchSide")));
            JSONArray presets = new JSONArray();
            if (devicePresets != null && model.customEq()) for (Protocol.Preset preset : devicePresets) {
                if (!preset.compatible(model) || preset.id < model.firstCustom() || preset.name.equals(BudsEqualizer.NAME)) continue;
                presets.put(new JSONObject().put("id", preset.id).put("name", preset.name)
                        .put("selected", preset.selected).put("gains", new JSONArray(preset.gains)));
            }
            state.put("devicePresets", devicePresets == null || !model.customEq() ? JSONObject.NULL : presets);
            state.put("fitRunning", fitRunning);
            state.put("fitResult", fitResult);
            state.put("dynamicBass", orNull(model.supports("dynamicBass") ? controls.get("dynamicBass") : null));
            state.put("findPhone", orNull(model.supports("findPhone") ? controls.get("findPhone") : null));
            state.put("missing", orNull(connected ? null : missing()));
            state.put("deviceName", deviceName());
            state.put("ancMode", mode);
            state.put("lastAncLevel", lastCancelling);
            state.put("battery", new JSONObject()
                    .put("left", orNull(battery.left))
                    .put("right", orNull(battery.right))
                    .put("case", orNull(battery.box))
                    .put("charging_left", battery.chargingLeft)
                    .put("charging_right", battery.chargingRight)
                    .put("charging_case", battery.chargingBox));
            Integer[] minutes = minutesLeft();
            state.put("chargeMinutes", new JSONArray(Arrays.asList(timeLeft.charge)));
            state.put("runtimeTrend", new JSONArray(Arrays.asList(timeLeft.change)));
            state.put("dischargeRate", new JSONArray(Arrays.asList(timeLeft.rates[0],timeLeft.rates[1])));
            state.put("batteryEstimate", new JSONObject()
                    .put("left", orNull(minutes[0])).put("right", orNull(minutes[1])));
            state.put("gestures", new JSONObject(gestures));
            JSONObject preferred = new JSONObject();
            if (connected && model.air() && touchLock == null) {
                for (String key : gestures.keySet()) {
                    int code = saved.getInt(link.devicePref("preferred_" + key), -1);
                    if (code >= 0) preferred.put(key, code);
                }
            }
            state.put("preferredGestures", preferred);
            state.put("preferredNoise", orNull(connected && model.air()
                    ? saved.getString(link.devicePref("preferred_noise"), null) : null));
            state.put("touchLock", touchLock == null ? JSONObject.NULL : new JSONObject(touchLock));
            state.put("backupTime", backups.last());
            state.put("backupExternal", backups.external());
            state.put("backupFailed", backups.failed());
            state.put("listening", listeningForPages());
            state.put("lastSeen", orNull(lastSeen.get()));
            state.put("mayLocate", lastSeen.mayLocateAlways() ? "always"
                    : lastSeen.mayLocate() ? "open" : "no");
            state.put("firmware", new JSONObject(firmware));
            JSONArray list = new JSONArray();
            for (Protocol.Device device : devices) {
                list.put(new JSONObject()
                        .put("name", device.name)
                        .put("mac", device.address)
                        .put("mac_hex", device.code)
                        .put("connected", device.connected)
                        .put("is_this_device", device.isThisDevice)
                        .put("is_playing", device.isPlaying));
            }
            state.put("devices", list);
            String finish = outputs.finishKey();
            boolean legacy = finish == null || model == Models.AIR7_PRO || Protocol.proName(outputs.name());
            String fallback = legacy ? saved.getString("color", null) : null;
            state.put("budColor", orNull(finish == null ? fallback : saved.getString(finish, fallback)));
            state.put("profileSession", profileSession);
            state.put("alertLevel", alertLevel());
            state.put("batteryHistory", history == null ? "" : history.encode(System.currentTimeMillis()));
            state.put("caseAlert", saved.getBoolean(pref("caseAlert"), false));
            state.put("readyAlert", saved.getBoolean(pref("readyAlert"), false));
            JSONArray memories = new JSONArray();
            for (int i = 0; i < 3; i++) memories.put(orNull(gains("curve_slot_" + i)));
            state.put("curveMemories", memories);
            state.put("finishByName", finish != null && finish.startsWith("finish.name."));
            state.put("eqPreset", saved.getString(pref("eq_preset"), "Balanced"));
            JSONArray gains = gains("eq_gains");
            state.put("eqGains", gains == null ? new JSONArray("[0,0,0,0,0,0]") : gains);
            state.put("eqCustomGains", orNull(gains("eq_custom")));
            state.put("eqStatus", equalizerStatus);
            JSONArray profiles=new JSONArray();
            for (DailyProfile item:schedules) profiles.put(item==null?JSONObject.NULL:new JSONObject(item.value));
            state.put("dailyProfiles",profiles);
            state.put("activeDaily",scheduled==null?"":scheduled.name);
            state.put("dailyNoise",scheduleFailed?"Couldn’t verify ANC":scheduleOverride?"Manual ANC override":
                    ownedNoise!=null?"Noise mode applied":scheduled!=null && !scheduled.noise.isEmpty()?"Waiting for controls":"");
            state.put("retrySeconds",link.retrySeconds());
            state.put("ambientScene", ambient == null ? 0 : ambient.scene);
            state.put("ambientError", ambientError);
            state.put("sleepSeconds", (session.remaining(SystemClock.elapsedRealtime()) + 999) / 1000);
            state.put("breakMinutes", breakMinutes());
            state.put("autoSound", rule("auto_sound"));
            state.put("autoGame", rule("auto_game"));
            state.put("autoTone", automaticTone);
            state.put("gameFailed", gameFailed);
            state.put("gameOwned", gameOwned);
            NotificationManager notifications = getSystemService(NotificationManager.class);
            NotificationChannel channel = notifications.getNotificationChannel(ALERT_CHANNEL);
            state.put("alertsAllowed", notifications.areNotificationsEnabled() && channel != null
                    && channel.getImportance() != NotificationManager.IMPORTANCE_NONE);
            state.put("phoneTrim", new JSONArray(phoneTrim()));
            state.put("trimOn", saved.getBoolean(pref("trim_on"), false));
            state.put("earStrength", new JSONArray(new int[]{strength(0), strength(1)}));
            state.put("eqOnBuds", isEqOnBuds());
            state.put("eqWaiting", isEqOnBuds() && saved.getBoolean(link.devicePref("eq_waiting"), false));
            state.put("hearing", orNull(hearing().optJSONObject("profile")));
            state.put("hearingOn", hearing().optBoolean("on"));
            state.put("abilities", new JSONObject()
                    .put("ring", connected && link.verified() && model!=Models.WIRELESS3)
                    .put("eq", connected && model.customEq()));
            state.put("ringing", ringing);
            state.put("sync", syncForPages());
            state.put("reminderHour", reminderHour());
            for (String option : OPTIONS) state.put(option, option(option));
            state.put("themeOverride", themeChoice());
            state.put("update", updates.state());
            state.put("crashed", crashReport != null);
            state.put("version", getString(R.string.version));
            return state;
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }
}
