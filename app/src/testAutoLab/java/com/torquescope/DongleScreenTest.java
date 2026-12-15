package com.torquescope;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.os.Looper;
import android.os.SystemClock;
import androidx.car.app.OnDoneCallback;
import androidx.car.app.model.OnClickDelegate;
import androidx.car.app.model.Pane;
import androidx.car.app.testing.ScreenController;
import androidx.car.app.testing.TestCarContext;
import androidx.lifecycle.Lifecycle;
import java.time.Duration;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class DongleScreenTest {
    private DongleScreen screen;
    private ScreenController controller;
    private Readings readings;

    @Before public void start() {
        readings = ObdLink.INSTANCE.readings;
        readings.clear();
        screen = new DongleScreen(TestCarContext.createCarContext(RuntimeEnvironment.getApplication()));
        controller = new ScreenController(screen);
        controller.moveToState(Lifecycle.State.RESUMED);
    }

    @After public void stop() {
        controller.moveToState(Lifecycle.State.DESTROYED);
        readings.clear();
    }

    private Pane pane() { return screen.onGetTemplate().getPane(); }

    private String row(int index) { return pane().getRows().get(index).getTexts().get(0).toString(); }

    private void reply(int pid, int value) {
        readings.record(pid, value, SystemClock.elapsedRealtime());
        screen.onSample(pid, value, -1, 35);
    }

    private void capture() {
        OnClickDelegate action = pane().getActions().get(0).getOnClickDelegate();
        assertTrue(action.isParkedOnly());
        action.sendClick(new OnDoneCallback() {});
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test public void startsWithoutPhoneOrDemo() {
        assertEquals(3, pane().getRows().size());
        assertTrue(pane().getActions().isEmpty());
        assertTrue(row(0).contains("휴대폰"));
        screen.onState(true, "");
        reply(0x33, 101);
        assertTrue(pane().getActions().isEmpty());
        assertTrue(row(0).contains("대기"));
    }

    @Test public void snapshotIsParkedOnlyAndNeverStreams() {
        screen.onState(true, "");
        reply(0x0d, 0);
        reply(0x0c, 795);
        reply(0xa4, (2 << 16) | 2000);
        reply(0x11, 14);
        reply(0x33, 101);
        reply(0x0b, 48);
        assertFalse(row(1).contains("795"));
        capture();
        assertEquals("0 km/h · 795 rpm · 2단", row(1));
        assertEquals("터보압 -0.53 bar · 스로틀 14%", row(2));
        reply(0x0c, 950);
        assertTrue(row(1).contains("795"));
        screen.onState(false, "");
        assertFalse(row(1).contains("795"));
        assertTrue(pane().getActions().isEmpty());
    }

    @Test public void dropsStaleAndUnsupportedFields() {
        screen.onState(true, "");
        reply(0xa4, 1340);
        reply(0x0b, 169);
        reply(0x49, -1);
        capture();
        assertEquals("— · — · 기어비 1.340", row(1));
        assertEquals("터보압 — · 페달 —", row(2));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4));
        assertTrue(pane().getActions().isEmpty());
        assertFalse(row(1).contains("1.340"));
    }

    @Test public void expiresEvenWhenReceiving() {
        screen.onState(true, "");
        reply(0x0c, 810);
        capture();
        for (int i=0; i<16; i++) {
            reply(0x0c, 820);
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        }
        assertFalse(row(1).contains("810"));
        assertEquals(1, pane().getActions().size());
    }

    @Test public void validatesHostAndCreatesSession() {
        DongleService service = Robolectric.buildService(DongleService.class).create().get();
        assertNotNull(service.createHostValidator());
        assertNotNull(service.onCreateSession());
    }
}
