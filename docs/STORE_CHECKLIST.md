# Google Play Store Submission Checklist (§13 & §14)

Application ID: `br.dev.jeronimo.silvertape`  
Target Pricing: Paid (`US$ 0.99–1.00`, no ads, no IAP, no telemetry)

## 1. Data Safety & Privacy
- [x] `PRIVACY.md` published and matches app behavior (no data collected or shared with third parties).
- [x] `android:allowBackup="false"` and `network_security_config.xml` (cleartext disabled) configured.
- [x] OAuth tokens encrypted at rest using Android Keystore (`AES/GCM/NoPadding`).
- [x] No analytics, crash-reporting, ad, or telemetry SDKs included.
- [ ] Play Console Data Safety form filled as **No data collected / No data shared**.

## 2. UGC & Moderation Compliance
- [x] In-app Report (`POST /api/v1/reports`), Mute, Block, and Domain Block implemented.
- [x] Moderation & UGC contact visible in Settings -> About & Compliance.
- [ ] Content rating questionnaire completed in Play Console (Social / UGC).

## 3. Technical & Build Requirements
- [x] `minSdk = 31` (Android 12+), `arm64-v8a` ABI + 16 KB page-size alignment.
- [x] `./scripts/audit.sh` and `./gradlew test lintDebug verifyNoNetworkDependencies` passing.
- [ ] Physical device verification completed on **Motorola Moto G56** (Tier A) and **Samsung Galaxy S25 Plus** (Tier B/C), recorded in `docs/BENCHMARKS.md`.
- [ ] Network proxy audit (`mitmproxy` / Charles) verified: only user-chosen Fediverse instances and model download host contacted.
- [ ] Signed release AAB generated with Play App Signing key.
