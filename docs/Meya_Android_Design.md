# Meya / TrueCost — Android Design & Architecture

Native Android implementation of **Meya** (parent AI money companion) and **TrueCost** (evidence-led offer & contract scanner), built in **Kotlin + Jetpack Compose + Material 3** with **Firebase AI Logic Hybrid Inference** and **Client-Side Streaming Gemini TTS**.

---

## 1. Core Product Principles

1. **AI reads, Kotlin calculates, user confirms**:
   - Every monetary calculation runs in **integer paise (`Long`)** with half-away-from-zero rounding (`Finance.kt`, `TrackedCommitment.kt`) for exact 1-paise parity with iOS and Web.
   - Unknown or ambiguous terms remain `null` ("Needs your input") — Meya never guesses missing prices, commitment lengths, or tax rates.
2. **Evidence-led & Prompt-Injection Protected**:
   - Untrusted offer text passes through `PromptInjectionFilter.kt` before any model sees it.
   - Every extracted field requires a verified verbatim quote in the source text (`TermsSanitizer.kt`), including value-in-quote numeric verification (rejecting wrong or truncated amounts like `₹99` against `₹99.99`) and affirmative auto-renew checks (rejecting `"does not auto-renew"`).
   - Editing any field clears its old source quote so the Evidence screen never mislabels user edits as `Source matched`.
3. **Privacy-first Hybrid Inference**:
   - **Private** (`InferenceMode.ONLY_ON_DEVICE`): Runs strictly on-device via **Gemini Nano (Android AICore)** through `firebase-ai-ondevice`. Nothing leaves the phone.
   - **Smart** (`ONLY_ON_DEVICE` → Consent → `ONLY_IN_CLOUD`): Tries on-device first; if unavailable or cloud is needed, pauses at the **Cloud Consent** sheet (`PersonalInfoRedactor.kt` masks names, phones, emails, PAN, Aadhaar, and account numbers) and sends **only user-approved redacted text** (never raw unredacted Bitmaps).
   - **Cloud / Deep Audit** (`InferenceMode.ONLY_IN_CLOUD`): Uses Firebase AI Logic with `GenerativeBackend.agentPlatform()` and `useLimitedUseAppCheckTokens = true` (replay protection), trying `gemini-4-hydrogen` → `gemini-3.8-flash` → `gemini-3.5-flash-lite` with `500`/`503` retry and `404` skip.
   - Every result badge (`● On-device`, `☁ Cloud`, or `● Local demo`) is driven directly from `response.inferenceSource`.

---

## 2. Architecture & Module Map (`android/`)

```mermaid
flowchart TD
    UI["Jetpack Compose UI (19 Screens + MeyaBottomBar)"] --> VM["MeyaViewModel (StateFlow + DataStore)"]
    VM --> Domain["Deterministic Core (Finance, TermsSanitizer, Redactor, InjectionFilter, ContractAuditor, ExpenseAnalytics, SpeechScriptBuilder)"]
    VM --> Hybrid["HybridOfferExtractor (Firebase AI Logic)"]
    Hybrid --> Nano["Gemini Nano via AICore (firebase-ai-ondevice)"]
    Hybrid --> Cloud["Gemini 4 / 3.8 / 3.5 on Agent Platform + Play Integrity App Check"]
    VM --> TTS["MeyaSpeechPlayer (Streaming Gemini TTS -> AudioTrack + On-Device Fallback)"]
    VM --> OCR["DocumentScanner (ML Kit OCR + PDFBox-Android)"]
    VM --> Store["LocalStore (Atomic DataStore Preferences + JSON)"]
    VM --> Remind["ReminderScheduler (WorkManager + NotificationCompat)"]
```

### Package Structure (`com.meya.truecost`)
- `domain/`:
  - `OfferTerms.kt` — Schema models (`OfferTerms`, `Currency`, `BillingPeriod`, `TermField`, `ScanMode`, `InferenceSourceKind`, `ScanRecord`, `LoadedDocument`).
  - `Finance.kt` — Integer-paise commitment cost, early-cancellation calculator, Indian lakh/crore rupee formatter, breakdown equation, and evidence matcher.
  - `TermsSanitizer.kt` — Verbatim quote recovery, deterministic guards, value-in-quote verification, and grounding checks.
  - `PersonalInfoRedactor.kt` — Masks emails, PAN, Aadhaar, Indian/international phone numbers, account/card numbers, and labelled names before cloud consent.
  - `PromptInjectionFilter.kt` — Strips adversarial instructions from untrusted offer text.
  - `TrackedCommitment.kt` — Payment schedules (`CommitmentSchedule`) with shared cumulative tax rounding matching `Finance.commitmentCost` and active-plan filtering.
  - `ContractAuditor.kt` — Page-aware `TextChunker` (`Set<Int>` page provenance), conflict detection, currency-aware finding titles, and ad-vs-contract comparison.
  - `ExpenseModels.kt` — `ExpenseAnalytics` deterministic 4-week totals, category shares, and Ask Meya query engine.
  - `SpeechScriptBuilder.kt` — Deterministic spoken summaries for Reveal, Ask Meya, and Deep Audit Results with Gemini TTS director cues.
- `data/`:
  - `CloudConfig.kt` — Safe Firebase + App Check initialization (`DebugAppCheckProviderFactory` in debug, `PlayIntegrityAppCheckProviderFactory` in release). Gracefully runs offline/sample mode when `google-services.json` is absent.
  - `HybridOfferExtractor.kt` — Firebase AI Logic hybrid inference (`firebase-bom:35.2.0`, `firebase-ai`, `firebase-ai-ondevice:16.0.0-beta08`), structured JSON output, and retry/fallback chain.
  - `MeyaSpeechPlayer.kt` — Streaming client-side **Gemini TTS** (`gemini-3.8-flash-tts` → `gemini-3.1-flash-tts-preview`, 24 kHz mono 16-bit PCM into Android `AudioTrack`) with automatic privacy-respecting fallback to on-device Android `TextToSpeech`.
  - `DocumentScanner.kt` — On-device ML Kit Text Recognition OCR and PDFBox-Android per-page text extraction.
  - `LocalStore.kt` — Atomic `DataStore.edit` persistence for scans, commitments, expenses, and settings (including `selectedVoice`).
  - `ReminderScheduler.kt` — Multi-installment + cancel-by `WorkManager` reminder scheduling with Android 13+ `POST_NOTIFICATIONS` permission checks.
  - `SampleData.kt` — Seeded FitZone Gym, StreamPlus trial, Phone EMI, 4-page FitZone contract PDF, and exact ₹12,450 4-week expense dataset matching `docs/product_v2.html`.
- `ui/`:
  - `theme/Theme.kt` — Dark-first Meya/TrueCost palette (`#080C09`, `#101112`, `#202122`, `#6BE65B`, `#F2B84B`, `#F4F1EA`) with bundled `SpaceGrotesk` and `Inter` fonts.
  - `components/Components.kt` — `MeyaTopBar`, `MeyaBottomBar` (edge-to-edge safe insets), `SourceBadge`, `StatusPill`, `OfferPaperCard`, `ListenPillButton`, `SegmentedChoice`, `WarningCard`, `StatGradientCard`.
  - `MeyaViewModel.kt` & `Routes.kt` & `MainActivity.kt` — Complete 19-screen Navigation Compose graph.

---

## 3. All 19 Mobile Screens (`docs/product_v2.html` Parity)

| # | Screen | Route | Highlights |
|---|---|---|---|
| 01 | **Welcome** | `welcome` | Radial green glow, `✦ meya` wordmark, Get started / Skip |
| 02 | **Home** | `home` | 4-week sparkline card, 2×2 action grid, interactive `✦ Ask Meya` sheet with **Read aloud (TTS)** |
| 03 | **TrueCost · Home** | `truecost/home` | Animated scanline document preview, Last reveal hero, category filters, recent scans |
| 04 | **TrueCost · Scan** | `truecost/scan` | Camera OCR, Photo/Text import, paste text + samples, `Private / Smart / Cloud` mode picker |
| 05 | **TrueCost · Reading** | `truecost/reading` | Live source badge, animated viewfinder, 3-step checklist, rotation-safe `BackHandler` |
| 06 | **TrueCost · Confirm details** | `truecost/confirm` | Unclear term review, read-only GST-on-fee disclosure, inline field editor |
| 07 | **TrueCost · Reveal** | `truecost/reveal` | Integer-paise total, "before tax" caveat when unknown, tappable amber chips highlighting `OfferPaperCard`, early-cancel toggle, **Listen to summary (TTS)**, Save to Subscriptions (with start date), Deep audit |
| 08 | **TrueCost · Needs your input** | `truecost/needs_input` | Honesty state for incomplete offers, inline price/months + explicit Currency & Billing period pickers |
| 09 | **TrueCost · Evidence** | `truecost/evidence` | Highlighted `OfferPaperCard` + deterministic `Source matched` / `Needs confirmation` cards |
| 10 | **TrueCost · No on-device AI** | `truecost/fallback` | AICore/Gemini Nano unavailable guidance, Smart scan retry preserving `fromScreenshot` |
| 11 | **Deep audit · Choose PDF** | `audit/choose_pdf` | SAF PDF picker with loading state guard, linked offer summary |
| 12 | **Cloud · Consent** | `cloud/consent` | Pre-cloud-send masked PII preview (`PersonalInfoRedactor`), inline text editor, `Allow and send` |
| 13 | **Cloud · Deep Audit Results** | `audit/results` | Linked vs standalone header, partial-audit & conflict warnings, page-numbered verbatim quotes, renewal notice extraction, **Listen to findings (TTS)** |
| 14 | **Subscriptions** | `subscriptions` | Active-only monthly cost in paise, cancel-by alert badge, category tabs, upcoming renewals |
| 15 | **Subscription detail** | `subscriptions/{id}` | Next payment, verified renewal notice warning, estimated paid so far, contract fee quotes, Android 13+ notification permission + WorkManager reminders |
| 16 | **Add Expense** | `activity/add` | Natural-language entry (strictly on-device AI + local fallback), editable Amount (finite-guarded), Category, app-set Date, Note |
| 17 | **Expense · Activity** | `activity` | `THIS WEEK` integer-paise total, confirmed expense cards, atomic delete |
| 18 | **Insights** | `activity/insights` | Compose Canvas 4-week spline chart with delta chip, donut chart + exact category totals, `✦ Meya noticed` |
| 19 | **Settings** | `settings` | `Allow cloud AI`, `Default scan`, **Meya Voice (Gemini TTS)** persona selector (`Aoede`, `Puck`, `Kore`, `Fenrir`, `Charon`), Firebase status, `Reminders` toggle, Terms of use |

---

## 4. Firebase AI Logic Streaming TTS ("Meya Voice")

- **Models**: `gemini-3.8-flash-tts` → `gemini-3.1-flash-tts-preview` via `Firebase.ai(backend = GenerativeBackend.agentPlatform(), useLimitedUseAppCheckTokens = true)`.
- **Configuration**: `ResponseModality.AUDIO`, `SpeechConfig(voice = Voice(...), languageCode = selectedLanguage.bcp47)` with 5 personas (`Aoede`, `Puck`, `Kore`, `Fenrir`, `Charon`) and 5 Indian languages (**English `en-IN`** default, **Tamil `ta-IN`**, **Telugu `te-IN`**, **Hindi `hi-IN`**, **Kannada `kn-IN`**) plus warm companion Audio Directives (`[Audio Profile: ...]`, `[Director's Note: ...]`).
- **Low-Latency Playback**: Streams raw 24 kHz mono 16-bit PCM chunks from `generateContentStream(...)` directly into `AudioTrack` (`MODE_STREAM`).
- **Privacy & Consent Decision (Standing One-Time Consent)**:
  - **Document/Offer Cloud AI** (`Smart` / `Cloud` scans and `Deep Audit`): Always pauses at the masked-text **Cloud Consent** sheet before sending.
  - **Cloud Voice (Gemini TTS)**: Controlled by a dedicated **one-time standing consent toggle** in **Settings → Meya Voice → Allow Cloud Voice** (requires `Allow cloud AI` to also be on). When enabled, tapping **Listen** streams spoken summaries to Gemini TTS without prompting on every tap. **Private scans** (`ScanMode.PRIVATE`) ALWAYS remain strictly on-device regardless of the Cloud Voice toggle, and offline Android `TextToSpeech` verifies `setVoice(...) == TextToSpeech.SUCCESS` on an offline-only voice.

---

## 5. Toolchain, Build & Verification

- **Toolchain**: Kotlin `2.4.0`, AGP `9.5.3`, Gradle `9.6.0`, `compileSdk = 37`, `minSdk = 26`, JDK 17 target (Android Studio bundled JBR).
- **Firebase SDK**: `firebase-bom:35.2.0`, `firebase-ai`, `firebase-ai-ondevice:16.0.0-beta08`, `firebase-appcheck-playintegrity` / `firebase-appcheck-debug`.
- **Unit Tests (`android/app/src/test/java/com/meya/truecost/domain/`)**:
  - `FinanceTest`, `TermsSanitizerTest`, `PersonalInfoRedactorTest`, `PromptInjectionFilterTest`, `CommitmentScheduleTest`, `ContractAuditorAndAnalyticsTest`, `SpeechScriptBuilderTest`.
- **Commands**:
  ```bash
  cd android
  ./gradlew testDebugUnitTest assembleDebug
  ```
- **Live Cloud AI Setup**:
  1. Provision Firebase AI Logic: `npx -y firebase-tools@latest init ailogic`
  2. Download `google-services.json` into `android/app/` (git-ignored).
  3. Optionally persist your App Check debug token in git-ignored `android/local.properties`: `APP_CHECK_DEBUG_TOKEN=<uuid>`.
