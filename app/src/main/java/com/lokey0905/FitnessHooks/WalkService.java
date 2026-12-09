package com.lokey0905.FitnessHooks;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;

import androidx.core.app.NotificationChannelCompat;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

import java.text.NumberFormat;

/**
 * Foreground service for the auto walk. Once a minute it adds the steps the walking time has
 * earned to this hour's Health Connect total; pausing and stopping write the partial minute first.
 */
public final class WalkService extends Service {
    static final String ACTION_START = "com.lokey0905.FitnessHooks.action.WALK_START";
    static final String ACTION_PAUSE = "com.lokey0905.FitnessHooks.action.WALK_PAUSE";
    static final String ACTION_RESUME = "com.lokey0905.FitnessHooks.action.WALK_RESUME";
    static final String ACTION_STOP = "com.lokey0905.FitnessHooks.action.WALK_STOP";
    static final String EXTRA_STEPS_PER_MINUTE = "steps_per_minute";
    static final String EXTRA_TARGET_STEPS = "target_steps";
    static final String CHANNEL_ID = "walk";
    static final int NOTIFICATION_ID = 1;
    static final long TICK_MILLIS = 60_000;

    /** Adds steps to Health Connect and reports on the main thread; tests replace it. */
    interface StepWriter {
        void add(Context context, int steps, HealthConnectSteps.Callback callback);

        void close();
    }

    static StepWriter writerForTest;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable tick = this::onTick;
    private final WalkSession session = WalkSession.get();
    private StepWriter writer;
    private PowerManager.WakeLock wakeLock;
    private long writing;
    private boolean stopping;

    static void start(Context context, int stepsPerMinute, long targetSteps) {
        ContextCompat.startForegroundService(context, new Intent(context, WalkService.class)
                .setAction(ACTION_START)
                .putExtra(EXTRA_STEPS_PER_MINUTE, stepsPerMinute)
                .putExtra(EXTRA_TARGET_STEPS, targetSteps));
    }

    static void send(Context context, String action) {
        context.startService(new Intent(context, WalkService.class).setAction(action));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        writer = writerForTest != null ? writerForTest : new HealthConnectWriter();
        PowerManager power = getSystemService(PowerManager.class);
        if (power != null) {
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "FitnessHooks:walk");
            wakeLock.setReferenceCounted(false);
        }
        NotificationManagerCompat.from(this).createNotificationChannel(
                new NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                        .setName(getString(R.string.walk_channel_name))
                        .setDescription(getString(R.string.walk_channel_description))
                        .setShowBadge(false)
                        .build());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        long now = SystemClock.elapsedRealtime();
        boolean started = false;
        if (ACTION_START.equals(action) && !session.isActive()) {
            int stepsPerMinute = intent.getIntExtra(EXTRA_STEPS_PER_MINUTE, 0);
            long targetSteps = intent.getLongExtra(EXTRA_TARGET_STEPS, 0);
            if (stepsPerMinute > 0 && targetSteps >= 0) {
                stopping = false;
                session.start(stepsPerMinute, targetSteps, now);
                started = true;
            }
        }
        // Every start must reach the foreground, even one that ends the service at once.
        enterForeground();
        if (!session.isActive()) {
            if (writing == 0) {
                stopSelf();
            }
            return START_NOT_STICKY;
        }
        if (started) {
            schedule();
        } else if (ACTION_PAUSE.equals(action) && session.state() == WalkSession.State.RUNNING) {
            session.pause(now);
            flush();
        } else if (ACTION_RESUME.equals(action) && session.state() == WalkSession.State.PAUSED && !stopping) {
            session.resume(now);
            schedule();
        } else if (ACTION_STOP.equals(action)) {
            session.pause(now);
            stopping = true;
            if (writing == 0 && !flush()) {
                end(false);
                return START_NOT_STICKY;
            }
        }
        changed();
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        releaseWakeLock();
        writer.close();
        // A walk the system ends early keeps the steps it wrote.
        if (session.isActive()) {
            session.finish(false, SystemClock.elapsedRealtime());
            session.notifyChanged();
        }
        super.onDestroy();
    }

    private void onTick() {
        if (session.state() == WalkSession.State.RUNNING) {
            flush();
            schedule();
        }
    }

    /** Writes the steps owed so far; false when there is nothing to write or a write is running. */
    private boolean flush() {
        if (writing > 0) {
            return false;
        }
        long owed = session.dueSteps(SystemClock.elapsedRealtime()) - session.writtenSteps();
        if (owed <= 0) {
            return false;
        }
        int steps = (int) Math.min(owed, HealthConnectStepPlan.MAX_COUNT);
        writing = steps;
        writer.add(this, steps, result -> onWritten(steps, result));
        return true;
    }

    private void onWritten(int steps, HealthConnectSteps.Result result) {
        writing = 0;
        long now = SystemClock.elapsedRealtime();
        if (result == HealthConnectSteps.Result.SYNCED) {
            session.addWritten(steps);
            session.setProblem(WalkSession.Problem.NONE);
        } else if (result == HealthConnectSteps.Result.PERMISSION_REQUIRED
                || result == HealthConnectSteps.Result.UNAVAILABLE) {
            session.pause(now);
            session.setProblem(result == HealthConnectSteps.Result.PERMISSION_REQUIRED
                    ? WalkSession.Problem.PERMISSION_REQUIRED : WalkSession.Problem.UNAVAILABLE);
        } else {
            // Unwritten steps stay owed, so the next minute writes them again.
            session.setProblem(WalkSession.Problem.WRITE_FAILED);
        }
        if (session.targetReached()) {
            end(true);
            return;
        }
        if (stopping && (result != HealthConnectSteps.Result.SYNCED || !flush())) {
            end(false);
            return;
        }
        changed();
    }

    private void end(boolean completed) {
        stopping = false;
        session.finish(completed, SystemClock.elapsedRealtime());
        handler.removeCallbacks(tick);
        releaseWakeLock();
        session.notifyChanged();
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    /** Applies a state change: wake lock, notification, then the walk page. */
    private void changed() {
        boolean running = session.state() == WalkSession.State.RUNNING;
        if (!running) {
            handler.removeCallbacks(tick);
        }
        // Keep the CPU awake while walking, and until a pending write has landed.
        if (running || writing > 0) {
            if (wakeLock != null && !wakeLock.isHeld()) {
                wakeLock.acquire();
            }
        } else {
            releaseWakeLock();
        }
        NotificationManager notifications = getSystemService(NotificationManager.class);
        if (notifications != null && session.isActive()) {
            try {
                notifications.notify(NOTIFICATION_ID, buildNotification());
            } catch (SecurityException denied) {
                // Without notification permission the walk still runs; only the card is hidden.
            }
        }
        session.notifyChanged();
    }

    /** The next minute, or sooner when the target falls due before it. */
    private void schedule() {
        handler.removeCallbacks(tick);
        long delay = TICK_MILLIS;
        long remaining = session.remainingMillis(SystemClock.elapsedRealtime());
        if (remaining > 0) {
            delay = Math.max(1_000, Math.min(delay, remaining));
        }
        handler.postDelayed(tick, delay);
    }

    private void releaseWakeLock() {
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }
    }

    private void enterForeground() {
        Notification notification = buildNotification();
        if (Build.VERSION.SDK_INT >= 34) {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    Notification buildNotification() {
        boolean running = session.state() != WalkSession.State.PAUSED;
        NumberFormat count = NumberFormat.getIntegerInstance();
        long target = session.targetSteps();
        String text = target > 0
                ? getString(R.string.walk_notification_target,
                        count.format(session.writtenSteps()), count.format(target))
                : getString(R.string.walk_notification_continuous, count.format(session.writtenSteps()));
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_directions_walk)
                .setContentTitle(getString(running
                        ? R.string.walk_notification_running : R.string.walk_notification_paused))
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setCategory(NotificationCompat.CATEGORY_WORKOUT)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setContentIntent(openApp())
                .addAction(0, getString(running ? R.string.walk_pause : R.string.walk_resume),
                        action(running ? ACTION_PAUSE : ACTION_RESUME, 1))
                .addAction(0, getString(R.string.walk_stop), action(ACTION_STOP, 2));
        if (target > 0) {
            builder.setProgress((int) Math.min(target, Integer.MAX_VALUE),
                    (int) Math.min(session.writtenSteps(), Integer.MAX_VALUE), false);
        }
        if (session.state() == WalkSession.State.RUNNING) {
            // The system counts the walking time up by itself; the steps change only with each write.
            builder.setShowWhen(true)
                    .setUsesChronometer(true)
                    .setWhen(System.currentTimeMillis()
                            - session.activeMillis(SystemClock.elapsedRealtime()));
        }
        return builder.build();
    }

    private PendingIntent action(String action, int requestCode) {
        return PendingIntent.getService(this, requestCode,
                new Intent(this, WalkService.class).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private PendingIntent openApp() {
        Intent open = new Intent(this, HookSettingsActivity.class)
                .setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                .putExtra(HookSettingsActivity.EXTRA_OPEN_WALK, true);
        return PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** The real writer: one Health Connect client for the life of the service. */
    private static final class HealthConnectWriter implements StepWriter {
        private final HealthConnectSteps steps = new HealthConnectSteps();

        @Override
        public void add(Context context, int count, HealthConnectSteps.Callback callback) {
            steps.addSteps(context, count, callback);
        }

        @Override
        public void close() {
            steps.close();
        }
    }
}
