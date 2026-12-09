package com.lokey0905.FitnessHooks;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.VectorDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.ActionMenuView;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.vectordrawable.graphics.drawable.VectorDrawableCompat;

import com.google.android.material.appbar.AppBarLayout;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.color.DynamicColors;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.slider.Slider;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowApplication;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowPackageManager;
import org.robolectric.shadows.ShadowSharedPreferences;
import org.robolectric.shadows.ShadowToast;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 33, shadows = ShadowAppUpdateViewModel.class)
@LooperMode(LooperMode.Mode.PAUSED)
public final class HookSettingsActivityTest {
    private ActivityController<HookSettingsActivity> controller;
    private SharedPreferences preferences;

    @Before
    public void resetSettingsToRecording() {
        CommitFailureShadow.failNext = false;
        ProbeShadow.supported = false;
        ProbeShadow.osSupported = false;
        ProbeShadow.supportFailure = null;
        ProbeShadow.osFailure = null;
        AvailableHealthConnectShadow.result = HealthConnectSteps.Availability.AVAILABLE;
        AvailableHealthConnectShadow.permissionResult = HealthConnectSteps.Result.READY;
        AvailableHealthConnectShadow.deferPermission = false;
        AvailableHealthConnectShadow.pendingPermission = null;
        AvailableHealthConnectShadow.pendingSync = null;
        AvailableHealthConnectShadow.permissionChecks = 0;
        AvailableHealthConnectShadow.syncCalls = 0;
        DynamicColorsShadow.calls = 0;
        WalkSession.get().reset();
        preferences = RuntimeEnvironment.getApplication()
                .getSharedPreferences(HookConfig.PREFS_NAME, Context.MODE_PRIVATE);
        assertTrue(preferences.edit().clear()
                .putString(HookConfig.KEY_STEP_MODE, HookConfig.MODE_RECORDING).commit());
        CommitFailureShadow.failNext = false;
        CommitFailureShadow.calls = 0;
    }

    @After
    public void destroyActivity() {
        if (controller != null) {
            controller.pause().stop().destroy();
            controller = null;
        }
    }

    @Test
    @Config(sdk = {28, 33, 34})
    public void freshSettingsDefaultToLeftHealthConnectWithoutRecordingOverride() {
        assertTrue(preferences.edit().remove(HookConfig.KEY_STEP_MODE)
                .putBoolean(HookConfig.KEY_STEP_HOOK_ENABLED, true).commit());
        assertFalse(ConfigTransport.readModuleSettings(RuntimeEnvironment.getApplication()).stepHookEnabled);

        HookSettingsActivity activity = start(null);
        MaterialButtonToggleGroup mode = activity.findViewById(R.id.step_mode_group);

        assertEquals(R.id.mode_health, mode.getChildAt(0).getId());
        assertEquals(R.id.mode_recording, mode.getChildAt(1).getId());
        assertEquals(R.id.mode_health, mode.getCheckedButtonId());
        assertFalse(ConfigTransport.readModuleSettings(activity).stepHookEnabled);
    }

    @Test
    public void savedRecordingChoiceSurvivesNewDefaultAndRecreation() {
        HookSettingsActivity activity = start(null);
        assertEquals(R.id.mode_recording,
                ((MaterialButtonToggleGroup) activity.findViewById(R.id.step_mode_group)).getCheckedButtonId());
        destroyActivity();
        activity = start(null);
        assertEquals(R.id.mode_recording,
                ((MaterialButtonToggleGroup) activity.findViewById(R.id.step_mode_group)).getCheckedButtonId());
    }

    @Test
    public void recordingOverridePersistsImmediatelyAndPublishesOnlyTheSavedStepCount() {
        assertTrue(preferences.edit().putInt(HookConfig.KEY_STEP_COUNT, 100).commit());
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        TextInputEditText input = activity.findViewById(R.id.step_count_input);
        input.setText("900000");
        Bundle staleState = new Bundle();
        controller.saveInstanceState(staleState);

        MaterialSwitch toggle = activity.findViewById(R.id.step_hook_switch);
        int broadcastsBefore = targetBroadcasts().size();
        toggle.performClick();
        assertTrue(preferences.getBoolean(HookConfig.KEY_STEP_HOOK_ENABLED, false));
        assertEquals(100, preferences.getInt(HookConfig.KEY_STEP_COUNT, -1));
        assertEquals("900000", input.getText().toString());
        assertEquals(broadcastsBefore + 1, targetBroadcasts().size());
        Intent enabled = targetBroadcasts().get(targetBroadcasts().size() - 1);
        assertTrue(enabled.getBooleanExtra(HookConfig.KEY_STEP_HOOK_ENABLED, false));
        assertEquals(100, enabled.getIntExtra(HookConfig.KEY_STEP_COUNT, -1));
        assertFalse(ShadowDialog.getLatestDialog().isShowing());
        destroyActivity();

        activity = start(staleState);
        toggle = activity.findViewById(R.id.step_hook_switch);
        assertTrue(toggle.isChecked());
        assertTrue(preferences.getBoolean(HookConfig.KEY_STEP_HOOK_ENABLED, false));
        ((TextInputEditText) activity.findViewById(R.id.step_count_input)).setText("invalid");
        toggle.performClick();
        assertFalse(preferences.getBoolean(HookConfig.KEY_STEP_HOOK_ENABLED, true));
        Intent disabled = targetBroadcasts().get(targetBroadcasts().size() - 1);
        assertFalse(disabled.getBooleanExtra(HookConfig.KEY_STEP_HOOK_ENABLED, true));
        assertEquals(100, disabled.getIntExtra(HookConfig.KEY_STEP_COUNT, -1));
        destroyActivity();

        activity = start(null);
        assertFalse(((MaterialSwitch) activity.findViewById(R.id.step_hook_switch)).isChecked());
        assertEquals("100", ((TextInputEditText) activity.findViewById(R.id.step_count_input))
                .getText().toString());
    }

    @Test
    @Config(shadows = {ShadowAppUpdateViewModel.class, CommitFailureShadow.class})
    public void recordingOverrideRollsBackFailedCommitWithoutPublishingTheFailedChoice() {
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        assertFalse(preferences.contains(HookConfig.KEY_STEP_HOOK_ENABLED));
        MaterialSwitch toggle = activity.findViewById(R.id.step_hook_switch);
        int broadcastsBefore = targetBroadcasts().size();
        CommitFailureShadow.calls = 0;
        CommitFailureShadow.failNext = true;

        toggle.performClick();

        assertFalse(toggle.isChecked());
        assertFalse(preferences.contains(HookConfig.KEY_STEP_HOOK_ENABLED));
        assertEquals(2, CommitFailureShadow.calls); // Failed in-memory update, then rollback.
        assertEquals(broadcastsBefore, targetBroadcasts().size());
        assertEquals(activity.getString(R.string.save_failed), ShadowToast.getTextOfLatestToast());
        assertFalse(activity.findViewById(R.id.step_count_input).isEnabled());
    }

    @Test
    @Config(shadows = {ShadowAppUpdateViewModel.class, CommitFailureShadow.class})
    public void loadingAndRestoringOverrideChoiceDoesNotWritePreferences() {
        assertTrue(preferences.edit().putBoolean(HookConfig.KEY_STEP_HOOK_ENABLED, true).commit());
        CommitFailureShadow.calls = 0;
        HookSettingsActivity activity = start(null);
        assertTrue(((MaterialSwitch) activity.findViewById(R.id.step_hook_switch)).isChecked());
        assertEquals(0, CommitFailureShadow.calls);
        Bundle staleState = new Bundle();
        controller.saveInstanceState(staleState);
        assertTrue(preferences.edit().putBoolean(HookConfig.KEY_STEP_HOOK_ENABLED, false).commit());
        destroyActivity();
        CommitFailureShadow.calls = 0;

        activity = start(staleState);

        assertFalse(((MaterialSwitch) activity.findViewById(R.id.step_hook_switch)).isChecked());
        assertFalse(preferences.getBoolean(HookConfig.KEY_STEP_HOOK_ENABLED, true));
        assertEquals(0, CommitFailureShadow.calls);
    }

    @Implements(className = "android.app.SharedPreferencesImpl$EditorImpl", isInAndroidSdk = false)
    public static final class CommitFailureShadow
            extends ShadowSharedPreferences.ShadowSharedPreferencesEditorImpl {
        static boolean failNext;
        static int calls;

        @Override
        @Implementation
        protected boolean commit() {
            calls++;
            boolean committed = super.commit();
            if (!failNext) return committed;
            failNext = false;
            // Android can update memory before discovering that a disk write failed.
            return false;
        }
    }

    @Test
    public void sdkSwitchChoicesPersistImmediatelyAcrossActivityRecreation() {
        installHealthProvider(true);
        HookSettingsActivity activity = start(null);
        MaterialSwitch sdkSwitch = activity.findViewById(R.id.sdk_hook_switch);
        assertTrue(sdkSwitch.isEnabled());
        assertTrue(sdkSwitch.isChecked());
        assertFalse(preferences.contains(HookConfig.KEY_SDK_HOOK_ENABLED));

        // SDK settings save independently from the step form and its Save button.
        ((TextInputEditText) activity.findViewById(R.id.step_count_input)).setText("invalid");
        sdkSwitch.performClick();
        assertFalse(preferences.getBoolean(HookConfig.KEY_SDK_HOOK_ENABLED, true));
        assertFalse(ConfigTransport.readModuleSettings(activity).sdkHookEnabled);
        destroyActivity();

        activity = start(null);
        sdkSwitch = activity.findViewById(R.id.sdk_hook_switch);
        assertFalse(sdkSwitch.isChecked());
        sdkSwitch.performClick();
        assertTrue(preferences.getBoolean(HookConfig.KEY_SDK_HOOK_ENABLED, false));
        assertTrue(ConfigTransport.readModuleSettings(activity).sdkHookEnabled);
        destroyActivity();

        activity = start(null);
        assertTrue(((MaterialSwitch) activity.findViewById(R.id.sdk_hook_switch)).isChecked());
    }

    @Test
    public void unavailableProviderTemporarilyDisablesSdkWithoutErasingSavedChoice() {
        installHealthProvider(true);
        assertTrue(preferences.edit().putBoolean(HookConfig.KEY_SDK_HOOK_ENABLED, true).commit());
        HookSettingsActivity activity = start(null);
        MaterialSwitch sdkSwitch = activity.findViewById(R.id.sdk_hook_switch);

        installHealthProvider(false);
        controller.pause().resume();
        assertFalse(sdkSwitch.isEnabled());
        assertFalse(sdkSwitch.isChecked());
        assertTrue(preferences.getBoolean(HookConfig.KEY_SDK_HOOK_ENABLED, false));
        assertFalse(ConfigTransport.readModuleSettings(activity).sdkHookEnabled);

        ((TextInputEditText) activity.findViewById(R.id.step_count_input)).setText("2222");
        activity.findViewById(R.id.save_button).performClick();
        assertEquals(2222, preferences.getInt(HookConfig.KEY_STEP_COUNT, -1));
        assertTrue(preferences.getBoolean(HookConfig.KEY_SDK_HOOK_ENABLED, false));
        destroyActivity();
        activity = start(null);
        assertFalse(((MaterialSwitch) activity.findViewById(R.id.sdk_hook_switch)).isChecked());

        installHealthProvider(true);
        controller.pause().resume();
        sdkSwitch = activity.findViewById(R.id.sdk_hook_switch);
        assertTrue(sdkSwitch.isEnabled());
        assertTrue(sdkSwitch.isChecked());
        assertTrue(ConfigTransport.readModuleSettings(activity).sdkHookEnabled);
    }

    @Test
    public void newlyAvailableProviderRestoresDefaultWithoutWritingAnExplicitChoice() {
        HookSettingsActivity activity = start(null);
        assertFalse(((MaterialSwitch) activity.findViewById(R.id.sdk_hook_switch)).isChecked());
        assertFalse(preferences.contains(HookConfig.KEY_SDK_HOOK_ENABLED));
        activity.findViewById(R.id.save_button).performClick();
        assertFalse(preferences.contains(HookConfig.KEY_SDK_HOOK_ENABLED));

        installHealthProvider(true);
        controller.pause().resume();
        assertTrue(((MaterialSwitch) activity.findViewById(R.id.sdk_hook_switch)).isChecked());
        assertFalse(preferences.contains(HookConfig.KEY_SDK_HOOK_ENABLED));
    }

    @Test
    public void savedOffChoiceSurvivesStaleViewRestorationAndProviderRecovery() {
        installHealthProvider(true);
        HookSettingsActivity activity = start(null);
        Bundle staleState = new Bundle();
        controller.saveInstanceState(staleState);
        ((MaterialSwitch) activity.findViewById(R.id.sdk_hook_switch)).performClick();
        assertFalse(preferences.getBoolean(HookConfig.KEY_SDK_HOOK_ENABLED, true));
        destroyActivity();

        activity = start(staleState);
        assertFalse(((MaterialSwitch) activity.findViewById(R.id.sdk_hook_switch)).isChecked());
        assertFalse(preferences.getBoolean(HookConfig.KEY_SDK_HOOK_ENABLED, true));
        installHealthProvider(false);
        controller.pause().resume();
        installHealthProvider(true);
        controller.pause().resume();
        MaterialSwitch sdkSwitch = activity.findViewById(R.id.sdk_hook_switch);
        assertTrue(sdkSwitch.isEnabled());
        assertFalse(sdkSwitch.isChecked());
        assertFalse(preferences.getBoolean(HookConfig.KEY_SDK_HOOK_ENABLED, true));
    }

    @Test
    @Config(sdk = 34)
    public void android14KeepsCompatibilityDisabledWithoutErasingSavedIntent() {
        assertTrue(preferences.edit().putBoolean(HookConfig.KEY_SDK_HOOK_ENABLED, true).commit());
        HookSettingsActivity activity = start(null);
        MaterialSwitch sdkSwitch = activity.findViewById(R.id.sdk_hook_switch);
        assertFalse(sdkSwitch.isEnabled());
        assertFalse(sdkSwitch.isChecked());
        activity.findViewById(R.id.save_button).performClick();
        assertTrue(preferences.getBoolean(HookConfig.KEY_SDK_HOOK_ENABLED, false));
        assertFalse(ConfigTransport.readModuleSettings(activity).sdkHookEnabled);
    }

    @Test
    @Config(sdk = {28, 33}, qualifiers = "w320dp-h480dp")
    public void versionCardExplainsOlderAndroidWithoutReportingExtensionZero() {
        HookSettingsActivity activity = start(null);
        ViewGroup home = activity.findViewById(R.id.home_content);

        // Home lists the device first and then both checks, already open; steps carry none of it.
        assertEquals(R.id.device_info_card, home.getChildAt(0).getId());
        assertEquals(R.id.compatibility_check_card, home.getChildAt(1).getId());
        assertEquals(R.id.app_check_card, home.getChildAt(2).getId());
        assertTrue(activity.findViewById(R.id.hc_os_supports_result).isShown());
        assertTrue(activity.findViewById(R.id.app_pikmin_row).isShown());
        assertNull(((ViewGroup) activity.findViewById(R.id.steps_content))
                .findViewById(R.id.device_info_card));
        assertEquals(activity.getString(R.string.device_info_extension_not_applicable, 34),
                ((TextView) activity.findViewById(R.id.device_info_extension)).getText().toString());
        assertEquals(activity.getString(R.string.hc_probe_failed),
                ((TextView) activity.findViewById(R.id.hc_is_supported_result)).getText().toString());
        assertStatusIcon(activity, R.id.hc_os_supports_icon, androidx.appcompat.R.attr.colorError);
    }

    @Test
    @Config(sdk = 34, qualifiers = "w320dp-h480dp-night", shadows = {
            ShadowAppUpdateViewModel.class, PikminVersionInfoTest.ExtensionShadow.class})
    public void versionCardRefreshesFrom12To16OnResumeWithoutChangingStepDraft() {
        PikminVersionInfoTest.ExtensionShadow.version = 12;
        PikminVersionInfoTest.ExtensionShadow.failure = null;
        HookSettingsActivity activity = start(null);
        TextView extension = activity.findViewById(R.id.device_info_extension);
        TextInputEditText input = activity.findViewById(R.id.step_count_input);
        input.setText("1234");

        assertEquals(activity.getString(R.string.device_info_extension_format, 12, 13),
                extension.getText().toString());

        PikminVersionInfoTest.ExtensionShadow.version = 16;
        controller.pause().resume();

        assertEquals(activity.getString(R.string.device_info_extension_format, 16, 13),
                extension.getText().toString());
        assertEquals("1234", input.getText().toString());

        PikminVersionInfoTest.ExtensionShadow.failure = new IllegalStateException("Unavailable");
        controller.pause().resume();
        assertEquals(activity.getString(R.string.device_info_extension_unknown),
                extension.getText().toString());
    }

    @Test
    @Config(sdk = 33, qualifiers = "w320dp-h480dp-night", shadows = {
            ShadowAppUpdateViewModel.class, ProbeShadow.class})
    public void compatibilityResultsRefreshIndependentlyOnResumeAndAfterSave() {
        // This shadow verifies UI rendering and refreshes, not actual LSPosed interception.
        ProbeShadow.osSupported = true;
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        assertStatusIcon(activity, R.id.hc_is_supported_icon, androidx.appcompat.R.attr.colorError);
        assertEquals(activity.getString(R.string.hc_probe_passed),
                ((TextView) activity.findViewById(R.id.hc_os_supports_result)).getText().toString());

        ProbeShadow.supportFailure = new IllegalStateException("HC initialization failed");
        ProbeShadow.osFailure = new NoSuchMethodError("HC API unavailable");
        controller.pause().resume();
        assertEquals(activity.getString(R.string.hc_probe_unknown),
                ((TextView) activity.findViewById(R.id.hc_is_supported_result)).getText().toString());
        assertStatusIcon(activity, R.id.hc_os_supports_icon,
                com.google.android.material.R.attr.colorTertiary);

        ProbeShadow.supportFailure = null;
        ProbeShadow.osFailure = null;
        ProbeShadow.supported = true;
        ProbeShadow.osSupported = false;
        activity.findViewById(R.id.save_button).performClick();
        assertStatusIcon(activity, R.id.hc_is_supported_icon, androidx.appcompat.R.attr.colorPrimary);
        assertEquals(activity.getString(R.string.hc_probe_failed),
                ((TextView) activity.findViewById(R.id.hc_os_supports_result)).getText().toString());
    }

    @Implements(PikminHealthConnectProbe.class)
    public static final class ProbeShadow {
        static boolean supported;
        static boolean osSupported;
        static RuntimeException supportFailure;
        static LinkageError osFailure;

        @Implementation
        protected boolean isSupported() {
            if (supportFailure != null) {
                throw supportFailure;
            }
            return supported;
        }

        @Implementation
        protected boolean osSupportsHealthConnect() {
            if (osFailure != null) {
                throw osFailure;
            }
            return osSupported;
        }
    }

    @Test
    @Config(sdk = {28, 33, 34})
    public void startupShowsCurrentVersionAndSixAdjustmentAmounts() {
        HookSettingsActivity activity = start(null);

        MaterialToolbar toolbar = activity.findViewById(R.id.toolbar);
        assertEquals("Fitness Hooks " + BuildConfig.VERSION_NAME, toolbar.getTitle().toString());
        assertEquals("Made by lokey0905", String.valueOf(toolbar.getSubtitle()));
        assertTrue(toolbar.getMenu().findItem(R.id.action_settings).isVisible());
        Drawable settingsIcon = toolbar.getMenu().findItem(R.id.action_settings).getIcon();
        assertTrue(settingsIcon instanceof VectorDrawable || settingsIcon instanceof VectorDrawableCompat);
        assertTrue(toolbar.getMenu().findItem(R.id.action_about).isVisible());
        assertEquals(3, toolbar.getMenu().size());
        BottomNavigationView navigation = activity.findViewById(R.id.bottom_nav);
        assertEquals(3, navigation.getMenu().size());
        assertEquals(R.id.nav_home, navigation.getMenu().getItem(0).getItemId());
        assertEquals(R.id.nav_steps, navigation.getMenu().getItem(1).getItemId());
        assertEquals(R.id.nav_walk, navigation.getMenu().getItem(2).getItemId());
        for (int index = 0; index < navigation.getMenu().size(); index++) {
            Drawable icon = navigation.getMenu().getItem(index).getIcon();
            assertTrue(icon instanceof VectorDrawable || icon instanceof VectorDrawableCompat);
        }
        assertEquals(R.id.nav_home, navigation.getSelectedItemId());
        assertPageShown(activity, R.id.home_scroll);
        Drawable aboutIcon = toolbar.getMenu().findItem(R.id.action_about).getIcon();
        assertNotNull(aboutIcon);
        assertTrue(aboutIcon instanceof VectorDrawable || aboutIcon instanceof VectorDrawableCompat);
        int iconSize = Math.round(24 * activity.getResources().getDisplayMetrics().density);
        assertEquals(iconSize, aboutIcon.getIntrinsicWidth());
        assertEquals(iconSize, aboutIcon.getIntrinsicHeight());
        int[] expected = {1, 10, 100, 500, 1000, 5000};
        for (int id : new int[] {R.id.increment_buttons, R.id.decrement_buttons}) {
            GridLayout grid = activity.findViewById(id);
            assertEquals(3, grid.getColumnCount());
            assertEquals(2, grid.getRowCount());
            assertEquals(expected.length, grid.getChildCount());
            for (int index = 0; index < expected.length; index++) {
                assertEquals((id == R.id.increment_buttons ? "+" : "−") + expected[index],
                        ((MaterialButton) grid.getChildAt(index)).getText().toString());
            }
        }
    }

    @Test
    public void recordingAdjustmentsShowDisabledColorsAndRecoverWhenOverrideChanges() {
        assertRecordingAdjustmentStates();
    }

    @Test
    @Config(sdk = 28, qualifiers = "night")
    public void recordingAdjustmentsKeepDisabledColorsDistinctInTheDarkTheme() {
        assertRecordingAdjustmentStates();
    }

    @Test
    @Config(shadows = {ShadowAppUpdateViewModel.class, AvailableHealthConnectShadow.class})
    public void healthAdjustmentsReflectUnavailableAndBusyStatesAndRecoverAfterSync() {
        assertTrue(preferences.edit()
                .putString(HookConfig.KEY_STEP_MODE, HookConfig.MODE_HEALTH_CONNECT)
                .putBoolean(HookConfig.KEY_DISABLE_DYNAMIC_COLORS, true)
                .putInt(HookConfig.KEY_HEALTH_STEP_COUNT, 400)
                .putLong(HookConfig.KEY_HEALTH_STEP_HOUR, HealthConnectSteps.currentHourStartSeconds())
                .commit());
        AvailableHealthConnectShadow.result = HealthConnectSteps.Availability.UNAVAILABLE;
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        assertAdjustmentState(activity, false);

        AvailableHealthConnectShadow.result = HealthConnectSteps.Availability.AVAILABLE;
        controller.pause().resume();
        assertAdjustmentState(activity, true);
        ((GridLayout) activity.findViewById(R.id.increment_buttons)).getChildAt(0).performClick();
        assertEquals("401", ((TextInputEditText) activity.findViewById(R.id.step_count_input))
                .getText().toString());

        activity.findViewById(R.id.save_button).performClick();
        assertNotNull(AvailableHealthConnectShadow.pendingSync);
        assertAdjustmentState(activity, false);
        AvailableHealthConnectShadow.pendingSync.onResult(HealthConnectSteps.Result.SYNCED);
        assertAdjustmentState(activity, true);
        ((GridLayout) activity.findViewById(R.id.decrement_buttons)).getChildAt(0).performClick();
        assertEquals("400", ((TextInputEditText) activity.findViewById(R.id.step_count_input))
                .getText().toString());
    }

    @Test
    @Config(sdk = {28, 33, 34}, qualifiers = "w320dp-h480dp")
    public void aboutActionShowsAppVersionAndAuthorAndCanClose() {
        HookSettingsActivity activity = start(null);
        MaterialToolbar toolbar = activity.findViewById(R.id.toolbar);

        assertTrue(toolbar.getMenu().performIdentifierAction(R.id.action_about, 0));
        AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        assertNotNull(dialog);
        assertTrue(dialog.isShowing());
        assertEquals("Fitness Hooks",
                ((TextView) dialog.findViewById(R.id.about_app_name)).getText().toString());
        assertEquals("版本 " + BuildConfig.VERSION_NAME + "（" + BuildConfig.VERSION_CODE + "）",
                ((TextView) dialog.findViewById(R.id.about_version)).getText().toString());
        assertEquals("GitHub", dialog.getButton(AlertDialog.BUTTON_NEUTRAL).getText().toString());
        assertEquals(activity.getString(R.string.about_maker),
                ((TextView) dialog.findViewById(R.id.about_maker)).getText().toString());
        assertEquals(activity.getString(R.string.about_disclaimer),
                ((TextView) dialog.findViewById(R.id.about_disclaimer)).getText().toString());

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertFalse(dialog.isShowing());
    }

    @Test
    public void aboutGitHubButtonOpensReleasesPage() {
        HookSettingsActivity activity = start(null);
        MaterialToolbar toolbar = activity.findViewById(R.id.toolbar);
        ShadowActivity shadow = Shadow.extract(activity);

        assertTrue(toolbar.getMenu().performIdentifierAction(R.id.action_about, 0));
        AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        assertNull(shadow.getNextStartedActivity());

        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
        ShadowLooper.idleMainLooper();

        Intent intent = shadow.getNextStartedActivity();
        assertNotNull(intent);
        assertEquals(Intent.ACTION_VIEW, intent.getAction());
        assertEquals(GitHubReleaseClient.RELEASES_URL, intent.getDataString());
        assertFalse(dialog.isShowing());
    }

    @Test
    @Config(sdk = 34)
    public void openHealthConnectChooserMarksSystemProviderInUseAndOpensApp() {
        installHealthConnectApp();
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        ShadowActivity shadow = Shadow.extract(activity);

        AlertDialog dialog = openHealthConnectChooser(activity);
        ListView list = dialog.getListView();
        assertEquals(2, list.getAdapter().getCount());
        View app = list.getAdapter().getView(0, null, list);
        View system = list.getAdapter().getView(1, null, list);
        assertHealthConnectOption(activity, app, R.string.open_hc_app, R.string.open_hc_app_summary, false);
        assertHealthConnectOption(activity, system, R.string.open_hc_system,
                R.string.open_hc_system_summary, true);
        assertNull(shadow.getNextStartedActivity());

        list.performItemClick(app, 0, list.getAdapter().getItemId(0));
        ShadowLooper.idleMainLooper();

        Intent intent = shadow.getNextStartedActivity();
        assertNotNull(intent);
        assertEquals(StandaloneHealthConnect.SETTINGS_ACTION, intent.getAction());
        assertEquals(StandaloneHealthConnect.PROVIDER_PACKAGE, intent.getPackage());
        assertFalse(dialog.isShowing());
    }

    @Test
    @Config(sdk = 36)
    public void openHealthConnectChooserMarksSelectedAppInUseAndOpensSystem() {
        assertTrue(preferences.edit()
                .putBoolean(HookConfig.KEY_EXPERIMENTAL_FEATURES_ENABLED, true)
                .putBoolean(HookConfig.KEY_STANDALONE_HC_ENABLED, true)
                .commit());
        installHealthConnectApp();
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        ShadowActivity shadow = Shadow.extract(activity);

        AlertDialog dialog = openHealthConnectChooser(activity);
        ListView list = dialog.getListView();
        View app = list.getAdapter().getView(0, null, list);
        View system = list.getAdapter().getView(1, null, list);
        assertHealthConnectOption(activity, app, R.string.open_hc_app, R.string.open_hc_app_summary, true);
        assertHealthConnectOption(activity, system, R.string.open_hc_system,
                R.string.open_hc_system_summary, false);

        list.performItemClick(system, 1, list.getAdapter().getItemId(1));
        ShadowLooper.idleMainLooper();

        Intent intent = shadow.getNextStartedActivity();
        assertNotNull(intent);
        assertEquals("android.health.connect.action.HEALTH_HOME_SETTINGS", intent.getAction());
        assertNull(intent.getPackage());
        assertFalse(dialog.isShowing());
    }

    @Test
    @Config(sdk = 33)
    public void openHealthConnectOnAndroid13OpensInstalledAppWithoutChooser() {
        installHealthConnectApp();
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        android.app.Dialog before = ShadowDialog.getLatestDialog();

        assertTrue(((MaterialToolbar) activity.findViewById(R.id.toolbar)).getMenu()
                .performIdentifierAction(R.id.action_open_hc, 0));
        ShadowLooper.idleMainLooper();

        assertSame(before, ShadowDialog.getLatestDialog());
        Intent intent = ((ShadowActivity) Shadow.extract(activity)).getNextStartedActivity();
        assertNotNull(intent);
        assertEquals(StandaloneHealthConnect.SETTINGS_ACTION, intent.getAction());
        assertEquals(StandaloneHealthConnect.PROVIDER_PACKAGE, intent.getPackage());
    }

    @Test
    @Config(sdk = 34)
    public void openHealthConnectWithoutAppOpensSystemSettingsWithoutChooser() {
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        android.app.Dialog before = ShadowDialog.getLatestDialog();

        assertTrue(((MaterialToolbar) activity.findViewById(R.id.toolbar)).getMenu()
                .performIdentifierAction(R.id.action_open_hc, 0));
        ShadowLooper.idleMainLooper();

        assertSame(before, ShadowDialog.getLatestDialog());
        Intent intent = ((ShadowActivity) Shadow.extract(activity)).getNextStartedActivity();
        assertNotNull(intent);
        assertEquals("android.health.connect.action.HEALTH_HOME_SETTINGS", intent.getAction());
    }

    @Test
    public void missingAndroid13ProviderBlocksSyncWithoutChangingStoredHealthTotal() {
        long hour = HealthConnectSteps.currentHourStartSeconds();
        assertTrue(preferences.edit()
                .putString(HookConfig.KEY_STEP_MODE, HookConfig.MODE_HEALTH_CONNECT)
                .putInt(HookConfig.KEY_HEALTH_STEP_COUNT, 600)
                .putLong(HookConfig.KEY_HEALTH_STEP_HOUR, hour)
                .commit());
        HookSettingsActivity activity = start(null);

        assertEquals(HealthConnectSteps.Availability.INSTALL_REQUIRED,
                HealthConnectSteps.availability(activity));
        assertTrue(activity.findViewById(R.id.save_button).isEnabled());
        assertFalse(activity.findViewById(R.id.step_count_input).isEnabled());
        assertFalse(activity.findViewById(R.id.sdk_hook_switch).isEnabled());
        assertEquals(activity.getString(R.string.health_download),
                ((TextView) activity.findViewById(R.id.save_button)).getText().toString());
        assertEquals(600, preferences.getInt(HookConfig.KEY_HEALTH_STEP_COUNT, -1));
        assertEquals(hour, preferences.getLong(HookConfig.KEY_HEALTH_STEP_HOUR, -1));
        assertNull(((ShadowActivity) Shadow.extract(activity)).getNextStartedActivity());
    }

    @Test
    @Config(sdk = {28, 33, 34}, qualifiers = "w320dp-h480dp")
    public void compatibilityCardsFollowModeSelectorAndOnlyAppearForHealthConnect() {
        HookSettingsActivity activity = start(null);
        showStepsPage(activity);
        View common = activity.findViewById(R.id.common_controls);
        ViewGroup health = activity.findViewById(R.id.health_controls);
        View recording = activity.findViewById(R.id.recording_controls);
        MaterialButtonToggleGroup mode = activity.findViewById(R.id.step_mode_group);
        ViewGroup content = (ViewGroup) common.getParent();

        assertSame(activity.findViewById(R.id.steps_content), content);
        assertEquals(content, mode.getParent());
        assertTrue(content.indexOfChild(common) < content.indexOfChild(mode));
        // Each mode's switches sit directly under the selector with the same spacing.
        assertEquals(content.indexOfChild(mode) + 1, content.indexOfChild(health));
        assertEquals(content.indexOfChild(health) + 1, content.indexOfChild(recording));
        ViewGroup.MarginLayoutParams healthMargins = (ViewGroup.MarginLayoutParams) health.getLayoutParams();
        ViewGroup.MarginLayoutParams recordingMargins =
                (ViewGroup.MarginLayoutParams) recording.getLayoutParams();
        assertEquals(recordingMargins.topMargin, healthMargins.topMargin);
        assertEquals(recordingMargins.bottomMargin, healthMargins.bottomMargin);
        assertEquals(R.id.sdk_hook_card, health.getChildAt(0).getId());
        assertTrue(recording.isShown());
        assertNull(((ViewGroup) common).findViewById(R.id.sdk_hook_card));
        assertFalse(activity.findViewById(R.id.sdk_hook_card).isShown());
        assertEquals(View.GONE, activity.findViewById(R.id.standalone_hc_card).getVisibility());

        mode.check(R.id.mode_health);

        assertTrue(activity.findViewById(R.id.sdk_hook_card).isShown());
        assertFalse(activity.findViewById(R.id.standalone_hc_card).isShown());
        assertFalse(recording.isShown());
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            assertFalse(activity.findViewById(R.id.sdk_hook_switch).isEnabled());
        }

        mode.check(R.id.mode_recording);
        assertFalse(activity.findViewById(R.id.sdk_hook_card).isShown());
    }

    @Test
    @Config(sdk = {28, 33}, qualifiers = "w320dp-h480dp")
    public void settingsDefaultToDynamicColorsWithoutEnablingExperimentalProvider() {
        installHealthProvider(true);
        assertTrue(preferences.edit().putString(HookConfig.KEY_STEP_MODE,
                HookConfig.MODE_HEALTH_CONNECT).commit());
        HookSettingsActivity activity = start(null);
        showStepsPage(activity);
        AlertDialog dialog = openAppSettings(activity);
        MaterialSwitch experimental = dialog.findViewById(R.id.experimental_features_switch);
        MaterialSwitch colors = dialog.findViewById(R.id.use_dynamic_colors_switch);
        assertFalse(experimental.isChecked());
        assertTrue(colors.isChecked());
        assertFalse(((MaterialSwitch) dialog.findViewById(R.id.walk_advanced_input_switch)).isChecked());

        experimental.performClick();
        assertTrue(preferences.getBoolean(HookConfig.KEY_EXPERIMENTAL_FEATURES_ENABLED, false));
        assertTrue(activity.findViewById(R.id.standalone_hc_card).isShown());
        assertFalse(activity.findViewById(R.id.standalone_hc_switch).isEnabled());
        assertFalse(((MaterialSwitch) activity.findViewById(R.id.standalone_hc_switch)).isChecked());
        assertEquals(activity.getString(R.string.standalone_hc_older_android),
                ((TextView) activity.findViewById(R.id.standalone_hc_summary)).getText().toString());
        assertTrue(activity.findViewById(R.id.sdk_hook_switch).isEnabled());
        dialog.dismiss();
        destroyActivity();

        activity = start(null);
        showStepsPage(activity);
        dialog = openAppSettings(activity);
        assertTrue(((MaterialSwitch) dialog.findViewById(R.id.experimental_features_switch)).isChecked());
        assertTrue(activity.findViewById(R.id.standalone_hc_card).isShown());
    }

    @Test
    @Config(sdk = 34, shadows = {ShadowAppUpdateViewModel.class, AvailableHealthConnectShadow.class})
    public void experimentalMasterAndStandaloneProviderChoicePersistWithoutErasingSavedIntent() {
        assertTrue(preferences.edit().putString(HookConfig.KEY_STEP_MODE,
                HookConfig.MODE_HEALTH_CONNECT)
                .putBoolean("u_extension_hook_enabled", true).commit());
        HookSettingsActivity activity = start(null);
        assertEquals(View.GONE, activity.findViewById(R.id.standalone_hc_card).getVisibility());
        AlertDialog dialog = openAppSettings(activity);
        ((MaterialSwitch) dialog.findViewById(R.id.experimental_features_switch)).performClick();
        assertTrue(preferences.getBoolean(HookConfig.KEY_EXPERIMENTAL_FEATURES_ENABLED, false));
        dialog.dismiss();

        MaterialSwitch provider = activity.findViewById(R.id.standalone_hc_switch);
        assertTrue(provider.isEnabled());
        // A previous U Extension choice must not opt into a different provider.
        assertFalse(provider.isChecked());
        assertFalse(activity.findViewById(R.id.sdk_hook_switch).isEnabled());
        // Compatibility choices do not require a valid step draft or pressing Sync.
        ((TextInputEditText) activity.findViewById(R.id.step_count_input)).setText("invalid");
        provider.performClick();
        assertTrue(preferences.getBoolean(HookConfig.KEY_STANDALONE_HC_ENABLED, false));
        assertTrue(ConfigTransport.readModuleSettings(activity).standaloneHcEnabled);
        Bundle staleState = new Bundle();
        controller.saveInstanceState(staleState);
        provider.performClick();
        assertFalse(preferences.getBoolean(HookConfig.KEY_STANDALONE_HC_ENABLED, true));
        destroyActivity();

        activity = start(staleState);
        provider = activity.findViewById(R.id.standalone_hc_switch);
        assertFalse(provider.isChecked());
        provider.performClick();
        dialog = openAppSettings(activity);
        ((MaterialSwitch) dialog.findViewById(R.id.experimental_features_switch)).performClick();
        assertFalse(ConfigTransport.readModuleSettings(activity).standaloneHcEnabled);
        assertTrue(preferences.getBoolean(HookConfig.KEY_STANDALONE_HC_ENABLED, false));
        assertEquals(View.GONE, activity.findViewById(R.id.standalone_hc_card).getVisibility());
        dialog.dismiss();
        destroyActivity();

        activity = start(null);
        showStepsPage(activity);
        assertFalse(((MaterialSwitch) activity.findViewById(R.id.standalone_hc_switch)).isChecked());
        dialog = openAppSettings(activity);
        ((MaterialSwitch) dialog.findViewById(R.id.experimental_features_switch)).performClick();
        assertTrue(((MaterialSwitch) activity.findViewById(R.id.standalone_hc_switch)).isChecked());
        assertTrue(ConfigTransport.readModuleSettings(activity).standaloneHcEnabled);
        dialog.dismiss();
        ((MaterialButtonToggleGroup) activity.findViewById(R.id.step_mode_group)).check(R.id.mode_recording);
        assertFalse(activity.findViewById(R.id.standalone_hc_card).isShown());
    }

    @Test
    @Config(sdk = 34, shadows = {ShadowAppUpdateViewModel.class, AvailableHealthConnectShadow.class})
    public void android14StandaloneSelectionOffersApkDownloadAndUpdateWithoutLosingDrafts() {
        assertTrue(preferences.edit()
                .putBoolean(HookConfig.KEY_EXPERIMENTAL_FEATURES_ENABLED, true).commit());
        HookSettingsActivity activity = start(null);
        showStepsPage(activity);
        ((TextInputEditText) activity.findViewById(R.id.step_count_input)).setText("1234");
        MaterialButtonToggleGroup modes = activity.findViewById(R.id.step_mode_group);
        modes.check(R.id.mode_health);
        dismissStartupReminder();
        ((TextInputEditText) activity.findViewById(R.id.step_count_input)).setText("5678");
        MaterialSwitch provider = activity.findViewById(R.id.standalone_hc_switch);

        AvailableHealthConnectShadow.result = HealthConnectSteps.Availability.INSTALL_REQUIRED;
        provider.performClick();
        assertTrue(provider.isEnabled());
        assertTrue(provider.isChecked());
        assertTrue(ConfigTransport.readModuleSettings(activity).standaloneHcEnabled);
        assertTrue(activity.findViewById(R.id.save_button).isEnabled());
        assertEquals(activity.getString(R.string.standalone_hc_missing),
                ((TextView) activity.findViewById(R.id.health_status)).getText().toString());
        assertEquals("5678", ((TextInputEditText) activity.findViewById(R.id.step_count_input))
                .getText().toString());
        assertEquals(activity.getString(R.string.health_download),
                ((TextView) activity.findViewById(R.id.save_button)).getText().toString());
        assertTrue(activity.findViewById(R.id.save_button).isShown());
        activity.findViewById(R.id.save_button).performClick();
        Intent download = ((ShadowActivity) Shadow.extract(activity)).getNextStartedActivity();
        assertNotNull(download);
        assertEquals("market://details?id=com.google.android.apps.healthdata", download.getDataString());

        AvailableHealthConnectShadow.result = HealthConnectSteps.Availability.UPDATE_REQUIRED;
        controller.pause().resume();
        assertTrue(provider.isEnabled());
        assertTrue(provider.isChecked());
        assertEquals(activity.getString(R.string.health_update),
                ((TextView) activity.findViewById(R.id.save_button)).getText().toString());
        assertEquals(activity.getString(R.string.standalone_hc_update_required),
                ((TextView) activity.findViewById(R.id.health_status)).getText().toString());
        assertTrue(preferences.getBoolean(HookConfig.KEY_STANDALONE_HC_ENABLED, false));
        assertTrue(ConfigTransport.readModuleSettings(activity).standaloneHcEnabled);

        AvailableHealthConnectShadow.result = HealthConnectSteps.Availability.UNAVAILABLE;
        controller.pause().resume();
        assertTrue(provider.isChecked());
        assertEquals(activity.getString(R.string.standalone_hc_unavailable),
                ((TextView) activity.findViewById(R.id.health_status)).getText().toString());

        AvailableHealthConnectShadow.result = HealthConnectSteps.Availability.AVAILABLE;
        provider.performClick();
        assertFalse(provider.isChecked());
        assertEquals("5678", ((TextInputEditText) activity.findViewById(R.id.step_count_input))
                .getText().toString());
        modes.check(R.id.mode_recording);
        assertEquals("1234", ((TextInputEditText) activity.findViewById(R.id.step_count_input))
                .getText().toString());
        assertNull(AvailableHealthConnectShadow.pendingSync);
    }

    @Test
    @Config(sdk = 34, shadows = {ShadowAppUpdateViewModel.class, AvailableHealthConnectShadow.class})
    public void standaloneProviderRestartInstructionsRemainReadableUntilAcknowledged() {
        assertTrue(preferences.edit()
                .putString(HookConfig.KEY_STEP_MODE, HookConfig.MODE_HEALTH_CONNECT)
                .putBoolean(HookConfig.KEY_EXPERIMENTAL_FEATURES_ENABLED, true).commit());
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();

        ((MaterialSwitch) activity.findViewById(R.id.standalone_hc_switch)).performClick();

        AlertDialog reminder = (AlertDialog) ShadowDialog.getLatestDialog();
        assertTrue(reminder.isShowing());
        assertEquals(activity.getString(R.string.standalone_hc_restart),
                ((TextView) reminder.findViewById(android.R.id.message)).getText().toString());
        assertEquals(activity.getString(R.string.acknowledge),
                reminder.getButton(AlertDialog.BUTTON_POSITIVE).getText().toString());
        assertTrue(preferences.getBoolean(HookConfig.KEY_STANDALONE_HC_ENABLED, false));
        reminder.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertFalse(reminder.isShowing());
        assertTrue(preferences.getBoolean(HookConfig.KEY_STANDALONE_HC_ENABLED, false));
    }

    @Test
    @Config(sdk = 34, shadows = {ShadowAppUpdateViewModel.class, AvailableHealthConnectShadow.class})
    public void providerAndExperimentalMasterCannotChangeDuringSyncOrRestoration() {
        assertTrue(preferences.edit()
                .putString(HookConfig.KEY_STEP_MODE, HookConfig.MODE_HEALTH_CONNECT)
                .putBoolean(HookConfig.KEY_EXPERIMENTAL_FEATURES_ENABLED, true)
                .putBoolean(HookConfig.KEY_STANDALONE_HC_ENABLED, true).commit());
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        ((TextInputEditText) activity.findViewById(R.id.step_count_input)).setText("400");
        activity.findViewById(R.id.save_button).performClick();
        assertNotNull(AvailableHealthConnectShadow.pendingSync);
        assertProviderSwitchesLocked(activity);

        Bundle state = new Bundle();
        controller.saveInstanceState(state);
        assertTrue(state.getBoolean("sync_pending"));
        destroyActivity();
        AvailableHealthConnectShadow.deferPermission = true;
        activity = start(state);
        assertNotNull(AvailableHealthConnectShadow.pendingPermission);
        assertProviderSwitchesLocked(activity);

        AvailableHealthConnectShadow.deferPermission = false;
        AvailableHealthConnectShadow.pendingPermission.onResult(HealthConnectSteps.Result.READY);
        controller.pause().resume();
        assertTrue(activity.findViewById(R.id.standalone_hc_switch).isEnabled());
        AlertDialog dialog = openAppSettings(activity);
        assertTrue(dialog.findViewById(R.id.experimental_features_switch).isEnabled());
    }

    @Test
    @Config(shadows = {ShadowAppUpdateViewModel.class, AvailableHealthConnectShadow.class,
            DynamicColorsShadow.class})
    public void dynamicColorPreferenceRecreatesAfterDialogDismissAndPreservesBothDrafts() {
        HookSettingsActivity activity = start(null);
        assertEquals(1, DynamicColorsShadow.calls);
        ((TextInputEditText) activity.findViewById(R.id.step_count_input)).setText("1234");
        ((MaterialButtonToggleGroup) activity.findViewById(R.id.step_mode_group)).check(R.id.mode_health);
        ((TextInputEditText) activity.findViewById(R.id.step_count_input)).setText("5678");
        AlertDialog dialog = openAppSettings(activity);
        ((MaterialSwitch) dialog.findViewById(R.id.use_dynamic_colors_switch)).performClick();
        assertTrue(preferences.getBoolean(HookConfig.KEY_DISABLE_DYNAMIC_COLORS, false));
        assertSame(activity, controller.get());

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        HookSettingsActivity recreated = controller.get();
        assertNotSame(activity, recreated);
        assertEquals(1, DynamicColorsShadow.calls);
        assertEquals("5678", ((TextInputEditText) recreated.findViewById(R.id.step_count_input))
                .getText().toString());
        ((MaterialButtonToggleGroup) recreated.findViewById(R.id.step_mode_group)).check(R.id.mode_recording);
        assertEquals("1234", ((TextInputEditText) recreated.findViewById(R.id.step_count_input))
                .getText().toString());

        dialog = openAppSettings(recreated);
        MaterialSwitch colors = dialog.findViewById(R.id.use_dynamic_colors_switch);
        assertFalse(colors.isChecked());
        colors.performClick();
        dialog.dismiss();
        ShadowLooper.idleMainLooper();
        assertNotSame(recreated, controller.get());
        assertEquals(2, DynamicColorsShadow.calls);
        assertFalse(preferences.getBoolean(HookConfig.KEY_DISABLE_DYNAMIC_COLORS, true));
    }

    @Test
    public void bottomNavigationShowsOnePageAndKeepsItAcrossRecreation() {
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        BottomNavigationView navigation = activity.findViewById(R.id.bottom_nav);
        assertEquals(R.id.nav_home, navigation.getSelectedItemId());
        assertPageShown(activity, R.id.home_scroll);

        navigation.setSelectedItemId(R.id.nav_walk);
        assertEquals(R.id.nav_walk, navigation.getSelectedItemId());
        assertPageShown(activity, R.id.walk_scroll);

        Bundle state = new Bundle();
        controller.saveInstanceState(state);
        destroyActivity();
        activity = start(state);
        navigation = activity.findViewById(R.id.bottom_nav);
        assertEquals(R.id.nav_walk, navigation.getSelectedItemId());
        assertPageShown(activity, R.id.walk_scroll);

        navigation.setSelectedItemId(R.id.nav_steps);
        assertPageShown(activity, R.id.steps_scroll);
        destroyActivity();

        // A new launch opens Home again.
        activity = start(null);
        assertPageShown(activity, R.id.home_scroll);
    }

    @Test
    @Config(sdk = 36)
    public void topBarLiftFollowsTheNewlySelectedPage() {
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        BottomNavigationView navigation = activity.findViewById(R.id.bottom_nav);
        navigation.setSelectedItemId(R.id.nav_steps);
        View root = activity.findViewById(R.id.settings_root);
        float density = activity.getResources().getDisplayMetrics().density;
        int width = Math.round(360 * density);
        int height = Math.round(640 * density);
        root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, width, height);
        AppBarLayout appBar = activity.findViewById(R.id.app_bar);
        View steps = activity.findViewById(R.id.steps_scroll);
        assertFalse(appBar.isLifted());

        steps.scrollTo(0, Math.round(200 * density));
        assertTrue(steps.canScrollVertically(-1));
        assertTrue(appBar.isLifted());

        // The navigation bar reports the old item while its listener runs; the new page decides.
        navigation.setSelectedItemId(R.id.nav_walk);
        assertFalse(appBar.isLifted());
        navigation.setSelectedItemId(R.id.nav_steps);
        assertTrue(appBar.isLifted());
    }

    @Test
    public void walkPageEstimatesPaceAndTargetsAndCannotStartInRecordingMode() {
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        ((BottomNavigationView) activity.findViewById(R.id.bottom_nav)).setSelectedItemId(R.id.nav_walk);
        // The test default is Recording mode, where walking is unavailable.
        assertTrue(activity.findViewById(R.id.walk_hc_only_notice).isShown());
        for (int id : new int[]{R.id.walk_start, R.id.walk_pause, R.id.walk_stop}) {
            assertFalse(activity.findViewById(id).isEnabled());
        }
        // By default only the speed slider shows; the stride stays at its default.
        Slider speed = activity.findViewById(R.id.walk_speed_slider);
        assertTrue(speed.isShown());
        assertFalse(activity.findViewById(R.id.walk_stride_layout).isShown());
        assertFalse(activity.findViewById(R.id.walk_speed_layout).isShown());
        assertEquals(WalkPace.MIN_SPEED_KMH, speed.getValueFrom(), 0);
        assertEquals(WalkPace.MAX_SPEED_KMH, speed.getValueTo(), 0);
        assertEquals(WalkPace.SPEED_STEP_KMH, speed.getStepSize(), 0);
        assertEquals(WalkPace.DEFAULT_SPEED_KMH, speed.getValue(), 0);
        assertWalkText(activity, R.id.walk_speed_value, "4.5 km/h");
        assertWalkText(activity, R.id.walk_cadence, "約 107 步／分鐘");
        assertEquals(View.GONE, activity.findViewById(R.id.walk_target_section).getVisibility());
        assertWalkText(activity, R.id.walk_steps_value, "0 步");

        MaterialButtonToggleGroup walkMode = activity.findViewById(R.id.walk_mode_group);
        walkMode.check(R.id.walk_mode_target);
        assertNotNull(((MaterialButton) activity.findViewById(R.id.walk_mode_target)).getIcon());
        assertNull(((MaterialButton) activity.findViewById(R.id.walk_mode_continuous)).getIcon());
        assertTrue(activity.findViewById(R.id.walk_target_section).isShown());
        assertWalkText(activity, R.id.walk_target_estimate, "共 5,000 步，預計 47 分鐘");
        assertWalkText(activity, R.id.walk_steps_value, "0／5,000 步");
        assertWalkText(activity, R.id.walk_remaining, "剩餘 47 分鐘");

        ((MaterialButtonToggleGroup) activity.findViewById(R.id.walk_target_type_group))
                .check(R.id.walk_target_distance);
        TextInputLayout target = activity.findViewById(R.id.walk_target_layout);
        assertEquals("公里", String.valueOf(target.getSuffixText()));
        assertWalkText(activity, R.id.walk_target_input, "3");
        assertWalkText(activity, R.id.walk_target_estimate, "共 4,286 步，預計 41 分鐘");

        speed.setValue(6f);
        assertWalkText(activity, R.id.walk_speed_value, "6.0 km/h");
        assertWalkText(activity, R.id.walk_cadence, "約 143 步／分鐘");
        assertWalkText(activity, R.id.walk_target_estimate, "共 4,286 步，預計 30 分鐘");

        ((MaterialButtonToggleGroup) activity.findViewById(R.id.step_mode_group)).check(R.id.mode_health);
        assertEquals(View.GONE, activity.findViewById(R.id.walk_hc_only_notice).getVisibility());
        assertNull(AvailableHealthConnectShadow.pendingSync);
    }

    @Test
    @Config(sdk = 34, shadows = {ShadowAppUpdateViewModel.class, AvailableHealthConnectShadow.class})
    public void walkStartRunsTheWalkServiceWithThePaceAndTarget() {
        useHealthMode();
        ((ShadowApplication) Shadow.extract(RuntimeEnvironment.getApplication()))
                .grantPermissions(Manifest.permission.POST_NOTIFICATIONS);
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        showWalkPage(activity);
        ShadowActivity shadow = Shadow.extract(activity);
        MaterialButton start = activity.findViewById(R.id.walk_start);
        assertEquals(View.GONE, activity.findViewById(R.id.walk_hc_only_notice).getVisibility());
        assertEquals("開始", start.getText().toString());
        assertTrue(start.isEnabled());
        assertFalse(activity.findViewById(R.id.walk_pause).isEnabled());
        assertFalse(activity.findViewById(R.id.walk_stop).isEnabled());
        assertWalkText(activity, R.id.walk_status, "尚未開始");

        start.performClick();
        Intent walk = shadow.getNextStartedService();
        assertNotNull(walk);
        assertEquals(WalkService.ACTION_START, walk.getAction());
        assertEquals(107, walk.getIntExtra(WalkService.EXTRA_STEPS_PER_MINUTE, 0));
        assertEquals(0, walk.getLongExtra(WalkService.EXTRA_TARGET_STEPS, -1));

        ((MaterialButtonToggleGroup) activity.findViewById(R.id.walk_mode_group)).check(R.id.walk_mode_target);
        ((MaterialButtonToggleGroup) activity.findViewById(R.id.walk_target_type_group))
                .check(R.id.walk_target_distance);
        start.performClick();
        walk = shadow.getNextStartedService();
        assertEquals(107, walk.getIntExtra(WalkService.EXTRA_STEPS_PER_MINUTE, 0));
        assertEquals(4286, walk.getLongExtra(WalkService.EXTRA_TARGET_STEPS, -1));

        // A target walk needs a target.
        ((TextView) activity.findViewById(R.id.walk_target_input)).setText("");
        assertFalse(start.isEnabled());
        start.performClick();
        assertNull(shadow.getNextStartedService());
    }

    @Test
    @Config(sdk = 33, shadows = {ShadowAppUpdateViewModel.class, AvailableHealthConnectShadow.class})
    public void walkStartAsksToPostNotificationsAndStartsEitherWay() {
        useHealthMode();
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        showWalkPage(activity);
        ShadowActivity shadow = Shadow.extract(activity);

        activity.findViewById(R.id.walk_start).performClick();
        assertNull(shadow.getNextStartedService());
        ShadowActivity.PermissionsRequest request = shadow.getLastRequestedPermission();
        assertNotNull(request);
        assertArrayEquals(new String[]{Manifest.permission.POST_NOTIFICATIONS}, request.requestedPermissions);

        activity.onRequestPermissionsResult(request.requestCode, request.requestedPermissions,
                new int[]{PackageManager.PERMISSION_DENIED});
        Intent walk = shadow.getNextStartedService();
        assertNotNull(walk);
        assertEquals(WalkService.ACTION_START, walk.getAction());
    }

    @Test
    @Config(sdk = 34, shadows = {ShadowAppUpdateViewModel.class, AvailableHealthConnectShadow.class})
    public void walkStartAsksForTheStepWritePermissionFirst() {
        useHealthMode();
        AvailableHealthConnectShadow.permissionResult = HealthConnectSteps.Result.PERMISSION_REQUIRED;
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        showWalkPage(activity);
        MaterialButton start = activity.findViewById(R.id.walk_start);
        assertEquals(activity.getString(R.string.health_grant), start.getText().toString());
        assertTrue(start.isEnabled());

        start.performClick();
        AlertDialog rationale = (AlertDialog) ShadowDialog.getLatestDialog();
        assertTrue(rationale.isShowing());
        rationale.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();

        ShadowActivity shadow = Shadow.extract(activity);
        assertNotNull(shadow.getLastRequestedPermission());
        assertNull(shadow.getNextStartedService());
    }

    @Test
    @Config(sdk = 34, shadows = {ShadowAppUpdateViewModel.class, AvailableHealthConnectShadow.class})
    public void walkInProgressShowsItsProgressAndLocksSettingsAndTheStepsPage() {
        useHealthMode();
        long hour = HealthConnectSteps.currentHourStartSeconds();
        assertTrue(preferences.edit()
                .putLong(HookConfig.KEY_HEALTH_STEP_HOUR, hour)
                .putInt(HookConfig.KEY_HEALTH_STEP_COUNT, 300).commit());
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        showWalkPage(activity);
        ShadowActivity shadow = Shadow.extract(activity);
        WalkSession walk = WalkSession.get();

        walk.start(100, 500, SystemClock.elapsedRealtime());
        walk.addWritten(200);
        // The service added the walked steps to this hour's total.
        assertTrue(preferences.edit().putInt(HookConfig.KEY_HEALTH_STEP_COUNT, 500).commit());
        walk.notifyChanged();

        assertWalkText(activity, R.id.walk_status, "走路中");
        // The count follows the walking time; the line below it shows what the writes stored.
        assertWalkText(activity, R.id.walk_steps_value, "0／500 步");
        assertTrue(activity.findViewById(R.id.walk_written).isShown());
        assertWalkText(activity, R.id.walk_written, "已寫入 Health Connect：200 步");
        assertWalkText(activity, R.id.walk_elapsed, "已經過 00:00");
        assertWalkText(activity, R.id.walk_remaining, "剩餘 05:00");
        LinearProgressIndicator progress = activity.findViewById(R.id.walk_progress);
        assertTrue(progress.isShown());
        assertEquals(500, progress.getMax());
        assertEquals(0, progress.getProgress());
        assertFalse(activity.findViewById(R.id.walk_message).isShown());
        assertFalse(activity.findViewById(R.id.walk_start).isEnabled());
        MaterialButton pause = activity.findViewById(R.id.walk_pause);
        assertTrue(pause.isEnabled());
        assertEquals("暫停", pause.getText().toString());
        assertTrue(activity.findViewById(R.id.walk_stop).isEnabled());
        for (int id : new int[]{R.id.walk_mode_continuous, R.id.walk_mode_target,
                R.id.walk_speed_slider, R.id.walk_target_layout}) {
            assertFalse(activity.findViewById(id).isEnabled());
        }

        // The card counts along with the clock while the page is open.
        ShadowLooper.idleMainLooper(61, TimeUnit.SECONDS);
        assertWalkText(activity, R.id.walk_steps_value, "101／500 步");
        assertEquals(101, progress.getProgress());
        assertWalkText(activity, R.id.walk_elapsed, "已經過 01:01");
        assertWalkText(activity, R.id.walk_remaining, "剩餘 03:59");

        pause.performClick();
        assertEquals(WalkService.ACTION_PAUSE, shadow.getNextStartedService().getAction());
        activity.findViewById(R.id.walk_stop).performClick();
        assertEquals(WalkService.ACTION_STOP, shadow.getNextStartedService().getAction());

        showStepsPage(activity);
        assertFalse(activity.findViewById(R.id.mode_recording).isEnabled());
        assertFalse(activity.findViewById(R.id.mode_health).isEnabled());
        assertFalse(activity.findViewById(R.id.step_count_layout).isEnabled());
        assertFalse(activity.findViewById(R.id.save_button).isEnabled());
        assertEquals("500", ((TextInputEditText) activity.findViewById(R.id.step_count_input))
                .getText().toString());
        assertEquals(activity.getString(R.string.walk_steps_locked),
                String.valueOf(((TextInputLayout) activity.findViewById(R.id.step_count_layout))
                        .getHelperText()));

        walk.finish(false, SystemClock.elapsedRealtime());
        walk.notifyChanged();
        assertTrue(activity.findViewById(R.id.mode_recording).isEnabled());
        assertTrue(activity.findViewById(R.id.step_count_layout).isEnabled());
        assertTrue(activity.findViewById(R.id.save_button).isEnabled());
        assertEquals(activity.getString(R.string.health_step_helper),
                String.valueOf(((TextInputLayout) activity.findViewById(R.id.step_count_layout))
                        .getHelperText()));
        assertWalkText(activity, R.id.walk_status, "已停止");
        // A finished walk shows the steps it wrote.
        assertWalkText(activity, R.id.walk_steps_value, "200／500 步");
        assertEquals(View.GONE, activity.findViewById(R.id.walk_written).getVisibility());
        assertTrue(activity.findViewById(R.id.walk_start).isEnabled());
        assertFalse(activity.findViewById(R.id.walk_pause).isEnabled());
        assertTrue(activity.findViewById(R.id.walk_speed_slider).isEnabled());
    }

    @Test
    @Config(sdk = 34, shadows = {ShadowAppUpdateViewModel.class, AvailableHealthConnectShadow.class})
    public void walkCardCountsEachStepOnlyWhileItIsInView() {
        useHealthMode();
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        showWalkPage(activity);
        WalkSession walk = WalkSession.get();
        walk.start(100, 0, SystemClock.elapsedRealtime());
        walk.notifyChanged();
        assertWalkText(activity, R.id.walk_steps_value, "0 步");

        // At 100 steps a minute the next step falls due after 0.6 seconds.
        ShadowLooper.idleMainLooper(599, TimeUnit.MILLISECONDS);
        assertWalkText(activity, R.id.walk_steps_value, "0 步");
        ShadowLooper.idleMainLooper(1, TimeUnit.MILLISECONDS);
        assertWalkText(activity, R.id.walk_steps_value, "1 步");
        assertWalkText(activity, R.id.walk_elapsed, "已經過 00:00");
        ShadowLooper.idleMainLooper(400, TimeUnit.MILLISECONDS);
        assertWalkText(activity, R.id.walk_elapsed, "已經過 00:01");

        // On another page the card rests, and coming back catches it up.
        showStepsPage(activity);
        ShadowLooper.idleMainLooper(29, TimeUnit.SECONDS);
        assertWalkText(activity, R.id.walk_steps_value, "1 步");
        assertWalkText(activity, R.id.walk_elapsed, "已經過 00:01");
        showWalkPage(activity);
        ShadowLooper.idleMainLooper();
        assertWalkText(activity, R.id.walk_steps_value, "50 步");
        assertWalkText(activity, R.id.walk_elapsed, "已經過 00:30");
    }

    @Test
    @Config(sdk = 34, shadows = {ShadowAppUpdateViewModel.class, AvailableHealthConnectShadow.class})
    public void finishedWalkStaysOnTheCardUntilItsSettingsOrTheStepModeChange() {
        useHealthMode();
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        showWalkPage(activity);
        WalkSession walk = WalkSession.get();
        // The page's default inputs: continuous at 4.5 km/h, 107 steps a minute.
        finishWalk(walk, 107, 292);
        assertWalkText(activity, R.id.walk_status, "已停止");
        assertWalkText(activity, R.id.walk_steps_value, "292 步");
        showStepsPage(activity);
        showWalkPage(activity);
        assertWalkText(activity, R.id.walk_status, "已停止");

        MaterialButtonToggleGroup walkMode = activity.findViewById(R.id.walk_mode_group);
        walkMode.check(R.id.walk_mode_target);
        assertEquals(WalkSession.State.IDLE, walk.state());
        assertWalkText(activity, R.id.walk_status, "尚未開始");
        assertWalkText(activity, R.id.walk_steps_value, "0／5,000 步");
        assertWalkText(activity, R.id.walk_elapsed, "已經過 00:00");
        assertWalkText(activity, R.id.walk_remaining, "剩餘 47 分鐘");
        // Going back to the same settings does not bring the old walk back.
        walkMode.check(R.id.walk_mode_continuous);
        assertWalkText(activity, R.id.walk_status, "尚未開始");
        assertWalkText(activity, R.id.walk_steps_value, "0 步");

        finishWalk(walk, 107, 100);
        assertWalkText(activity, R.id.walk_status, "已停止");
        ((Slider) activity.findViewById(R.id.walk_speed_slider)).setValue(5f);
        assertWalkText(activity, R.id.walk_status, "尚未開始");

        // Switching the step source starts over too.
        finishWalk(walk, 119, 100);
        assertWalkText(activity, R.id.walk_status, "已停止");
        showStepsPage(activity);
        activity.findViewById(R.id.mode_recording).performClick();
        assertEquals(WalkSession.State.IDLE, walk.state());
        assertWalkText(activity, R.id.walk_status, "尚未開始");
    }

    private static void finishWalk(WalkSession walk, int stepsPerMinute, long written) {
        walk.start(stepsPerMinute, 0, SystemClock.elapsedRealtime());
        walk.addWritten(written);
        walk.finish(false, SystemClock.elapsedRealtime());
        walk.notifyChanged();
    }

    @Test
    @Config(sdk = 34, shadows = {ShadowAppUpdateViewModel.class, AvailableHealthConnectShadow.class})
    public void pausedWalkOffersResumeAndExplainsAProblem() {
        useHealthMode();
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        showWalkPage(activity);
        ShadowActivity shadow = Shadow.extract(activity);
        WalkSession walk = WalkSession.get();
        walk.start(100, 0, SystemClock.elapsedRealtime());
        walk.pause(SystemClock.elapsedRealtime());
        walk.setProblem(WalkSession.Problem.WRITE_FAILED);
        walk.notifyChanged();

        assertWalkText(activity, R.id.walk_status, "已暫停");
        assertWalkText(activity, R.id.walk_steps_value, "0 步");
        assertFalse(activity.findViewById(R.id.walk_progress).isShown());
        assertWalkText(activity, R.id.walk_message, activity.getString(R.string.walk_problem_write_failed));
        assertTrue(activity.findViewById(R.id.walk_message).isShown());
        MaterialButton pause = activity.findViewById(R.id.walk_pause);
        assertEquals("繼續", pause.getText().toString());
        pause.performClick();
        assertEquals(WalkService.ACTION_RESUME, shadow.getNextStartedService().getAction());

        // A lost permission is granted again before resuming.
        walk.setProblem(WalkSession.Problem.PERMISSION_REQUIRED);
        walk.notifyChanged();
        assertWalkText(activity, R.id.walk_message, activity.getString(R.string.walk_problem_permission));
        pause.performClick();
        assertNull(shadow.getNextStartedService());
        AlertDialog rationale = (AlertDialog) ShadowDialog.getLatestDialog();
        assertTrue(rationale.isShowing());
        assertEquals(activity.getString(R.string.health_grant),
                rationale.getButton(AlertDialog.BUTTON_POSITIVE).getText().toString());
    }

    @Test
    @Config(sdk = 34, shadows = {ShadowAppUpdateViewModel.class, AvailableHealthConnectShadow.class})
    public void newWindowForAWalkInProgressShowsThatWalk() {
        useHealthMode();
        WalkSession.get().start(100, 800, SystemClock.elapsedRealtime());
        controller = Robolectric.buildActivity(HookSettingsActivity.class,
                new Intent(RuntimeEnvironment.getApplication(), HookSettingsActivity.class)
                        .putExtra(HookSettingsActivity.EXTRA_OPEN_WALK, true));
        controller.setup();
        HookSettingsActivity activity = controller.get();
        dismissStartupReminder();

        assertPageShown(activity, R.id.walk_scroll);
        assertEquals(R.id.walk_mode_target,
                ((MaterialButtonToggleGroup) activity.findViewById(R.id.walk_mode_group)).getCheckedButtonId());
        assertWalkText(activity, R.id.walk_status, "走路中");
        assertWalkText(activity, R.id.walk_steps_value, "0／800 步");
    }

    @Test
    public void walkAdvancedModeFromSettingsSwapsTheSliderForTypedSpeedAndStride() {
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        ((BottomNavigationView) activity.findViewById(R.id.bottom_nav)).setSelectedItemId(R.id.nav_walk);
        Slider slider = activity.findViewById(R.id.walk_speed_slider);
        slider.setValue(6f);

        AlertDialog dialog = openAppSettings(activity);
        MaterialSwitch advanced = dialog.findViewById(R.id.walk_advanced_input_switch);
        assertFalse(advanced.isChecked());
        advanced.performClick();
        // Applies at once, behind the open dialog, and carries the slider speed over.
        assertTrue(preferences.getBoolean(HookConfig.KEY_WALK_ADVANCED_INPUT, false));
        assertTrue(activity.findViewById(R.id.walk_speed_layout).isShown());
        assertTrue(activity.findViewById(R.id.walk_stride_layout).isShown());
        assertFalse(slider.isShown());
        assertWalkText(activity, R.id.walk_speed_input, "6.0");
        assertWalkText(activity, R.id.walk_stride_input, "0.70");
        assertWalkText(activity, R.id.walk_cadence, "約 143 步／分鐘");

        TextView speed = activity.findViewById(R.id.walk_speed_input);
        ((TextView) activity.findViewById(R.id.walk_stride_input)).setText("0.80");
        assertWalkText(activity, R.id.walk_cadence, "約 125 步／分鐘");
        speed.setText("");
        assertWalkText(activity, R.id.walk_cadence, activity.getString(R.string.walk_cadence_invalid));
        speed.setText("5.2");
        assertWalkText(activity, R.id.walk_cadence, "約 108 步／分鐘");

        // Back to the slider: the typed speed snaps to the slider and the stride returns to 0.70.
        advanced.performClick();
        assertFalse(preferences.getBoolean(HookConfig.KEY_WALK_ADVANCED_INPUT, true));
        assertTrue(slider.isShown());
        assertFalse(activity.findViewById(R.id.walk_advanced_inputs).isShown());
        assertEquals(5f, slider.getValue(), 0);
        assertWalkText(activity, R.id.walk_speed_value, "5.0 km/h");
        assertWalkText(activity, R.id.walk_cadence, "約 119 步／分鐘");

        // An empty typed speed leaves the slider where it was.
        advanced.performClick();
        speed.setText("");
        advanced.performClick();
        assertEquals(5f, slider.getValue(), 0);

        advanced.performClick();
        dialog.dismiss();
        destroyActivity();
        activity = start(null);
        dismissStartupReminder();
        ((BottomNavigationView) activity.findViewById(R.id.bottom_nav)).setSelectedItemId(R.id.nav_walk);
        assertTrue(activity.findViewById(R.id.walk_stride_layout).isShown());
        assertFalse(activity.findViewById(R.id.walk_speed_slider).isShown());
    }

    private static void assertWalkText(HookSettingsActivity activity, int id, String expected) {
        assertEquals(expected, ((TextView) activity.findViewById(id)).getText().toString());
    }

    @Test
    @Config(shadows = DynamicColorsShadow.class)
    public void healthPermissionsPageUsesTheSameDynamicColorPreference() {
        try (ActivityController<HealthPermissionsActivity> privacy =
                Robolectric.buildActivity(HealthPermissionsActivity.class).setup()) {
            assertEquals(1, DynamicColorsShadow.calls);
        }
        assertTrue(preferences.edit().putBoolean(HookConfig.KEY_DISABLE_DYNAMIC_COLORS, true).commit());
        try (ActivityController<HealthPermissionsActivity> privacy =
                Robolectric.buildActivity(HealthPermissionsActivity.class).setup()) {
            assertEquals(1, DynamicColorsShadow.calls);
        }
    }

    @Implements(HealthConnectSteps.class)
    public static final class AvailableHealthConnectShadow {
        static HealthConnectSteps.Availability result;
        static HealthConnectSteps.Result permissionResult;
        static boolean deferPermission;
        static HealthConnectSteps.Callback pendingPermission;
        static HealthConnectSteps.Callback pendingSync;
        static int permissionChecks;
        static int syncCalls;

        @Implementation
        protected static HealthConnectSteps.Availability availability(Context context) {
            return result;
        }

        @Implementation
        protected void checkPermission(Context context, HealthConnectSteps.Callback callback) {
            permissionChecks++;
            if (deferPermission) {
                pendingPermission = callback;
            } else {
                callback.onResult(permissionResult);
            }
        }

        @Implementation
        protected void sync(Context context, int count, long hour, HealthConnectSteps.Callback callback) {
            syncCalls++;
            pendingSync = callback;
        }
    }

    @Implements(DynamicColors.class)
    public static final class DynamicColorsShadow {
        static int calls;

        @Implementation
        protected static void applyToActivityIfAvailable(Activity activity) {
            calls++;
        }
    }

    @Test
    public void healthActionCardGroupsStatusPrimaryAndSettingsAndOffersDownload() {
        assertTrue(preferences.edit()
                .putString(HookConfig.KEY_STEP_MODE, HookConfig.MODE_HEALTH_CONNECT).commit());
        HookSettingsActivity activity = start(null);
        showStepsPage(activity);
        MaterialCardView card = activity.findViewById(R.id.step_action_card);
        assertSame(activity.findViewById(R.id.health_status), card.findViewById(R.id.health_status));
        assertSame(activity.findViewById(R.id.save_button), card.findViewById(R.id.save_button));
        assertSame(activity.findViewById(R.id.health_settings), card.findViewById(R.id.health_settings));
        assertTrue(activity.findViewById(R.id.health_action_header).isShown());
        assertTrue(activity.findViewById(R.id.health_settings) instanceof MaterialButton);
        assertFalse(activity.findViewById(R.id.health_settings).isEnabled());
        assertActionCardFollowsStepControls(activity);

        MaterialButtonToggleGroup modes = activity.findViewById(R.id.step_mode_group);
        modes.check(R.id.mode_recording);
        assertActionCardFollowsStepControls(activity);
        assertEquals(activity.getString(R.string.save),
                ((MaterialButton) activity.findViewById(R.id.save_button)).getText().toString());
        assertEquals(View.GONE, activity.findViewById(R.id.health_settings).getVisibility());
        modes.check(R.id.mode_health);
        assertActionCardFollowsStepControls(activity);
        assertTrue(activity.findViewById(R.id.health_settings).isShown());

        assertTrue(activity.findViewById(R.id.save_button).performClick());
        Intent download = ((ShadowActivity) Shadow.extract(activity)).getNextStartedActivity();
        assertNotNull(download);
        assertEquals(Intent.ACTION_VIEW, download.getAction());
        assertEquals("market://details?id=com.google.android.apps.healthdata",
                download.getDataString());
    }

    @Test
    @Config(sdk = 36, shadows = {ShadowAppUpdateViewModel.class, AvailableHealthConnectShadow.class})
    public void primaryActionWaitsForPermissionAndNeedsAnExplicitWriteAfterAuthorization() {
        assertTrue(preferences.edit()
                .putString(HookConfig.KEY_STEP_MODE, HookConfig.MODE_HEALTH_CONNECT).commit());
        AvailableHealthConnectShadow.deferPermission = true;
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        ((ShadowApplication) Shadow.extract(activity.getApplication()))
                .denyPermissions(HealthConnectSteps.writePermissions().toArray(new String[0]));
        MaterialButton primary = activity.findViewById(R.id.save_button);
        ((TextInputEditText) activity.findViewById(R.id.step_count_input)).setText("321");

        assertFalse(primary.isEnabled());
        assertEquals(activity.getString(R.string.health_checking_action), primary.getText().toString());
        // Programmatic clicks must not bypass the pending or busy guards either.
        primary.performClick();
        assertEquals(0, AvailableHealthConnectShadow.syncCalls);
        AvailableHealthConnectShadow.pendingPermission.onResult(HealthConnectSteps.Result.PERMISSION_REQUIRED);
        assertTrue(primary.isEnabled());
        assertEquals(activity.getString(R.string.health_grant), primary.getText().toString());

        primary.performClick();
        AlertDialog rationale = (AlertDialog) ShadowDialog.getLatestDialog();
        assertTrue(rationale.isShowing());
        assertEquals(activity.getString(R.string.health_grant),
                rationale.getButton(AlertDialog.BUTTON_POSITIVE).getText().toString());
        assertEquals(0, AvailableHealthConnectShadow.syncCalls);
        rationale.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        ShadowActivity.PermissionsRequest request =
                ((ShadowActivity) Shadow.extract(activity)).getLastRequestedPermission();
        assertNotNull(request);

        AvailableHealthConnectShadow.deferPermission = false;
        AvailableHealthConnectShadow.permissionResult = HealthConnectSteps.Result.READY;
        assertTrue(activity.getActivityResultRegistry().dispatchResult(
                request.requestCode, HealthConnectSteps.writePermissions()));
        assertEquals(0, AvailableHealthConnectShadow.syncCalls);
        assertNull(AvailableHealthConnectShadow.pendingSync);
        assertTrue(primary.isEnabled());
        assertEquals(activity.getString(R.string.health_sync), primary.getText().toString());
        assertEquals("321", ((TextInputEditText) activity.findViewById(R.id.step_count_input))
                .getText().toString());

        primary.performClick();
        assertEquals(1, AvailableHealthConnectShadow.syncCalls);
        assertNotNull(AvailableHealthConnectShadow.pendingSync);
        assertFalse(primary.isEnabled());
        assertFalse(activity.findViewById(R.id.health_settings).isEnabled());
        assertEquals(activity.getString(R.string.health_syncing), primary.getText().toString());
        primary.performClick();
        assertEquals(1, AvailableHealthConnectShadow.syncCalls);
        AvailableHealthConnectShadow.pendingSync.onResult(HealthConnectSteps.Result.SYNCED);
        assertTrue(primary.isEnabled());
        assertEquals(activity.getString(R.string.health_sync), primary.getText().toString());
    }

    @Test
    @Config(sdk = 36, qualifiers = "w320dp-h480dp",
            shadows = {ShadowAppUpdateViewModel.class, AvailableHealthConnectShadow.class})
    public void healthActionsKeepTheirFullLabelsAtNarrowWidthAndLargeFont() {
        assertTrue(preferences.edit()
                .putString(HookConfig.KEY_STEP_MODE, HookConfig.MODE_HEALTH_CONNECT).commit());
        AvailableHealthConnectShadow.permissionResult = HealthConnectSteps.Result.PERMISSION_REQUIRED;
        RuntimeEnvironment.setFontScale(1.5f);
        try {
            HookSettingsActivity activity = start(null);
            dismissStartupReminder();
            showStepsPage(activity);
            View root = activity.findViewById(R.id.settings_root);
            float density = activity.getResources().getDisplayMetrics().density;
            int width = Math.round(320 * density);
            int height = Math.round(480 * density);
            root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, width, height);

            for (int id : new int[]{R.id.save_button, R.id.health_settings}) {
                MaterialButton button = activity.findViewById(id);
                assertTrue(button.getHeight() >= Math.round(48 * density));
                assertNotNull(button.getLayout());
                int lines = button.getLayout().getLineCount();
                assertTrue(lines > 0);
                for (int line = 0; line < lines; line++) {
                    assertEquals(0, button.getLayout().getEllipsisCount(line));
                }
                assertEquals(button.getText().length(), button.getLayout().getLineEnd(lines - 1));
                assertTrue(button.getLayout().getHeight() <= button.getHeight()
                        - button.getCompoundPaddingTop() - button.getCompoundPaddingBottom());
            }
        } finally {
            RuntimeEnvironment.setFontScale(1.0f);
        }
    }

    @Test
    @Config(sdk = 33, qualifiers = "w320dp-h480dp")
    public void modeLabelsCanGrowPastTheMinimumHeightWithLargeSystemFonts() {
        RuntimeEnvironment.setFontScale(2.0f);
        try {
            HookSettingsActivity activity = start(null);
            dismissStartupReminder();
            showStepsPage(activity);
            View root = activity.findViewById(R.id.settings_root);
            float density = activity.getResources().getDisplayMetrics().density;
            int width = Math.round(320 * density);
            int height = Math.round(480 * density);
            root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, width, height);

            for (int id : new int[]{R.id.mode_health, R.id.mode_recording}) {
                MaterialButton button = activity.findViewById(id);
                assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT, button.getLayoutParams().height);
                assertTrue(button.getHeight() >= Math.round(64 * density));
                assertNotNull(button.getLayout());
                int lines = button.getLayout().getLineCount();
                assertTrue(lines > 0);
                for (int line = 0; line < lines; line++) {
                    assertEquals(0, button.getLayout().getEllipsisCount(line));
                }
                assertEquals(button.getText().length(), button.getLayout().getLineEnd(lines - 1));
                assertTrue(button.getLayout().getHeight() <= button.getHeight()
                        - button.getCompoundPaddingTop() - button.getCompoundPaddingBottom());
            }
        } finally {
            RuntimeEnvironment.setFontScale(1.0f);
        }
    }

    @Test
    @Config(sdk = 36)
    public void toolbarMenuStaysInsideItsSafeAreaAfterStatusInsets() {
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        View root = activity.findViewById(R.id.settings_root);
        MaterialToolbar toolbar = activity.findViewById(R.id.toolbar);
        float density = activity.getResources().getDisplayMetrics().density;
        int width = Math.round(360 * density);
        int height = Math.round(640 * density);
        for (int top : new int[]{24, 48}) {
            ViewCompat.dispatchApplyWindowInsets(root, new WindowInsetsCompat.Builder()
                    .setInsets(WindowInsetsCompat.Type.systemBars(),
                            Insets.of(0, Math.round(top * density), 0, Math.round(24 * density)))
                    .build());
            root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, width, height);
            boolean foundMenu = false;
            for (int i = 0; i < toolbar.getChildCount(); i++) {
                View child = toolbar.getChildAt(i);
                if (child instanceof ActionMenuView) {
                    foundMenu = true;
                    assertTrue(child.getTop() >= toolbar.getPaddingTop());
                    assertTrue(child.getBottom() <= toolbar.getHeight() - toolbar.getPaddingBottom());
                }
            }
            assertTrue(foundMenu);
        }
    }

    @Test
    @Config(sdk = 36, shadows = {ShadowAppUpdateViewModel.class, AvailableHealthConnectShadow.class})
    public void revokedPermissionReturnsToAuthorizationAndCancellingDoesNotWrite() {
        assertTrue(preferences.edit()
                .putString(HookConfig.KEY_STEP_MODE, HookConfig.MODE_HEALTH_CONNECT).commit());
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        MaterialButton primary = activity.findViewById(R.id.save_button);
        assertEquals(activity.getString(R.string.health_sync), primary.getText().toString());
        activity.findViewById(R.id.health_settings).performClick();
        Intent settings = ((ShadowActivity) Shadow.extract(activity)).getNextStartedActivity();
        assertNotNull(settings);
        assertEquals("android.health.connect.action.HEALTH_HOME_SETTINGS", settings.getAction());

        AvailableHealthConnectShadow.permissionResult = HealthConnectSteps.Result.PERMISSION_REQUIRED;
        controller.pause().resume();
        assertEquals(activity.getString(R.string.health_grant), primary.getText().toString());
        primary.performClick();
        AlertDialog rationale = (AlertDialog) ShadowDialog.getLatestDialog();
        assertTrue(rationale.isShowing());
        rationale.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertEquals(0, AvailableHealthConnectShadow.syncCalls);
        assertNull(AvailableHealthConnectShadow.pendingSync);
        assertEquals(activity.getString(R.string.health_grant), primary.getText().toString());
    }

    @Test
    @Config(sdk = 36, shadows = {ShadowAppUpdateViewModel.class, AvailableHealthConnectShadow.class})
    public void failedPermissionChecksOfferRetryWithoutWriting() {
        assertTrue(preferences.edit()
                .putString(HookConfig.KEY_STEP_MODE, HookConfig.MODE_HEALTH_CONNECT).commit());
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        MaterialButton primary = activity.findViewById(R.id.save_button);
        for (HealthConnectSteps.Result failure : new HealthConnectSteps.Result[] {
                HealthConnectSteps.Result.FAILED, HealthConnectSteps.Result.UNAVAILABLE}) {
            AvailableHealthConnectShadow.permissionResult = failure;
            controller.pause().resume();
            assertEquals(activity.getString(R.string.health_retry), primary.getText().toString());
            assertTrue(primary.isEnabled());
            int previousChecks = AvailableHealthConnectShadow.permissionChecks;
            AvailableHealthConnectShadow.deferPermission = true;
            primary.performClick();
            assertEquals(previousChecks + 1, AvailableHealthConnectShadow.permissionChecks);
            assertFalse(primary.isEnabled());
            assertEquals(0, AvailableHealthConnectShadow.syncCalls);
            AvailableHealthConnectShadow.pendingPermission.onResult(HealthConnectSteps.Result.READY);
            AvailableHealthConnectShadow.deferPermission = false;
            assertTrue(primary.isEnabled());
            assertEquals(activity.getString(R.string.health_sync), primary.getText().toString());
        }
        assertNull(AvailableHealthConnectShadow.pendingSync);
    }

    @Test
    @Config(sdk = 36, shadows = {ShadowAppUpdateViewModel.class, AvailableHealthConnectShadow.class})
    public void oldProviderPermissionReplyCannotEnableTheNewProviderOrChangeRecordingAction() {
        assertTrue(preferences.edit()
                .putString(HookConfig.KEY_STEP_MODE, HookConfig.MODE_HEALTH_CONNECT)
                .putBoolean(HookConfig.KEY_EXPERIMENTAL_FEATURES_ENABLED, true).commit());
        AvailableHealthConnectShadow.deferPermission = true;
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        MaterialButton primary = activity.findViewById(R.id.save_button);
        HealthConnectSteps.Callback oldReply = AvailableHealthConnectShadow.pendingPermission;
        ((MaterialSwitch) activity.findViewById(R.id.standalone_hc_switch)).performClick();
        HealthConnectSteps.Callback newReply = AvailableHealthConnectShadow.pendingPermission;
        assertNotSame(oldReply, newReply);
        assertFalse(primary.isEnabled());
        oldReply.onResult(HealthConnectSteps.Result.READY);
        assertFalse(primary.isEnabled());
        assertEquals(activity.getString(R.string.health_checking_action), primary.getText().toString());
        newReply.onResult(HealthConnectSteps.Result.PERMISSION_REQUIRED);
        oldReply.onResult(HealthConnectSteps.Result.READY);
        assertEquals(activity.getString(R.string.health_grant), primary.getText().toString());

        ((MaterialButtonToggleGroup) activity.findViewById(R.id.step_mode_group)).check(R.id.mode_recording);
        newReply.onResult(HealthConnectSteps.Result.READY);
        assertEquals(activity.getString(R.string.save), primary.getText().toString());
        assertTrue(primary.isEnabled());
        assertEquals(View.GONE, activity.findViewById(R.id.health_action_header).getVisibility());
        assertEquals(View.GONE, activity.findViewById(R.id.health_settings).getVisibility());
        assertEquals(0, AvailableHealthConnectShadow.syncCalls);
    }

    @Test
    public void stepWarningTracksTypedAndQuickAdjustmentThreshold() {
        assertTrue(preferences.edit().putBoolean(HookConfig.KEY_STEP_HOOK_ENABLED, true).commit());
        HookSettingsActivity activity = start(null);
        showStepsPage(activity);
        TextInputEditText input = activity.findViewById(R.id.step_count_input);
        View warning = activity.findViewById(R.id.step_limit_warning);

        input.setText("50000");
        assertEquals(View.GONE, warning.getVisibility());
        ((GridLayout) activity.findViewById(R.id.increment_buttons)).getChildAt(0).performClick();
        assertEquals("50001", input.getText().toString());
        assertEquals(View.VISIBLE, warning.getVisibility());
        ((GridLayout) activity.findViewById(R.id.decrement_buttons)).getChildAt(0).performClick();
        assertEquals("50000", input.getText().toString());
        assertEquals(View.GONE, warning.getVisibility());
        input.setText("60000");
        assertEquals(View.VISIBLE, warning.getVisibility());
        input.setText("");
        assertEquals(View.GONE, warning.getVisibility());
        assertTrue(activity.findViewById(R.id.step_details_button).isShown());
    }

    @Test
    @Config(shadows = {ShadowAppUpdateViewModel.class, AvailableHealthConnectShadow.class})
    public void stepDetailsKeepLongExplanationsOutOfTheFormAndPreserveBothModesGuidance() {
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        TextInputLayout inputLayout = activity.findViewById(R.id.step_count_layout);
        assertEquals(activity.getString(R.string.recording_step_helper), inputLayout.getHelperText());
        assertEquals(View.GONE, activity.findViewById(R.id.step_limit_warning).getVisibility());
        assertTrue(activity.findViewById(R.id.step_details_button).performClick());
        AlertDialog details = (AlertDialog) ShadowDialog.getLatestDialog();
        String message = ((TextView) details.findViewById(android.R.id.message)).getText().toString();
        assertTrue(details.isShowing());
        assertTrue(message.contains(activity.getString(R.string.step_limit_warning_details)));
        assertTrue(message.contains(activity.getString(R.string.step_time_zone_notice)));
        assertFalse(message.contains(activity.getString(R.string.health_step_explanation)));
        details.dismiss();

        ((MaterialButtonToggleGroup) activity.findViewById(R.id.step_mode_group)).check(R.id.mode_health);
        dismissStartupReminder();
        assertEquals(activity.getString(R.string.health_step_helper), inputLayout.getHelperText());
        activity.findViewById(R.id.step_details_button).performClick();
        details = (AlertDialog) ShadowDialog.getLatestDialog();
        message = ((TextView) details.findViewById(android.R.id.message)).getText().toString();
        assertTrue(message.contains(activity.getString(R.string.health_step_explanation)));
        assertTrue(message.contains(activity.getString(R.string.step_limit_warning_details)));
        assertTrue(message.contains(activity.getString(R.string.step_time_zone_notice)));
        assertTrue(message.indexOf(activity.getString(R.string.step_time_zone_notice))
                > message.indexOf(activity.getString(R.string.health_step_explanation)));
        details.dismiss();

        ((TextInputEditText) activity.findViewById(R.id.step_count_input)).setText("50001");
        TextView inlineWarning = activity.findViewById(R.id.step_limit_warning);
        assertEquals(View.VISIBLE, inlineWarning.getVisibility());
        assertEquals(activity.getString(R.string.step_limit_warning), inlineWarning.getText().toString());
        assertTrue(inlineWarning.getText().length()
                < activity.getString(R.string.step_limit_warning_details).length());
    }

    @Test
    public void highStepCountNeedsExplicitConfirmationAndCancelDoesNotSave() {
        assertTrue(preferences.edit().putBoolean(HookConfig.KEY_STEP_HOOK_ENABLED, true)
                .putInt(HookConfig.KEY_STEP_COUNT, 100).commit());
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        ((TextInputEditText) activity.findViewById(R.id.step_count_input)).setText("50001");

        activity.findViewById(R.id.save_button).performClick();
        AlertDialog warning = (AlertDialog) ShadowDialog.getLatestDialog();
        assertTrue(warning.isShowing());
        assertEquals(activity.getString(R.string.step_limit_continue),
                warning.getButton(AlertDialog.BUTTON_POSITIVE).getText().toString());
        assertEquals(100, preferences.getInt(HookConfig.KEY_STEP_COUNT, -1));
        warning.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertEquals(100, preferences.getInt(HookConfig.KEY_STEP_COUNT, -1));

        activity.findViewById(R.id.save_button).performClick();
        warning = (AlertDialog) ShadowDialog.getLatestDialog();
        warning.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertEquals(50001, preferences.getInt(HookConfig.KEY_STEP_COUNT, -1));
    }

    @Test
    public void exactlyFiftyThousandSavesWithoutWarning() {
        assertTrue(preferences.edit().putBoolean(HookConfig.KEY_STEP_HOOK_ENABLED, true).commit());
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        ((TextInputEditText) activity.findViewById(R.id.step_count_input)).setText("50000");

        activity.findViewById(R.id.save_button).performClick();

        assertEquals(50000, preferences.getInt(HookConfig.KEY_STEP_COUNT, -1));
        assertFalse(ShadowDialog.getLatestDialog().isShowing());
    }

    @Test
    public void confirmationCannotSaveChangedInput() {
        assertTrue(preferences.edit().putBoolean(HookConfig.KEY_STEP_HOOK_ENABLED, true)
                .putInt(HookConfig.KEY_STEP_COUNT, 100).commit());
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        TextInputEditText input = activity.findViewById(R.id.step_count_input);
        input.setText("50001");
        activity.findViewById(R.id.save_button).performClick();
        AlertDialog warning = (AlertDialog) ShadowDialog.getLatestDialog();

        input.setText("60000");
        warning.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();

        assertEquals(100, preferences.getInt(HookConfig.KEY_STEP_COUNT, -1));
    }

    @Test
    public void confirmationCannotSaveAfterModeChange() {
        assertTrue(preferences.edit().putBoolean(HookConfig.KEY_STEP_HOOK_ENABLED, true)
                .putInt(HookConfig.KEY_STEP_COUNT, 100).commit());
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        ((TextInputEditText) activity.findViewById(R.id.step_count_input)).setText("50001");
        activity.findViewById(R.id.save_button).performClick();
        AlertDialog warning = (AlertDialog) ShadowDialog.getLatestDialog();

        ((MaterialButtonToggleGroup) activity.findViewById(R.id.step_mode_group)).check(R.id.mode_health);
        warning.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();

        assertEquals(100, preferences.getInt(HookConfig.KEY_STEP_COUNT, -1));
        assertFalse(preferences.contains(HookConfig.KEY_HEALTH_STEP_COUNT));
    }

    @Test
    @Config(shadows = {ShadowAppUpdateViewModel.class, AvailableHealthConnectShadow.class})
    public void confirmationRechecksHealthHourBeforeSaving() {
        long hour = HealthConnectSteps.currentHourStartSeconds();
        assertTrue(preferences.edit()
                .putString(HookConfig.KEY_STEP_MODE, HookConfig.MODE_HEALTH_CONNECT)
                .putInt(HookConfig.KEY_HEALTH_STEP_COUNT, 400)
                .putLong(HookConfig.KEY_HEALTH_STEP_HOUR, hour).commit());
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        ((TextInputEditText) activity.findViewById(R.id.step_count_input)).setText("50001");
        // Use a ready provider so the primary action reaches the pre-sync confirmation.
        activity.findViewById(R.id.save_button).performClick();
        AlertDialog warning = (AlertDialog) ShadowDialog.getLatestDialog();
        assertEquals(activity.getString(R.string.step_limit_continue),
                warning.getButton(AlertDialog.BUTTON_POSITIVE).getText().toString());

        ReflectionHelpers.setField(activity, "healthHour", hour - 3600);
        warning.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();

        assertEquals(activity.getString(R.string.health_hour_changed),
                ((TextView) activity.findViewById(R.id.health_status)).getText().toString());
        assertEquals(400, preferences.getInt(HookConfig.KEY_HEALTH_STEP_COUNT, -1));
        assertEquals(hour, preferences.getLong(HookConfig.KEY_HEALTH_STEP_HOUR, -1));
        assertNull(((ShadowActivity) Shadow.extract(activity)).getNextStartedActivity());
    }

    @Test
    public void healthModePersistsAndExcludesRecordingOverride() {
        assertTrue(preferences.edit()
                .putBoolean(HookConfig.KEY_STEP_HOOK_ENABLED, true)
                .commit());
        HookSettingsActivity activity = start(null);
        assertTrue(ConfigTransport.readModuleSettings(activity).stepHookEnabled);

        MaterialButtonToggleGroup mode = activity.findViewById(R.id.step_mode_group);
        mode.check(R.id.mode_health);

        assertEquals(HookConfig.MODE_HEALTH_CONNECT,
                preferences.getString(HookConfig.KEY_STEP_MODE, ""));
        assertFalse(ConfigTransport.readModuleSettings(activity).stepHookEnabled);
        assertTrue(preferences.getBoolean(HookConfig.KEY_STEP_HOOK_ENABLED, false));
        destroyActivity();
        activity = start(null);
        assertEquals(R.id.mode_health,
                ((MaterialButtonToggleGroup) activity.findViewById(R.id.step_mode_group))
                        .getCheckedButtonId());
        assertFalse(ConfigTransport.readModuleSettings(activity).stepHookEnabled);
    }

    @Test
    public void rotationAcrossHourCannotRestorePreviousHourText() {
        long hour = HealthConnectSteps.currentHourStartSeconds();
        assertTrue(preferences.edit()
                .putString(HookConfig.KEY_STEP_MODE, HookConfig.MODE_HEALTH_CONNECT)
                .putInt(HookConfig.KEY_HEALTH_STEP_COUNT, 400)
                .putLong(HookConfig.KEY_HEALTH_STEP_HOUR, hour)
                .commit());
        HookSettingsActivity activity = start(null);
        ((TextInputEditText) activity.findViewById(R.id.step_count_input)).setText("800");
        Bundle state = new Bundle();
        controller.saveInstanceState(state);
        // Keep the saved view text, but make its associated draft hour stale.
        state.putLong("health_hour", hour - 3600);
        destroyActivity();

        activity = start(state);

        assertEquals("0", ((TextInputEditText) activity.findViewById(R.id.step_count_input))
                .getText().toString());
        assertEquals(400, preferences.getInt(HookConfig.KEY_HEALTH_STEP_COUNT, -1));
        assertNull(((ShadowActivity) Shadow.extract(activity)).getNextStartedActivity());
    }

    private static AlertDialog openHealthConnectChooser(HookSettingsActivity activity) {
        assertTrue(((MaterialToolbar) activity.findViewById(R.id.toolbar)).getMenu()
                .performIdentifierAction(R.id.action_open_hc, 0));
        AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        assertNotNull(dialog);
        assertTrue(dialog.isShowing());
        return dialog;
    }

    private static void assertHealthConnectOption(HookSettingsActivity activity, View row, int title,
            int summary, boolean inUse) {
        assertEquals(activity.getString(title),
                ((TextView) row.findViewById(R.id.open_hc_option_title)).getText().toString());
        assertEquals(activity.getString(summary),
                ((TextView) row.findViewById(R.id.open_hc_option_summary)).getText().toString());
        assertNotNull(((ImageView) row.findViewById(R.id.open_hc_option_icon)).getDrawable());
        TextView badge = row.findViewById(R.id.open_hc_option_badge);
        assertEquals(activity.getString(R.string.open_hc_in_use), badge.getText().toString());
        assertEquals(inUse ? View.VISIBLE : View.GONE, badge.getVisibility());
    }

    private static void installHealthConnectApp() {
        ShadowPackageManager packageManager = Shadow.extract(
                RuntimeEnvironment.getApplication().getPackageManager());
        PackageInfo app = new PackageInfo();
        app.packageName = StandaloneHealthConnect.PROVIDER_PACKAGE;
        app.applicationInfo = new ApplicationInfo();
        app.applicationInfo.packageName = app.packageName;
        app.applicationInfo.enabled = true;
        packageManager.installPackage(app);
    }

    private void installHealthProvider(boolean enabled) {
        ShadowPackageManager packageManager = Shadow.extract(
                RuntimeEnvironment.getApplication().getPackageManager());
        ApplicationInfo application = new ApplicationInfo();
        application.packageName = HealthConnectSteps.PROVIDER_PACKAGE;
        application.enabled = enabled;
        PackageInfo provider = new PackageInfo();
        provider.packageName = application.packageName;
        provider.applicationInfo = application;
        provider.setLongVersionCode(68623);
        packageManager.installPackage(provider);

        ServiceInfo service = new ServiceInfo();
        service.packageName = application.packageName;
        service.name = application.packageName + ".HealthDataService";
        service.applicationInfo = application;
        service.enabled = enabled;
        service.exported = true;
        ResolveInfo result = new ResolveInfo();
        result.serviceInfo = service;
        packageManager.addResolveInfoForIntent(new Intent(
                "androidx.health.ACTION_BIND_HEALTH_DATA_SERVICE").setPackage(application.packageName), result);
    }

    private void assertRecordingAdjustmentStates() {
        assertTrue(preferences.edit()
                .putBoolean(HookConfig.KEY_STEP_HOOK_ENABLED, false)
                .putBoolean(HookConfig.KEY_DISABLE_DYNAMIC_COLORS, true)
                .putInt(HookConfig.KEY_STEP_COUNT, 400).commit());
        HookSettingsActivity activity = start(null);
        dismissStartupReminder();
        MaterialSwitch stepOverride = activity.findViewById(R.id.step_hook_switch);
        TextInputEditText input = activity.findViewById(R.id.step_count_input);
        assertAdjustmentState(activity, false);

        stepOverride.setChecked(true);
        assertAdjustmentState(activity, true);
        ((GridLayout) activity.findViewById(R.id.increment_buttons)).getChildAt(0).performClick();
        assertEquals("401", input.getText().toString());

        stepOverride.setChecked(false);
        assertAdjustmentState(activity, false);
        assertEquals("401", input.getText().toString());
        stepOverride.setChecked(true);
        assertAdjustmentState(activity, true);
        ((GridLayout) activity.findViewById(R.id.decrement_buttons)).getChildAt(0).performClick();
        assertEquals("400", input.getText().toString());
    }

    private void assertAdjustmentState(HookSettingsActivity activity, boolean enabled) {
        TextInputEditText input = activity.findViewById(R.id.step_count_input);
        assertEquals(enabled, input.isEnabled());
        String draft = input.getText().toString();
        int[] enabledState = {android.R.attr.state_enabled};
        int[] disabledState = {-android.R.attr.state_enabled};
        for (int gridId : new int[]{R.id.increment_buttons, R.id.decrement_buttons}) {
            GridLayout grid = activity.findViewById(gridId);
            boolean increment = gridId == R.id.increment_buttons;
            int enabledBackground = MaterialColors.getColor(grid, increment
                    ? com.google.android.material.R.attr.colorSecondaryContainer
                    : com.google.android.material.R.attr.colorTertiaryContainer);
            int enabledText = MaterialColors.getColor(grid, increment
                    ? com.google.android.material.R.attr.colorOnSecondaryContainer
                    : com.google.android.material.R.attr.colorOnTertiaryContainer);
            assertEquals(6, grid.getChildCount());
            for (int index = 0; index < grid.getChildCount(); index++) {
                MaterialButton button = (MaterialButton) grid.getChildAt(index);
                assertEquals(enabled, button.isEnabled());
                ColorStateList backgrounds = button.getBackgroundTintList();
                ColorStateList text = button.getTextColors();
                assertNotNull(backgrounds);
                assertTrue(backgrounds.isStateful());
                assertTrue(text.isStateful());
                assertEquals(enabledBackground, backgrounds.getColorForState(enabledState, 0));
                assertEquals(enabledText, text.getColorForState(enabledState, 0));
                int disabledBackground = backgrounds.getColorForState(disabledState, 0);
                int disabledText = text.getColorForState(disabledState, 0);
                assertNotEquals(enabledBackground, disabledBackground);
                assertNotEquals(enabledText, disabledText);
                assertEquals(enabled ? enabledBackground : disabledBackground,
                        backgrounds.getColorForState(button.getDrawableState(), 0));
                assertEquals(enabled ? enabledText : disabledText, button.getCurrentTextColor());
                if (!enabled) {
                    // A real tap respects View's enabled state; performClick() deliberately does not.
                    dispatchTap(button);
                    assertEquals(draft, input.getText().toString());
                }
            }
        }
    }

    private void dispatchTap(View view) {
        view.layout(0, 0, 100, 48);
        long time = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(time, time, MotionEvent.ACTION_DOWN, 50, 24, 0);
        MotionEvent up = MotionEvent.obtain(time, time + 20, MotionEvent.ACTION_UP, 50, 24, 0);
        try {
            view.dispatchTouchEvent(down);
            view.dispatchTouchEvent(up);
            ShadowLooper.idleMainLooper();
        } finally {
            down.recycle();
            up.recycle();
        }
    }

    private void assertActionCardFollowsStepControls(HookSettingsActivity activity) {
        ViewGroup content = activity.findViewById(R.id.steps_content);
        View card = activity.findViewById(R.id.step_action_card);
        assertSame(content, card.getParent());
        boolean health = ((MaterialButtonToggleGroup) activity.findViewById(R.id.step_mode_group))
                .getCheckedButtonId() == R.id.mode_health;
        ViewGroup recording = activity.findViewById(R.id.recording_action_container);
        assertSame(content, recording.getParent());
        assertEquals(health ? View.VISIBLE : View.GONE, card.getVisibility());
        assertEquals(health ? View.GONE : View.VISIBLE, recording.getVisibility());
        assertSame(activity.findViewById(health ? R.id.health_action_content : R.id.recording_action_container),
                activity.findViewById(R.id.save_button).getParent());
        assertFalse(recording instanceof MaterialCardView);
        int actionIndex = content.indexOfChild(health ? card : recording);
        for (int precedingId : new int[]{R.id.step_count_layout,
                R.id.increment_buttons, R.id.decrement_buttons}) {
            View control = activity.findViewById(precedingId);
            assertSame(content, control.getParent());
            assertTrue(content.indexOfChild(control) < actionIndex);
        }
    }

    private static void assertStatusIcon(HookSettingsActivity activity, int id, int colorAttribute) {
        ImageView icon = activity.findViewById(id);
        Drawable drawable = icon.getDrawable();
        assertTrue(drawable instanceof VectorDrawable || drawable instanceof VectorDrawableCompat);
        assertNotNull(ImageViewCompat.getImageTintList(icon));
        assertEquals(MaterialColors.getColor(icon, colorAttribute),
                ImageViewCompat.getImageTintList(icon).getDefaultColor());
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO, icon.getImportantForAccessibility());
    }

    private List<Intent> targetBroadcasts() {
        ShadowApplication application = Shadow.extract(RuntimeEnvironment.getApplication());
        List<Intent> results = new ArrayList<>();
        for (Intent intent : application.getBroadcastIntents()) {
            if (ConfigTransport.ACTION_APPLY_CONFIG.equals(intent.getAction())
                    && ConfigTransport.TARGET_PACKAGE.equals(intent.getPackage())) {
                results.add(intent);
            }
        }
        return results;
    }

    private void dismissStartupReminder() {
        ShadowLooper.idleMainLooper();
        if (ShadowDialog.getLatestDialog() != null) {
            ShadowDialog.getLatestDialog().dismiss();
        }
    }

    private void useHealthMode() {
        assertTrue(preferences.edit()
                .putString(HookConfig.KEY_STEP_MODE, HookConfig.MODE_HEALTH_CONNECT).commit());
    }

    private void showWalkPage(HookSettingsActivity activity) {
        ((BottomNavigationView) activity.findViewById(R.id.bottom_nav)).setSelectedItemId(R.id.nav_walk);
        assertPageShown(activity, R.id.walk_scroll);
    }

    private void showStepsPage(HookSettingsActivity activity) {
        ((BottomNavigationView) activity.findViewById(R.id.bottom_nav)).setSelectedItemId(R.id.nav_steps);
        assertPageShown(activity, R.id.steps_scroll);
    }

    private static void assertPageShown(HookSettingsActivity activity, int shownId) {
        for (int id : new int[]{R.id.home_scroll, R.id.steps_scroll, R.id.walk_scroll}) {
            assertEquals(id == shownId, activity.findViewById(id).isShown());
        }
    }

    private AlertDialog openAppSettings(HookSettingsActivity activity) {
        dismissStartupReminder();
        MaterialToolbar toolbar = activity.findViewById(R.id.toolbar);
        assertTrue(toolbar.getMenu().performIdentifierAction(R.id.action_settings, 0));
        AlertDialog dialog = (AlertDialog) ShadowDialog.getLatestDialog();
        assertNotNull(dialog);
        assertTrue(dialog.isShowing());
        return dialog;
    }

    private void assertProviderSwitchesLocked(HookSettingsActivity activity) {
        MaterialSwitch provider = activity.findViewById(R.id.standalone_hc_switch);
        assertFalse(provider.isEnabled());
        provider.setChecked(false);
        assertTrue(provider.isChecked());
        assertTrue(preferences.getBoolean(HookConfig.KEY_STANDALONE_HC_ENABLED, false));
        AlertDialog dialog = openAppSettings(activity);
        MaterialSwitch master = dialog.findViewById(R.id.experimental_features_switch);
        assertFalse(master.isEnabled());
        master.setChecked(false);
        assertTrue(master.isChecked());
        assertTrue(preferences.getBoolean(HookConfig.KEY_EXPERIMENTAL_FEATURES_ENABLED, false));
        dialog.dismiss();
    }

    private HookSettingsActivity start(Bundle state) {
        controller = Robolectric.buildActivity(HookSettingsActivity.class);
        if (state == null) {
            controller.setup();
        } else {
            controller.create(state).start().restoreInstanceState(state).resume().visible();
        }
        return controller.get();
    }
}
