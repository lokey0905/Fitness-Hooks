package com.lokey0905.FitnessHooks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowNotificationManager;
import org.robolectric.shadows.ShadowPowerManager;
import org.robolectric.shadows.ShadowService;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 34)
public class WalkServiceTest {
    private final FakeWriter writer = new FakeWriter();
    private final WalkSession walk = WalkSession.get();
    private ServiceController<WalkService> controller;

    @Before
    public void useFakeWriter() {
        walk.reset();
        WalkService.writerForTest = writer;
    }

    @After
    public void destroyService() {
        if (controller != null) {
            controller.destroy();
        }
        WalkService.writerForTest = null;
        walk.reset();
    }

    @Test
    @Config(sdk = {28, 33, 34, 36})
    public void walkRunsInTheForegroundAndWritesEachMinute() {
        WalkService service = start(100, 0);

        Notification notification = ((ShadowService) Shadow.extract(service)).getLastForegroundNotification();
        assertNotNull(notification);
        assertEquals("自動走路中", title(notification));
        assertEquals("持續增步 · 已寫入 0 步", text(notification));
        assertEquals("暫停", String.valueOf(notification.actions[0].title));
        assertEquals("停止", String.valueOf(notification.actions[1].title));
        assertEquals(WalkSession.State.RUNNING, walk.state());
        assertTrue(ShadowPowerManager.getLatestWakeLock().isHeld());

        idle(59);
        assertEquals(List.of(), writer.calls);
        idle(1);
        assertEquals(List.of(100), writer.calls);
        writer.reply(HealthConnectSteps.Result.SYNCED);
        assertEquals(100, walk.writtenSteps());
        assertEquals("持續增步 · 已寫入 100 步", text(posted()));

        idle(60);
        assertEquals(List.of(100, 100), writer.calls);
        writer.reply(HealthConnectSteps.Result.SYNCED);
        assertEquals(200, walk.writtenSteps());
    }

    @Test
    public void pauseWritesThePartialMinuteAndResumeCarriesOn() {
        start(100, 0);
        idle(30);

        send(WalkService.ACTION_PAUSE);
        assertEquals(WalkSession.State.PAUSED, walk.state());
        assertEquals(List.of(50), writer.calls);
        // The CPU stays awake until the pending write lands.
        assertTrue(ShadowPowerManager.getLatestWakeLock().isHeld());
        writer.reply(HealthConnectSteps.Result.SYNCED);
        assertFalse(ShadowPowerManager.getLatestWakeLock().isHeld());
        assertEquals("自動走路已暫停", title(posted()));
        assertEquals("繼續", String.valueOf(posted().actions[0].title));

        idle(300);
        assertEquals(List.of(50), writer.calls);

        send(WalkService.ACTION_RESUME);
        assertEquals(WalkSession.State.RUNNING, walk.state());
        assertTrue(ShadowPowerManager.getLatestWakeLock().isHeld());
        idle(60);
        assertEquals(List.of(50, 100), writer.calls);
    }

    @Test
    public void notificationTimerCountsOnlyTheWalkingTime() {
        WalkService service = start(100, 0);
        Notification started = ((ShadowService) Shadow.extract(service)).getLastForegroundNotification();
        assertTrue(started.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER));
        assertTrue(started.extras.getBoolean(Notification.EXTRA_SHOW_WHEN));
        assertWhen(System.currentTimeMillis(), started);

        idle(30);
        send(WalkService.ACTION_PAUSE);
        writer.reply(HealthConnectSteps.Result.SYNCED);
        // The system cannot hold a timer still, so a paused walk shows none.
        assertFalse(posted().extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER));
        assertFalse(posted().extras.getBoolean(Notification.EXTRA_SHOW_WHEN));

        idle(300);
        send(WalkService.ACTION_RESUME);
        assertTrue(posted().extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER));
        // The timer carries on from the 30 seconds walked; the paused 5 minutes do not count.
        assertWhen(System.currentTimeMillis() - 30_000, posted());
    }

    @Test
    public void stopWritesThePartialMinuteThenEnds() {
        WalkService service = start(100, 0);
        idle(60);
        writer.reply(HealthConnectSteps.Result.SYNCED);
        idle(30);

        send(WalkService.ACTION_STOP);
        assertEquals(List.of(100, 50), writer.calls);
        assertTrue(walk.isActive());
        writer.reply(HealthConnectSteps.Result.SYNCED);

        assertEquals(WalkSession.State.STOPPED, walk.state());
        assertEquals(150, walk.writtenSteps());
        ShadowService shadow = Shadow.extract(service);
        assertTrue(shadow.isStoppedBySelf());
        assertTrue(shadow.isForegroundStopped());
        assertFalse(ShadowPowerManager.getLatestWakeLock().isHeld());
        idle(300);
        assertEquals(List.of(100, 50), writer.calls);
    }

    @Test
    public void stopWithNothingOwedEndsAtOnce() {
        WalkService service = start(100, 0);

        send(WalkService.ACTION_STOP);

        assertEquals(List.of(), writer.calls);
        assertEquals(WalkSession.State.STOPPED, walk.state());
        assertTrue(((ShadowService) Shadow.extract(service)).isStoppedBySelf());
    }

    @Test
    public void targetWalkEndsWhenTheLastStepIsDue() {
        WalkService service = start(100, 150);
        Notification notification = ((ShadowService) Shadow.extract(service)).getLastForegroundNotification();
        assertEquals("定量任務 · 0／150 步", text(notification));
        assertEquals(150, notification.extras.getInt(Notification.EXTRA_PROGRESS_MAX));

        idle(60);
        writer.reply(HealthConnectSteps.Result.SYNCED);
        // The last 50 steps fall due after 30 more seconds, not at the next full minute.
        idle(29);
        assertEquals(List.of(100), writer.calls);
        idle(1);
        assertEquals(List.of(100, 50), writer.calls);
        writer.reply(HealthConnectSteps.Result.SYNCED);

        assertEquals(WalkSession.State.COMPLETED, walk.state());
        assertEquals(150, walk.writtenSteps());
        assertTrue(((ShadowService) Shadow.extract(service)).isStoppedBySelf());
    }

    @Test
    public void lostPermissionPausesTheWalkUntilResumed() {
        start(100, 0);
        idle(60);
        writer.reply(HealthConnectSteps.Result.PERMISSION_REQUIRED);

        assertEquals(WalkSession.State.PAUSED, walk.state());
        assertEquals(WalkSession.Problem.PERMISSION_REQUIRED, walk.problem());
        assertEquals(0, walk.writtenSteps());
        assertFalse(ShadowPowerManager.getLatestWakeLock().isHeld());
        idle(180);
        assertEquals(List.of(100), writer.calls);

        send(WalkService.ACTION_RESUME);
        assertEquals(WalkSession.Problem.NONE, walk.problem());
        idle(60);
        // The minute that failed is still owed.
        assertEquals(List.of(100, 200), writer.calls);
    }

    @Test
    public void unavailableHealthConnectPausesTheWalk() {
        start(100, 0);
        idle(60);
        writer.reply(HealthConnectSteps.Result.UNAVAILABLE);

        assertEquals(WalkSession.State.PAUSED, walk.state());
        assertEquals(WalkSession.Problem.UNAVAILABLE, walk.problem());
    }

    @Test
    public void failedWriteIsRetriedTheNextMinute() {
        start(100, 0);
        idle(60);
        writer.reply(HealthConnectSteps.Result.FAILED);

        assertEquals(WalkSession.State.RUNNING, walk.state());
        assertEquals(WalkSession.Problem.WRITE_FAILED, walk.problem());
        idle(60);
        assertEquals(List.of(100, 200), writer.calls);
        writer.reply(HealthConnectSteps.Result.SYNCED);
        assertEquals(WalkSession.Problem.NONE, walk.problem());
        assertEquals(200, walk.writtenSteps());
    }

    @Test
    public void secondStartKeepsTheWalkInProgress() {
        start(100, 0);
        idle(30);

        controller.withIntent(startIntent(200, 500)).startCommand(0, 2);

        assertEquals(100, walk.stepsPerMinute());
        assertEquals(0, walk.targetSteps());
        idle(30);
        assertEquals(List.of(100), writer.calls);
    }

    @Test
    public void controlsWithoutAWalkStopTheService() {
        controller = Robolectric.buildService(WalkService.class,
                new Intent(RuntimeEnvironment.getApplication(), WalkService.class)
                        .setAction(WalkService.ACTION_RESUME));
        WalkService service = controller.create().startCommand(0, 1).get();

        assertEquals(WalkSession.State.IDLE, walk.state());
        assertTrue(((ShadowService) Shadow.extract(service)).isStoppedBySelf());
    }

    @Test
    public void destroyingTheServiceEndsTheWalk() {
        start(100, 0);
        int[] changes = {0};
        walk.addListener(() -> changes[0]++);

        controller.destroy();
        controller = null;

        assertEquals(WalkSession.State.STOPPED, walk.state());
        assertTrue(writer.closed);
        assertEquals(1, changes[0]);
    }

    private WalkService start(int stepsPerMinute, long targetSteps) {
        controller = Robolectric.buildService(WalkService.class, startIntent(stepsPerMinute, targetSteps));
        return controller.create().startCommand(0, 1).get();
    }

    private static Intent startIntent(int stepsPerMinute, long targetSteps) {
        return new Intent(RuntimeEnvironment.getApplication(), WalkService.class)
                .setAction(WalkService.ACTION_START)
                .putExtra(WalkService.EXTRA_STEPS_PER_MINUTE, stepsPerMinute)
                .putExtra(WalkService.EXTRA_TARGET_STEPS, targetSteps);
    }

    private void send(String action) {
        controller.withIntent(new Intent(RuntimeEnvironment.getApplication(), WalkService.class)
                .setAction(action)).startCommand(0, 3);
    }

    private static void idle(long seconds) {
        ShadowLooper.idleMainLooper(seconds, TimeUnit.SECONDS);
    }

    private static void assertWhen(long expected, Notification notification) {
        assertTrue("when " + notification.when + " should be near " + expected,
                Math.abs(expected - notification.when) <= 1_000);
    }

    private static Notification posted() {
        NotificationManager manager = RuntimeEnvironment.getApplication()
                .getSystemService(NotificationManager.class);
        Notification notification = ((ShadowNotificationManager) Shadow.extract(manager))
                .getNotification(WalkService.NOTIFICATION_ID);
        assertNotNull(notification);
        return notification;
    }

    private static String title(Notification notification) {
        return String.valueOf(notification.extras.getCharSequence(Notification.EXTRA_TITLE));
    }

    private static String text(Notification notification) {
        return String.valueOf(notification.extras.getCharSequence(Notification.EXTRA_TEXT));
    }

    private static final class FakeWriter implements WalkService.StepWriter {
        final List<Integer> calls = new ArrayList<>();
        HealthConnectSteps.Callback pending;
        boolean closed;

        @Override
        public void add(Context context, int steps, HealthConnectSteps.Callback callback) {
            calls.add(steps);
            pending = callback;
        }

        @Override
        public void close() {
            closed = true;
        }

        void reply(HealthConnectSteps.Result result) {
            assertNotNull("No write is pending; calls were " + Arrays.toString(calls.toArray()), pending);
            HealthConnectSteps.Callback callback = pending;
            pending = null;
            callback.onResult(result);
        }
    }
}
