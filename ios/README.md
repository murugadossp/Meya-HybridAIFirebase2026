# TrueCost for iPhone

SwiftUI app, iPhone only, iOS 18 and later. Apple Foundation Models (on-device AI) needs iOS 26 and Apple Intelligence.

## Layout

```
ios/
├── TrueCost.xcodeproj
├── TrueCost/
│   ├── App/          app entry, tabs, app state
│   ├── Models/       offer terms, scan session, tracked commitments
│   ├── Services/     on-device AI, finance maths, evidence checks, OCR, reminders, storage
│   ├── Features/     one folder per screen
│   ├── Theme/        colours, fonts, shared components (docs/DESIGN.md)
│   └── Resources/    assets, fonts, extraction prompt
└── TrueCostTests/    unit tests
```

## What works today

- Read an offer pasted as text, or taken from a screenshot, a PDF or the camera (Apple Vision OCR, on the phone).
- On-device extraction with Apple Foundation Models, using `shared/extraction-prompt.txt`. Answers are only kept where a quote from the offer backs them up.
- Confirm screen asks only about details the offer doesn't state. Nothing is guessed.
- Real cost, hidden costs and evidence, with the same totals as the web app.
- Track a scan as a commitment: payment dates, cancel-by date and local reminders.
- Deep audit: long contracts are read in parts on the phone and compared with the scanned offer.
- Scans and commitments are saved on the phone only, and can be deleted in Settings.

## Cloud setup (Smart scan and Cloud audit)

The cloud path is built and stays off until this app's `GoogleService-Info.plist` is added. Until then Settings shows "Cloud AI: Off" and everything else works on the phone.

1. In Firebase console (project `truecost-dd4a8`) > Project settings, add an **iOS app** with bundle ID `app.bitrig.srividyamurugadoss.truecost`, and download `GoogleService-Info.plist`.
2. Put the file at `ios/TrueCost/Resources/GoogleService-Info.plist`. It is git-ignored.
3. Make sure Firebase AI Logic is enabled for the project (`npx -y firebase-tools@latest init ailogic`; it is already used by the web app).
4. **App Check** (enforced for AI Logic): run a debug build, copy the `App Check debug token` printed in the Xcode/Bitrig console, and register it under Firebase console > App Check > Apps > iOS app > Manage debug tokens. For release builds, enable **App Attest** for the iOS app there. Never commit a debug token. To keep one stable across reinstalls, set it as the `AppCheckDebugToken` environment variable in your own run scheme, not in code.

Cloud models and fallback match the web app (`CloudConfig.cloudModels`). Nothing is sent until the user approves a masked preview.

Builds made with Xcode 27 use Firebase AI Logic's `GeminiLanguageModel` adapter on iOS 27 and later. The cloud path uses Apple's `LanguageModelSession` and the same structured offer result as the on-device path. Older iOS versions and builds made with Xcode 26 use Firebase AI Logic's `GenerativeModel` cloud API. TrueCost chooses the route and asks for approval before a cloud request.

## Not built yet

- Cloud calls have not been run against the live project (needs the steps above).
- Running on a real device (needs a device with Apple Intelligence; the simulator has no model).

## Known limits

- Apple's text recognition can't read the rupee sign. The app repairs it by comparing two recognition passes, and still asks you to check amounts read from images.
- The on-device model reads English only.
- Debug builds have a "Developer: skip the AI" switch in Settings for simulators without Apple Intelligence. It is compiled out of release builds.

## Tests

```
bitrig test -scheme TrueCost -destination 'platform=iOS Simulator,name=iPhone 17 Pro'
```

`bitrig run -list` shows built-in simulator ids, which `xcodebuild` can't resolve. Use a simulator name for tests.
