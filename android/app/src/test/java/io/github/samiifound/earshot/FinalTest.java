package io.github.samiifound.earshot;

import static org.junit.Assert.*;
import static org.robolectric.util.ReflectionHelpers.*;

import android.content.Context;
import android.content.SharedPreferences;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class FinalTest {
    private EarshotApp app;
    private Link link;

    @Before public void prepare() {
        app = (EarshotApp) RuntimeEnvironment.getApplication();
        link = getField(app, "link");
        link.protocol.model = Models.AIR7_PRO;
    }

    @Test public void caseAlertDoesNotBreakPortableBackup() throws Exception {
        SharedPreferences prefs = app.getSharedPreferences("caseAlertTest", Context.MODE_PRIVATE);
        for (String key : new String[]{"finish.device.AA:00:11:22:33:44.", "finish.name.my buds."}) {
            for (boolean latched : new boolean[]{true, false}) {
                prefs.edit().clear().putBoolean(key+"caseAlert", true)
                        .putBoolean(key+"case_latched", latched).putInt(key+"case_level", 12).apply();
                String exported = PortableBackup.encode(prefs.getAll(), app.backupListening());
                assertFalse(exported.contains("case_latched"));
                SharedPreferences.Editor restored = prefs.edit().clear();
                new PortableBackup(exported).apply(restored);
                restored.apply();
                assertTrue(prefs.getBoolean(key+"caseAlert", false));
                assertEquals(12, prefs.getInt(key+"case_level", -1));
            }
        }
    }

    private void reportMode(String mode) {
        Protocol.Message message = new Protocol.Message(Protocol.NOISE, 1, new byte[0]);
        message.values.put("ancMode", mode);
        app.onMessage(message);
    }

    private void evaluate() {
        callInstanceMethod(app, "evaluateSchedule", ClassParameter.from(boolean.class, true));
    }

    private void activeRule(String mode) throws Exception {
        // Two complementary windows cover every minute, including midnight.
        DailyProfile[] slots = getField(app, "schedules");
        for (int i=0; i<2; i++) {
            slots[i] = new DailyProfile("{\"name\":\"Day\",\"start\":" + i*720
                    + ",\"end\":" + (1-i)*720 + ",\"noise\":\"" + mode
                    + "\",\"trim\":[0,0,0,0,0,0,0,0,0,0]}");
        }
        app.onLink(true);
        evaluate();
    }

    @Test public void earbudChangeWinsEvenWhenRuleStartedAtTarget() throws Exception {
        activeRule("OFF");
        reportMode("OFF");
        evaluate();
        reportMode("TRANSPARENCY");
        evaluate();
        assertTrue((boolean)getField(app, "scheduleOverride"));
        assertFalse((boolean)getField(app, "schedulePending"));
    }

    @Test public void shortControlLossKeepsManualChoiceUntilRuleEnds() throws Exception {
        activeRule("OFF");
        setField(app, "scheduleOverride", true);
        app.onLink(false);
        app.onLink(true);
        reportMode("TRANSPARENCY");
        evaluate();
        assertTrue((boolean)getField(app, "scheduleOverride"));
        assertFalse((boolean)getField(app, "schedulePending"));
        callInstanceMethod(app, "evaluateSchedule", ClassParameter.from(boolean.class, false));
        assertFalse((boolean)getField(app, "scheduleOverride"));
    }

    @Test public void wireless3DoesNotRepeatAlreadyAppliedNoiseCommand() throws Exception {
        link.protocol.model = Models.WIRELESS3;
        activeRule("ANC_SMART");
        reportMode("ANC_MAX");
        evaluate();
        assertFalse((boolean)getField(app, "schedulePending"));
        assertNull(getField(app, "previousNoise"));
    }

    @Test public void mindFlowWaitsForDeliveredStartEvenIfPlaybackAlreadyEnded() {
        org.robolectric.android.controller.ServiceController<MindFlowService> controller =
                org.robolectric.Robolectric.buildService(MindFlowService.class).create();
        try {
            org.robolectric.shadows.ShadowService shadow = org.robolectric.Shadows.shadowOf(controller.get());
            controller.get().onChanged();
            assertFalse(shadow.isStoppedBySelf());
            controller.startCommand(0, 17);
            assertEquals(42, shadow.getLastForegroundNotificationId());
            assertEquals(17, shadow.getStopSelfId());
        } finally {
            controller.destroy();
        }
    }

    @Test public void mindFlowStopsOnPlaybackEndAfterStarting() {
        org.robolectric.android.controller.ServiceController<MindFlowService> controller =
                org.robolectric.Robolectric.buildService(MindFlowService.class).create();
        try {
            org.robolectric.shadows.ShadowService shadow = org.robolectric.Shadows.shadowOf(controller.get());
            setField(app, "ambient", new AmbientPlayer(1, null, null));
            setField(app, "ambientBackground", true);
            controller.startCommand(0, 18);
            assertFalse(shadow.isStoppedBySelf());
            setField(app, "ambient", null);
            callInstanceMethod(app, "changed");
            assertEquals(18, shadow.getStopSelfId());
        } finally {
            controller.destroy();
        }
    }

    private ListeningLog log(String data) {
        return new ListeningLog(new ListeningLog.Store() {
            public String load() { return data; }
            public void save(String text) { fail("Recovery must not touch live history"); }
        });
    }

    @Test public void incompleteStartupDoesNotEraseLocalRecovery() throws Exception {
        HistoryBackup backups = app.backups;
        java.io.File[] files = getField(backups, "files");
        int slot = (int)Math.floorMod(java.time.LocalDate.now().toEpochDay(), 3L);
        java.nio.file.Files.write(files[slot].toPath(),
                log("2026-12-28 60 0 0\n2026-12-29 0 0 120\n").backup().getBytes("UTF-8"));
        java.nio.file.Files.write(files[(slot+1)%3].toPath(),
                log("2026-12-28 60 0 0\n2026-12-30 0 60 0\n").backup().getBytes("UTF-8"));
        java.nio.file.Files.write(files[(slot+2)%3].toPath(), new byte[]{1,2});
        ListeningLog live = log("2026-12-28 90 0 0\n");
        backups.save(live, true);
        java.util.concurrent.ExecutorService worker = getField(backups, "worker");
        worker.submit(() -> {}).get(10, java.util.concurrent.TimeUnit.SECONDS);
        ListeningLog saved = ListeningLog.parseBackup(new String(
                java.nio.file.Files.readAllBytes(files[slot].toPath()), "UTF-8"));
        assertEquals(3, saved.days().size());
        assertEquals(90, saved.days().get("2026-12-28")[0], 0);
        assertEquals(4.5, saved.lifetimeMinutes(), 0);
        assertEquals(1, live.days().size());
    }
}
