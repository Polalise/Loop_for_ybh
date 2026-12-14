# Testing the project

Loop Habit Tracker has a fairly large number of automated tests to reduce the chance of bugs being silently introduced in our code base. The tests are divided into three categories:

- **Unit tests:** These tests run very quickly on the developer's computer, inside a JVM, and do not need an Android emulator or device. They typically test the correctness of core functions of the application, such as the computation of scores and streaks.
- **Instrumented tests:** Run these on a disposable Android emulator. _Medium_ instrumented tests are still quite fast to run, since only individual classes are tested. The app itself does not need to be launched. Examples include _view tests_, which render our custom views on the device and compare them against prerendered images. _Large_ instrumented tests launch the application on an Android emulator and interact with it by touching the screen, much like a regular user.

## Running unit tests

Run `./gradlew test` or right-click a test class or method in Android Studio and select its Run action. See the [project README](../README.md#검증) for the JVM commands used in CI.

## Running instrumented tests

Start a clean, disposable emulator dedicated to this run. From the repository root, run `adb devices -l` and proceed only when the intended emulator is the sole listed target and its state is `device`. Confirm the AVD name against the emulator you started with `adb -s emulator-5554 emu avd name`, substituting the serial shown by `adb devices -l`. Verify the target again before each test run. Connected tests can clear data and uninstall the test app, and some tests disconnect it from the PC server.

Use the [quality init script](../tools/interaction-quality.init.gradle) on every connected run. It sets the debug app ID to `org.isoron.uhabits.quality`. Gradle installs that app and the `org.isoron.uhabits.quality.test` test APK, which uses `androidx.test.runner.AndroidJUnitRunner` and targets the `.quality` app.

Run a focused test first. This PowerShell example selects one method from `TodayFlowTest`.

```powershell
.\gradlew.bat -I tools/interaction-quality.init.gradle :uhabits-android:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=org.isoron.uhabits.acceptance.TodayFlowTest#checkShowsLoadingAndIgnoresTapUntilNewDateLoads'
```

For the full suite, use the README command. Use an isolated test PC server with synthetic data for scenarios that exercise PC sync. On macOS or Linux, use `./gradlew` in either command.

```powershell
.\gradlew.bat -I tools/interaction-quality.init.gradle :uhabits-android:connectedDebugAndroidTest
```

The legacy `build.sh android-tests` and `android-tests-parallel` paths use APKs built without the init script and hard-code the `org.isoron.uhabits.test` runner package. Without the init script, the debug APK targets `org.isoron.uhabits.ybh`. Use the Gradle commands above for Loop instrumentation.

## Reviewing rendering failures

Match the recorded emulator API, density, locale and fixture settings when comparing renders. `BaseViewTest` writes the actual and expected images to the target app's `test-screenshots` directory on a render mismatch. The connected Gradle command does not run the legacy script's screenshot pull. Collect and compare the two images as diagnostic evidence.

Update only the specific baseline image approved after review. Keep the seven statistics card and Canvas baselines under the existing decision. The HistoryWidget update was approved separately for one PNG. See the [P2 rendering decisions](STATUS.md#5번-완료-판정).
