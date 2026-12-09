package com.lokey0905.FitnessHooks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class WalkSessionTest {
    @Test
    public void walkingTimeEarnsStepsAtThePace() {
        WalkSession walk = new WalkSession();
        walk.start(100, 0, 1_000);

        assertEquals(WalkSession.State.RUNNING, walk.state());
        assertTrue(walk.isActive());
        assertEquals(0, walk.dueSteps(1_000));
        assertEquals(50, walk.dueSteps(31_000));
        assertEquals(100, walk.dueSteps(61_000));
        assertEquals(-1, walk.remainingMillis(61_000));
        assertFalse(walk.targetReached());
    }

    @Test
    public void pausedTimeEarnsNothing() {
        WalkSession walk = new WalkSession();
        walk.start(100, 0, 0);
        walk.pause(60_000);

        assertEquals(WalkSession.State.PAUSED, walk.state());
        assertTrue(walk.isActive());
        assertEquals(100, walk.dueSteps(600_000));

        walk.setProblem(WalkSession.Problem.PERMISSION_REQUIRED);
        walk.resume(600_000);
        assertEquals(WalkSession.State.RUNNING, walk.state());
        assertEquals(WalkSession.Problem.NONE, walk.problem());
        assertEquals(90_000, walk.activeMillis(630_000));
        assertEquals(150, walk.dueSteps(630_000));
    }

    @Test
    public void targetCapsTheStepsAndCountsDownTheTime() {
        WalkSession walk = new WalkSession();
        walk.start(100, 150, 0);

        assertEquals(90_000, walk.remainingMillis(0));
        assertEquals(30_000, walk.remainingMillis(60_000));
        assertEquals(0, walk.remainingMillis(120_000));
        assertEquals(150, walk.dueSteps(600_000));

        walk.addWritten(100);
        assertFalse(walk.targetReached());
        walk.addWritten(50);
        assertTrue(walk.targetReached());
        assertEquals(150, walk.writtenSteps());
    }

    @Test
    public void remainingTimeRoundsUpToTheMillisecond() {
        WalkSession walk = new WalkSession();
        walk.start(107, 5_000, 0);

        // 5,000 steps at 107 per minute take 2,803,738.3 ms; the last step is due one ms later.
        assertEquals(2_803_739, walk.remainingMillis(0));
        assertEquals(4_999, walk.dueSteps(2_803_738));
        assertEquals(5_000, walk.dueSteps(2_803_739));
    }

    @Test
    public void finishingFreezesTheWalk() {
        WalkSession walk = new WalkSession();
        walk.start(100, 0, 0);
        walk.finish(false, 60_000);

        assertEquals(WalkSession.State.STOPPED, walk.state());
        assertFalse(walk.isActive());
        assertEquals(60_000, walk.activeMillis(600_000));
        // Pausing or resuming a finished walk changes nothing.
        walk.resume(600_000);
        walk.pause(700_000);
        assertEquals(WalkSession.State.STOPPED, walk.state());

        walk.start(100, 100, 0);
        walk.finish(true, 60_000);
        assertEquals(WalkSession.State.COMPLETED, walk.state());
        assertEquals(0, walk.writtenSteps());
    }

    @Test
    public void startNeedsAPositivePace() {
        WalkSession walk = new WalkSession();
        assertThrows(IllegalArgumentException.class, () -> walk.start(0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> walk.start(100, -1, 0));
        assertEquals(WalkSession.State.IDLE, walk.state());
    }

    @Test
    public void listenersHearChangesUntilRemoved() {
        WalkSession walk = new WalkSession();
        int[] calls = {0};
        WalkSession.Listener listener = () -> calls[0]++;
        walk.addListener(listener);
        walk.addListener(listener);
        walk.notifyChanged();
        assertEquals(1, calls[0]);

        walk.removeListener(listener);
        walk.notifyChanged();
        assertEquals(1, calls[0]);
    }

    @Test
    public void nextStepFallsDueByTheWalkingTime() {
        WalkSession walk = new WalkSession();
        walk.start(100, 0, 0);
        assertEquals(600, walk.millisUntilNextStep(0));
        assertEquals(550, walk.millisUntilNextStep(650));

        // 107 steps a minute: the first step is due at 561 ms, not at 560.
        walk.start(107, 0, 0);
        assertEquals(561, walk.millisUntilNextStep(0));
        assertEquals(0, walk.dueSteps(560));
        assertEquals(1, walk.dueSteps(561));

        walk.pause(1_000);
        assertEquals(-1, walk.millisUntilNextStep(1_000));

        walk.start(100, 2, 0);
        assertEquals(50, walk.millisUntilNextStep(1_150));
        assertEquals(-1, walk.millisUntilNextStep(1_200));
    }

    @Test
    public void clearingForgetsOnlyAFinishedWalk() {
        WalkSession walk = new WalkSession();
        int[] calls = {0};
        walk.addListener(() -> calls[0]++);
        walk.start(100, 0, 0);
        walk.addWritten(100);
        walk.clearFinished();
        assertEquals(WalkSession.State.RUNNING, walk.state());
        assertEquals(0, calls[0]);

        walk.finish(false, 60_000);
        assertTrue(walk.isFinished());
        walk.clearFinished();
        assertEquals(WalkSession.State.IDLE, walk.state());
        assertFalse(walk.isFinished());
        assertEquals(0, walk.writtenSteps());
        assertEquals(0, walk.stepsPerMinute());
        assertEquals(0, walk.activeMillis(120_000));
        assertEquals(1, calls[0]);

        walk.start(100, 100, 0);
        walk.finish(true, 60_000);
        assertTrue(walk.isFinished());
    }
}
