package io.github.samiifound.earshot;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.util.Log;
import java.io.IOException;
import java.io.InputStream;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * The Bluetooth connection to the earbuds. Everything that waits runs on one background thread, in
 * order. News is delivered on the main thread.
 */
@SuppressLint("MissingPermission") // EarshotApp.missing() is checked before every connection
final class Link {
    private static final String TAG = "Earshot";
    private static final UUID CONTROL_SERVICE =
            UUID.fromString("0000079A-D102-11E1-9B23-00025B00A5A5");
    private static final int[] RETRY_SECONDS = {3, 6, 12, 24, 45, 60};

    interface Listener {
        void onLink(boolean connected);

        void onMessage(Protocol.Message message);

        /** Whether it is worth trying to connect right now. */
        boolean mayConnect();

        /** Whether to keep trying after the usual attempts, because the app is open. */
        boolean isWaiting();
    }

    /** Something to do on the background thread, with the result handed back on the main one. */
    abstract static class Job {
        abstract boolean run();

        void done(boolean ok) {}
    }

    final Protocol protocol = new Protocol();
    private final BluetoothAdapter adapter;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor();
    private final ArrayBlockingQueue<Protocol.Message> answers = new ArrayBlockingQueue<>(16);
    private volatile int awaited = -1, awaitedSequence = -1;
    private final java.util.Set<Integer> refreshing = new java.util.HashSet<>();
    private volatile boolean batteryReported;
    private volatile BluetoothSocket socket;
    private volatile boolean connected;
    private volatile Integer product;
    Integer productId() { return product; }
    boolean verified() { return protocol.model != Models.OTHER; }
    volatile android.media.AudioDeviceInfo output;
    volatile boolean suspended;
    private volatile int routeGeneration;
    private long openedAt, completedAt;
    private volatile int lastCommand;
    private final long started = System.nanoTime();
    private final java.util.ArrayDeque<String> history = new java.util.ArrayDeque<>();

    // Record transitions and command numbers only. No names, addresses or packet contents.
    private void note(String event) {
        synchronized (history) {
            if (history.size() == 32) history.removeFirst();
            history.addLast("+" + TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
                    + "ms " + event);
        }
    }

    String report() {
        synchronized (history) {
            return "Bluetooth session\n" + String.join("\n", history);
        }
    }

    // Android may recreate its media port during a codec change. Only reuse a link
    // when both addresses are visible and identical. Never infer identity by name.
    synchronized boolean rebind(android.media.AudioDeviceInfo next) {
        if (output == null || next == null) return false;
        String previous = AudioOutputs.usableAddress(output);
        if (previous == null || !previous.equals(AudioOutputs.usableAddress(next))) return false;
        output = next;
        note("same device, new media port");
        return true;
    }

    private String interruptedRoute;
    private long removedAt, retryAt;

    synchronized void route(android.media.AudioDeviceInfo next) {
        note(suspended ? "released for companion" : next == null ? "media route removed" : "media route selected");
        // Some Android devices remove the media port briefly during renegotiation.
        // Close the socket immediately, but retain the retry budget for that pair.
        long now = System.nanoTime();
        boolean gap = !suspended && next == null && output != null;
        boolean resume = !suspended && next != null && interruptedRoute != null
                && now - removedAt <= TimeUnit.SECONDS.toNanos(5)
                && interruptedRoute.equals(AudioOutputs.usableAddress(next));
        interruptedRoute = gap ? AudioOutputs.usableAddress(output) : null;
        removedAt = now;
        routeGeneration++;
        output = next;
        rest();
        drop();
        if (resume) note("same route restored, retaining retry budget");
        else if (interruptedRoute == null) {
            attempts = shortDrops = repeatedQuery = 0;
            interruptedQuery = slowQuery = -1;
            retryAt = 0;
            paused = false;
        }
    }
    String devicePref(String key) { return key + "_" + (address==null ? "none" : address); }
    private volatile String address;
    private int attempts;
    private int interruptedQuery = -1;
    private int repeatedQuery;
    private volatile int slowQuery = -1;
    synchronized int retrySeconds() {
        if (connected || paused || suspended || output == null || retryAt == 0) return 0;
        return (int)Math.max(0, (retryAt-System.nanoTime()+999999999L)/1000000000L);
    }
    private volatile int shortDrops;
    private volatile boolean paused, quiet, discovering;
    private int received;
    private int lastReply;
    boolean paused() { return paused; }
    boolean quiet() { return quiet; }
    boolean discovering() { return discovering; }
    boolean recovering() { return shortDrops > 0; }
    private Future<?> next;

    Link(BluetoothAdapter adapter, Listener listener) {
        this.adapter = adapter;
        this.listener = listener;
    }

    boolean isConnected() {
        return connected;
    }

    boolean isCurrent(BluetoothDevice device) {
        return device != null && device.getAddress().equals(address);
    }

    void submit(final Job job) {
        final int generation = routeGeneration;
        worker.execute(new Runnable() {
            @Override
            public void run() {
                boolean ok = false;
                try {
                    ok = generation == routeGeneration && job.run();
                } catch (RuntimeException e) {
                    Log.w(TAG, "A request to the earbuds failed", e);
                }
                final boolean result = ok;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        job.done(result && generation == routeGeneration);
                    }
                });
            }
        });
    }

    // Connection

    // Activity resumes, ACL broadcasts and settings refreshes can arrive
    // together. Keep the existing connection attempt and its backoff.
    synchronized void wake() {
        if (connected || suspended || paused || (next != null && !next.isDone())) return;
        // An ACL or activity wake must not reset the backoff for the same device.
        long remaining = retryAt == 0 ? 0 : retryAt - System.nanoTime();
        schedule(Math.max(0, remaining));
    }

    synchronized void restart() {
        if (paused) {
            note("manual retry after pause");
            paused = false;
            shortDrops = 1; // still use slow discovery
        }
        attempts = 0;
        retryAt = 0;
        schedule(0);
    }

    private synchronized void retry() {
        if (attempts >= RETRY_SECONDS.length && !listener.isWaiting()) return;
        int wait = RETRY_SECONDS[Math.min(attempts, RETRY_SECONDS.length - 1)];
        attempts++;
        note("retry in " + wait + "s");
        long delay = TimeUnit.SECONDS.toNanos(wait);
        retryAt = System.nanoTime() + delay;
        schedule(delay);
    }

    synchronized void rest() {
        if (next != null) next.cancel(false);
    }

    private synchronized void schedule(long nanos) {
        if (next != null) next.cancel(false);
        next = worker.schedule(new Runnable() {
            @Override
            public void run() {
                attempt();
            }
        }, nanos, TimeUnit.NANOSECONDS);
    }

    private void attempt() {
        int generation = routeGeneration;
        if (paused || connected || !listener.mayConnect()) return;
        note("opening control socket");
        if (connect()) return;
        synchronized (this) {
            // A closed socket or changed route already owns the next attempt.
            if (generation == routeGeneration && !suspended) retry();
        }
    }

    /** Use the monitored Android output, then confirm its hardware ID. */
    BluetoothDevice findBuds() {
        android.media.AudioDeviceInfo chosen = output;
        if (suspended || adapter == null || chosen == null) return null;
        BluetoothDevice best = null;
        try {
            String address = AudioOutputs.usableAddress(chosen);
            CharSequence label = chosen.getProductName();
            String name = Models.compact(label == null ? null : label.toString());
            if (address == null && name.isEmpty()) return null;
            for (BluetoothDevice device : adapter.getBondedDevices()) {
                if (address != null) {
                    if (!device.getAddress().equalsIgnoreCase(address)) continue;
                } else if (!Models.compact(device.getName()).equals(name)
                        && !Models.compact(AudioOutputs.alias(device)).equals(name)) continue;
                if (best != null) return null; // ambiguous redacted route
                best = device;
            }
            return best != null && score(best) > 0 ? best : null;
        } catch (RuntimeException e) {
            note("paired metadata unavailable");
            return null;
        }
    }

    static int score(BluetoothDevice device) {
        int score = Models.candidate(device.getName()) ? 5 : 0;
        ParcelUuid[] services = device.getUuids();
        if (services != null) {
            for (ParcelUuid service : services) {
                if (service != null && CONTROL_SERVICE.equals(service.getUuid())) return score + 2;
            }
        }
        return score;
    }

    private boolean connect() {
        int generation = routeGeneration;
        BluetoothDevice device = findBuds();
        if (device == null) return false;
        BluetoothSocket opened = open(device, true);
        boolean fallback = opened == null;
        if (opened == null && generation == routeGeneration && !suspended) opened = open(device, false);
        if (opened == null) return false;

        synchronized (this) {
            if (generation != routeGeneration || suspended) { close(opened); return false; }
            protocol.model = Models.OTHER;
            product = null;
            batteryReported = false;
            socket = opened;
            address = device.getAddress();
            openedAt = System.nanoTime();
            completedAt = 0;
            lastCommand = -1;
            received = 0;
            lastReply = -1;
            note(fallback ? "fallback socket connected" : "secure socket connected");
            connected = true;
        }
        startReading(opened);
        discovering = true;
        try {
            return greet(opened);
        } finally {
            discovering = false;
        }
    }

    private BluetoothSocket open(BluetoothDevice device, boolean secure) {
        BluetoothSocket candidate = null;
        try {
            candidate = secure
                    ? device.createRfcommSocketToServiceRecord(CONTROL_SERVICE)
                    : device.createInsecureRfcommSocketToServiceRecord(CONTROL_SERVICE);
            candidate.connect();
            return candidate;
        } catch (IOException | RuntimeException e) {
            note((secure ? "secure" : "fallback") + " open failed " + e.getClass().getSimpleName());
            Log.i(TAG, "Couldn't connect: " + e.getMessage());
            close(candidate);
            return null;
        }
    }

    /** Says hello, then asks for everything the app shows. */
    private boolean greet(BluetoothSocket origin) {
        byte[][] first = {protocol.hello(), protocol.auth()};
        for (byte[] message : first) {
            pause(300);
            send(message);
        }
        pause(300);
        // Firmware may answer only after the greeting has completed.
        for (int attempt = 0; attempt < 2 && connected && product == null; attempt++) {
            ask(protocol.build(Protocol.ASK_PRODUCT), Protocol.PRODUCT);
        }
        if (origin != socket) return false;
        note(verified() ? "profile verified" : "read only");
        if (verified() && recovering()) {
            synchronized (this) {
                if (origin != socket) return false;
                quiet = true;
                note("quiet recovery 8s before discovery");
            }
            // Keep the reader active. A route change must release the worker promptly.
            for (int i = 0; i < 80 && origin == socket; i++) pause(100);
            synchronized (this) {
                if (origin != socket) return false;
                quiet = false;
                note("quiet recovery passed, paced discovery");
            }
        }
        main.post(() -> {
            if (origin == socket) listener.onLink(true);
        });
        if (!verified()) {
            send(protocol.askBattery());
            send(protocol.askFirmware());
            return connected;
        }

        // Serialize discovery. Firmware can drop consecutive queries on a busy link.
        Models model = protocol.model;
        note("discovery spacing " + RecoveryPolicy.delayMs(shortDrops) + "ms");
        query(protocol.subscribe());
        // Give the control channel time to settle after a failed session.
        // Skip a redundant battery read if the subscription already delivered it.
        if (attempts > 0) pause(650);
        if (origin != socket) return false;
        if (!batteryReported) query(protocol.askBattery());
        query(protocol.askNoise());
        query(protocol.askFeatures());
        if (model.air()) {
            query(protocol.askGestures());
            query(protocol.askNoiseCycle());
        }
        if (model.factory()) query(protocol.askEqualizer());
        if (model.customEq()) query(protocol.askPresets());
        if (model.bassLevel()) query(protocol.build(0x0124));
        if (model.supports("dualEnabled")) query(protocol.askDevices());
        if (model.supports("inEar")) query(protocol.askWorn());
        if (model.supports("volumeEnhancer") && model != Models.AIR7_PRO)
            query(protocol.askVolumeEnhancer());
        query(protocol.askFirmware());
        if (origin == socket && !recovering()) query(protocol.askColor());
        synchronized (this) {
            if (origin != socket) return false;
            completedAt = System.nanoTime();
            note("discovery finished");
        }
        return connected;
    }

    void query(byte[] frame) {
        if (!connected) return;
        BluetoothSocket origin = socket;
        if (discovering) pause(RecoveryPolicy.delayMs(shortDrops));
        else if (recovering()) pause(250);
        if (origin == null || origin != socket) return;
        int command = (frame[4] & 255) | ((frame[5] & 255) << 8);
        if (discovering && command == slowQuery) {
            note("extra settling time before 0x" + Integer.toHexString(command));
            for (int i=0; i<12 && origin == socket; i++) pause(100);
            if (origin != socket) return;
        }
        ask(frame, command | 0x8000, 450);
    }

    // Coalesce bursts of events, never block the socket reader waiting for a reply.
    private void refresh(int command) {
        if (quiet || !refreshing.add(command)) return;
        BluetoothSocket origin = socket;
        worker.execute(() -> {
            synchronized (Link.this) {
                refreshing.remove(command);
                if (origin != socket) return;
            }
            query(command == Protocol.ASK_GESTURES ? protocol.askGestures() : protocol.build(command));
        });
    }

    private static void pause(long milliseconds) {
        try {
            Thread.sleep(milliseconds);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Closes the connection. Safe to call from any thread. */
    void drop() {
        disconnect(socket, "local close", false, false);
    }

    void lostClassic() {
        disconnect(socket, "classic ACL disconnected", listener.isWaiting(), false);
    }

    private void disconnect(BluetoothSocket old, String reason, boolean recover, boolean failure) {
        synchronized (this) {
            if (old == null || old != socket) return;
            socket = null;
            connected = false;
            routeGeneration++; // queued jobs belong to the closed socket
            long seconds = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - openedAt);
            note(reason + " after " + seconds + "s" + (quiet ? " during quiet recovery" : "")
                    + ", last command 0x" + Integer.toHexString(lastCommand) + ", received " + received
                    + (lastReply < 0 ? "" : ", last response 0x" + Integer.toHexString(lastReply)));
            boolean stable = RecoveryPolicy.stable(completedAt, System.nanoTime());
            if (stable) {
                interruptedQuery = slowQuery = -1;
                repeatedQuery = 0;
            } else if (failure && verified() && discovering && !quiet && lastCommand >= 0) {
                repeatedQuery = interruptedQuery == lastCommand ? repeatedQuery+1 : 1;
                interruptedQuery = lastCommand;
                if (repeatedQuery >= 2) {
                    slowQuery = lastCommand;
                    note("repeated discovery interruption after 0x" + Integer.toHexString(lastCommand));
                }
            }
            quiet = false;
            shortDrops = RecoveryPolicy.dropsAfterClose(shortDrops, stable, failure, verified());
            if (shortDrops >= 3 && !paused) {
                paused = true;
                note("automatic retry paused after 3 short verified sessions");
            }
            // A handshake alone isn't a stable session. Back off across short-lived links.
            if (stable || (!verified() && seconds >= 30)) attempts = 0;
            if (recover && !suspended && !paused) retry();
        }
        close(old);
        main.post(() -> {
            if (!connected) listener.onLink(false);
        });
    }

    private static void close(BluetoothSocket socket) {
        if (socket == null) return;
        try {
            socket.close();
        } catch (IOException | RuntimeException e) {
            Log.i(TAG, "Couldn't close: " + e.getMessage());
        }
    }

    // Messages

    private void startReading(final BluetoothSocket source) {
        new Thread("earbuds") {
            @Override
            public void run() {
                Protocol.Reader reader = new Protocol.Reader();
                byte[] buffer = new byte[512];
                try {
                    InputStream in = source.getInputStream();
                    int count;
                    while (source == socket && (count = in.read(buffer)) >= 0) {
                        read(source, reader, buffer, count);
                    }
                } catch (IOException | RuntimeException e) {
                    disconnect(source, "socket read " + e.getClass().getSimpleName(), true, true);
                    return;
                }
                disconnect(source, "socket EOF", true, true);
            }
        }.start();
    }

    private synchronized void read(BluetoothSocket source, Protocol.Reader reader, byte[] buffer, int count) {
        if (source != socket) return;
        try {
            for (Protocol.Message message : reader.add(buffer, count)) {
                if (source != socket) break;
                handle(message);
            }
        } catch (RuntimeException e) { // a message this app doesn't understand
            Log.w(TAG, "Skipped a message", e);
        }
    }

    private void handle(final Protocol.Message message) {
        final BluetoothSocket source = socket;
        received++;
        lastReply = message.command;
        if (message.command == awaited && !message.matches(awaited, awaitedSequence)) return;
        if (message.values.containsKey("productId")) {
            if (product != null || !message.matches(Protocol.PRODUCT, awaitedSequence)
                    || awaited != Protocol.PRODUCT) return;
            product = (Integer) message.values.get("productId");
            protocol.model = Models.of(product);
        }
        protocol.applyModel(message);
        if (message.values.containsKey("battery")) batteryReported = true;
        if (message.matches(awaited, awaitedSequence)) answers.offer(message);
        Models model = protocol.model;
        if (model.customEq() && message.command == Protocol.EQ_CHANGED) refresh(Protocol.ASK_EQ_PRESETS);
        if (message.values.remove("refreshGestures") != null && model.air()) refresh(Protocol.ASK_GESTURES);
        if (message.values.remove("refreshDevices") != null && model.supports("dualEnabled")) refresh(Protocol.ASK_DEVICES);
        if (message.values.isEmpty()) return;
        main.post(new Runnable() {
            @Override
            public void run() {
                if (source == socket) listener.onMessage(message);
            }
        });
    }

    synchronized boolean send(byte[] message) {
        BluetoothSocket current = socket;
        if (current == null || message.length < 6) return false;
        // In name-only mode keep read-only battery / diagnostics available.
        if (!protocol.model.permits(message)) return false;
        try {
            lastCommand = (message[4] & 255) | ((message[5] & 255) << 8);
            current.getOutputStream().write(message);
            return true;
        } catch (IOException | RuntimeException e) {
            disconnect(current, "socket write " + e.getClass().getSimpleName(), true, true);
            return false;
        }
    }

    /** Allow firmware time to commit a setting before the caller reads it back.
     * Some builds send only a change notification, so an absent ACK still needs readback. */
    boolean writeForReadback(byte[] frame) {
        if (!protocol.model.permits(frame)) return false;
        Protocol.Message reply = ask(frame, 0x8400 | (frame[4] & 255), 450);
        return connected && (reply == null || !reply.isRefusal());
    }

    /** Whether the buds answered and agreed. Only for jobs on the background thread. */
    boolean isAccepted(byte[] message, int answer) {
        Protocol.Message reply = ask(message, answer);
        return reply != null && !reply.isRefusal();
    }

    /** Sends a message and waits for its answer, or null. Only for jobs on the background thread. */
    Protocol.Message ask(byte[] message, int answer) {
        return ask(message, answer, 1500);
    }

    private Protocol.Message ask(byte[] message, int answer, int timeoutMs) {
        synchronized (this) {
            answers.clear();
            awaitedSequence = message[6] & 255;
            awaited = answer;
        }
        try {
            return send(message) ? answers.poll(timeoutMs, TimeUnit.MILLISECONDS) : null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            awaited = -1;
        }
    }
}
