# Feature Parity & Recorded Exceptions (§0.1)

Development order: **Android first → iOS** (§0.1 #7).

## Feature Status Matrix

| Feature | Spec § | Android | iOS | Notes |
|---|---|---|---|---|
| Project skeleton, CI, shared artifacts | §12 | Fase 0 (Done) | Fase 0 (Done) | — |
| OAuth 2.0 + PKCE + Multi-account | §2, §11 | Fase 1 (Done) | Fase 1 (Done) | — |
| ContentKit (HTML, OptOut, Clustering, ThreadSplitter) | §7, §10 | Fase 2 (Done) | Fase 2 (Done) | — |
| Following Red List & Digest Pipeline (Mock) | §7 | Fase 3 (Done) | Fase 3 (Done) | — |
| Self-hosted LLM + ModelStore | §6.3, §6.4 | Fase 4 (Done) | Fase 4 (Done) | Benchmarks on physical Moto G56 / Galaxy S25 Plus / iPhone 15 pending |
| System LLM Engine (Gemini Nano / Foundation Models) | §6.2 | Fase 5 (Done) | Fase 5 (Done) | Android ML Kit GenAI artifact gated on §3.2 audit |
| Thread View, Interactions, Notifications, Search, Profiles | §5.1 | Pending Fase 6 | Pending Fase 6 | — |
| Compose, Media, Long-Thread Posting | §5.1, §10 | Pending Fase 7 | Pending Fase 7 | — |
| Settings, i18n (en, pt-BR), A11y, Store Readiness | §13, §14 | Pending Fase 8 | Pending Fase 8 | — |

## Recorded Platform Exceptions

| Feature | iOS | Android | Reason | Owner Decision Date |
|---|---|---|---|---|
| UI toolkit | Stock SwiftUI | Stock Jetpack Compose + Material 3 (+ Coil for remote images) | Platform UI toolkit (§0.1 #4, §8) | 2026-12-10 |
| Self-hosted LLM runtime | MLX (`mlx-swift-lm`) | `llama.cpp` (JNI, GGUF) | Platform GPU/CPU runtime (§0.1 #4, §6.3) | 2026-12-10 |
| System LLM engine | Apple Foundation Models | Gemini Nano (ML Kit GenAI, pending §3.2 audit) | OS-provided model (§0.1 #4, §6.2) | 2026-12-10 |
| Secure token storage | Keychain | Android Keystore (AES-GCM) | Platform secure storage (§0.1 #4, §9) | 2026-12-10 |
