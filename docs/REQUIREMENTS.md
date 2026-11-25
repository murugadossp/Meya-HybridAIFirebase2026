# TrueCost: Requirements

**Tagline:** AI that reads what you missed, before you pay for it.
**Event:** #BuildHybridAI 2026. Devpost deadline 1 Dec 2026, 3:30 AM IST. Internal target: submit by 30 Nov afternoon IST.

## 1. Problem

People sign up for subscriptions, gym memberships, and phone plans based on the headline price. The real commitment sits in the fine print: minimum terms, tax that is not included, early-cancellation fees, and renewal terms. Reading it is slow and easy to skip.

## 2. Goal

Show the real cost of an offer over its commitment period, with each figure traced to the exact words in the offer. Keep personal offer text on the device where possible.

**Non-goals (MVP):**
- No live prices or booking status. The app only reads text the user supplies.
- No legal advice or judgement on whether a contract is fair.
- No payments, purchases, or account actions.
- No automatic cancellation.

## 3. Platforms

| Platform | MVP scope | Status |
|---|---|---|
| Chrome desktop (web) | Full MVP: Private, Smart, and Cloud modes | Working locally (offline Private scan verified) |
| iPhone (SwiftUI) | Stretch: one-call proof of Apple on-device structured output, then the same flow | Not started. Go/no-go checkpoint 27 Nov |
| Android | Deferred | Not in scope |

## 4. Inference modes

| Mode (UI label) | Firebase inference mode | Data leaves device? | Use |
|---|---|---|---|
| Private scan | `ONLY_ON_DEVICE` | No | Default. Works offline once the model is downloaded |
| Smart scan | `PREFER_ON_DEVICE` | Only as fallback, and only after consent | When the on-device model is unavailable |
| Cloud audit | `ONLY_IN_CLOUD` | Yes, after consent | Longer contracts beyond the on-device limit |

**Rules:**
- The badge shows the source the SDK actually used (`inferenceSource`): On-device or Cloud.
- Smart scan and Cloud audit require the consent checkbox before any text is sent.
- Private scan never shows a consent prompt, because nothing leaves the device.

## 5. Structured output

All modes return one JSON object that matches `shared/offer.schema.json`:

| Field | Type | Notes |
|---|---|---|
| `currency` | enum: INR, USD, AUD, OTHER | |
| `advertised_price` | number or null | Headline price, plain number |
| `billing_period` | enum: monthly, yearly, one_time, or null | From the price wording |
| `minimum_commitment_months` | integer or null | |
| `intro_price`, `intro_months` | number or null | Only if a discounted intro is stated |
| `tax_excluded_percent` | number or null | Only if the text says tax is not included |
| `cancellation_fee` | number or null | Early-cancellation charge |
| `auto_renews` | boolean or null | `true` only if the text says it renews automatically |
| `evidence` | array of `{field, quote}` | One quote per non-null field, copied from the text |

Unknown values stay `null`. The model never guesses.

## 6. Functional requirements

**FR1. Input.** The user can paste offer text, or add a PNG or JPEG screenshot. A sample gym offer is pre-loaded for the demo.

**FR2. Mode choice.** The user picks Private, Smart, or Cloud. The mode is visible before the scan starts.

**FR3. Model preparation.** A "Prepare on-device model" action downloads the model and shows progress. The scan button stays disabled until the model is ready.

**FR4. Extraction.** The app calls Firebase AI Logic with the schema. Invalid or extra fields are dropped before display.

**FR5. Real-cost calculation.** Done in code, in integer paise:
- Base = advertised price × commitment months
- Tax = base × tax percent, if stated
- Total = base + tax
- Early-cancellation fee shown as a separate warning, not added to the total

If the price or commitment is missing, the total shows "Needs your input" with the missing fields listed.

**FR6. Evidence.** Each shown term lists its source quote.
- "Source matched": the quote appears in the offer text.
- "Needs confirmation": the quote doesn't match the text, or the field has no quote.
- "Check image": the source was a screenshot, so the quote can't be matched in text.

**FR7. Badge.** The result shows On-device or Cloud, using the SDK's reported source. It never shows a source the app didn't use.

**FR8. Raw JSON.** A collapsed raw-output panel shows the cleaned JSON for debugging and judges.

**FR9. Consent.** Before any cloud call, the user sees what will be sent and ticks a checkbox.

**FR10. Fallback.** If the on-device model isn't available, the app says so and offers Smart scan (with consent) or Cloud audit.

**FR11. Cancellation simulator (stretch).** A control changes the assumed cancellation month. The total and fee update, with assumptions shown.

## 7. Non-functional requirements

- **Privacy:** Private scan keeps the offer on the device. Cloud sends only after consent. The consent text names what is sent.
- **Accuracy:** Test set of 15 to 20 labelled offers. Report correct, wrong, and flagged counts.
- **Honesty:** Missing or doubtful values are flagged, never filled in.
- **Security:** The Firebase config is public, but App Check must be enforced. Debug tokens and reCAPTCHA secrets are never committed.
- **Accessibility:** Text contrast meets WCAG AA for body text (see DESIGN.md).
- **Performance (indicative):** The Private scan returns in a few seconds on the test laptop. The first call is slower because the model loads.

## 8. Safety and claims

- The app does not say an offer is safe or unsafe. It shows the numbers and the evidence.
- The app says "Needs your input" rather than guessing a missing price.
- Demo claims stay narrow: "reveals hidden commitments in the offer text", not "catches every hidden fee".

## 9. Demo (3 minutes)

1. Show the pre-loaded gym offer, then tap Private scan with the device offline. Point at the On-device badge.
2. Reveal the real cost: ₹14,145.84 over 12 months, with the ₹2,000 early-cancellation fee shown as a warning.
3. Open the evidence list and tap a source quote.
4. Paste an offer with no price. Show "Needs your input".
5. Show Cloud audit after consent, and point out the badge change.

## 10. Acceptance criteria (MVP)

- [ ] Private scan works offline after the model is downloaded.
- [ ] The gym offer gives a total of ₹14,145.84 and a separate ₹2,000 fee warning.
- [ ] `intro_price` is `null` for the gym offer.
- [ ] `auto_renews` is `null` for "Plan may be renewed on expiry".
- [ ] Every non-null field has an evidence row, or is flagged.
- [ ] Cloud audit runs after App Check is registered.
- [ ] Test-set results are recorded.
- [ ] Public repo has an Apache 2.0 licence, README, and no secrets.
- [ ] Demo video is three minutes or less.
- [ ] Devpost submission is complete.

## 11. Open items

- Register the App Check debug token so Cloud audit works (blocking).
- Confirm Smart scan's fallback behaviour matches the consent rules.
- iPhone go/no-go on 27 Nov.
- Add the Apache 2.0 licence on GitHub.
