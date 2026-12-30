package io.github.samiifound.earshot;

import static org.junit.Assert.*;
import static org.robolectric.util.ReflectionHelpers.getField;
import static org.robolectric.util.ReflectionHelpers.setField;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.ClipboardManager;
import android.content.Intent;
import android.media.AudioDeviceInfo;
import java.util.UUID;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.AudioDeviceInfoBuilder;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ConnectionTest {
    private static final String ADDRESS = "AA:10:20:30:40:50";
    private EarshotApp app;
    private Link link;
    private BluetoothDevice device;

    @Before public void prepare() throws Exception {
        app = (EarshotApp) RuntimeEnvironment.getApplication();
        link = getField(app, "link");
        device = BluetoothAdapter.getDefaultAdapter().getRemoteDevice(ADDRESS);
        BluetoothSocket socket = device.createRfcommSocketToServiceRecord(UUID.randomUUID());
        setField(link, "socket", socket);
        setField(link, "address", ADDRESS);
        setField(link, "connected", true);
        setField(link, "openedAt", System.nanoTime());
        link.protocol.model = Models.AIR7_PRO;
    }

    @Test public void bothWidgetsReplaceUnavailableControls() throws Exception {
        java.lang.reflect.Method views = BudsWidget.class.getDeclaredMethod("views", EarshotApp.class, boolean.class);
        views.setAccessible(true);
        for (boolean connected : new boolean[]{false,true}) {
            app.onLink(connected);
            for (boolean tall : new boolean[]{false,true}) {
                android.widget.RemoteViews rv = (android.widget.RemoteViews) views.invoke(null, app, tall);
                android.view.View root = rv.apply(app, new android.widget.FrameLayout(app));
                assertEquals(connected, root.findViewById(R.id.widget_modes).getVisibility() == android.view.View.VISIBLE);
                assertEquals(!connected, root.findViewById(R.id.widget_status).getVisibility() == android.view.View.VISIBLE);
                assertTrue(root.findViewById(R.id.widget_case_label).hasOnClickListeners());
            }
        }
    }

    @Test public void motionAndWidgetFallback() {
        app.setOption("waveMotion", true);
        assertTrue(app.snapshot().optBoolean("waveMotion"));
        app.setOption("waveMotion", false);
        assertFalse(app.snapshot().optBoolean("waveMotion"));
        assertFalse(app.ambient(-1, 1));
        assertFalse(app.ambient(0, 4));
        assertTrue(app.ambient(0, 0));
        assertTrue(app.widgetStatus().contains("Disconnected"));
    }

    @Test public void repeatedShortSessionsBackOffUntilAStableSession() throws Exception {
        setField(app, "open", true);
        for (int expected : new int[]{3, 6, 12, 24, 45, 60, 60, 3}) {
            BluetoothSocket socket = device.createRfcommSocketToServiceRecord(UUID.randomUUID());
            setField(link, "socket", socket);
            setField(link, "connected", true);
            long duration = expected == 3 && link.report().contains("retry") ? 31L : 1L;
            setField(link, "openedAt", System.nanoTime() - duration * 1_000_000_000L);
            setField(link, "completedAt", duration == 31 ? System.nanoTime() - 25_000_000_000L : 0L);
            link.lostClassic();
            link.rest();
            assertTrue(link.report(), link.report().endsWith("retry in " + expected + "s"));
        }
    }

    @Test public void leAndUnspecifiedDisconnectLeaveClassicSocketOpen() {
        Intent end = new Intent(BluetoothDevice.ACTION_ACL_DISCONNECTED)
                .putExtra(BluetoothDevice.EXTRA_DEVICE, device);
        BluetoothReceiver receiver = new BluetoothReceiver();
        receiver.onReceive(app, end);
        assertTrue(link.isConnected());
        receiver.onReceive(app, end.putExtra(BluetoothDevice.EXTRA_TRANSPORT, BluetoothDevice.TRANSPORT_LE));
        assertTrue(link.isConnected());
        receiver.onReceive(app, end.putExtra(BluetoothDevice.EXTRA_TRANSPORT, BluetoothDevice.TRANSPORT_BREDR));
        assertFalse(link.isConnected());
        assertTrue(link.report().contains("classic ACL disconnected"));
    }

    private AudioDeviceInfo route(String address) {
        AudioDeviceInfo port = AudioDeviceInfoBuilder.newBuilder()
                .setType(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP).build();
        setField((Object) getField(port, "mPort"), "mAddress", address);
        return port;
    }

    @Test public void newPortForSameAddressKeepsSocketButHiddenOrDifferentDoesNotMatch() {
        link.output = route(ADDRESS);
        AudioDeviceInfo next = route(ADDRESS);
        assertTrue(link.rebind(next));
        assertSame(next, link.output);
        assertTrue(link.isConnected());
        assertFalse(link.rebind(route("02:00:00:00:00:00")));
        assertFalse(link.rebind(route("BB:10:20:30:40:50")));
        assertFalse(link.rebind(null));
    }

    @Test public void notificationAndSnapshotSurviveBatteryAndReconnect() throws Exception {
        app.onLink(true);
        org.robolectric.android.controller.ServiceController<StatusService> service =
                Robolectric.buildService(StatusService.class).create();
        try {
            service.startCommand(0, 1);
            Protocol.Message reply = new Protocol.Message(0x8106, 1, new byte[0]);
            Battery battery = new Battery();
            battery.left = battery.right = 100;
            reply.values.put("battery", battery);
            app.onMessage(reply);
            assertEquals(100, app.snapshot().getJSONObject("battery").getInt("left"));
            assertTrue(app.snapshot().getJSONObject("battery").isNull("case"));
            app.onLink(false);
            assertTrue(app.snapshot().getJSONObject("battery").isNull("left"));
            app.onLink(true);
            assertTrue(app.snapshot().getBoolean("hasAnc"));
        } finally {
            service.destroy();
        }
    }

    private String copyConnection() {
        app.copyConnection();
        return app.getSystemService(ClipboardManager.class).getPrimaryClip()
                .getItemAt(0).getText().toString();
    }

    @Test public void copiedReportUsesOnlyCurrentProfileAndSafeVersions() {
        app.onLink(true);
        assertTrue(copyConnection().contains("Not run on this connection"));
        Protocol.Message reply = new Protocol.Message(Protocol.FIRMWARE, 1, new byte[0]);
        java.util.Map<String, String> versions = new java.util.HashMap<>();
        versions.put("left", "1.1.0.85");
        versions.put("right", ADDRESS);
        reply.values.put("firmware", versions);
        app.onMessage(reply);
        setField(app, "linkReport", "Noise control · 44 ms");
        String report = copyConnection();
        assertTrue(report.contains("Verified profile 064C12"));
        assertTrue(report.contains("Noise control · 44 ms"));
        assertTrue(report.contains("left · 1.1.0.85"));
        assertTrue(report.contains("right · see About"));
        assertTrue(report.contains("case · unavailable"));
        assertFalse(report.contains(ADDRESS));
        app.onLink(false);
        assertTrue(copyConnection().contains("No verified control connection"));
        app.onLink(true);
        String next = copyConnection();
        assertFalse(next.contains("1.1.0.85"));
        assertFalse(next.contains("44 ms"));
        assertTrue(next.contains("Not run on this connection"));
    }

    @Test public void checkReadsOnlySupportedQueriesAndDistinguishesEmptyFirmware() {
        java.util.List<Integer> commands = new java.util.ArrayList<>();
        BluetoothCheck check = new BluetoothCheck((frame, response) -> {
            int command = (frame[4] & 255) | (frame[5] & 255) << 8;
            commands.add(command);
            assertEquals(command | 0x8000, response);
            if (response == Protocol.BATTERY) return null;
            if (response == Protocol.NOISE) return new Protocol.Message(response, 1, new byte[]{1});
            Protocol.Message reply = new Protocol.Message(response, 1, new byte[]{0});
            if (response == Protocol.FIRMWARE) reply.values.put("firmware", java.util.Collections.emptyMap());
            if (response == Protocol.FEATURES) reply.values.put("inEar", false);
            return reply;
        });
        String result = check.run(link.protocol);
        assertEquals(java.util.Arrays.asList(0x0106, 0x010c, 0x010d, 0x010d, 0x010c, 0x010f, 0x0109, 0x0112, 0x0108, 0x0122, 0x0105), commands);
        assertTrue(result.contains("Battery · no reply"));
        assertTrue(result.contains("Noise control · declined"));
        assertTrue(result.contains("Features · 0 ms"));
        assertTrue(result.contains("Firmware · no data"));
        commands.clear();
        link.protocol.model = Models.WIRELESS3;
        check.run(link.protocol);
        assertEquals(java.util.Arrays.asList(0x0106, 0x010c, 0x010d, 0x0105), commands);
    }

    @Test public void localReportPreservesCauseAndFramesWithoutMessagesOrAddresses() {
        LastCrash crash = new LastCrash(app);
        crash.track(link);
        crash.stage("control reply 0x8106");
        SavedSettings prefs = new SavedSettings(app.getSharedPreferences("earshot", 0));
        crash.record(Thread.currentThread(), new IllegalStateException(ADDRESS,
                new java.net.UnknownHostException("private")));
        String report = new LastCrash(app).report(app, prefs);
        assertTrue(report.contains("IllegalStateException"));
        assertTrue(report.contains("ConnectionTest.java:"));
        assertTrue(report.contains("UnknownHostException"));
        assertTrue(report.contains("0x8106"));
        assertFalse(report.contains(ADDRESS));
        assertFalse(report.contains("private"));
        setField(app, "crashReport", report);
        app.copyCrash();
        assertTrue(app.snapshot().optBoolean("crashed"));
        app.forgetCrash();
        assertNull(crash.report(app, prefs));
        app.copyConnection();
        String copy = app.getSystemService(ClipboardManager.class).getPrimaryClip()
                .getItemAt(0).getText().toString();
        assertTrue(copy.contains("Bluetooth session"));
        assertFalse(copy.contains(ADDRESS));
    }
}
