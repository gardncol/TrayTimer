# TrayTimer Agent Notes

Project: TrayTimer (Android clear-aligner wear tracker, Kotlin + Jetpack Compose).
This file records standing instructions and lessons from previous sessions so future work avoids repeating mistakes.

> **Public repository notice:** This file and the rest of the repository are public.
> Never add secrets, private keys, passwords, tokens, personal paths, machine names,
> account details, device identifiers, or real user data to this file or any tracked file.

## 1. Standing user instructions

- **Publish an APK release after every app change.**
  - Before pushing: build **both** flavors, run tests, update docs/version.
  - Bump `versionCode` by 1 and the patch `versionName` in `app/build.gradle.kts`
    (currently around `versionCode = 11`, `versionName = "1.0.10"`).
  - Update the version/features in `README.md` when behavior changes.
  - Commit to `main` and push. The GitHub Actions release workflow publishes the APK automatically.
  - **Do not stop at "changes are local".** Verify the workflow succeeded and the release assets exist.
  - If a push is rejected, fetch and rebase onto the remote (preserve remote edits); never force-push.
- **TODO.md workflow:** issues are added under `TODO.md`. Work through them, test the behavior,
  mark completed items `[x]` (including sub-items; leave genuinely blocked items unchecked),
  update README/version, commit, push, and release.
- **Ask questions when a TODO request is ambiguous** rather than guessing major behavior.
- **Do not claim something was tested, pushed, or released unless it actually was.**
  Verify with build output, device testing, GitHub run/release checks, and APK inspection.
- Keep the working tree clean and commits focused; commit messages summarize the user-facing
  changes and end with `; vX.Y.Z` (e.g. `Fix ...; v1.0.11`).

## 2. Public repository security rules

- Treat everything committed as public forever, including commit messages, docs, comments,
  tests, and build scripts. Never commit secret values or sensitive personal information.
- **Never commit** keystores, passwords, signing material, access tokens, API keys, `.env` files,
  `local.properties`, private URLs, SSH keys, database dumps, photos, or raw user/treatment data.
- **Signing secrets live only in GitHub Actions encrypted secrets** (and outside the repo on
  release machines). Never hardcode them, log them, echo them, or paste them into docs/issues/PRs.
  Use environment variables or CI secret injection. Do not run commands that print sensitive env values.
- Keep `local.properties`, `*.jks`, `*.keystore`, build outputs, and logs git-ignored. Check
  `git status` and `git diff --cached` before every commit.
- Use generic placeholders in docs/scripts (`$JAVA_HOME`, `$ANDROID_HOME`, `<repo-root>`,
  `$TMPDIR`) rather than contributor-specific paths or machine names.
- Do not embed real session data, wear-time history, appointment/health details, or user photos
  in fixtures, screenshots, logs, issues, or docs. Use synthetic test data.
- If a secret is ever committed: treat it as compromised, rotate/revoke it, and inform the
  maintainer. Removing it in a later commit does not remove it from git history.
- Do not add network access, telemetry, trackers, ad SDKs, or new sensitive permissions without
  explicit maintainer approval. TrayTimer is intentionally offline/local-first (see section 4).
- Release APKs go out through the signed GitHub Actions workflow only. Do not upload locally
  signed APKs, keystores, or debug builds to public releases.

## 3. Environment and build commands

Use JDK 17 and Android SDK platform/build-tools 35. Set paths from your own environment:

```bash
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/build-tools/35.0.0:$PATH"
```

`local.properties` should point at the local SDK and is git-ignored. Do not commit it.

```bash
# From the repo root
./gradlew assembleStandardDebug assembleDevDebug testStandardDebugUnitTest --console=plain
```

- Release builds are `assembleStandardRelease assembleDevRelease` (handled by the workflow).
- Debug APKs:
  - `app/build/outputs/apk/standard/debug/app-standard-debug.apk` (`com.traytimer`)
  - `app/build/outputs/apk/dev/debug/app-dev-debug.apk` (`com.traytimer.dev`, installs alongside)
- Run `git diff --check` and inspect `git status --short` before committing.
- Emulator smoke tests (when an AVD is available):

```bash
emulator -avd <avd-name> -no-window -no-audio -no-boot-anim \
  -gpu swiftshader_indirect -accel on -no-snapshot -memory 4096 \
  > "$TMPDIR/emulator.log" 2>&1 &
adb wait-for-device
```

- Install the **dev** APK when smoke-testing `com.traytimer.dev/com.traytimer.MainActivity`
  (e.g. `adb install -r app/build/outputs/apk/dev/debug/app-dev-debug.apk`).
  Check `adb devices` first; a running emulator is not guaranteed. Clean up temporary test
  notifications/settings if they affect later tests.
- Compilation alone is not enough for UI/reminder/widget changes. Prior sessions caught real
  crashes/bugs only through emulator smoke tests (`uiautomator dump`, `adb logcat`, taps/deep
  links, alarm broadcasts). Verify at least the affected user flow when feasible. Redact any
  personal data from logs before sharing or committing them.

## 4. Release and signing workflow (critical)

The GitHub Actions workflow is `.github/workflows/release.yml`:

- Triggered by any push to `main` (and `workflow_dispatch`).
- Runs `assembleStandardRelease assembleDevRelease`, then creates tag/release
  `v<versionName>-build.<run_number>` with:
  - `TrayTimer-<version>-standard.apk`
  - `TrayTimer-<version>-dev.apk`
- **Signing must never change without maintainer approval.** Earlier releases generated a new
  debug key per CI run, so Android rejected updates with "error occurred"/"App not installed".
  Releases are now signed with a stable release key supplied through GitHub Actions encrypted
  secrets (names are declared in the workflow; values must never be committed or logged).
  - Do not switch release builds back to debug signing or create/rotate a key casually.
  - Keep keystore files and passwords out of the repo and out of documentation.
- In `app/build.gradle.kts`, keep release signing driven by the CI environment variables;
  local debug builds can still be debug-signed.
- Workflow SDK setup: `android-actions/setup-android@v3` must keep `packages: "platform-tools"`;
  the default `tools` package was removed and broke the first workflow. The workflow then
  installs `platforms;android-35` and `build-tools;35.0.0` with `sdkmanager`.

After pushing a release:

```bash
sleep 6
gh run list --limit 2
gh run watch <run-id> --exit-status --interval 10
gh release list --limit 2
gh release view <tag> --json tagName,url,assets
```

Verify the actual published APK, not just a green workflow (a previous release looked suspicious
because APK sizes matched the prior release). Download to a temporary directory, not the repo:

```bash
tmpdir=$(mktemp -d) && cd "$tmpdir"
gh release download <tag> -p "TrayTimer-<version>-standard.apk" -D . --clobber
"$ANDROID_HOME/build-tools/35.0.0/aapt2" dump badging TrayTimer-<version>-standard.apk \
  | grep -E "^package:|application-label:"
"$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --print-certs \
  TrayTimer-<version>-standard.apk | grep "SHA-256"
```

Verify the version matches `app/build.gradle.kts` and the certificate fingerprint matches the
expected stable release key (compare locally; do not commit private signing details).

## 5. Product constraints that override the PRD

`TrayMinder_PRD.md` / `TrayMinder_PRD.html` are historical reference documents for the original
commercial app, not the current spec. Parts were deliberately changed or removed. Do not
reintroduce removed features unless explicitly asked:

- **Offline/private:** no `INTERNET` or `ACCESS_NETWORK_STATE` permission, no network calls, no
  update checker, no remote brand loading (brands come from bundled `assets/brands.json`), no
  social-media/external links, no analytics beyond the local Logcat facade.
- **No TrayMinder+ / paywall / subscription / ads / cloud backup / backup ID.** All data is local
  Room + DataStore. Do not add account/login/cloud/sync surfaces.
- **No "Dr. Bailey" or user-count claims** in UI copy.
- **Naming:** app/package is **TrayTimer**, not TrayMinder. Package IDs:
  `standard` = `com.traytimer` (label TrayTimer), `dev` = `com.traytimer.dev` (label TrayTimer Dev).
  Never hardcode package strings if `${applicationId}` can be used (e.g. FileProvider authority
  uses `${applicationId}.fileprovider`). PRD filenames still say TrayMinder.
- `minSdk = 26`, target/compile SDK 35, JDK 17. The earlier `com.invisatime` package conflicted
  with the Play Store app and `minSdk 29` excluded Android 8/9; keep the two flavors and minSdk 26.
- App is deliberately vibecoded and personal; don't present it as medically validated or
  production-audited.

## 6. Architecture and invariants to preserve

- Single source of truth = timestamped `OutSession` rows (`endEpoch == null` means currently out).
  Wear/out time, calendar, stats, reminders all derive from this; do not create parallel timer state.
- Pure domain logic lives in `core/logic/` (`DayMath`, `PlanEngine`, `StatsCalc`, `ReminderCadence`)
  and is unit-tested in `app/src/test/kotlin/com/traytimer/CoreLogicTest.kt`. Add tests when
  changing plan/day/stat math.
- `core/TimerActions.kt` centralizes background timer start/stop/toggle and put-back choice. Use it
  for widgets/tile/NFC/notifications rather than calling `TimerRepository.toggle()` alone; it
  updates DataStore reminder flags, reschedules alarms, pushes widgets, and refreshes Live Updates.
- `core/Graph.kt` is the service locator; `Application` (`TrayTimerApp`) initializes it. Keep
  Room/DataStore writes off the main thread appropriately; use `SettingsStore.updateAwait` when
  subsequent code needs the written value.
- Timer UI semantics:
  - Trays in = wearing (blue/teal); trays out = timer running (red).
  - Adjust timer changes remaining duration but preserves original out start. "No reminder" must
    persist as `putBackDecided = true` + `putBackAtEpoch = 0` and cancel the alarm;
    `AlarmScheduler.rescheduleAll` must honor that instead of re-adding the default.
  - "Edit start" shifts the running out start and any reminder/countdown with it.
  - Accidental-tap confirmation must derive both title and action from the pending action (old
    bug: said "Stop the timer?" when it was actually starting).
  - Brushing mode: 2-minute full-screen countdown, marks trays out at start and back in on
    completion; cancelling leaves them out and restores the previous reminder choice. While
    `brushingUntil` is in the future, suppress put-back re-alerts/ringing (but not other reminders).
- Treatment plan invariants:
  - Build a plan anchored at the chosen **current aligner** and start date, not tray 1 (old bug
    produced 256 days left when starting on tray 32).
  - Planned dates never auto-activate the next tray. The active aligner advances only on a logged
    switch; overdue/un-switched plan stays current and reminders still target the real next switch.
  - Logged switches record exact timestamps: previous aligner ends and new aligner starts at the
    same instant; wear time for the new aligner begins then, not at midnight. Support backward
    switches and rebuilding with a custom current start + future switch weekday.
  - Calendar badges show planned switch days; calendar day details show logged switch events.
  - Use `PlanEngine` helpers (`currentTray`, `currentIndex`, `effectiveStart`,
    `effectiveEndInPlan`, `logSwitch`) and keep tests updated.
- Reminders/alarms:
  - `AlarmScheduler.rescheduleAll` rebuilds every alarm from persisted facts (open session, plan,
    appointments, selfie, DST). Call it after any timer/plan/settings mutation that affects
    reminders. Changing reminder time/toggles must reschedule immediately, not only on app restart.
  - Put-back decision is tied to the session start (`PUT_BACK_SESSION_START`); stale decisions from
    previous sessions must not apply. Snoozes are tied to the triggering aligner; a switch must
    clear stale snoozes.
  - Put-back cadence: re-alert every 5 min for first 30 min, then every 15 min (`ReminderCadence`).
    Notification actions: Start wearing / Add 5 min / Add 10 min.
  - Full-screen alarm: `AlarmActivity` + `AlarmRingingService`; needs `USE_FULL_SCREEN_INTENT`,
    lock-screen flags, and optional `SYSTEM_ALERT_WINDOW` for taking over while another app is
    active. Mute button and volume-down stop ringing but keep the screen visible; volume-up/unmute
    restores.
  - Custom alarm sound: Android notification channels keep their sound once created, so use a
    per-sound channel ID (`Channels.alarmChannelId`/`ensureAlarmSound`) and fall back to the
    default alarm if a stored sound file disappeared. Never mutate a channel's sound in place.
  - Tray-change reminder fires on the planned change day at the configured time (not a day early);
    overdue re-nudges next day. Notification + in-app popover (Change now / Later).
- UI/Android pitfalls from prior sessions:
  - Compose screens must apply proper scaffold/system-bar padding (camera/day screens previously
    hid controls under bars) and use a matching theme/window background (old dark XML window
    background + light Compose caused black-on-dark text).
  - `goAsync()` is only valid in `BroadcastReceiver.onReceive`, never inside
    `AppWidgetProvider.onUpdate` (caused a crash). If doing async work in a receiver, wrap it once
    in `onReceive` and finish in `finally`.
  - Widgets need live state updates; use `WidgetRefresher.pushAll(context)` after timer/plan
    changes. The medium widget uses a `Chronometer` with `SystemClock.elapsedRealtime()`-based
    base values so it ticks without broadcasts. Both widgets reflect in/out via icon, colours and
    background; tapping starts/pops reminder dialog or stops via `WidgetToggleActivity`.
  - Compose `SettingRow` has `onCheckedChange` last so trailing lambdas bind correctly; use named
    `checked =` arguments when needed.
  - Avoid raw `/*` sequences inside KDoc/comments (Kotlin nests block comments and failed
    compilation).
  - Export/import ZIP streams: don't close the input stream before reading the ZIP (old import
    bug). Read fully inside `use`, then parse.
  - Alarm notification content intent should open `AlarmActivity`, not `MainActivity`.
  - NFC tags toggle trays via foreground dispatch while app is open and `NfcToggleActivity` for
    background scans; `nfc_tech_filter.xml` needs one `<tech-list>` per technology (a single list
    requiring all tech won't match tags). Guard against duplicate handling on activity recreation.
    Respect `nfcToggleEnabled`.

## 7. Practical checklist for a TODO round

1. Read `TODO.md`; identify ambiguous items and ask if needed.
2. Read existing code and related pure logic before editing; keep changes consistent with existing
   patterns and Compose Material3.
3. Implement all requested items; update strings/resources if adding UI.
4. Add/adjust unit tests for logic changes; run both builds + tests.
5. Smoke-test affected flows on emulator when behavior/UI/reminders/widgets/NFC changed; inspect
   logcat for crashes.
6. Mark completed TODO items `[x]`; update `README.md` (features, permissions, version line).
7. Bump `versionCode` +1 and `versionName` patch in `app/build.gradle.kts`.
8. `git diff --check`, review staged changes for secrets/personal data, commit, push to `main`.
9. Wait for the Release APK workflow; verify release tag/assets/version/signature and report the
   release URL + APK names. If workflow fails, inspect logs, fix, and re-run/push.
