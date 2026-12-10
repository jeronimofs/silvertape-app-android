# Architectural & Implementation Decisions

## 2026-12-10 — Initial project setup (Fase 0)
- **Application ID:** `br.dev.jeronimo.silvertape` (owner-confirmed; shared base identifier with iOS bundle ID).
- **Physical test devices:** Motorola Moto G56 (Tier A) and Samsung Galaxy S25 Plus (Tier B / potential Tier C).
- **SDK targets:** `minSdk = 31` (Android 12), `compileSdk = 35`, `targetSdk = 35`.
- **Module split:** `fediverse-kit` and `content-kit` are pure Kotlin/JVM modules (`kotlin("jvm")`) with no Android dependencies so they build and test fast in CI. `summarization-kit` is an Android library (`com.android.library`) to host JNI (`llama.cpp`) and optional ML Kit GenAI later, enforced free of networking dependencies via `verifyNoNetworkDependencies`.
- **Warnings policy:** `allWarningsAsErrors = true` enabled for all Kotlin subprojects.
