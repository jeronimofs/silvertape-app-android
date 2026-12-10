# Contributing to SilverTape (Android)

Thank you for your interest in contributing to SilverTape!

## Commercial distribution & Contributor License Agreement (CLA)

SilverTape's source code is licensed under the **PolyForm Noncommercial License 1.0.0** (see [LICENSE](LICENSE)). However, the copyright holder (Jerônimo Fagundes da Silva) distributes and sells the official binary on Google Play.

Because of this, **every pull request MUST include the following statement** in its description (or in a signed commit/comment):

> I certify that I have the right to submit this contribution, and I grant Jerônimo Fagundes da Silva a perpetual, worldwide, non-exclusive, royalty-free, irrevocable license to use, modify, distribute, and sublicense my contribution commercially (including on Google Play and the App Store) under any license, including proprietary terms.

Pull requests without this grant cannot be merged.

## Rules for contributors

1. **Android-first & Feature Parity (§0.1):** Every feature is developed and tested on Android first, then mirrored to [silvertape-app-ios](https://github.com/jeronimofs/silvertape-app-ios). Changes to shared artifacts (`shared/`) must be kept identical across both repositories.
2. **Permissive dependencies only (§3.2):** No GPL, LGPL, AGPL, MPL, or non-commercial dependencies.
3. **Stock Material 3 UI only (§8):** No custom-drawn UI or third-party UI libraries (other than the documented Coil exception for remote images).
4. **Zero warnings & lint clean:** All code must pass `./gradlew test lintDebug verifyNoNetworkDependencies`.
5. **License header:** Every source file must start with the standard PolyForm Noncommercial header.
