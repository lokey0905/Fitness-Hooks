package com.lokey0905.FitnessHooks;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.DateUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.ComponentActivity;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.content.res.AppCompatResources;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.appbar.AppBarLayout;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.color.DynamicColors;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.slider.Slider;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

public final class HookSettingsActivity extends ComponentActivity {
    private static final int[] STEP_DELTAS = {1, 10, 100, 500, 1000, 5000};
    private static final int STEP_BUTTON_COLUMNS = 3;
    private static final int STEP_WARNING_THRESHOLD = 50_000;

    /** Set by the walk notification so that a fresh launch opens the Walk page. */
    static final String EXTRA_OPEN_WALK = "com.lokey0905.FitnessHooks.extra.OPEN_WALK";

    private final List<MaterialButton> adjustmentButtons = new ArrayList<>();
    private MaterialSwitch sdkHookSwitch;
    private MaterialSwitch standaloneHcSwitch;
    private MaterialSwitch stepHookSwitch;
    private AppBarLayout appBar;
    private BottomNavigationView bottomNav;
    private TextView sdkHookSummary;
    private TextView standaloneHcSummary;
    private TextInputLayout stepCountLayout;
    private TextInputEditText stepCountInput;
    private boolean sdkHookAllowed;
    private boolean changingSdkHook;
    private boolean standaloneHcAllowed;
    private boolean changingStandaloneHc;
    private boolean changingStepHook;
    private boolean recreatingForTheme;
    private final HealthConnectSteps healthConnect = new HealthConnectSteps();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private MaterialButtonToggleGroup modeGroup;
    private MaterialButton saveButton;
    private TextView healthStatus;
    private ActivityResultLauncher<Set<String>> permissionLauncher;
    private ActivityResultLauncher<String> notificationLauncher;
    private final WalkSession walk = WalkSession.get();
    private final WalkSession.Listener walkListener = this::onWalkChanged;
    private WalkPlan pendingWalk;
    private final Runnable walkTicker = new Runnable() {
        @Override
        public void run() {
            refreshWalkStatus();
            scheduleWalkTick();
        }
    };
    private String selectedMode;
    private String recordingDraft;
    private String healthDraft;
    private long healthHour;
    private boolean changingMode;
    private boolean busy;
    private boolean restoringSync;
    private AppUpdateViewModel updates;
    private final List<AlertDialog> settingsDialogs = new ArrayList<>();
    private AlertDialog updateDialog;
    private boolean resumed;
    private boolean destroying;
    private boolean startupReminderPending;
    private int statusGeneration;
    private HealthConnectSteps.Availability availability;
    private HealthConnectSteps.Result healthPermission;
    private enum CheckState { PASSED, FAILED, UNKNOWN }
    private final Runnable hourCheck = new Runnable() {
        @Override
        public void run() {
            if (healthMode() && !busy
                    && HealthConnectSteps.currentHourStartSeconds() != healthHour) {
                refreshHour();
            }
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        if (!preferences().getBoolean(HookConfig.KEY_DISABLE_DYNAMIC_COLORS,
                HookConfig.DEFAULT_DISABLE_DYNAMIC_COLORS)) {
            DynamicColors.applyToActivityIfAvailable(this);
        }
        super.onCreate(savedInstanceState);
        SystemBarInsets.enable(this);
        setContentView(R.layout.activity_hook_settings);
        appBar = findViewById(R.id.app_bar);
        bottomNav = findViewById(R.id.bottom_nav);
        View[] pages = {findViewById(R.id.home_scroll), findViewById(R.id.steps_scroll),
                findViewById(R.id.walk_scroll)};
        // The toolbar takes the status-bar inset so its 72dp minimum height keeps the original
        // geometry; the AppBarLayout around it paints the status-bar area too.
        SystemBarInsets.applyWithBottomBar(findViewById(R.id.settings_root),
                findViewById(R.id.toolbar), bottomNav, pages);
        // Top app bar: flat at rest, surfaceContainer once the visible page scrolls beneath it.
        for (View page : pages) {
            page.setOnScrollChangeListener((view, x, y, oldX, oldY) -> {
                if (view.getVisibility() == View.VISIBLE) {
                    appBar.setLifted(view.canScrollVertically(-1));
                }
            });
        }
        bottomNav.setOnItemSelectedListener(item -> {
            showPage(item.getItemId());
            return true;
        });
        bottomNav.setOnItemReselectedListener(item -> {
            View page = visiblePage();
            if (page instanceof ScrollView) {
                ((ScrollView) page).smoothScrollTo(0, 0);
            }
        });
        int page = savedInstanceState != null ? savedInstanceState.getInt("selected_page", R.id.nav_home)
                : getIntent().getBooleanExtra(EXTRA_OPEN_WALK, false) ? R.id.nav_walk : R.id.nav_home;
        bottomNav.setSelectedItemId(page);
        showPage(page);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setTitle(
                getString(R.string.settings_title_version, BuildConfig.VERSION_NAME)
        );
        toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_open_hc) {
                openHealthConnect();
                return true;
            }
            if (item.getItemId() == R.id.action_settings) {
                showAppSettingsDialog();
                return true;
            }
            if (item.getItemId() == R.id.action_about) {
                showAboutDialog();
                return true;
            }
            return false;
        });
        sdkHookSwitch = findViewById(R.id.sdk_hook_switch);
        standaloneHcSwitch = findViewById(R.id.standalone_hc_switch);
        stepHookSwitch = findViewById(R.id.step_hook_switch);
        sdkHookSummary = findViewById(R.id.sdk_hook_summary);
        standaloneHcSummary = findViewById(R.id.standalone_hc_summary);
        stepCountLayout = findViewById(R.id.step_count_layout);
        stepCountInput = findViewById(R.id.step_count_input);
        modeGroup = findViewById(R.id.step_mode_group);
        saveButton = findViewById(R.id.save_button);
        healthStatus = findViewById(R.id.health_status);
        findViewById(R.id.app_check_refresh).setOnClickListener(view -> refreshAppChecks());
        findViewById(R.id.step_details_button).setOnClickListener(view -> showStepDetails());
        permissionLauncher = registerForActivityResult(
                HealthConnectSteps.permissionContract(), granted -> {
                    refreshEnvironment();
                    if (healthMode()) {
                        healthStatus.setText(granted.containsAll(HealthConnectSteps.writePermissions())
                                ? R.string.health_permission_granted : R.string.health_permission_denied);
                    }
                }
        );
        notificationLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestPermission(), granted -> {
                    // The walk runs either way; without the permission its notification is hidden.
                    WalkPlan plan = pendingWalk;
                    pendingWalk = null;
                    if (plan != null) {
                        launchWalk(plan);
                    }
                });

        addAdjustmentButtons(findViewById(R.id.increment_buttons), true);
        addAdjustmentButtons(findViewById(R.id.decrement_buttons), false);

        stepHookSwitch.setOnCheckedChangeListener(
                (button, checked) -> saveStepHookChoice(checked)
        );
        sdkHookSwitch.setOnCheckedChangeListener((button, checked) -> saveSdkHookChoice(checked));
        standaloneHcSwitch.setOnCheckedChangeListener(
                (button, checked) -> saveStandaloneHcChoice(checked));
        bindSwitchRow(R.id.sdk_hook_row, sdkHookSwitch);
        bindSwitchRow(R.id.standalone_hc_row, standaloneHcSwitch);
        bindSwitchRow(R.id.step_hook_row, stepHookSwitch);
        bindWalk();
        saveButton.setOnClickListener(view -> primaryAction());
        findViewById(R.id.health_settings).setOnClickListener(
                view -> openExternal(HealthConnectSteps.settingsIntent(this))
        );
        stepCountInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable text) {
                updateStepWarning();
            }
        });

        modeGroup.addOnButtonCheckedListener((group, checkedId, checked) -> syncCheckIcons(group));
        loadSettings(savedInstanceState);
        syncCheckIcons(modeGroup);
        modeGroup.addOnButtonCheckedListener((group, checkedId, checked) -> {
            if (checked && !changingMode) {
                selectMode(checkedId == R.id.mode_health
                        ? HookConfig.MODE_HEALTH_CONNECT : HookConfig.MODE_RECORDING);
            }
        });
        updates = new ViewModelProvider(this).get(AppUpdateViewModel.class);
        startupReminderPending = savedInstanceState == null;
        if (startupReminderPending) {
            modeGroup.post(() -> {
                startupReminderPending = false;
                showModeReminder();
            });
        }
        updates.checkOnce();
    }

    private void openHealthConnect() {
        Intent systemSettings = new Intent("android.health.connect.action.HEALTH_HOME_SETTINGS");
        Intent appSettings = new Intent(StandaloneHealthConnect.SETTINGS_ACTION)
                .setPackage(StandaloneHealthConnect.PROVIDER_PACKAGE);
        boolean appInstalled;
        try {
            getPackageManager().getApplicationInfo(StandaloneHealthConnect.PROVIDER_PACKAGE, 0);
            appInstalled = true;
        } catch (PackageManager.NameNotFoundException missing) {
            appInstalled = false;
        }
        // Android 13 and lower have no platform Health Connect, so the app is the only target there.
        if (!appInstalled || Build.VERSION.SDK_INT < 34) {
            openExternal(appInstalled ? appSettings : systemSettings);
            return;
        }
        boolean appInUse = StandaloneHealthConnect.isModuleSelected(this);
        HealthConnectTarget[] targets = {
                new HealthConnectTarget(R.drawable.ic_download_outline, R.string.open_hc_app,
                        R.string.open_hc_app_summary, appInUse, appSettings),
                new HealthConnectTarget(R.drawable.ic_settings_outline, R.string.open_hc_system,
                        R.string.open_hc_system_summary, !appInUse, systemSettings)
        };
        showSettingsDialog(new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.open_hc_title)
                .setAdapter(new ArrayAdapter<HealthConnectTarget>(
                        this, R.layout.item_open_hc_option, targets) {
                    @Override
                    public View getView(int position, View convertView, ViewGroup parent) {
                        View row = convertView != null ? convertView : getLayoutInflater()
                                .inflate(R.layout.item_open_hc_option, parent, false);
                        HealthConnectTarget target = targets[position];
                        ((ImageView) row.findViewById(R.id.open_hc_option_icon)).setImageResource(target.icon);
                        ((TextView) row.findViewById(R.id.open_hc_option_title)).setText(target.title);
                        ((TextView) row.findViewById(R.id.open_hc_option_summary)).setText(target.summary);
                        row.findViewById(R.id.open_hc_option_badge)
                                .setVisibility(target.inUse ? View.VISIBLE : View.GONE);
                        return row;
                    }
                }, (dialog, which) -> openExternal(targets[which].intent))
                .setNegativeButton(android.R.string.cancel, null));
    }

    /** One row of the Health Connect chooser; the badge marks the provider Pikmin is routed to. */
    private static final class HealthConnectTarget {
        final int icon;
        final int title;
        final int summary;
        final boolean inUse;
        final Intent intent;

        HealthConnectTarget(int icon, int title, int summary, boolean inUse, Intent intent) {
            this.icon = icon;
            this.title = title;
            this.summary = summary;
            this.inUse = inUse;
            this.intent = intent;
        }
    }

    private void showAboutDialog() {
        View content = getLayoutInflater().inflate(R.layout.dialog_about, null);
        ((TextView) content.findViewById(R.id.about_version)).setText(
                getString(R.string.about_version_format,
                        BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)
        );
        showSettingsDialog(new MaterialAlertDialogBuilder(this)
                .setView(content)
                .setNeutralButton(R.string.about_github, (dialog, which) -> openExternal(
                        new Intent(Intent.ACTION_VIEW, Uri.parse(GitHubReleaseClient.RELEASES_URL))))
                .setPositiveButton(R.string.about_close, null));
    }

    private void showAppSettingsDialog() {
        View content = getLayoutInflater().inflate(R.layout.dialog_app_settings, null);
        boolean initiallyDisabled = preferences().getBoolean(HookConfig.KEY_DISABLE_DYNAMIC_COLORS,
                HookConfig.DEFAULT_DISABLE_DYNAMIC_COLORS);
        bindPreferenceSwitch(content.findViewById(R.id.experimental_features_switch),
                HookConfig.KEY_EXPERIMENTAL_FEATURES_ENABLED,
                HookConfig.DEFAULT_EXPERIMENTAL_FEATURES_ENABLED, false,
                () -> !busy && !restoringSync && !walk.isActive(),
                () -> refreshProviderChoice(Build.VERSION.SDK_INT >= 34 && preferences().getBoolean(
                        HookConfig.KEY_STANDALONE_HC_ENABLED, HookConfig.DEFAULT_STANDALONE_HC_ENABLED)));
        bindPreferenceSwitch(content.findViewById(R.id.walk_advanced_input_switch),
                HookConfig.KEY_WALK_ADVANCED_INPUT, HookConfig.DEFAULT_WALK_ADVANCED_INPUT, false,
                () -> true, this::applyWalkInputMode);
        bindPreferenceSwitch(content.findViewById(R.id.use_dynamic_colors_switch),
                HookConfig.KEY_DISABLE_DYNAMIC_COLORS,
                HookConfig.DEFAULT_DISABLE_DYNAMIC_COLORS, true, () -> true, () -> {});
        showSettingsDialog(new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.app_settings_title)
                .setView(content)
                .setPositiveButton(R.string.app_settings_done, null), () -> {
                    boolean disabled = preferences().getBoolean(HookConfig.KEY_DISABLE_DYNAMIC_COLORS,
                            HookConfig.DEFAULT_DISABLE_DYNAMIC_COLORS);
                    if (disabled != initiallyDisabled && !destroying && !isFinishing() && !isDestroyed()) {
                        recreatingForTheme = true;
                        recreate();
                    }
                });
    }

    /** Called before the navigation bar updates its own selection, so it takes the new item. */
    private void showPage(int itemId) {
        View shown = pageFor(itemId);
        for (int id : new int[]{R.id.home_scroll, R.id.steps_scroll, R.id.walk_scroll}) {
            View page = findViewById(id);
            page.setVisibility(page == shown ? View.VISIBLE : View.GONE);
        }
        appBar.setLifted(shown.canScrollVertically(-1));
        // The walk card only counts along while it is in view.
        handler.removeCallbacks(walkTicker);
        if (resumed) {
            handler.post(walkTicker);
        }
    }

    private View visiblePage() {
        return pageFor(bottomNav.getSelectedItemId());
    }

    private View pageFor(int itemId) {
        return findViewById(itemId == R.id.nav_steps ? R.id.steps_scroll
                : itemId == R.id.nav_walk ? R.id.walk_scroll : R.id.home_scroll);
    }

    /** Walk page: estimates follow the inputs, and the buttons drive {@link WalkService}. */
    private void bindWalk() {
        MaterialButtonToggleGroup walkMode = findViewById(R.id.walk_mode_group);
        MaterialButtonToggleGroup targetType = findViewById(R.id.walk_target_type_group);
        Slider speedSlider = findViewById(R.id.walk_speed_slider);
        TextInputEditText speed = findViewById(R.id.walk_speed_input);
        TextInputEditText stride = findViewById(R.id.walk_stride_input);
        TextInputEditText target = findViewById(R.id.walk_target_input);
        speed.setText(WalkPace.formatSpeed(WalkPace.DEFAULT_SPEED_KMH));
        stride.setText(WalkPace.formatStride(WalkPace.DEFAULT_STRIDE_METERS));
        target.setText(WalkPace.DEFAULT_TARGET_STEPS);
        speedSlider.setLabelFormatter(this::speedLabel);
        speedSlider.addOnChangeListener((slider, value, fromUser) -> refreshWalkPreview());
        walkMode.addOnButtonCheckedListener((group, checkedId, checked) -> {
            syncCheckIcons(group);
            refreshWalkPreview();
        });
        targetType.addOnButtonCheckedListener((group, checkedId, checked) -> {
            syncCheckIcons(group);
            if (checked) {
                target.setText(checkedId == R.id.walk_target_distance
                        ? WalkPace.DEFAULT_TARGET_KM : WalkPace.DEFAULT_TARGET_STEPS);
            }
            refreshWalkPreview();
        });
        TextWatcher refresh = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence text, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence text, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable text) {
                refreshWalkPreview();
            }
        };
        speed.addTextChangedListener(refresh);
        stride.addTextChangedListener(refresh);
        target.addTextChangedListener(refresh);
        findViewById(R.id.walk_start).setOnClickListener(view -> startWalk());
        findViewById(R.id.walk_pause).setOnClickListener(view -> pauseOrResumeWalk());
        findViewById(R.id.walk_stop).setOnClickListener(
                view -> WalkService.send(this, WalkService.ACTION_STOP));
        if (walk.isActive()) {
            // A new window for a walk in progress shows that walk's mode.
            walkMode.check(walk.targetSteps() > 0 ? R.id.walk_mode_target : R.id.walk_mode_continuous);
        }
        walk.addListener(walkListener);
        syncCheckIcons(walkMode);
        syncCheckIcons(targetType);
        applyWalkInputMode();
    }

    /** Shows the speed slider, or typed speed and stride in the advanced mode; the speed carries over. */
    private void applyWalkInputMode() {
        boolean advanced = preferences().getBoolean(HookConfig.KEY_WALK_ADVANCED_INPUT,
                HookConfig.DEFAULT_WALK_ADVANCED_INPUT);
        View inputs = findViewById(R.id.walk_advanced_inputs);
        Slider slider = findViewById(R.id.walk_speed_slider);
        TextView speed = findViewById(R.id.walk_speed_input);
        boolean shown = inputs.getVisibility() == View.VISIBLE;
        if (advanced && !shown) {
            speed.setText(WalkPace.formatSpeed(slider.getValue()));
        } else if (!advanced && shown) {
            // An empty or invalid typed speed leaves the slider where it was.
            slider.setValue(WalkPace.sliderSpeed(WalkPace.parse(speed.getText()), slider.getValue()));
        }
        inputs.setVisibility(advanced ? View.VISIBLE : View.GONE);
        findViewById(R.id.walk_speed_slider_section).setVisibility(advanced ? View.GONE : View.VISIBLE);
        refreshWalkPreview();
    }

    private String speedLabel(float speedKmh) {
        return getString(R.string.walk_speed_value_format, WalkPace.formatSpeed(speedKmh));
    }

    private void refreshWalkPreview() {
        WalkPlan plan = walkPlan();
        boolean distance = ((MaterialButtonToggleGroup) findViewById(R.id.walk_target_type_group))
                .getCheckedButtonId() == R.id.walk_target_distance;
        findViewById(R.id.walk_target_section).setVisibility(plan.targetMode ? View.VISIBLE : View.GONE);
        ((TextView) findViewById(R.id.walk_mode_summary)).setText(plan.targetMode
                ? R.string.walk_mode_target_summary : R.string.walk_mode_continuous_summary);
        TextInputLayout targetLayout = findViewById(R.id.walk_target_layout);
        targetLayout.setHint(getString(distance
                ? R.string.walk_target_distance_hint : R.string.walk_target_steps_hint));
        targetLayout.setSuffixText(getString(distance ? R.string.walk_distance_unit : R.string.step_unit));
        Slider slider = findViewById(R.id.walk_speed_slider);
        ((TextView) findViewById(R.id.walk_speed_value)).setText(speedLabel(slider.getValue()));
        ((TextView) findViewById(R.id.walk_cadence)).setText(plan.pace > 0
                ? getString(R.string.walk_cadence_format, plan.pace) : getString(R.string.walk_cadence_invalid));
        long minutes = WalkPace.minutesFor(plan.targetSteps, plan.pace);
        NumberFormat count = NumberFormat.getIntegerInstance();
        ((TextView) findViewById(R.id.walk_target_estimate)).setText(minutes > 0
                ? getString(R.string.walk_target_estimate_format, count.format(plan.targetSteps),
                        formatDuration(minutes))
                : getString(R.string.walk_target_estimate_invalid));
        if (walk.isFinished() && (plan.pace != walk.stepsPerMinute()
                || (plan.targetMode ? plan.targetSteps : 0) != walk.targetSteps())) {
            // Changing the inputs after a walk ends starts over from them.
            walk.clearFinished();
        }
        refreshWalkStatus();
    }

    /** The pace and target that the walk page's inputs describe now. */
    private WalkPlan walkPlan() {
        boolean targetMode = ((MaterialButtonToggleGroup) findViewById(R.id.walk_mode_group))
                .getCheckedButtonId() == R.id.walk_mode_target;
        boolean distance = ((MaterialButtonToggleGroup) findViewById(R.id.walk_target_type_group))
                .getCheckedButtonId() == R.id.walk_target_distance;
        Slider slider = findViewById(R.id.walk_speed_slider);
        // The slider mode always walks with the default stride.
        boolean advanced = findViewById(R.id.walk_advanced_inputs).getVisibility() == View.VISIBLE;
        double strideMeters = advanced
                ? WalkPace.parse(((TextView) findViewById(R.id.walk_stride_input)).getText())
                : WalkPace.DEFAULT_STRIDE_METERS;
        double speedKmh = advanced
                ? WalkPace.parse(((TextView) findViewById(R.id.walk_speed_input)).getText())
                : slider.getValue();
        int pace = WalkPace.stepsPerMinute(speedKmh, strideMeters);
        double targetValue = WalkPace.parse(((TextView) findViewById(R.id.walk_target_input)).getText());
        long targetSteps = distance ? WalkPace.stepsForDistance(targetValue, strideMeters)
                : targetValue > 0 ? Math.round(targetValue) : 0;
        return new WalkPlan(pace, targetMode, targetSteps);
    }

    /** Status card and buttons: the walk in progress or last finished, or else a preview of the inputs. */
    private void refreshWalkStatus() {
        long now = SystemClock.elapsedRealtime();
        WalkSession.State state = walk.state();
        boolean idle = state == WalkSession.State.IDLE;
        boolean active = walk.isActive();
        WalkPlan plan = walkPlan();
        long target = idle ? (plan.targetMode ? plan.targetSteps : 0) : walk.targetSteps();
        boolean targetMode = idle ? plan.targetMode : target > 0;
        // While walking, the count follows the walking time and the minute writes catch up with it.
        long steps = active ? walk.dueSteps(now) : idle ? 0 : walk.writtenSteps();
        long activeMillis = idle ? 0 : walk.activeMillis(now);
        long estimateMinutes = idle ? WalkPace.minutesFor(target, plan.pace) : 0;
        NumberFormat count = NumberFormat.getIntegerInstance();
        ((TextView) findViewById(R.id.walk_status)).setText(walkStatusLabel(state));
        ((TextView) findViewById(R.id.walk_steps_value)).setText(targetMode && target > 0
                ? getString(R.string.walk_target_progress_format, count.format(steps), count.format(target))
                : getString(R.string.walk_steps_format, count.format(steps)));
        TextView written = findViewById(R.id.walk_written);
        written.setVisibility(active ? View.VISIBLE : View.GONE);
        written.setText(getString(R.string.walk_written_format, count.format(walk.writtenSteps())));
        LinearProgressIndicator progress = findViewById(R.id.walk_progress);
        progress.setVisibility(targetMode ? View.VISIBLE : View.GONE);
        progress.setMax((int) Math.max(1, Math.min(target, Integer.MAX_VALUE)));
        progress.setProgress((int) Math.min(steps, Integer.MAX_VALUE));
        long elapsedSeconds = activeMillis / 1000;
        ((TextView) findViewById(R.id.walk_elapsed)).setText(
                getString(R.string.walk_elapsed_format, DateUtils.formatElapsedTime(elapsedSeconds)));
        TextView remaining = findViewById(R.id.walk_remaining);
        remaining.setVisibility(targetMode && (active || (idle && estimateMinutes > 0))
                ? View.VISIBLE : View.GONE);
        if (idle) {
            remaining.setText(getString(R.string.walk_remaining_format, formatDuration(estimateMinutes)));
        } else if (targetMode) {
            // Whole seconds on both clocks, so elapsed and remaining always add up to the same time.
            long neededSeconds = (walk.remainingMillis(now) + activeMillis + 999) / 1000;
            remaining.setText(getString(R.string.walk_remaining_format,
                    DateUtils.formatElapsedTime(Math.max(0, neededSeconds - elapsedSeconds))));
        }
        TextView message = findViewById(R.id.walk_message);
        int problem = active ? walkProblemMessage(walk.problem()) : 0;
        message.setVisibility(problem != 0 ? View.VISIBLE : View.GONE);
        if (problem != 0) {
            message.setText(problem);
        }

        boolean grant = healthMode() && healthPermission == HealthConnectSteps.Result.PERMISSION_REQUIRED;
        boolean ready = healthMode() && !busy && !restoringSync
                && availability == HealthConnectSteps.Availability.AVAILABLE
                && (grant || healthPermission == HealthConnectSteps.Result.READY);
        MaterialButton start = findViewById(R.id.walk_start);
        start.setText(grant ? R.string.health_grant : R.string.walk_start);
        start.setEnabled(!active && ready && (grant || plan.valid()));
        MaterialButton pause = findViewById(R.id.walk_pause);
        pause.setText(state == WalkSession.State.PAUSED ? R.string.walk_resume : R.string.walk_pause);
        pause.setEnabled(active);
        findViewById(R.id.walk_stop).setEnabled(active);
        for (int id : new int[]{R.id.walk_mode_continuous, R.id.walk_mode_target, R.id.walk_target_steps,
                R.id.walk_target_distance, R.id.walk_speed_slider, R.id.walk_speed_layout,
                R.id.walk_stride_layout, R.id.walk_target_layout}) {
            // A walk keeps the settings it started with until it stops.
            findViewById(id).setEnabled(!active);
        }
    }

    private static int walkStatusLabel(WalkSession.State state) {
        switch (state) {
            case RUNNING:
                return R.string.walk_status_running;
            case PAUSED:
                return R.string.walk_status_paused;
            case STOPPED:
                return R.string.walk_status_stopped;
            case COMPLETED:
                return R.string.walk_status_completed;
            default:
                return R.string.walk_status_idle;
        }
    }

    private static int walkProblemMessage(WalkSession.Problem problem) {
        switch (problem) {
            case PERMISSION_REQUIRED:
                return R.string.walk_problem_permission;
            case UNAVAILABLE:
                return R.string.walk_problem_unavailable;
            case WRITE_FAILED:
                return R.string.walk_problem_write_failed;
            default:
                return 0;
        }
    }

    private void startWalk() {
        if (walk.isActive() || !healthMode() || busy || restoringSync
                || availability != HealthConnectSteps.Availability.AVAILABLE) {
            return;
        }
        if (healthPermission == HealthConnectSteps.Result.PERMISSION_REQUIRED) {
            healthAction();
            return;
        }
        WalkPlan plan = walkPlan();
        if (healthPermission != HealthConnectSteps.Result.READY || !plan.valid()) {
            return;
        }
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            pendingWalk = plan;
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS);
            return;
        }
        launchWalk(plan);
    }

    private void launchWalk(WalkPlan plan) {
        if (walk.isActive() || !healthMode() || busy || restoringSync || destroying) {
            return;
        }
        WalkService.start(this, plan.pace, plan.targetMode ? plan.targetSteps : 0);
    }

    private void pauseOrResumeWalk() {
        if (walk.state() == WalkSession.State.RUNNING) {
            WalkService.send(this, WalkService.ACTION_PAUSE);
        } else if (walk.state() == WalkSession.State.PAUSED) {
            if (walk.problem() == WalkSession.Problem.PERMISSION_REQUIRED
                    && healthPermission == HealthConnectSteps.Result.PERMISSION_REQUIRED) {
                healthAction();
                return;
            }
            WalkService.send(this, WalkService.ACTION_RESUME);
        }
    }

    private void onWalkChanged() {
        if (destroying) {
            return;
        }
        if (healthMode() && !busy && !restoringSync && walk.state() != WalkSession.State.IDLE) {
            // The Steps page is locked while walking, so its input follows the hour's stored total.
            refreshHour();
            healthDraft = String.valueOf(
                    preferences().getLong(HookConfig.KEY_HEALTH_STEP_HOUR, -1) == healthHour
                            ? preferences().getInt(HookConfig.KEY_HEALTH_STEP_COUNT, 0) : 0);
            stepCountInput.setText(healthDraft);
            stepCountLayout.setError(null);
        }
        if (walk.isActive() && walk.problem() == WalkSession.Problem.PERMISSION_REQUIRED && !busy) {
            // The walk found the permission gone; Resume and the Steps page then offer to grant it.
            healthPermission = HealthConnectSteps.Result.PERMISSION_REQUIRED;
        }
        updateModeViews();
        scheduleWalkTick();
    }

    /** Refreshes the walk card when its step count or clock next changes, while it is in view. */
    private void scheduleWalkTick() {
        handler.removeCallbacks(walkTicker);
        if (!resumed || walk.state() != WalkSession.State.RUNNING
                || findViewById(R.id.walk_scroll).getVisibility() != View.VISIBLE) {
            return;
        }
        long now = SystemClock.elapsedRealtime();
        long delay = 1000 - walk.activeMillis(now) % 1000;
        long step = walk.millisUntilNextStep(now);
        if (step > 0) {
            delay = Math.min(delay, step);
        }
        handler.postDelayed(walkTicker, delay);
    }

    /** Steps per minute and target for a walk; the target is 0 for a continuous walk. */
    private static final class WalkPlan {
        final int pace;
        final boolean targetMode;
        final long targetSteps;

        WalkPlan(int pace, boolean targetMode, long targetSteps) {
            this.pace = pace;
            this.targetMode = targetMode;
            this.targetSteps = targetSteps;
        }

        boolean valid() {
            return pace > 0 && (!targetMode || targetSteps > 0);
        }
    }

    private String formatDuration(long minutes) {
        long hours = minutes / 60;
        long rest = minutes % 60;
        if (hours == 0) {
            return getString(R.string.walk_duration_minutes, (int) rest);
        }
        return rest == 0 ? getString(R.string.walk_duration_hours, (int) hours)
                : getString(R.string.walk_duration_hours_minutes, (int) hours, (int) rest);
    }

    private void bindPreferenceSwitch(MaterialSwitch toggle, String key, boolean defaultValue,
            boolean invertStoredValue, BooleanSupplier canChange, Runnable onChanged) {
        toggle.setChecked(preferences().getBoolean(key, defaultValue) != invertStoredValue);
        toggle.setEnabled(canChange.getAsBoolean());
        boolean[] restoring = {false};
        toggle.setOnCheckedChangeListener((button, checked) -> {
            if (restoring[0]) {
                return;
            }
            if (canChange.getAsBoolean()
                    && persistBooleanChoice(key, defaultValue, checked != invertStoredValue)) {
                onChanged.run();
            } else {
                restoring[0] = true;
                try {
                    toggle.setChecked(preferences().getBoolean(key, defaultValue) != invertStoredValue);
                } finally {
                    restoring[0] = false;
                }
            }
        });
    }

    private void showSettingsDialog(MaterialAlertDialogBuilder builder) {
        showSettingsDialog(builder, null);
    }

    private void showSettingsDialog(MaterialAlertDialogBuilder builder, Runnable afterDismiss) {
        AlertDialog dialog = builder.create();
        settingsDialogs.add(dialog);
        dialog.setOnDismissListener(ignored -> {
            settingsDialogs.remove(dialog);
            if (afterDismiss != null) {
                afterDismiss.run();
            }
            handler.post(this::maybeShowUpdate);
        });
        dialog.show();
    }

    private void maybeShowUpdate() {
        if (!resumed || destroying || recreatingForTheme || isFinishing() || isDestroyed()
                || startupReminderPending || !settingsDialogs.isEmpty()
                || updateDialog != null || busy || restoringSync || updates == null) {
            return;
        }
        GitHubReleaseClient.Release release = updates.pendingUpdate();
        if (release == null) {
            return;
        }
        String message = getString(R.string.update_version_format,
                BuildConfig.VERSION_NAME, release.version).replace("\n", "  \n");
        if (!release.notes.isEmpty()) {
            message += "\n\n" + release.notes;
        }
        updateDialog = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.update_available_title)
                .setMessage(ReleaseNotesRenderer.render(this, message))
                .setNegativeButton(R.string.update_later, null)
                .setPositiveButton(R.string.update_open_release, (dialog, which) ->
                        openExternal(new Intent(Intent.ACTION_VIEW, Uri.parse(release.url))))
                .create();
        updateDialog.setOnDismissListener(ignored -> {
            updates.dismissUpdate();
            updateDialog = null;
        });
        updateDialog.show();
        ReleaseNotesRenderer.bind(updateDialog.findViewById(android.R.id.message));
    }

    public static boolean isModuleActive() {
        return false;
    }

    private SharedPreferences preferences() {
        return getSharedPreferences(HookConfig.PREFS_NAME, 0);
    }

    private boolean healthMode() {
        return HookConfig.MODE_HEALTH_CONNECT.equals(selectedMode);
    }

    private void loadSettings(Bundle state) {
        HookConfig.Snapshot snapshot = ConfigTransport.readModuleSettings(this);
        selectedMode = preferences().getString(HookConfig.KEY_STEP_MODE, HookConfig.DEFAULT_STEP_MODE);
        recordingDraft = String.valueOf(snapshot.stepCount);
        healthHour = preferences().getLong(HookConfig.KEY_HEALTH_STEP_HOUR, -1);
        healthDraft = String.valueOf(preferences().getInt(HookConfig.KEY_HEALTH_STEP_COUNT, 0));
        if (state != null) {
            recordingDraft = state.getString("recording_draft", recordingDraft);
            healthDraft = state.getString("health_draft", healthDraft);
            healthHour = state.getLong("health_hour", healthHour);
            restoringSync = state.getBoolean("sync_pending", false);
        }
        setSdkHookChecked(snapshot.sdkHookEnabled);
        setStandaloneHcChecked(snapshot.standaloneHcEnabled);
        setStepHookChecked(preferences().getBoolean(
                HookConfig.KEY_STEP_HOOK_ENABLED, HookConfig.DEFAULT_STEP_HOOK_ENABLED
        ));
        modeGroup.check(healthMode() ? R.id.mode_health : R.id.mode_recording);
        stepCountInput.setText(healthMode() ? healthDraft : recordingDraft);
        refreshHour();
        ConfigTransport.publishToTarget(this, snapshot);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshHour();
        refreshEnvironment();
        handler.post(hourCheck);
        resumed = true;
        handler.removeCallbacks(walkTicker);
        handler.post(walkTicker);
        refreshAppChecks();
        updates.setListener(this::maybeShowUpdate);
        maybeShowUpdate();
    }

    @Override
    protected void onPause() {
        resumed = false;
        updates.setListener(null);
        handler.removeCallbacks(hourCheck);
        handler.removeCallbacks(walkTicker);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        destroying = true;
        walk.removeListener(walkListener);
        updates.setListener(null);
        for (AlertDialog dialog : settingsDialogs) {
            dialog.setOnDismissListener(null);
            dialog.dismiss();
        }
        settingsDialogs.clear();
        if (updateDialog != null) {
            updateDialog.setOnDismissListener(null);
            updateDialog.dismiss();
            updateDialog = null;
        }
        handler.removeCallbacksAndMessages(null);
        healthConnect.close();
        super.onDestroy();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        rememberDraft();
        outState.putString("recording_draft", recordingDraft);
        outState.putString("health_draft", healthDraft);
        outState.putLong("health_hour", healthHour);
        outState.putBoolean("sync_pending", busy || restoringSync);
        outState.putInt("selected_page", bottomNav.getSelectedItemId());
        super.onSaveInstanceState(outState);
    }

    @Override
    protected void onRestoreInstanceState(Bundle savedInstanceState) {
        changingSdkHook = true;
        changingStandaloneHc = true;
        changingStepHook = true;
        try {
            super.onRestoreInstanceState(savedInstanceState);
        } finally {
            changingSdkHook = false;
            changingStandaloneHc = false;
            changingStepHook = false;
        }
        HookConfig.Snapshot snapshot = ConfigTransport.readModuleSettings(this);
        setSdkHookChecked(snapshot.sdkHookEnabled);
        setStandaloneHcChecked(snapshot.standaloneHcEnabled);
        setStepHookChecked(preferences().getBoolean(
                HookConfig.KEY_STEP_HOOK_ENABLED, HookConfig.DEFAULT_STEP_HOOK_ENABLED));
        // Drafts carry their original hour; restored view text must not undo rollover handling.
        stepCountInput.setText(healthMode() ? healthDraft : recordingDraft);
        refreshHour();
    }

    private void rememberDraft() {
        if (healthMode()) {
            healthDraft = String.valueOf(stepCountInput.getText());
        } else {
            recordingDraft = String.valueOf(stepCountInput.getText());
        }
    }

    private void selectMode(String mode) {
        if (mode.equals(selectedMode) || busy || walk.isActive()) {
            return;
        }
        rememberDraft();
        if (!preferences().edit().putString(HookConfig.KEY_STEP_MODE, mode).commit()) {
            changingMode = true;
            modeGroup.check(healthMode() ? R.id.mode_health : R.id.mode_recording);
            changingMode = false;
            Toast.makeText(this, R.string.save_failed, Toast.LENGTH_LONG).show();
            return;
        }
        selectedMode = mode;
        // The last walk belongs to the other mode's steps; the walk card starts over.
        walk.clearFinished();
        stepCountInput.setText(healthMode() ? healthDraft : recordingDraft);
        stepCountLayout.setError(null);
        refreshHour();
        refreshEnvironment();
        showModeReminder();
    }

    private void showModeReminder() {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        if (healthMode() && availability != HealthConnectSteps.Availability.AVAILABLE) {
            MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.mode_health)
                    .setMessage(availabilityMessage())
                    .setNegativeButton(R.string.cancel, null);
            if (downloadAvailable()) {
                dialog.setPositiveButton(R.string.health_download, (ignored, which) -> openDownload());
            } else {
                dialog.setPositiveButton(R.string.acknowledge, null);
            }
            showSettingsDialog(dialog);
            return;
        }
        showSettingsDialog(new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.mode_reminder_title)
                .setMessage(healthMode() ? R.string.mode_reminder_health : R.string.mode_reminder_recording)
                .setPositiveButton(R.string.acknowledge, null));
    }

    private boolean refreshHour() {
        long currentHour = HealthConnectSteps.currentHourStartSeconds();
        boolean changed = currentHour != healthHour;
        if (changed) {
            healthHour = currentHour;
            healthDraft = "0";
            if (healthMode()) {
                stepCountInput.setText(healthDraft);
                stepCountLayout.setError(null);
            }
        }
        ZoneId zone = ZoneId.systemDefault();
        Instant start = Instant.ofEpochSecond(healthHour);
        Instant end = Instant.ofEpochSecond(healthHour + 3600);
        String interval = DateTimeFormatter.ofPattern("MM/dd HH:mm").withZone(zone).format(start)
                + " - " + DateTimeFormatter.ofPattern("HH:mm").withZone(zone).format(end);
        DateTimeFormatter offsetFormatter = DateTimeFormatter.ofPattern("xxx").withZone(zone);
        String startOffset = offsetFormatter.format(start);
        String endOffset = offsetFormatter.format(end);
        String timeZone = "UTC" + startOffset;
        if (!startOffset.equals(endOffset)) {
            timeZone += " → UTC" + endOffset;
        }
        ((TextView) findViewById(R.id.health_hour)).setText(
                getString(R.string.health_hour_format, interval, timeZone)
        );
        return changed;
    }

    private void refreshEnvironment() {
        refreshVersionInfo();
        availability = HealthConnectSteps.availability(this);
        sdkHookAllowed = Build.VERSION.SDK_INT < 34
                && availability == HealthConnectSteps.Availability.AVAILABLE;
        setSdkHookChecked(sdkHookAllowed && preferences().getBoolean(
                HookConfig.KEY_SDK_HOOK_ENABLED, HookConfig.DEFAULT_SDK_HOOK_ENABLED));
        sdkHookSummary.setText(Build.VERSION.SDK_INT >= 34 ? R.string.sdk_hook_unavailable
                : sdkHookAllowed ? R.string.sdk_hook_summary : R.string.sdk_hook_requires_health);
        standaloneHcAllowed = experimentalFeaturesEnabled() && Build.VERSION.SDK_INT >= 34;
        HookConfig.Snapshot snapshot = ConfigTransport.readModuleSettings(this);
        setStandaloneHcChecked(snapshot.standaloneHcEnabled);
        standaloneHcSummary.setText(Build.VERSION.SDK_INT < 34 ? R.string.standalone_hc_older_android
                : R.string.standalone_hc_summary);
        ConfigTransport.publishToTarget(this, snapshot);
        refreshCompatibilityChecks();
        if (!busy) healthPermission = null;
        updateModeViews();
        int generation = ++statusGeneration;
        if (!healthMode() || busy) {
            return;
        }
        if (availability != HealthConnectSteps.Availability.AVAILABLE) {
            restoreSyncTotal();
            updateModeViews();
            healthStatus.setText(availabilityMessage());
            return;
        }
        healthStatus.setText(R.string.health_checking);
        healthConnect.checkPermission(this, result -> {
            if (generation != statusGeneration || !healthMode() || busy) {
                return;
            }
            healthPermission = result;
            restoreSyncTotal();
            updateModeViews();
            healthStatus.setText(result == HealthConnectSteps.Result.READY ? R.string.health_ready
                    : result == HealthConnectSteps.Result.PERMISSION_REQUIRED
                    ? R.string.health_permission_required : R.string.health_check_failed);
        });
    }

    private void refreshVersionInfo() {
        PikminVersionInfo info = PikminVersionInfo.read();
        ((TextView) findViewById(R.id.device_info_model)).setText(
                getString(R.string.device_info_model_format, info.manufacturer, info.model).trim()
        );
        TextView androidVersion = findViewById(R.id.device_info_android);
        androidVersion.setText(
                getString(R.string.device_info_android_format,
                        info.androidRelease, info.sdkInt, PikminVersionInfo.MIN_SDK)
        );
        TextView extension = findViewById(R.id.device_info_extension);
        if (!info.hasRequiredSdk()) {
            extension.setText(getString(R.string.device_info_extension_not_applicable,
                    PikminVersionInfo.MIN_SDK));
        } else if (info.uExtensionVersion == null) {
            extension.setText(R.string.device_info_extension_unknown);
        } else {
            extension.setText(getString(R.string.device_info_extension_format,
                    info.uExtensionVersion, PikminVersionInfo.MIN_U_EXTENSION));
        }
    }

    private void setSdkHookChecked(boolean checked) {
        changingSdkHook = true;
        try {
            sdkHookSwitch.setChecked(checked);
        } finally {
            changingSdkHook = false;
        }
    }

    private void saveSdkHookChoice(boolean checked) {
        if (changingSdkHook) {
            return;
        }
        boolean previous = preferences().getBoolean(
                HookConfig.KEY_SDK_HOOK_ENABLED, HookConfig.DEFAULT_SDK_HOOK_ENABLED);
        if (!sdkHookAllowed || busy || restoringSync) {
            setSdkHookChecked(sdkHookAllowed && previous);
            updateModeViews();
            return;
        }
        if (!persistBooleanChoice(HookConfig.KEY_SDK_HOOK_ENABLED,
                HookConfig.DEFAULT_SDK_HOOK_ENABLED, checked)) {
            setSdkHookChecked(previous);
            updateModeViews();
            refreshCompatibilityChecks();
            return;
        }
        ConfigTransport.publishToTarget(this, ConfigTransport.readModuleSettings(this));
        updateModeViews();
        refreshCompatibilityChecks();
    }

    private void setStepHookChecked(boolean checked) {
        changingStepHook = true;
        try {
            stepHookSwitch.setChecked(checked);
        } finally {
            changingStepHook = false;
        }
    }

    private void saveStepHookChoice(boolean checked) {
        if (changingStepHook) return;
        boolean previous = preferences().getBoolean(
                HookConfig.KEY_STEP_HOOK_ENABLED, HookConfig.DEFAULT_STEP_HOOK_ENABLED);
        if (busy || restoringSync || !persistBooleanChoice(HookConfig.KEY_STEP_HOOK_ENABLED,
                HookConfig.DEFAULT_STEP_HOOK_ENABLED, checked)) {
            setStepHookChecked(previous);
            updateModeViews();
            return;
        }
        // Toggling the override applies only the flag, never the unsaved step draft.
        ConfigTransport.publishToTarget(this, ConfigTransport.readModuleSettings(this));
        updateModeViews();
    }

    private boolean experimentalFeaturesEnabled() {
        return preferences().getBoolean(HookConfig.KEY_EXPERIMENTAL_FEATURES_ENABLED,
                HookConfig.DEFAULT_EXPERIMENTAL_FEATURES_ENABLED);
    }

    private void setStandaloneHcChecked(boolean checked) {
        changingStandaloneHc = true;
        try {
            standaloneHcSwitch.setChecked(checked);
        } finally {
            changingStandaloneHc = false;
        }
    }

    private void saveStandaloneHcChoice(boolean checked) {
        if (changingStandaloneHc) {
            return;
        }
        if (!standaloneHcAllowed || busy || restoringSync) {
            setStandaloneHcChecked(ConfigTransport.readModuleSettings(this).standaloneHcEnabled);
            updateModeViews();
            return;
        }
        boolean saved = persistBooleanChoice(HookConfig.KEY_STANDALONE_HC_ENABLED,
                HookConfig.DEFAULT_STANDALONE_HC_ENABLED, checked);
        refreshProviderChoice(saved);
    }

    private void refreshProviderChoice(boolean notifyRestart) {
        // Changing providers never submits or discards either mode's step draft.
        rememberDraft();
        refreshEnvironment();
        if (notifyRestart) {
            showSettingsDialog(new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.standalone_hc_restart_title)
                    .setMessage(R.string.standalone_hc_restart)
                    .setPositiveButton(R.string.acknowledge, null));
        }
    }

    @SuppressLint("ApplySharedPref") // Persist both the choice and any rollback before returning to the UI.
    private boolean persistBooleanChoice(String key, boolean defaultValue, boolean checked) {
        SharedPreferences preferences = preferences();
        boolean hadSavedChoice = preferences.contains(key);
        boolean previous = preferences.getBoolean(key, defaultValue);
        if (preferences.edit().putBoolean(key, checked).commit()) {
            return true;
        }
        // A failed commit may already have changed the in-memory preference value.
        SharedPreferences.Editor rollback = preferences.edit();
        if (hadSavedChoice) {
            rollback.putBoolean(key, previous);
        } else {
            rollback.remove(key);
        }
        rollback.commit();
        Toast.makeText(this, R.string.save_failed, Toast.LENGTH_LONG).show();
        return false;
    }

    private void refreshCompatibilityChecks() {
        PikminHealthConnectProbe probe = new PikminHealthConnectProbe(this);
        Boolean supported = setCompatibilityResult(R.id.hc_is_supported_icon, R.id.hc_is_supported_result,
                probe::isSupported);
        Boolean osSupported = setCompatibilityResult(R.id.hc_os_supports_icon, R.id.hc_os_supports_result,
                probe::osSupportsHealthConnect);
        CheckState summary = Boolean.FALSE.equals(supported) || Boolean.FALSE.equals(osSupported)
                ? CheckState.FAILED : supported == null || osSupported == null
                ? CheckState.UNKNOWN : CheckState.PASSED;
        setDiagnosticsSummary(R.id.compatibility_check_summary, summary);
    }

    private Boolean setCompatibilityResult(int iconId, int resultId, BooleanSupplier check) {
        Boolean passed;
        try {
            passed = check.getAsBoolean();
        } catch (RuntimeException | LinkageError ignored) {
            passed = null;
        }
        CheckState state = passed == null ? CheckState.UNKNOWN
                : passed ? CheckState.PASSED : CheckState.FAILED;
        TextView resultView = findViewById(resultId);
        int statusColor = setDiagnosticIcon(iconId, state);
        resultView.setText(passed == null ? R.string.hc_probe_unknown
                : passed ? R.string.hc_probe_passed : R.string.hc_probe_failed);
        resultView.setTextColor(statusColor);
        return passed;
    }

    private void refreshAppChecks() {
        if (!resumed || destroying || isFinishing()) return;
        String[] packages = {ConfigTransport.FIT_PACKAGE, ConfigTransport.HC_PACKAGE,
                ConfigTransport.TARGET_PACKAGE};
        for (String packageName : packages) {
            setInstallationResult(packageName, AppInstallation.check(this, packageName));
        }
    }

    private void setDiagnosticsSummary(int id, CheckState state) {
        TextView summary = findViewById(id);
        summary.setText(state == CheckState.PASSED ? R.string.hc_probe_passed
                : state == CheckState.FAILED ? R.string.hc_probe_failed : R.string.hc_probe_unknown);
        summary.setTextColor(MaterialColors.getColor(summary, diagnosticColor(state)));
    }

    private int diagnosticColor(CheckState state) {
        return state == CheckState.PASSED ? androidx.appcompat.R.attr.colorPrimary
                : state == CheckState.FAILED ? androidx.appcompat.R.attr.colorError
                : com.google.android.material.R.attr.colorTertiary;
    }

    private int setDiagnosticIcon(int id, CheckState state) {
        ImageView icon = findViewById(id);
        int color = MaterialColors.getColor(icon, diagnosticColor(state));
        icon.setImageResource(state == CheckState.PASSED ? R.drawable.ic_check_circle
                : state == CheckState.FAILED ? R.drawable.ic_error_outline : R.drawable.ic_help_outline);
        icon.setImageTintList(ColorStateList.valueOf(color));
        return color;
    }

    private void setInstallationResult(String packageName, AppInstallation.State state) {
        int iconId;
        int resultId;
        if (ConfigTransport.FIT_PACKAGE.equals(packageName)) {
            iconId = R.id.app_fit_icon;
            resultId = R.id.app_fit_result;
        } else if (ConfigTransport.HC_PACKAGE.equals(packageName)) {
            iconId = R.id.app_hc_icon;
            resultId = R.id.app_hc_result;
        } else {
            iconId = R.id.app_pikmin_icon;
            resultId = R.id.app_pikmin_result;
        }
        TextView result = findViewById(resultId);
        CheckState status = state == AppInstallation.State.INSTALLED ? CheckState.PASSED
                : state == AppInstallation.State.NOT_INSTALLED ? CheckState.FAILED : CheckState.UNKNOWN;
        int color = setDiagnosticIcon(iconId, status);
        result.setText(state == AppInstallation.State.INSTALLED ? R.string.app_check_installed
                : state == AppInstallation.State.NOT_INSTALLED ? R.string.app_check_not_installed
                : R.string.app_check_unknown);
        result.setTextColor(color);
    }

    private void restoreSyncTotal() {
        if (!restoringSync) {
            return;
        }
        restoringSync = false;
        refreshHour();
        int count = preferences().getLong(HookConfig.KEY_HEALTH_STEP_HOUR, -1) == healthHour
                ? preferences().getInt(HookConfig.KEY_HEALTH_STEP_COUNT, 0) : 0;
        healthDraft = String.valueOf(count);
        if (healthMode()) {
            stepCountInput.setText(healthDraft);
        }
        handler.post(this::maybeShowUpdate);
    }

    private void updateModeViews() {
        boolean health = healthMode();
        positionPrimaryAction(health);
        findViewById(R.id.health_controls).setVisibility(health ? View.VISIBLE : View.GONE);
        findViewById(R.id.recording_controls).setVisibility(health ? View.GONE : View.VISIBLE);
        findViewById(R.id.health_hour).setVisibility(health ? View.VISIBLE : View.GONE);
        findViewById(R.id.health_action_header).setVisibility(health ? View.VISIBLE : View.GONE);
        findViewById(R.id.health_settings).setVisibility(health ? View.VISIBLE : View.GONE);
        findViewById(R.id.standalone_hc_card).setVisibility(
                experimentalFeaturesEnabled() ? View.VISIBLE : View.GONE);
        findViewById(R.id.module_status_card).setVisibility(
                !isModuleActive() && (!health || sdkHookSwitch.isChecked() || standaloneHcSwitch.isChecked())
                        ? View.VISIBLE : View.GONE
        );
        boolean working = busy || restoringSync;
        // A walk keeps its mode and Health Connect provider, and owns this hour's total, until it stops.
        boolean walking = walk.isActive();
        sdkHookSwitch.setEnabled(sdkHookAllowed && !working);
        standaloneHcSwitch.setEnabled(standaloneHcAllowed && !working && !walking);
        for (AlertDialog dialog : settingsDialogs) {
            MaterialSwitch experimental = dialog.findViewById(R.id.experimental_features_switch);
            if (experimental != null) {
                experimental.setEnabled(!working && !walking);
            }
        }
        stepHookSwitch.setEnabled(!working);
        findViewById(R.id.sdk_hook_row).setEnabled(sdkHookSwitch.isEnabled());
        findViewById(R.id.standalone_hc_row).setEnabled(standaloneHcSwitch.isEnabled());
        findViewById(R.id.step_hook_row).setEnabled(stepHookSwitch.isEnabled());
        findViewById(R.id.walk_hc_only_notice).setVisibility(health ? View.GONE : View.VISIBLE);
        findViewById(R.id.mode_recording).setEnabled(!working && !walking);
        findViewById(R.id.mode_health).setEnabled(!working && !walking);
        boolean available = availability == HealthConnectSteps.Availability.AVAILABLE;
        setStepControlsEnabled(!working && (health ? available && !walking : stepHookSwitch.isChecked()));
        stepCountLayout.setHint(getString(health ? R.string.health_step_count : R.string.step_count));
        stepCountLayout.setHelperText(getString(!health ? R.string.recording_step_helper
                : walking ? R.string.walk_steps_locked : R.string.health_step_helper));
        int actionTitle = R.string.save;
        if (health) {
            if (working) {
                actionTitle = R.string.health_syncing;
            } else if (downloadAvailable()) {
                actionTitle = availability == HealthConnectSteps.Availability.INSTALL_REQUIRED
                        ? R.string.health_download : R.string.health_update;
            } else if (!available) {
                actionTitle = R.string.health_sync;
            } else if (healthPermission == null) {
                actionTitle = R.string.health_checking_action;
            } else if (healthPermission == HealthConnectSteps.Result.PERMISSION_REQUIRED) {
                actionTitle = R.string.health_grant;
            } else {
                actionTitle = healthPermission == HealthConnectSteps.Result.READY
                        ? R.string.health_sync : R.string.health_retry;
            }
        }
        saveButton.setText(actionTitle);
        saveButton.setEnabled(!working && !(health && walking) && (!health || downloadAvailable()
                || (available && healthPermission != null)));
        View settings = findViewById(R.id.health_settings);
        settings.setEnabled(!working && available);
        refreshWalkStatus();
    }

    private void positionPrimaryAction(boolean health) {
        LinearLayout parent = findViewById(health
                ? R.id.health_action_content : R.id.recording_action_container);
        if (saveButton.getParent() != parent) {
            ((ViewGroup) saveButton.getParent()).removeView(saveButton);
            int index = health ? parent.indexOfChild(findViewById(R.id.health_settings))
                    : parent.getChildCount();
            parent.addView(saveButton, index, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        findViewById(R.id.step_action_card).setVisibility(health ? View.VISIBLE : View.GONE);
        findViewById(R.id.recording_action_container).setVisibility(health ? View.GONE : View.VISIBLE);
    }

    private boolean downloadAvailable() {
        return (Build.VERSION.SDK_INT < 34 || ConfigTransport.readModuleSettings(this).standaloneHcEnabled)
                && (availability == HealthConnectSteps.Availability.INSTALL_REQUIRED
                || availability == HealthConnectSteps.Availability.UPDATE_REQUIRED);
    }

    private int availabilityMessage() {
        boolean standalone = ConfigTransport.readModuleSettings(this).standaloneHcEnabled;
        if (availability == HealthConnectSteps.Availability.INSTALL_REQUIRED) {
            return standalone ? R.string.standalone_hc_missing : R.string.health_missing;
        }
        if (availability == HealthConnectSteps.Availability.UPDATE_REQUIRED) {
            return standalone ? R.string.standalone_hc_update_required : R.string.health_update_required;
        }
        if (availability == HealthConnectSteps.Availability.WORK_PROFILE_UNSUPPORTED) {
            return R.string.health_work_profile_unsupported;
        }
        if (standalone) {
            return R.string.standalone_hc_unavailable;
        }
        return availability == HealthConnectSteps.Availability.PROFILE_UNSUPPORTED
                ? R.string.health_profile_unsupported : R.string.health_unavailable;
    }

    private void healthAction() {
        availability = HealthConnectSteps.availability(this);
        if (downloadAvailable()) {
            openDownload();
        } else if (availability == HealthConnectSteps.Availability.AVAILABLE) {
            showSettingsDialog(new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.health_grant)
                    .setMessage(R.string.health_privacy_body)
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.health_grant, (dialog, which) -> {
                        try {
                            permissionLauncher.launch(HealthConnectSteps.writePermissions());
                        } catch (ActivityNotFoundException | SecurityException | IllegalStateException exception) {
                            healthStatus.setText(R.string.health_failed);
                        }
                    }));
        } else {
            refreshEnvironment();
            showModeReminder();
        }
    }

    private void primaryAction() {
        if (busy || restoringSync) return;
        if (healthMode() && (availability != HealthConnectSteps.Availability.AVAILABLE
                || healthPermission != HealthConnectSteps.Result.READY)) {
            if (downloadAvailable() || (availability == HealthConnectSteps.Availability.AVAILABLE
                    && healthPermission == HealthConnectSteps.Result.PERMISSION_REQUIRED)) {
                healthAction();
            } else if (healthPermission != null) {
                refreshEnvironment();
            }
            return;
        }
        saveSettings(false);
    }

    private void openDownload() {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(
                    "market://details?id=com.google.android.apps.healthdata"
            )));
        } catch (ActivityNotFoundException exception) {
            openExternal(new Intent(Intent.ACTION_VIEW, Uri.parse(
                    "https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata"
            )));
        } catch (SecurityException exception) {
            Toast.makeText(this, R.string.health_no_handler, Toast.LENGTH_LONG).show();
        }
    }

    private void openExternal(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException exception) {
            Toast.makeText(this, R.string.health_no_handler, Toast.LENGTH_LONG).show();
        }
    }

    private void updateStepWarning() {
        boolean overLimit = false;
        try {
            overLimit = Integer.parseInt(String.valueOf(stepCountInput.getText())) > STEP_WARNING_THRESHOLD;
        } catch (NumberFormatException ignored) {
        }
        findViewById(R.id.step_limit_warning).setVisibility(overLimit ? View.VISIBLE : View.GONE);
    }

    private void showStepWarning() {
        String expectedMode = selectedMode;
        String expectedInput = String.valueOf(stepCountInput.getText());
        long expectedHour = healthHour;
        showSettingsDialog(new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.step_limit_warning_title)
                .setMessage(getString(R.string.step_limit_warning_details) + "\n\n"
                        + getString(R.string.step_time_zone_notice))
                .setNegativeButton(R.string.step_limit_edit, (dialog, which) -> stepCountInput.requestFocus())
                .setPositiveButton(R.string.step_limit_continue, (dialog, which) -> {
                    if (isFinishing() || isDestroyed() || !expectedMode.equals(selectedMode)) {
                        return;
                    }
                    // A confirmation belongs to its original draft, not a new hour or input.
                    if (healthMode() && (refreshHour() || expectedHour != healthHour)) {
                        healthStatus.setText(R.string.health_hour_changed);
                        return;
                    }
                    if (expectedInput.equals(String.valueOf(stepCountInput.getText()))) {
                        saveSettings(true);
                    }
                }));
    }

    private void showStepDetails() {
        String explanation = getString(healthMode()
                ? R.string.health_step_explanation : R.string.recording_step_explanation);
        showSettingsDialog(new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.step_details_title)
                .setMessage(explanation + "\n\n" + getString(R.string.step_limit_warning_details)
                        + "\n\n" + getString(R.string.step_time_zone_notice))
                .setPositiveButton(R.string.acknowledge, null));
    }

    private void saveSettings(boolean stepLimitConfirmed) {
        if (busy || restoringSync || (healthMode() && walk.isActive())) {
            return;
        }
        if (healthMode() && refreshHour()) {
            healthStatus.setText(R.string.health_hour_changed);
            return;
        }
        int stepCount;
        try {
            stepCount = Integer.parseInt(String.valueOf(stepCountInput.getText()));
        } catch (NumberFormatException exception) {
            stepCountLayout.setError(getString(R.string.invalid_step_count));
            return;
        }

        if (stepCount < 0 || stepCount > HookConfig.MAX_STEP_COUNT) {
            stepCountLayout.setError(getString(R.string.invalid_step_count));
            return;
        }
        stepCountLayout.setError(null);

        if (stepCount > STEP_WARNING_THRESHOLD && !stepLimitConfirmed) {
            showStepWarning();
            return;
        }

        SharedPreferences.Editor editor = preferences().edit();
        if (!healthMode()) {
            editor.putInt(HookConfig.KEY_STEP_COUNT, stepCount);
        }
        if (!editor.commit()) {
            Toast.makeText(this, R.string.save_failed, Toast.LENGTH_LONG).show();
            return;
        }
        ConfigTransport.publishToTarget(this, ConfigTransport.readModuleSettings(this));
        refreshCompatibilityChecks();
        rememberDraft();
        if (!healthMode()) {
            Toast.makeText(this, R.string.saved, Toast.LENGTH_LONG).show();
            return;
        }
        final long writtenHour = healthHour;
        busy = true;
        ++statusGeneration;
        updateModeViews();
        healthStatus.setText(R.string.health_syncing);
        healthConnect.sync(this, stepCount, writtenHour, result -> {
            busy = false;
            switch (result) {
                case SYNCED:
                case CLEARED:
                    healthPermission = HealthConnectSteps.Result.READY;
                    refreshHour();
                    healthStatus.setText(healthHour != writtenHour ? R.string.health_previous_hour_synced
                            : result == HealthConnectSteps.Result.SYNCED
                                    ? R.string.health_synced : R.string.health_cleared);
                    break;
                case PERMISSION_REQUIRED:
                    healthPermission = HealthConnectSteps.Result.PERMISSION_REQUIRED;
                    healthStatus.setText(R.string.health_permission_required);
                    healthAction();
                    break;
                case HOUR_CHANGED:
                    refreshHour();
                    healthStatus.setText(R.string.health_hour_changed);
                    break;
                case UNAVAILABLE:
                    refreshEnvironment();
                    showModeReminder();
                    break;
                default:
                    healthStatus.setText(R.string.health_failed);
                    break;
            }
            updateModeViews();
            maybeShowUpdate();
        });
    }

    private void addAdjustmentButtons(GridLayout container, boolean increment) {
        int backgroundAttr = increment
                ? com.google.android.material.R.attr.colorSecondaryContainer
                : com.google.android.material.R.attr.colorTertiaryContainer;
        int textAttr = increment
                ? com.google.android.material.R.attr.colorOnSecondaryContainer
                : com.google.android.material.R.attr.colorOnTertiaryContainer;
        int backgroundColor = MaterialColors.getColor(container, backgroundAttr);
        int textColor = MaterialColors.getColor(container, textAttr);
        int onSurface = MaterialColors.getColor(container,
                com.google.android.material.R.attr.colorOnSurface);
        // Match Material 3 disabled emphasis while retaining the +/- container colors.
        ColorStateList backgroundColors = stepButtonColors(backgroundColor,
                ColorUtils.setAlphaComponent(onSurface, Math.round(255 * 0.12f)));
        ColorStateList textColors = stepButtonColors(textColor,
                ColorUtils.setAlphaComponent(onSurface, Math.round(255 * 0.38f)));

        for (int index = 0; index < STEP_DELTAS.length; index++) {
            int delta = STEP_DELTAS[index];
            int signedDelta = increment ? delta : -delta;
            MaterialButton button = new MaterialButton(this);
            button.setText(getString(increment ? R.string.step_add_format : R.string.step_subtract_format,
                    delta));
            button.setContentDescription(getString(
                    increment ? R.string.step_add_format : R.string.step_subtract_format,
                    delta
            ));
            button.setTextColor(textColors);
            button.setBackgroundTintList(backgroundColors);
            button.setCornerRadius(dp(20));
            button.setMinWidth(0);
            button.setMinimumWidth(0);
            button.setMinHeight(dp(48));
            button.setMinimumHeight(dp(48));
            button.setPaddingRelative(dp(8), button.getPaddingTop(), dp(8), button.getPaddingBottom());
            button.setInsetTop(0);
            button.setInsetBottom(0);
            button.setOnClickListener(view -> adjustStepCount(signedDelta));

            GridLayout.LayoutParams params = new GridLayout.LayoutParams(
                    GridLayout.spec(index / STEP_BUTTON_COLUMNS),
                    GridLayout.spec(index % STEP_BUTTON_COLUMNS, 1.0f)
            );
            params.width = 0;
            params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            params.setMargins(dp(4), dp(4), dp(4), dp(4));
            container.addView(button, params);
            adjustmentButtons.add(button);
        }
    }

    private static ColorStateList stepButtonColors(int enabled, int disabled) {
        return new ColorStateList(
                new int[][]{{-android.R.attr.state_enabled}, {}},
                new int[]{disabled, enabled});
    }

    private void adjustStepCount(int delta) {
        int current;
        try {
            current = Integer.parseInt(String.valueOf(stepCountInput.getText()));
        } catch (NumberFormatException exception) {
            current = 0;
        }

        long adjusted = (long) current + delta;
        int clamped = (int) Math.max(0, Math.min(HookConfig.MAX_STEP_COUNT, adjusted));
        stepCountInput.setText(String.valueOf(clamped));
        stepCountInput.setSelection(stepCountInput.length());
        stepCountLayout.setError(null);
    }

    private void setStepControlsEnabled(boolean enabled) {
        stepCountLayout.setEnabled(enabled);
        stepCountLayout.setAlpha(enabled ? 1.0f : 0.55f);
        for (MaterialButton button : adjustmentButtons) {
            button.setEnabled(enabled);
        }
    }

    /** M3 list item with a trailing switch: the whole row toggles the switch. */
    private void bindSwitchRow(int rowId, MaterialSwitch toggle) {
        findViewById(rowId).setOnClickListener(view -> {
            if (toggle.isEnabled()) {
                toggle.toggle();
            }
        });
    }

    /** M3 segmented button: only the selected segment shows a checkmark. */
    private void syncCheckIcons(MaterialButtonToggleGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child instanceof MaterialButton) {
                MaterialButton button = (MaterialButton) child;
                button.setIcon(button.isChecked()
                        ? AppCompatResources.getDrawable(this, R.drawable.ic_check)
                        : null);
            }
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
