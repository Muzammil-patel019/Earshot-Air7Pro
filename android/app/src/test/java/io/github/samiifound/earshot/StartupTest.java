package io.github.samiifound.earshot;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;
import android.view.View;
import android.webkit.WebView;
import android.widget.FrameLayout;
import java.time.Duration;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

/** Native lifecycle and recovery. check_startup.py exercises the actual HTML and JS. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class StartupTest {
    private ActivityController<MainActivity> controller;
    private MainActivity activity;
    private FrameLayout root;

    @Before public void open() {
        controller = Robolectric.buildActivity(MainActivity.class).setup();
        activity = controller.get();
        root = activity.findViewById(R.id.root);
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
    }

    @After public void close() {
        controller.close();
    }

    private WebView page() {
        return (WebView) root.getChildAt(0);
    }

    @Test public void startsWithoutNearbyDevicesPermission() {
        WebView web = page();
        assertTrue(web.getUrl().endsWith("/index.html"));
        assertEquals("permission", EarshotApp.of(activity).snapshot().optString("missing"));
        web.getWebViewClient().onPageFinished(web, web.getUrl());
        assertTrue(shadowOf(web).getLastEvaluatedJavascript().contains("__earshotStarted"));
    }

    @Test public void stalledLoadRetriesOnlyOnceAndCanBeRestarted() {
        WebView first = page();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(16));
        assertNotSame(first, page());
        assertTrue(page().getUrl().endsWith("?flat"));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(16));
        assertEquals(1, root.getChildCount());
        assertEquals(View.VISIBLE, activity.findViewById(R.id.start_actions).getVisibility());
        activity.findViewById(R.id.start_retry).performClick();
        assertTrue(page().getUrl().endsWith("/index.html"));
    }

    @Test public void permissionDialogDoesNotTriggerTimeout() {
        WebView web = page();
        controller.pause();
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(30));
        controller.resume();
        assertSame(web, page());
    }

    @Test public void rendererExitReplacesViewAndIgnoresLateEvents() {
        WebView old = page();
        android.webkit.WebViewClient client = old.getWebViewClient();
        String url = old.getUrl();
        assertTrue(client.onRenderProcessGone(old, null));
        WebView replacement = page();
        assertNotSame(old, replacement);
        assertTrue(replacement.getUrl().endsWith("?flat"));
        client.onPageFinished(old, url);
        assertSame(replacement, page());
        assertEquals(View.VISIBLE, activity.findViewById(R.id.startup).getVisibility());
    }
}
