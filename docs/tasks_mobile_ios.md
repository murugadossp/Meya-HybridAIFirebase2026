# TrueCost: iPhone tasks

**Scope:** iPhone app (SwiftUI, iOS), Firebase AI Logic hybrid with Apple Foundation Models on-device, Apple Vision OCR for screenshots.
**Status:** Not started. This is a stretch goal. It runs only after the web app's core works.
## Platform constraints (Firebase iOS docs, checked 25 Nov)

- **Text only on-device.** Apple's on-device model accepts text input only. Images and PDFs must be converted to text (Apple Vision OCR) before any model call.
- **4,096-token limit on-device** (about 3,000 English words). Longer offers must be split into chunks (see I16).
- **Apple Intelligence must be enabled** on the device. The app can't trigger the model download.
- **Foreground only.** On-device inference stops when the app is backgrounded.
- **Firebase SDK 13.x**, added through Swift Package Manager. The SDK's `HybridModel` (12.13 to 12.x) was removed in 13.0, so the iOS app does the hybrid itself: Apple Foundation Models on-device first, and `GenerativeModel` through Firebase AI Logic for the cloud, only after the user approves a masked preview. (`GeminiLanguageModel`, the Foundation Models plug-in, needs iOS 27 and a newer compiler.)
- **Structured output** is listed as supported on-device, but the docs say the iOS guide is still "coming soon". Treat it as unproven until I5 passes.
- **Count tokens shouldn't be relied on** for hybrid. Do chunking by word count, not by calling a token counter.
- **App Check is enforced by default** for AI Logic (since 2 Nov 2026). The simulator needs the debug provider.
- **Experimental.** The docs say this feature has no SLA and may change, so keep the iOS demo optional.

**Checkpoint:** Go/no-go on **27 Nov**. If no-go, submit web only and list iOS as future work.
**Deadline:** Same as web. Submission by 30 Nov afternoon IST. Hard cutoff 1 Dec 2026, 3:30 AM IST.

**Status key:** ✅ done · 🟡 in progress · ⬜ not started · 🔴 blocked

## Summary

| ID | Task | Status | Due | Depends on |
|---|---|---|---|---|
| I1 | Device and OS check (iPhone 15 Pro Max) | ⬜ | 26 Nov | — |
| I2 | Apple Intelligence enabled and model available | ⬜ | 26 Nov | I1 |
| I3 | Xcode project and Firebase SDK (SPM) | ⬜ | 26 Nov | I1 |
| I4 | Firebase config and App Check for iOS | ⬜ | 26 Nov | I3, W5 |
| I5 | Proof: one call, Apple on-device, schema JSON | ⬜ | 27 Nov | I2, I4 |
| I6 | **Go/no-go decision** | ⬜ | 27 Nov | I5 |
| I7 | Money logic port (paise, tests) | ⬜ | 28 Nov | I6, W3 |
| I8 | Scan screen (paste text and camera) | ⬜ | 28 Nov | I6 |
| I9 | Apple Vision OCR to text | ⬜ | 28 Nov | I8 |
| I10 | Reveal screen and evidence list | ⬜ | 28 Nov | I7 |
| I11 | Mode selector and consent (Private, Smart, Cloud) | ⬜ | 29 Nov | I10 |
| I12 | Offline demo on device | ⬜ | 29 Nov | I11 |
| I13 | Screen styling to DESIGN.md (mobile theme) | ⬜ | 29 Nov | I10 |
| I14 | Demo clip for iPhone (optional, for the video) | ⬜ | 29 Nov | I12 |
| I15 | README section for iOS | ⬜ | 29 Nov | I12 |
| I16 | Chunking for offers over the on-device limit | ⬜ | 28 Nov | I9 |

## Task detail

### I1. Device and OS check ⬜
- Confirm the iPhone 15 Pro Max runs the iOS version the Firebase Apple hybrid SDK requires.
- Check the minimum version in the Firebase docs before starting. Note the exact versions in the README.
- **Acceptance:** written note of the OS version and SDK version used.

### I2. Apple Intelligence enabled ⬜
- Settings > Apple Intelligence & Siri: on. Model downloaded.
- Note: Apple's on-device language support does not include Indian languages. Test in English only.
- **Acceptance:** Apple Intelligence shows as ready on the device.

### I3. Xcode project and SDK ⬜
- New SwiftUI app, `truecost-ios`, in `truecost/ios/`.
- Add Firebase via Swift Package Manager (SPM), at the version required for hybrid inference. Do not use CocoaPods.
- **Acceptance:** app builds and runs on the simulator; Firebase imports.

### I4. Firebase config and App Check ⬜
- Add `GoogleService-Info.plist` from the same Firebase project. **Do not commit it** if it contains keys you'd rather keep private. Add to `.gitignore`.
- App Check is enforced by default for AI Logic. Initialise `AppCheckDebugProviderFactory` before `FirebaseApp.configure()` for simulator runs. Copy the token from the Xcode console (`App Check debug token`) and register it under the iOS app in App Check > Apps > Manage debug tokens.
- Before release, register a production attestation provider (App Attest). Never ship the debug provider.
- **Acceptance:** App Check verifies the debug build; no 401 from AI Logic.

### I5. Proof: one call, Apple on-device, schema JSON ⬜
- Smallest possible test: one hard-coded gym offer string (text only, no image), one call through a `HybridModel` with the on-device model as primary and the cloud model as secondary, the same `offer.schema.json` as the web app.
- Check that the response is valid JSON matching the schema, with no extra keys.
- Record the source (`inferenceSource`) and time taken.
- **Acceptance:** valid JSON returned with the on-device source, with the fields from the schema.

### I6. Go/no-go decision ⬜
- **Go if:** I5 returns schema-valid JSON on device, and the time is reasonable (a few seconds).
- **No-go if:** structured output fails, Apple Intelligence isn't available on the device, or App Check can't be set up in time.
- Record the decision in the README and in this file.
- **Acceptance:** decision recorded on 27 Nov.

### I7. Money logic port ⬜
- Port `finance.js` to Swift: integer paise, tax on the base only, early-cancellation fee kept out of the total.
- Port the tests. Same expected total: 1414584 paise.
- **Acceptance:** Swift tests produce the same numbers as the web tests.

### I8. Scan screen ⬜
- Paste text, or pick a photo. Mode selector at the top (Private is the default).
- Layout follows DESIGN.md mobile theme. Primary button in the bottom third.
- **Acceptance:** runs on the simulator with the gym offer pre-loaded.

### I9. Apple Vision OCR ⬜
- **Required, not optional:** on-device accepts text only, so the photo must become text before the model call.
- Photo to text using Vision's text recognition. Keep the text and its position for evidence highlighting if time allows.
- **Acceptance:** a printed offer photographed on the device produces readable text that matches the source.

### I10. Reveal screen and evidence ⬜
- Real cost, the ₹2,000 warning, the source badge, and the evidence list with matched or flagged status.
- Show "Needs your input" when a price is missing.
- **Acceptance:** the same numbers as the web app for the gym offer.

### I11. Mode selector and consent ⬜
- Private: no consent prompt. Smart and Cloud: consent checkbox required before any request.
- Badge shows the real source from the SDK.
- **Acceptance:** Smart and Cloud do not run without consent.

### I12. Offline demo on device ⬜
- Model downloaded, phone in airplane mode, Private scan works.
- **Acceptance:** video or screenshot of the offline run, with the On-device badge.

### I13. Mobile theme styling ⬜
- Apply DESIGN.md mobile theme: dark tokens, lime primary button, amber for warnings, Dynamic Type, Reduce Motion.
- Test at the largest accessibility text size.
- **Acceptance:** no layout break at the largest text size; no white text on glow green.

### I14. Demo clip (optional) ⬜
- Short phone-screen capture for the video, only if I12 works.
- **Acceptance:** clip under 20 seconds, inserted into the main video.

### I15. README section ⬜
- Setup steps for iOS, OS and SDK versions, go/no-go outcome, and known limits (English only on-device).
- **Acceptance:** a new developer can build the app from the README alone.

### I16. Chunking for offers over the on-device limit ⬜
- Split offer text into chunks under about 2,500 words, at paragraph breaks, so each chunk stays under the 4,096-token limit with the prompt.
- Run each chunk through the model, then merge in code. Keep the first non-null value for each field with its evidence quote. Flag conflicts between chunks as "Needs confirmation".
- For offers that still don't fit, use the cloud model as secondary in the hybrid model, with consent.
- **Acceptance:** a 3,000-word test offer returns the same total as the web app on the same text.

## Risks

- **Apple structured output is unproven.** This is the main reason for the 27 Nov checkpoint. Don't start I8 onward until I6 is go.
- **Apple Intelligence language support:** no Indian languages on-device. Keep the iOS demo to English.
- **Time:** if I6 is no-go, don't spend the remaining days on iOS. Put the time into the web demo.
- **App Check for iOS** is a separate setup from web. Budget time for it.
- **Text only on-device** means OCR accuracy directly limits extraction. Test OCR on the test-image set before relying on it.
- **Experimental SDK.** Breaking changes are possible. Pin the SDK version in the README.
