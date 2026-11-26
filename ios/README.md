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

## Not built yet

- Cloud paths (Smart scan, Cloud audit) through Firebase AI Logic and App Check.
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
