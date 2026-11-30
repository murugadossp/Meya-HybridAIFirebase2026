# Meya · TrueCost

**Live web app:** https://truecost-dd4a8.web.app · **Apps:** iOS, Android, Web

Before you tap Subscribe, know what you're agreeing to. TrueCost reads the fine print of an offer, privately on your device where possible, and shows the real commitment with evidence from the source text.

Built for #BuildHybridAI 2026 with Firebase AI Logic hybrid inference.

## Repository layout

```
truecost/
├── web/        Chrome web app (Vite + Firebase AI Logic)
├── ios/        iPhone app (SwiftUI + Firebase AI Logic + Apple Foundation Models), see ios/README.md
├── android/    Android app (Kotlin + Jetpack Compose + Firebase AI Logic), see android/README.md
├── docs/       Design notes and sample offers and contracts
└── shared/     Offer schema and labelled test fixtures
```

## How AI Logic is used

The table below describes the web app. Android uses `ONLY_ON_DEVICE`, then `ONLY_IN_CLOUD` after consent. iOS calls Apple Foundation Models on device and Firebase AI Logic for cloud.

| Mode | Inference mode | Used for |
|---|---|---|
| Private scan | `ONLY_ON_DEVICE` | Raw offers never leave the device |
| Smart scan | `PREFER_ON_DEVICE` | Text offers: on-device when available, cloud fallback after user consent. Screenshots: cloud when consent is given, because on-device reads screenshots less reliably |
| Cloud audit | `ONLY_IN_CLOUD` | Long contracts beyond the on-device limit |

- Structured output: `shared/offer.schema.json`, passed as `responseConstraint` on-device and `responseJsonSchema` in the cloud.
- `inferenceSource` from each response drives the On-device / Cloud badge.
- Money is calculated in code (integer paise), never by the model. Unknown terms stay null.
- Every extracted value carries a quote; quotes are checked against the source text.

## Try the web app

1. Open https://truecost-dd4a8.web.app and choose **Get started**.
2. **TrueCost → Scan offer → Review terms → I agree, turn cloud on**, pick the **Gym** sample, then **Read the fine print**.
3. For a contract check, choose **Audit a contract PDF**, pick a made-up sample, then **Send PDF for audit**.

Live voice does not work in the web app yet: the Firebase web SDK does not send the App Check token on the live connection ([firebase-js-sdk#10018](https://github.com/firebase/firebase-js-sdk/issues/10018)).

## Run the web app

Requirements: Node 18+, Chrome desktop 139+ with `chrome://flags/#prompt-api-for-gemini-nano-multimodal-input` enabled (for on-device).

1. Create a Firebase project, open **AI Logic**, choose the **Vertex AI Gemini API** (Agent Platform backend, billed through the Blaze plan), and register a web app.
2. In **App Check**, register the web app with reCAPTCHA Enterprise and enforce App Check for AI Logic.
3. Copy `web/conf/firebase-config.example.js` to `web/conf/firebase-config.js` and paste your config, reCAPTCHA site key and cloud model name. The `web/conf` copy is git-ignored.
4. Run:
   ```
   cd web
   npm install
   npm test
   npm run dev
   ```
5. On localhost, App Check prints a debug token in the browser console. Register it in **App Check > Manage debug tokens**. Never commit it.

## Product decisions

**Scan modes and where each offer is read**

| Mode | Text offer | Screenshot |
|---|---|---|
| Private | On-device only | On-device only |
| Smart | On-device | Cloud, when the user has allowed cloud. Otherwise on-device. |
| Cloud audit | Cloud | Cloud |

Why: in testing, the on-device model read screenshots less reliably than text, and produced the only wrong values. Cloud read all 22 test offers correctly, including screenshots. When the user has allowed cloud, Smart sends screenshots to cloud to get that accuracy. Private never sends anything to cloud.

Screenshot values are always labelled "Read from screenshot, please confirm", and every value can be edited before the cost is shown.

## License

[Apache 2.0](LICENSE)
