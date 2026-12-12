# Fitness Hooks

[繁體中文](README.md) | English

An LSPosed module and companion app for **Pikmin Bloom**. It lets Pikmin read steps from Health Connect on devices where it normally refuses to, and lets you write or override steps yourself.

The app's interface is in Traditional Chinese. Labels below are quoted as they appear, with an English gloss.

| Home | Steps | Walk |
| :---: | :---: | :---: |
| <img src="docs/images/home.png" width="250" alt="Home"> | <img src="docs/images/steps.png" width="250" alt="Steps"> | <img src="docs/images/walk.png" width="250" alt="Walk"> |

## Features

- **Health Connect on Android 13**: Pikmin only uses Health Connect on Android 14 and later. A compatibility hook lets it use the standalone Health Connect app on Android 13 and lower, without faking the Android version.
- **Write steps to Health Connect**: write a step total for the current hour, recorded as a manual entry from Fitness Hooks. Works without LSPosed.
- **Auto walk**: keep adding steps at a walking pace in the background, with no end or up to a target. Works without LSPosed.
- **Recording API override**: when Pikmin measures steps on the phone, replace the step count it receives. Nothing is written anywhere.
- **Standalone Health Connect on Android 14+** (experimental): route Pikmin, Google Fit, and Fitness Hooks to the standalone Health Connect app instead of the one built into Android.

## Requirements

- Android 9 or later.
- Pikmin Bloom. The hooks were written against version 153.0, and the Health Connect checks against 156.0. A later Pikmin release may rename what they hook.
- LSPosed, or a compatible Xposed framework, for the hooks. Writing steps and auto walk work without it.
- On Android 13 and lower, the [Health Connect app](https://play.google.com/store/apps/details?id=com.google.android.apps.healthdata) from Google Play. Android 14 and later have Health Connect built in.

## Installation

1. Download the APK from [Releases](https://github.com/lokey0905/Fitness-Hooks/releases) and install it. If an older build named `com.lokey.pikminhca13` or `com.lokey0905.pikminfixhca13` is installed, uninstall it first so the hooks don't run twice.
2. In LSPosed, enable **Fitness Hooks** and make sure **Pikmin Bloom** and **Fitness Hooks** are in its scope. Fitness Hooks hooks its own app to show whether the module is active and to run its compatibility checks.
3. Open Fitness Hooks and choose a step mode on the **步數** (Steps) page, as described below.
4. Force-stop and reopen Pikmin, and set its step source to match the mode.

Settings are kept per Android user, so set up the module in the same user or profile that runs Pikmin.

## Usage

The app has three pages, **首頁** (Home), **步數** (Steps), and **走路** (Walk), and three toolbar buttons: **開啟 Health Connect** (Open Health Connect), **設定** (Settings), and **關於此 App** (About).

**Home** shows the Android version, whether this device passes Pikmin's Health Connect checks, and whether Google Fit, Health Connect, and Pikmin Bloom are installed. The checks run in Fitness Hooks' own process, so they can't confirm that Pikmin itself is hooked or has its permissions.

### Health Connect mode

Fitness Hooks writes steps to Health Connect, and Pikmin reads them from there.

1. In Pikmin, set the step source to Health Connect, and allow Pikmin to read steps in Health Connect.
2. On Android 13 and lower, turn on **Android 14 SDK 相容模式** (SDK compatibility) below the mode selector. This needs LSPosed. It is on by default when Health Connect is available, and Android 14 and later don't need it.
3. Enter steps and press **寫入步數** (Write steps). The first time, Fitness Hooks asks for permission to write steps.

The number is Fitness Hooks' own total for the current hour, not the day's total. Writing again in the same hour replaces it, and 0 deletes it; a new hour starts from 0. Records from other apps are never touched. Above 50,000 steps the app asks you to confirm, because [Pikmin's seedling FAQ](https://niantic.helpshift.com/hc/zh-hant/23-pikmin-bloom/faq/3343-faq-about-seedlings/) counts at most 50,000 steps a day toward planter-pack seedlings.

A successful write only means the record is in Health Connect. Pikmin needs its own read permission and syncs on its own schedule, and Health Connect may favor other sources when it combines data.

### Recording API mode

Pikmin measures steps on the phone through Google Play services, and Fitness Hooks replaces the count it gets back. This needs LSPosed.

1. In Pikmin, choose phone measurement as the step source.
2. Turn on **覆寫手機測量步數** (Override phone steps), enter a count, and press **儲存步數** (Save steps).

Whenever Pikmin asks for its step history, it gets one entry for the current hour with that count. The count is the hour's total, not an amount added on each query. Nothing is written to Google Play services or Health Connect, and whether Pikmin's servers accept the count is outside what this module can check.

Each mode keeps its own step count. Switching to Health Connect mode turns the override off in Pikmin.

### Auto walk

The **走路** (Walk) page adds steps to Health Connect on its own while you play. It works in Health Connect mode only.

- **持續增步** (Continuous) walks until you stop it. **定量任務** (Target) walks a number of steps or a distance, and stops when it gets there.
- Set the speed with the slider (2–8 km/h). A 0.70 m stride turns it into steps per minute. **走路進階模式** (Walk advanced mode) in Settings lets you type the speed and stride instead. Only steps are written, not speed or distance.
- Once a minute, the walk adds the steps for the time walked to the current hour's total, the same record the Steps page writes. Pausing or stopping writes the partial minute first.
- A notification shows the steps written and the walking time, with pause, resume, and stop buttons. On Android 13 and later the app asks to post notifications; the walk runs even if you decline.
- The Walk page counts each step live while it is on screen. The notification only changes when steps are written.
- The walk keeps the CPU awake so writes keep coming with the screen off, which uses some battery.
- While a walk is running or paused, its settings, the step mode, and the Steps page's input are locked.
- If the write permission is revoked or Health Connect becomes unavailable, the walk pauses and the page explains why. Other failed writes are retried the next minute. If Android stops the app, the walk ends; steps already written stay.

### Standalone Health Connect on Android 14+ (experimental)

This option sends Pikmin, Google Fit, and Fitness Hooks to the separately installed Health Connect app instead of the one built into Android. It has not been verified end to end on a real device.

1. In **設定** (Settings), turn on **啟用實驗性功能** (Experimental features). Then, in Health Connect mode, turn on **使用獨立版 Health Connect（實驗性）** (Use standalone Health Connect) below the mode selector.
2. Install the Health Connect app in the same Android user as Pikmin.
3. In LSPosed, add **Health Connect** (`com.google.android.apps.healthdata`) and **Google Fit** (`com.google.android.apps.fitness`) to the module's scope.
4. Force-stop and reopen Health Connect, Google Fit, and Pikmin. Do this again whenever you change the option.
5. In Android's usage access settings, allow Health Connect. In the standalone Health Connect, allow Fitness Hooks to write steps, and Pikmin to read steps and read in the background.
6. In Google Fit, turn Health Connect sync back on and complete its authorization.

Records and permissions in the built-in Health Connect are not copied over. If the standalone app is missing or fails, operations stop instead of falling back to the built-in one. [docs/STANDALONE_HEALTH_CONNECT.md](docs/STANDALONE_HEALTH_CONNECT.md) explains how the route works and its limits.

**開啟 Health Connect** opens whichever Health Connect is installed. When both are on Android 14+, it lets you choose, and marks the one Pikmin uses with **使用中** (In use). Opening one doesn't change which one is used.

## Update checks

When opened, the app checks the latest stable release on GitHub. If it's newer, the app shows its release notes with a link to the release page; it never downloads or installs anything itself. The request only goes to the public GitHub API and carries no step data, health records, or device identifiers.

## Permissions and privacy

| Permission | Used for |
| --- | --- |
| Health Connect: write steps | Writing steps and auto walk |
| Post notifications | The auto walk notification |
| Foreground service, wake lock | Keeping the auto walk going with the screen off |
| Internet | The update check |

Fitness Hooks never reads health records and uploads nothing. You can revoke its permission, or delete what it wrote, in Health Connect at any time.

## Troubleshooting

- **The app says the module isn't active**: enable it in LSPosed, check its scope, then force-stop and reopen Fitness Hooks.
- **Pikmin doesn't show the steps**: check Pikmin's step source and its read permission in Health Connect. Pikmin syncs on its own schedule.
- **Work profiles and clone spaces**: Health Connect doesn't support work profiles. Clone spaces such as XSpace have not been tested.
- **Logs**: LSPosed logs lines starting with `FitnessHooks:`. With the SDK and Recording hooks on Android 13, they look like this:

  ```text
  FitnessHooks: target loaded; configBridgeHooks=1; sdkHooks=2; standaloneHcHooks=0; stepHooks=1
  FitnessHooks: target config received; saved=true; sdk=true; standaloneHc=false; steps=true; count=6000
  FitnessHooks: config loaded from target storage; sdk=true; standaloneHc=false; steps=true; count=6000
  FitnessHooks: Recording step override active; steps=6000
  ```

## How it works

- **SDK compatibility** makes `FitnessClientHealthConnect.isSupported()` and `FitnessManager.osSupportsHealthConnect()` return true on Android 13 and lower. It keeps the real `Build.VERSION.SDK_INT`, so AndroidX Health Connect still uses the standalone app; faking the SDK level would send it down the Android 14 path instead.
- **The Recording override** answers `FitnessClientRecordingApi.queryStepCounts(int hours, int startTimeSec)` before Pikmin queries Google Play services, with an `HourlyStepCountCollectionProto` holding one current-hour bucket from `RECORDING_API_ON_MOBILE`.
- **Settings reach Pikmin** through a receiver inside its process, protected by a signature permission, and Pikmin keeps them in its own private storage. Pikmin also asks for them when it starts, and the hooks stay off until validated settings arrive.
- **Health Connect writes** use the AndroidX client. Each hour has one record, with a fixed client ID and an increasing version, marked as a manual entry.

[docs/STATIC_ANALYSIS.md](docs/STATIC_ANALYSIS.md) has the evidence behind the hooks, and [CHANGELOG.md](CHANGELOG.md) has the version history.

## Building

Build a debug APK:

```powershell
.\gradlew.bat clean assembleDebug
```

Run the unit tests and lint:

```powershell
.\gradlew.bat testDebugUnitTest lintDebug
```

Build a release APK:

```powershell
.\gradlew.bat clean assembleRelease
```

Release builds are unsigned unless all four signing properties are set in a user-level Gradle properties file, such as `%USERPROFILE%\.gradle\gradle.properties`:

```properties
RELEASE_STORE_FILE=C:/path/to/release.jks
RELEASE_STORE_PASSWORD=your-password
RELEASE_KEY_ALIAS=your-alias
RELEASE_KEY_PASSWORD=your-password
```

`app/libs/xposed-api-stubs.jar` is a `compileOnly` dependency and is not packaged into the APK. Check its origin and license before publishing the repository. Dependency versions are tracked in [the dependency audit](docs/dependency-audit-2026-11-23.md).

## Disclaimer

Fitness Hooks is an independent project. It is not affiliated with or endorsed by Google, Health Connect, Pikmin Bloom, or their rights holders. Use it at your own risk.
