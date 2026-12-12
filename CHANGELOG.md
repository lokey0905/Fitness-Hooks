# Changelog

## 2.3.0 - 2026-12-12

- Updated versionName to 2.3.0 and versionCode to 7. Added Markwon core 4.6.2 for release notes.
- Added auto walk on the new Walk page, in Health Connect mode. **Continuous** walks until stopped; **Target** walks a step count or a distance and stops by itself. The speed comes from a 2–8 km/h slider with a 0.70 m stride, or from typed speed and stride with the new **walk advanced mode** setting. Only steps are written.
- The walk runs as a foreground service with an ongoing notification showing the steps written, a walking-time timer, and pause, resume, and stop buttons. Once a minute it adds the steps earned by walking time to this app's record for the current hour, the same record the Steps page writes. Pause and stop write the partial minute first, a lost permission or unavailable provider pauses the walk, and other failed writes are retried the next minute. A partial wake lock keeps it writing with the screen off.
- The Walk page counts steps live while it is on screen and shows the steps already written below. A finished walk stays on the card until the walk settings or the step mode change. While walking, the walk settings, step mode, provider switches, and Steps page input are locked.
- If a walk would exceed this app's hourly limit of 1,000,000 steps, the batch stays pending for retry while walking instead of counting unwritten steps toward the target.
- Added permissions for the walk: foreground service (special use), notifications, and wake lock. On Android 13 and later, starting a walk asks for notification permission if it is missing; the walk still runs if it is declined.
- Split the main screen into Home, Steps, and Walk pages with a bottom navigation bar. Home shows system information, the compatibility checks, and the app installation checks; Steps holds the mode selector, its switches, and the step editor.
- The Open Health Connect chooser shows an icon and description for each Health Connect and marks the one Pikmin uses as in use. Android 13 and lower open the Health Connect app directly.
- Update prompts render release notes as Markdown, without loading images or remote content; only tapped HTTP(S) links open.
- The About dialog describes both step modes and has a GitHub button that opens the Releases page.
- Completed the green Material 3 light and dark palettes used without dynamic colors, so cards and dialogs no longer fall back to purple.
- Restored the "Made by lokey0905" subtitle. The toolbar lifts when content scrolls, the selected mode shows a checkmark, a tap anywhere on a switch row toggles it, and dynamic colors use a positive **Use dynamic colors** switch. The Recording override switch saves at once without saving an unfinished step draft.
- The Health Connect data-use text now says the app writes in the background only during an auto walk.
- Rewrote the README as a guide in Traditional Chinese with screenshots, with an English version in README.en.md. The standalone Health Connect internals moved to docs/STANDALONE_HEALTH_CONNECT.md.
- Checked on one Android 16 device with Pikmin Bloom 159.1 set to Health Connect: while Pikmin was open, its step count rose by each minute's write and by the final write after stopping.

## 2.2.3 - 2026-11-23

- Updated versionName to 2.2.3 and retained versionCode 6. Raised targetSdk from 33 to compileSdk 37; updated Material Components to 1.14.0 and AndroidX Activity to 1.13.0, retaining minSdk 28.
- Extended the experimental standalone Health Connect route to the HC APK and Google Fit, including provider compatibility, Fit client/permission/settings routing, and separate synchronization state for each provider.
- Fixed cold-start provider selection: missing or failed configuration stays pending instead of selecting system HC. Verified configuration is read through a caller-restricted provider, and generation checks prevent stale reads from replacing newer signed broadcasts.
- Added a toolbar shortcut that offers App/system HC settings when the standalone APK is installed, without a provider-version allowlist.
- Combined HC installation/update, write authorization, and step writing into one outlined Material 3 action card below the compatibility controls, with a secondary settings action. Authorization does not automatically write the draft.
- Added system-bar, display-cutout, and keyboard inset handling to the settings and permission-rationale screens.
- Added independent collapsible compatibility and App installation sections. Known failures or missing apps expand the corresponding section by default; manual choices survive screen recreation. Installation checks always list Fit, HC, and Pikmin; either a system HC service or standalone APK counts as installed.
- App installation checks do not require a running or hooked target process. The App header has no result summary; lookup failures remain unknown.
- The standalone route remains experimental: enable the HC/Fit LSPosed scopes, grant permissions separately, and restart HC, Fit, and Pikmin after switching providers. Hooks do not force or reschedule Google Fit synchronization, and this release does not establish a complete device/profile compatibility matrix.

## 2.2.2 - 2026-11-05

- Updated versionName to 2.2.2 and retained versionCode 6.
- Added real Android SDK / U Extension information and Health Connect compatibility checks matching Pikmin's `isSupported()` and `osSupportsHealthConnect()` gates.
- Applied the pre-Android-14 SDK compatibility hook to the module's own checks and immediately persisted switch changes across app restarts.
- Added settings for experimental features and disabling dynamic colors.
- Added an opt-in, experimental standalone Health Connect APK route on Android 14 and later, covering module writes, Pikmin reads, permissions, and settings.
- Replaced the unpublished U Extension override with explicit provider routing; system SDK and U Extension values remain unchanged.
- Kept standalone provider failures visible without silently switching back to framework Health Connect. The standalone APK needs separate permissions, and system Health Connect data and permissions are not automatically transferred.
- Require force-stopping and reopening Pikmin after switching providers. The standalone route has automated/static validation but has not completed device or background-read validation.
- Moved compatibility controls below the Health Connect mode selector and placed time-zone information at the end of the time range.

## 2.2.1 - 2026-10-23

- Updated versionName to 2.2.1 and versionCode to 6.
- Initially published as a pre-release, then promoted to a stable release. The stable-only startup updater can notify older installed versions after promotion.
- No runtime implementation changes relative to 2.2.0 are present in this source revision.

## 2.2.0 - 2026-10-11

- Set versionCode to 4 and show `fitness hook` plus the build version in the toolbar.
- Added a top-right About dialog with the app icon, build version, author, and project disclaimer.
- Added an automatic startup check of the public Fitness-Hooks GitHub Releases, with numeric version comparison, lifecycle-aware prompts, and an explicit link to the release page; no automatic downloads or installs.
- Moved SDK compatibility above the mode selector and matched Health Connect actions to the settings-row style.
- Added an over-50,000-step warning and confirmation, with seedling-specific daily-limit and time-zone caveats.
- Added mutually exclusive Recording API and Health Connect modes with source-selection reminders.
- Made Health Connect the leftmost mode and the default for users without a saved mode; preserved explicit choices.
- Restored the SDK compatibility setting's default to on for supported pre-Android-14 environments, retaining availability checks and an off fallback for missing target configuration.
- Distinguished managed work profiles from OEM clone spaces, deferring other profile availability to the Health Connect SDK without bypassing its restrictions.
- Added explicit, permission-gated Health Connect writes for the current local hour's manual steps.
- Added a current-hour label, explanatory text, separate mode values, and hour rollover handling.
- Deduplicate repeated writes by hourly client ID and persistent revision; zero clears this app's current-hour records.
- Check provider availability and profile support, and offer download/update on Android 13 and below.
- Added a Health Connect permission rationale screen and focused interval/revision tests.
- Passed 73 automated tests; the maintainer reports no issues in their current physical-device test, without claiming a complete device/OS/profile compatibility matrix.

## 2.1.0 - 2026-09-29

- Rebuilt the settings screen with Material 3 components, day/night colors, and dynamic color support.
- Disabled the Android 13 SDK compatibility setting on Android 14 and later at UI, persistence, and transport layers.
- Added two-row quick `+/- 1`, `10`, `100`, `500`, `1000`, and `5000` step controls.
- Renamed the current package to `com.lokey0905.FitnessHooks`.
- Added an LSPosed activation warning to the settings screen.

## 2.0.3 - 2026-09-29

- Replaced cross-package provider reads with a target-process configuration receiver and Pikmin-private cached settings.
- Added a startup configuration handshake and settings-screen updates.
- Protected configuration updates with a signature permission.

## 2.0.2 - 2026-09-29

- Restored the read-only configuration provider after LSPosed 2.2.0 runtime testing showed that legacy `XSharedPreferences` is not present.
- Marked the module application `forceQueryable` so Pikmin can resolve the provider through Android package-visibility filtering.
- Restricted provider configuration calls to the Pikmin package.

## 2.0.1 - 2026-09-29

- Replaced the exported configuration provider with LSPosed `XSharedPreferences` for multi-user-safe settings access.
- Changed the Recording API override to return before the original Google Play services query.
- Added one-time configuration diagnostics to the LSPosed log.

## 2.0.0 - 2026-09-29

- Split the module into independent SDK-gate and Recording API step hooks.
- Added an in-app settings screen for enabling each hook and selecting the returned step count.
- Kept the Recording API hook available on Android 14 and later.
- Replaced the final `HourlyStepCountCollectionProto` without modifying Google Play services data.

## 1.0.0 - 2026-09-29

- Added the Android 13 Health Connect compatibility hooks for Pikmin Bloom 153.0.
- Kept the real SDK level intact so AndroidX can select the standalone APK provider.
- Renamed the module package to `com.lokey0905.pikminfixhca13`.
- Replaced repository-local signing credentials with optional user-local Gradle properties.
- Added open-source-oriented build, compatibility, and static-analysis documentation.
