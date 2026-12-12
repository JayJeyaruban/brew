# brew

Contributor guide: see `CONTRIBUTING.md` (validation, style/formatting workflow, PR guidance, and commit message conventions).

The current development entry point is a persisted, definition-driven calculator
slice. See [`docs/runtime-slice.md`](docs/runtime-slice.md) for its architecture,
verification commands and intentional limits.

## Prerequisites

- JDK 17
- Git
- Android Studio (recommended for Kotlin Multiplatform and Android workflows)
- Xcode / Apple iOS toolchain installed on macOS (required for iOS targets)

Use the Gradle wrapper (`./gradlew`) instead of a system Gradle install.

## Getting Set Up

1. Clone the repository.
2. Open the project in Android Studio or IntelliJ IDEA.
3. Let Gradle sync and download dependencies.
4. Verify Gradle works:
   - `./gradlew help`
   - or `./gradlew tasks`
5. Run Android or iOS to confirm your local setup. JVM is a runtime test harness.

If you plan to work on iOS, make sure the Apple iOS toolchain is installed.
In the current workflow, you can test/run iOS from Android Studio; opening the project in the Xcode app is optional.

### Android
To run the application on an Android device/emulator:  
 - Open the project in Android Studio and run the imported Android run configuration  

To build a debug APK:  
 - Run `./gradlew :androidApp:assembleDebug`  
 - Find the `.apk` file in `androidApp/build/outputs/apk/debug/androidApp-debug.apk`  

### iOS
To run the application on iPhone device/simulator:  
 - Run from Android Studio in the current workflow (with Xcode / Apple iOS toolchain installed on macOS)  
 - Or open `iosApp/iosApp.xcodeproj` in Xcode and run standard configuration  

### Runtime checks

Run `./gradlew :runtime:jvmTest` for real QuickJS and SQLite checks.
On macOS, also run `./gradlew :runtime:iosSimulatorArm64Test :sharedUI:iosSimulatorArm64Test`.

The previous web experiment's source remains in the repository but is not an active build target.
