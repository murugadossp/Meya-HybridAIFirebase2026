# TrueCost: Web tasks

**Scope:** Chrome desktop app (Vite + TypeScript-free JavaScript, Firebase AI Logic hybrid).
**Deadline:** Submission complete by 30 Nov afternoon IST. Hard cutoff 1 Dec 2026, 3:30 AM IST.
**Status key:** ✅ done · 🟡 in progress · ⬜ not started · 🔴 blocked

## Summary

| ID | Task | Status | Due | Depends on |
|---|---|---|---|---|
| W1 | Project setup and dependency audit | ✅ | 25 Nov | — |
| W2 | Shared schema and fixture | ✅ | 25 Nov | — |
| W3 | Money logic and tests | ✅ | 25 Nov | W2 |
| W4 | Firebase config and AI Logic wiring | 🟡 | 25 Nov | W1 |
| W5 | App Check (debug token, then enforcement) | 🔴 | 26 Nov | W4 |
| W6 | Private scan end to end (offline) | 🟡 | 26 Nov | W4 |
| W7 | Prompt and evidence fixes | 🟡 | 27 Nov | W6 |
| W8 | Smart scan and consent flow | ⬜ | 27 Nov | W5, W7 |
| W9 | Cloud audit end to end | ⬜ | 27 Nov | W5 |
| W10 | Fallback and error states | ⬜ | 27 Nov | W8 |
| W11 | Screens: match design to DESIGN.md | ⬜ | 28 Nov | W6 |
| W12 | Cancellation simulator (stretch) | ⬜ | 28 Nov | W11 |
| W13 | Test set: 15 to 20 labelled offers | ⬜ | 27 Nov | W7 |
| W14 | Accuracy report from test set | ⬜ | 28 Nov | W13 |
| W15 | Freeze prompt and schema | ⬜ | 27 Nov | W7, W13 |
| W16 | Demo rehearsal and recording | ⬜ | 29 Nov | W11, W15 |
| W17 | README, licence, repo hygiene | ⬜ | 29 Nov | — |
| W18 | Devpost submission | ⬜ | 30 Nov | W16, W17 |

## Task detail

### W1. Project setup and dependency audit ✅
- `npm install` runs; Firebase SDK is v13.4.0.
- Audit clean: 0 vulnerabilities after pinning `@grpc/grpc-js` via `overrides`.
- **Acceptance:** `npm audit` reports 0 vulnerabilities; `npm run build` passes on the Mac.

### W2. Shared schema and fixture ✅
- `shared/offer.schema.json` defines all fields (see REQUIREMENTS.md §5).
- `shared/fixtures/gym-offer.json` holds the gym offer with expected values.
- **Acceptance:** schema lists every field used in `ai.js` and `main.js`.

### W3. Money logic and tests ✅
- `finance.js` works in integer paise. Tax is applied to the base only.
- `tests/finance.test.mjs` passes. Expected total for the gym offer is 1414584 paise (₹14,145.84).
- **Acceptance:** tests pass; early-cancellation fee is not in the total.

### W4. Firebase config and AI Logic wiring 🟡
- `firebase-config.js` filled in on the Mac (no `PASTE_ME` remains).
- Gemini Developer API backend selected. Model pinned: `gemini-3.8-flash`.
- **To do:** confirm the model name is available for the project.
- **Acceptance:** a Cloud call returns a response (not a 401).

### W5. App Check 🔴
- **Blocker:** Cloud audit returns "Firebase App Check token is invalid" (401).
- **Fix:** register the localhost debug token in Firebase console (App Check > Apps > Manage debug tokens). Confirm the reCAPTCHA site key matches the registered web app.
- Enforce App Check for AI Logic only after the debug path works.
- **Acceptance:** Cloud audit returns JSON; App Check shows requests as verified.

### W6. Private scan end to end (offline) 🟡
- Private scan returns the gym offer's terms with the On-device badge.
- Total ₹14,145.84 shown with the ₹2,000 warning.
- Run with Wi-Fi off after the model is downloaded.
- **Acceptance:** works offline; `inferenceSource` shows `on_device`.

### W7. Prompt and evidence fixes 🟡
- Done: advertised price and billing period rules; evidence required for each non-null field; schema filter drops stray keys; uncited fields flagged "Needs confirmation"; intro fields null unless stated; `auto_renews` true only for automatic renewal.
- **Still wrong (last run):** `intro_price` returned 999; `auto_renews` returned true.
- **Acceptance:** on the gym offer, `intro_price` is null and `auto_renews` is null, and every non-null field has a matching evidence row.

### W8. Smart scan and consent flow ⬜
- Smart scan uses `PREFER_ON_DEVICE`. Consent checkbox required before any cloud fallback.
- Badge shows Cloud only when the SDK reports `in_cloud`.
- **Acceptance:** with consent unticked, Smart scan does not run; with consent ticked and the on-device model missing, the fallback runs and the badge shows Cloud.

### W9. Cloud audit end to end ⬜
- Depends on W5. Consent required. Returns the same JSON shape.
- **Acceptance:** the cloud result matches the schema, and the Cloud badge appears.

### W10. Fallback and error states ⬜
- "This device can't run the AI privately" message with options.
- Errors: no network, App Check failure, empty input, unsupported image type. Each shows a clear message, never a stack trace.
- **Acceptance:** each error state is reproducible and has the copy from DESIGN.md §9.

### W11. Screens: match design to DESIGN.md ⬜
- Use the colour tokens and components in DESIGN.md. Check every contrast pair listed there.
- Web theme: max width 1100 px, two-column grid, focus rings, print stylesheet.
- **Acceptance:** side-by-side review against `TrueCost_screens.html`; no white text on glow green.

### W12. Cancellation simulator (stretch) ⬜
- Slider or select changes the assumed cancellation month. Total and fee update. Assumptions shown.
- **Acceptance:** numbers come from `finance.js`, not from the model.

### W13. Test set: 15 to 20 labelled offers ⬜
- Write each offer with expected values before running it. Include: no price, yearly billing, intro offers, GST excluded and included, auto-renew stated and not stated, a screenshot-style input.
- **Acceptance:** file `shared/fixtures/test-set.json` with expected values for each offer.

### W14. Accuracy report from test set ⬜
- Run Private and Cloud on every offer. Report: correct, wrong, flagged, per field.
- **Acceptance:** a table in the README with exact counts. No rounded or estimated figures.

### W15. Freeze prompt and schema ⬜
- Stop prompt changes after W13. Only bug fixes.
- **Acceptance:** prompt version noted in the README.

### W16. Demo rehearsal and recording ⬜
- Follow the demo script in REQUIREMENTS.md §9. Run in airplane mode. Model pre-downloaded.
- Recording three minutes or less.
- **Acceptance:** video exported; rehearsed twice from a clean browser profile.

### W17. README, licence, repo hygiene ⬜
- README: setup steps, mode table, accuracy results, "How it was built" (Claude Code and Firebase Agent Skills).
- Add Apache 2.0 licence on GitHub.
- `.gitignore` covers `node_modules`, `dist`, `.env*`. No debug tokens, no secrets committed.
- **Acceptance:** `git status` shows no secrets; licence file present.

### W18. Devpost submission ⬜
- Project description, video link, repo link, screenshots, and the "built with" list.
- **Acceptance:** submitted before 30 Nov afternoon IST.

## Open risks

- App Check may take time to clear. If W5 isn't done by 26 Nov, submit with Private scan as the working demo and describe Cloud audit honestly.
- On-device model download is large. Pre-download on the recording machine.
- The on-device model may keep misreporting `intro_price` and `auto_renews`. Flag these in the accuracy report rather than hiding them.
