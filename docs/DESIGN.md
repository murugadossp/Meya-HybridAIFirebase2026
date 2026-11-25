# TrueCost: Design system and themes

One visual language for mobile (iPhone) and web (Chrome). The screens are in `TrueCost_screens.html`.

## 1. Direction

- Dark, calm, and precise. The tone is a trusted reader, not a sales pitch.
- Lime marks action and confirmed on-device results. Amber marks hidden costs and warnings. Nothing else is coloured.
- Numbers are large and easy to scan. Evidence is always visible.

## 2. Colour tokens

| Token | Hex | Role |
|---|---|---|
| `black` | `#101112` | Screen background |
| `char` | `#202122` | Cards and list rows |
| `char2` | `#2a2b2c` | Icon circles, secondary buttons, badges |
| `lime` | `#6BE65B` | Primary action, on-device badge, active nav dot |
| `glow` | `#43B768` | Glow and gradient accents only |
| `white` | `#F7F8F7` | Primary text |
| `grey` | `#999D9A` | Secondary text, captions |
| `amber` | `#F2B84B` | Hidden costs, early-cancellation warnings, "Needs your input" |

**Contrast (checked):**
| Pair | Ratio | Use |
|---|---|---|
| White on black | 17.76 | Body text |
| Grey on black | 6.88 | Captions |
| Black on lime | 11.79 | Lime buttons |
| Amber on charcoal | 9.01 | Warnings on cards |
| White on glow green | 2.40 | **Do not use.** Fails. Glow is decorative only |

## 3. Typography

- **Headings:** Space Grotesk, weight 600. Mobile H1 40 px, H2 20 px.
- **Body and UI:** Inter, weights 400, 500, 600.
- **Numbers:** Space Grotesk, so totals stand out.
- **Minimum text size:** 12 px for badges, 14 px for captions, 16 px for body.

## 4. Spacing, radius, and shape

- Screen padding 22 px on mobile. Card padding 20 px.
- Card radius 28 px. List row radius 22 px. Hero radius 32 px.
- Buttons are pills (radius 999 px), with a minimum height of 52 px for touch.
- Mobile frame: 390 × 844 pt, 52 px corner radius.

## 5. Components

| Component | Specification |
|---|---|
| Primary button | Lime fill, black text, full width, pill |
| Secondary button | Transparent, white text, 500 weight |
| Badge (On-device) | Lime fill, black text, 12 px, 600 weight |
| Badge (Cloud) | `char2` fill, white text |
| Source row | Card with field name in bold, quote in grey, status label on the right |
| Status label | "Source matched" in lime, "Needs confirmation" or "Needs your input" in amber |
| Mode selector | Three segments (Private, Smart, Cloud). Selected segment in lime |
| Consent row | Checkbox plus one sentence naming what is sent. Hidden for Private scan |
| Bottom nav (mobile) | Four icons. Active item has a lime dot and a soft lime glow |

## 6. Mobile theme (iPhone)

- Single column, 390 pt wide. Bottom nav sits above the home indicator.
- Thumb-reach: primary actions in the bottom third.
- Haptics on reveal and on consent confirmation.
- Dynamic Type: all text scales. Test at the largest accessibility size.
- Reduce Motion: disable the glow animation.
- Camera capture for screenshots, with a clear Cancel.

## 7. Web theme (Chrome)

- Same tokens. Container max width 1100 px, with 18 px padding on small screens.
- Two-column grids on desktop, one column under 780 px.
- Focus rings visible on every interactive element (2 px lime outline).
- Print stylesheet: white background, dark text, cards without shadow.
- Keyboard: Tab order follows the reading order. Enter runs the scan.

## 8. Screens

| # | Screen | Purpose |
|---|---|---|
| 1 | Welcome | Explain the promise and the privacy line |
| 2 | Scan (home) | Paste or photograph the offer, choose the mode |
| 3 | Scanning | Progress, with the mode shown |
| 4 | Confirm details | Review extracted terms before the total |
| 5 | Reveal | Real cost with the toggle for the cancellation month |
| 6 | Evidence | Each term with its quote and status |
| 7 | Deep audit consent | What will be sent, with a checkbox |
| 8 | Audit results | Cloud output with the Cloud badge |
| 9 | No on-device AI | Fallback message with the options |
| R1 | Roadmap: My commitments | Not in MVP |
| R2 | Roadmap: Commitment detail | Not in MVP |

## 9. States and copy

- **Empty:** "Paste an offer or add a screenshot to begin."
- **Loading:** "Reading the fine print…"
- **Missing data:** "Not stated in the offer: price." Never a guessed number.
- **Warning:** "⚠ Plus ₹2,000.00 if you cancel early (not included above)."
- **Consent:** "We flagged details that look personal. Check this preview and remove anything else before sending."
- **Fallback:** "This device can't run the AI privately. Try Smart scan with consent, or continue with Cloud audit."

## 10. Do and don't

- Do show the source quote next to every number.
- Do use plain words: "Real cost", "Needs your input", "Source matched".
- Don't use white text on the glow green.
- Don't use red. Amber is the warning colour.
- Don't add decorative icons to numbers.
- Don't say "safe", "free", or "guaranteed".
