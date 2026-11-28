# Meya / TrueCost Android

Native Android application (Kotlin + Jetpack Compose + Material 3) implementing all **19 mobile screens** from `docs/product_v2.html` with **Firebase AI Logic Hybrid Inference** (`firebase-ai` + `firebase-ai-ondevice`).

## Architecture & Hybrid AI

| Mode | Firebase AI Logic `InferenceMode` | Behavior |
|---|---|---|
| **Private** | `InferenceMode.ONLY_ON_DEVICE` | Runs locally on Gemini Nano (Android AICore). Nothing leaves the phone. |
| **Smart** | `ONLY_ON_DEVICE` → Consent → `ONLY_IN_CLOUD` | Starts on-device; pauses for the masked-text Consent sheet before any cloud send. |
| **Cloud / Deep Audit** | `InferenceMode.ONLY_IN_CLOUD` | Uses `GenerativeBackend.agentPlatform()` with `useLimitedUseAppCheckTokens = true` and fallback chain `gemini-4-hydrogen` → `gemini-3.8-flash` → `gemini-3.5-flash-lite`. |

- **Money math in Kotlin only**: Integer paise (`Long`) with half-away-from-zero rounding matching iOS and Web.
- **Evidence-led**: Every extracted term is verified against verbatim source quotes (`TermsSanitizer` + `Finance.matchEvidence`).
- **Privacy**: `PersonalInfoRedactor` masks names, phones, emails, PAN, Aadhaar, and account numbers before any cloud approval; `PromptInjectionFilter` strips adversarial offer text.

## Firebase Setup (Optional for Demo, Required for Live Cloud AI)

The app builds and runs all 19 screens without `google-services.json` (using on-device/sample mode). To enable live Firebase AI Logic cloud inference:

1. Ensure Firebase AI Logic is provisioned in your Firebase project:
   ```bash
   npx -y firebase-tools@latest init ailogic
   ```
2. Register an Android app with package name `com.meya.truecost` in the Firebase Console and download `google-services.json` into `android/app/google-services.json` (git-ignored).
3. For App Check on emulators/debug builds, copy the debug token printed in Logcat, register it in **Firebase Console → App Check → Apps → Manage debug tokens**, and optionally persist it in git-ignored `android/local.properties`:
   ```properties
   APP_CHECK_DEBUG_TOKEN=<your-debug-token>
   ```

## Build & Test

Open `android/` in **Android Studio** (AGP 9.5.3, Gradle 9.6.0, Kotlin 2.4.0, compileSdk 35/37) or run the checked-in Gradle wrapper directly:

```bash
cd android
./gradlew testDebugUnitTest assembleDebug
```
