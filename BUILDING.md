# Building SilverTape (Android) for Personal Use

Building and running from source for personal, non-commercial use is permitted under the **PolyForm Noncommercial License 1.0.0** (see [LICENSE](LICENSE)). Distributing or selling the app or any derivative is not permitted.

## Prerequisites
- JDK 17+
- Android SDK (compileSdk 35, minSdk 31)
- Android Studio (current stable) or Gradle CLI

## Steps
1. Clone this repository.
2. (Optional) Override `applicationId` in `app/build.gradle.kts` if you want a custom package name on your device.
3. Build and run unit tests + lint:
   ```bash
   ./gradlew test lintDebug verifyNoNetworkDependencies
   ```
4. Install debug build on a connected physical `arm64-v8a` device:
   ```bash
   ./gradlew installDebug
   ```
