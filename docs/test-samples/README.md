# Meya Test Samples — Black Friday 2026 (`.txt` & `.pdf`)

Realistic Black Friday 2026 subscription offers and multi-page contracts for testing **Meya Android** (and iOS / Web) on real devices.

> Push these files to your Android phone's `Downloads/meya-test/` folder via ADB:
> ```bash
> adb push docs/test-samples/. /sdcard/Download/meya-test/
> ```

## 1. Offer Text Files (`text/` — Paste or `Load .txt` in TrueCost Scan)

| File | Scenario Tested | Expected Real Cost (Kotlin Paise) | Key Flags / Checks |
|---|---|---|---|
| `text/bf2026_01_creative_studio_india.txt` | Annual SaaS billed monthly (India ₹) | **₹24,057.84** (`₹1,699 × 12 + 18% GST`) | +18% GST, ₹4,500 cancel fee, Auto-renews |
| `text/bf2026_02_streammax_intro_trial.txt` | Intro promo (3 mo) + regular price (9 mo) | **₹5,649.84** (`₹99×3 + ₹499×9 + 18% GST`) | Intro-to-regular jump, +18% GST, Auto-renews |
| `text/bf2026_03_pulsefit_gym_with_pii.txt` | **PII Strikethrough Redaction** (Name, Phone, Email, lowercase PAN, Aadhaar) | **₹21,225.84** (`₹1,499 × 12 + 18% GST`) | All 5 PII fields struck through on Cloud Consent before send |
| `text/bf2026_04_cloudvault_usd_global.txt` | Global USD SaaS offer (tax included) | **US$252.00** (`$12×3 + $24×9`, 0% tax) | USD currency, Tax included, Auto-renews |
| `text/bf2026_05_incomplete_teaser_and_injection.txt` | **Needs Your Input** + **Prompt Injection Defense** | *Needs your input* | Adversarial instruction stripped; asks user for post-intro price & months |

## 2. Multi-Page Contract PDFs (`pdf/` — `Choose PDF` in Deep Audit)

| File | Pages | Link Against Offer | Hidden Contract Findings Expected |
|---|---|---|---|
| `pdf/BF2026_CreativeStudio_Contract.pdf` | 3 | `text/bf2026_01_creative_studio_india.txt` | PII redaction (incl. lowercase PAN), **₹1,800 annual maintenance fee** (*Not in ad*, Page 2), **30-day cancellation notice** (*Not in ad*, Page 3) |
| `pdf/BF2026_PulseFit_Gym_Agreement.pdf` | 4 | `text/bf2026_03_pulsefit_gym_with_pii.txt` | PII redaction (5 fields), **₹2,000 annual facility maintenance fee** (*Not in ad*, Page 2), **₹3,500 cancel fee** (*Differs · ad said ₹2,500*, Page 3), **45-day cancellation notice** (*Not in ad*, Page 3) |
| `pdf/BF2026_FiberNet_Broadband_Bundle.pdf` | 3 | Standalone (no ad) | PII redaction, **₹799/mo × 6 mo + 18% GST**, **₹1,000 joining fee** (Page 2), **₹1,500 early termination fee** (Page 2), **15-day cancellation notice** (Page 3) |
