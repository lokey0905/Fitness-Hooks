package com.lokey0905.FitnessHooks;

import java.util.ArrayList;
import java.util.List;

/**
 * The auto walk in progress. {@link WalkService} drives it and the walk page shows it; both run on
 * the main thread. Steps are owed by walking time, so a late tick writes the steps it missed.
 */
final class WalkSession {
    enum State { IDLE, RUNNING, PAUSED, STOPPED, COMPLETED }

    enum Problem { NONE, PERMISSION_REQUIRED, UNAVAILABLE, WRITE_FAILED }

    interface Listener {
        void onWalkChanged();
    }

    private static final WalkSession CURRENT = new WalkSession();

    private final List<Listener> listeners = new ArrayList<>();
    private State state = State.IDLE;
    private Problem problem = Problem.NONE;
    private int stepsPerMinute;
    private long targetSteps;
    private long writtenSteps;
    private long activeBeforeMillis;
    private long runningSinceMillis;

    WalkSession() {}

    static WalkSession get() {
        return CURRENT;
    }

    State state() {
        return state;
    }

    Problem problem() {
        return problem;
    }

    int stepsPerMinute() {
        return stepsPerMinute;
    }

    /** The target in steps, or 0 for a continuous walk. */
    long targetSteps() {
        return targetSteps;
    }

    long writtenSteps() {
        return writtenSteps;
    }

    /** Running or paused: the walk still holds its settings and its notification. */
    boolean isActive() {
        return state == State.RUNNING || state == State.PAUSED;
    }

    /** Stopped or completed: the walk page still shows how it ended. */
    boolean isFinished() {
        return state == State.STOPPED || state == State.COMPLETED;
    }

    void start(int stepsPerMinute, long targetSteps, long nowMillis) {
        if (stepsPerMinute <= 0 || targetSteps < 0) {
            throw new IllegalArgumentException("Walk pace and target must be positive");
        }
        this.stepsPerMinute = stepsPerMinute;
        this.targetSteps = targetSteps;
        writtenSteps = 0;
        activeBeforeMillis = 0;
        runningSinceMillis = nowMillis;
        problem = Problem.NONE;
        state = State.RUNNING;
    }

    void pause(long nowMillis) {
        if (state == State.RUNNING) {
            activeBeforeMillis = activeMillis(nowMillis);
            state = State.PAUSED;
        }
    }

    void resume(long nowMillis) {
        if (state == State.PAUSED) {
            runningSinceMillis = nowMillis;
            problem = Problem.NONE;
            state = State.RUNNING;
        }
    }

    /** Ends the walk; the steps already written stay in Health Connect. */
    void finish(boolean completed, long nowMillis) {
        if (isActive()) {
            pause(nowMillis);
            state = completed ? State.COMPLETED : State.STOPPED;
        }
    }

    void setProblem(Problem problem) {
        this.problem = problem;
    }

    void addWritten(long steps) {
        writtenSteps += steps;
    }

    long activeMillis(long nowMillis) {
        return activeBeforeMillis + (state == State.RUNNING ? Math.max(0, nowMillis - runningSinceMillis) : 0);
    }

    /** Steps the walking time has earned so far, never past the target. */
    long dueSteps(long nowMillis) {
        long due = activeMillis(nowMillis) * stepsPerMinute / 60_000;
        return targetSteps > 0 ? Math.min(due, targetSteps) : due;
    }

    boolean targetReached() {
        return targetSteps > 0 && writtenSteps >= targetSteps;
    }

    /** Time until the steps due grow by one, or -1 when they no longer grow. */
    long millisUntilNextStep(long nowMillis) {
        if (state != State.RUNNING || stepsPerMinute <= 0) {
            return -1;
        }
        long due = dueSteps(nowMillis);
        if (targetSteps > 0 && due >= targetSteps) {
            return -1;
        }
        long nextStepAt = ((due + 1) * 60_000 + stepsPerMinute - 1) / stepsPerMinute;
        return Math.max(1, nextStepAt - activeMillis(nowMillis));
    }

    /** Walking time left until the target is due, or -1 for a continuous walk. */
    long remainingMillis(long nowMillis) {
        if (targetSteps <= 0 || stepsPerMinute <= 0) {
            return -1;
        }
        long needed = (targetSteps * 60_000 + stepsPerMinute - 1) / stepsPerMinute;
        return Math.max(0, needed - activeMillis(nowMillis));
    }

    void addListener(Listener listener) {
        if (!listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    void notifyChanged() {
        for (Listener listener : new ArrayList<>(listeners)) {
            listener.onWalkChanged();
        }
    }

    /** Forgets a finished walk, so the walk page previews its inputs again. */
    void clearFinished() {
        if (isFinished()) {
            clear();
            notifyChanged();
        }
    }

    /** Forgets the walk and its listeners; only for tests, which share this process-wide state. */
    void reset() {
        listeners.clear();
        clear();
    }

    private void clear() {
        state = State.IDLE;
        problem = Problem.NONE;
        stepsPerMinute = 0;
        targetSteps = 0;
        writtenSteps = 0;
        activeBeforeMillis = 0;
        runningSinceMillis = 0;
    }
}
