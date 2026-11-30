# ✦ Meya — Devpost Demo Video Script & Screen Recording Guide

> **Target Length:** 2:45 – 3:00 (record in 4 short clips and stitch together)  
> **Devices:** Web (Chrome) + iOS (iPhone) + Android (OPPO `CPH2337`, Android 14 — showcasing Firebase AI Logic Hybrid resilience on mid-range Indian hardware)

---

## 1. Pre-Recording Checklist (30 Seconds)

- Turn **Do Not Disturb ON** on Android, iOS, and Mac (no WhatsApp/email popups).
- Set phone brightness to **80–100%** and portrait orientation.
- On **Android (`CPH2337`) → Meya → Settings**:
  - **Allow cloud AI:** `ON`
  - **Cloud Voice (Gemini TTS):** `ON`
  - Keep **English** or **Tamil** selected for the TTS beat.
- Verify sample files exist on Android in `Download → meya-test` (`pdf/` and `text/`), or use the built-in **FitZone sample offer & contract PDF** for zero-friction taps.

---

## 2. Beat-by-Beat Demo Script (4 Short Clips)

### Clip 1 — The Hook + On-Device Offline Proof on Web / iOS (`0:00 – 0:45`)
- **Visual:**
  - Start on a gym offer headline (`₹999/month`) or `docs/pitch_plan_meya_android.html` cover slide.
  - Cut to **Web (Chrome Prompt API)** or **iOS (Apple Foundation Models)** scanning an offer offline and showing the exact integer-paise total.
- **Narration:**
  > "Every day, millions of shoppers in India see offers like **₹999 per month**. Buried in the fine print is a 12-month lock-in, 18% GST, and a ₹2,000 cancellation trap — turning ₹999 into **₹14,145.84**.  
  > Meet **Meya** — a privacy-first Hybrid AI money companion across Web, iOS, and Android.  
  > On Web and iOS, Meya extracts offer terms **100% offline on-device** and computes all rupee math deterministically in integer paise — never letting an LLM hallucinate money."

---

### Clip 2 — Android (`CPH2337`): Honest Hybrid Fallback + PII Masking + Deep PDF Audit (`0:45 – 1:35`)
- **Action 1 — Private Mode Hybrid Fallback (12s):**
  1. Open **Meya → TrueCost → `+ Scan offer`**.
  2. Select **`Private`** mode → tap **`Try sample FitZone Gym offer`**.
  3. Pause 2 seconds on the calm fallback screen (**`Continue with Smart scan`**).
- **Narration:**
  > "On Android, over 90% of mid-range phones in India — like this OPPO K10 5G — don't ship Google AICore or Gemini Nano yet. Built with **Firebase AI Logic Hybrid (`PREFER_ON_DEVICE`)**, Private mode refuses to upload data silently and shows a clear fallback. On Pixel 9 or Galaxy S25, the exact same code runs on Gemini Nano with zero code changes."

- **Action 2 — Cloud Consent + Deep PDF Audit + Saved PDFs (35s):**
  1. Tap **`Continue with Smart scan`** → pause 2s on **Cloud Consent** → tap **`Allow and send`** → **`See the real cost`** (`₹14,145.84` + `☁ Cloud` badge).
  2. Scroll down → tap **`Check the full contract (PDF)`** → tap **`Try FitZone sample contract PDF`** (or pick a saved PDF under **`Saved contract PDFs`**) → **`Continue`**.
  3. Pause 3 seconds on the **PII Strikethrough Consent** screen (showing Name, Phone, Email, PAN, Aadhaar redacted locally).
  4. Tap **`Allow and send`** → show **`Audit results`** (`₹1,500` hidden maintenance fee + `30-day` cancellation notice + **`Open saved PDF`**).
- **Narration:**
  > "When you approve Smart Scan or Deep PDF Audit, Meya redacts personal info — name, phone, email, PAN, and Aadhaar — locally on-device before asking for explicit consent. Firebase AI Logic with App Check audits the full multi-page contract, uncovers hidden fees the ad left out, and saves the PDF locally so you can reopen it anytime."

---

### Clip 3 — Android (`CPH2337`): 5-Language Gemini TTS + **Talk to Meya Live** Showstopper (`1:35 – 2:30`)
- **Action 1 — Streaming 5-Language Voice (12s):**
  1. Tap **`Listen to summary`** (in English, Tamil, or Hindi) → let Meya speak 1–2 clear sentences on the speaker → tap to stop.
- **Narration:**
  > "Meya explains every finding aloud in **5 Indian languages** — English, Hindi, Tamil, Telugu, and Kannada."

- **Action 2 — Talk to Meya Live + 7 Kotlin Function Calling Tools (35s):**
  1. Tap **`Home` → `Talk live`**.
  2. Show **`Listening — speak naturally`** + the live **`⏱ 2:5x left`** countdown timer.
  3. **Speak clearly:** *"Check a 1,999 per month gym for 12 months plus 18 percent GST."*
  4. Wait for Meya to speak **`₹28,305.84`** AND display the **LIVE OFFER CHECK** card (`⚡ Kotlin tool: analyze_spoken_offer`).
  5. Tap **`Open full Reveal`** to flash the full breakdown (`12 × ₹1999 = ₹23,988.00 + 18% tax ₹4,317.84`).
  6. *(Optional 8s bonus)* Say *"Add 250 rupees for coffee"* → show tap-to-confirm expense card → tap **Confirm**.
- **Narration:**
  > "And our favorite feature: **Talk to Meya Live**, powered by **Gemini Live (`us-central1`)** with **7 deterministic Kotlin Function Calling tools**. Meya calculates exact rupee totals in real time, stages tap-to-confirm cards, supports natural barge-in, and automatically stops the mic when you lock your phone."

- **Action 3 — Native Share (8s):**
  1. Tap **`Activity` → `Share`** → flash the native Android Share Sheet (WhatsApp / Messages).

---

### Clip 4 — Architecture & Wrap-Up (`2:30 – 2:50`)
- **Visual:** Show the Hybrid Architecture slide in `docs/architecture_meya_android.html` and the QA proof (49/49 unit tests, 24 real-device passes, 0 crashes).
- **Narration:**
  > "One unified architecture across Web, iOS, and Android: on-device AI where hardware supports it, PII-redacted Firebase AI Logic Cloud and Gemini Live where it matters, deterministic integer-paise math, and 49 passing unit tests. That's **Meya** — know the real price before you pay."

---

## 3. How to Record Screen + Audio (Android, iOS, and Mac)

### A. Android (OPPO `CPH2337` / Android 14)

#### Option 1 — Built-in Screen Recorder (Recommended: Captures BOTH Voice + Meya's Speaker Audio!)
1. Swipe down twice from the top of the screen to open **Quick Settings**.
2. **Long-press** the **`Screen recording`** tile to open its settings.
3. Turn **ON**:
   - **`Record system sound`** (captures Gemini Live & Gemini TTS audio!)
   - **`Record microphone sound`** (captures your voice!)
   - Set **Video resolution** to **High (1080p / 720p)** and turn **Record front camera video OFF**.
4. Open **Meya**, swipe down Quick Settings, tap **`Screen recording`**, then tap the red record button.
5. Tap the floating timer → **Stop** when finished. Videos save to `/sdcard/DCIM/ScreenRecordings/` (or `/sdcard/Movies/`).
6. **Pull recordings to your Mac over ADB:**
   ```bash
   # List recent recordings
   adb shell ls -lt /sdcard/DCIM/ScreenRecordings/ /sdcard/Movies/ 2>/dev/null

   # Copy to your Mac Desktop
   adb pull /sdcard/DCIM/ScreenRecordings/ ~/Desktop/meya-android-clips/
   ```

#### Option 2 — ADB `screenrecord` (Silent Video B-Roll Only, No Audio)
```bash
adb shell screenrecord --bit-rate 8000000 --time-limit 180 /sdcard/meya_broll.mp4
# Press Ctrl+C when done, then pull:
adb pull /sdcard/meya_broll.mp4 ~/Desktop/
```

---

### B. iOS (iPhone)

#### Option 1 — Built-in iPhone Screen Recording (With Microphone Audio)
1. Enable Screen Recording in **Settings → Control Center → `+ Screen Recording`** (if not already added).
2. Swipe down from the **top-right corner** to open **Control Center**.
3. **Press and hold** the **Screen Recording** (circle) icon.
4. Tap **`Microphone`** at the bottom so it turns **Red (`Microphone On`)**.
5. Tap **`Start Recording`** (3-second countdown), switch to **Meya iOS**, and record your clip.
6. Tap the red pill/bar at the top → **`Stop`**. The MP4 saves to **Photos**.
7. **Transfer to Mac:** Use **AirDrop** from Photos straight to your Mac (fastest, full quality).

#### Option 2 — Crisp USB Recording via QuickTime Player on Mac
1. Plug your iPhone into your Mac with USB-C / Lightning and tap **Trust This Computer**.
2. Open **QuickTime Player** on Mac → **File → New Movie Recording**.
3. Click the small **`v` dropdown** next to the red Record button:
   - **Camera:** Select your **iPhone**
   - **Microphone:** Select your **iPhone** (for app audio) or **MacBook Microphone** (for voiceover)
4. Click **Record** → **Stop** → **File → Save**.

---

### C. Mac (macOS — For Web Demo, Architecture Slides & Voiceover)

#### Option 1 — Built-in Screenshot Toolbar (`Cmd + Shift + 5`)
1. Press **`Cmd + Shift + 5`** on your Mac.
2. Choose **Record Entire Screen** or **Record Selected Portion** (drag a clean `16:9` box around Chrome showing Meya Web or `docs/architecture_meya_android.html`).
3. Click **`Options`**:
   - **Microphone:** Choose your MacBook / headset mic.
   - **Save to:** `Desktop` (or a `meya-demo/` folder).
   - Enable **Show Mouse Clicks** if you want clicks highlighted.
4. Click **`Record`**. Click the **Stop** icon in the top menu bar (or press `Cmd + Ctrl + Esc`) when finished.

#### Option 2 — QuickTime Player on Mac
1. Open **QuickTime Player** → **File → New Screen Recording**.
2. Use the same `Options` menu to pick your mic, then click **Record**.

---

## 4. Quick Stitching Tips (Mac)

- **Easiest UI editors (free on Mac):** **iMovie** (built-in) or **CapCut** — drop in Clip 1 (Web/iOS), Clip 2 (Android Hybrid/PDF), Clip 3 (Android TTS/Live Talk), and Clip 4 (Architecture), add short 1-line captions (e.g., *"OPPO K10 5G · No Gemini Nano · Firebase AI Logic Hybrid"*), and export **1080p MP4 (H.264)**.
- **Upload to YouTube (Unlisted or Public)** and paste the link into your Devpost submission!
