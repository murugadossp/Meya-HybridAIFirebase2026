import { initializeApp } from "firebase/app";
import { initializeAppCheck, ReCaptchaEnterpriseProvider } from "firebase/app-check";
import { getAI, getGenerativeModel, AgentPlatformBackend, InferenceMode, ResponseModality } from "firebase/ai";
import offerSchema from "../../shared/offer.schema.json";
import PROMPT from "../../shared/extraction-prompt.txt?raw";
import { firebaseConfig, recaptchaSiteKey, CLOUD_MODELS } from "../conf/firebase-config.js";
import { cloudAllowed } from "./consent.js";
import { getVoicePrefs, speechStyle } from "./voices.js";

const app = initializeApp(firebaseConfig);

// Local development: print a debug token in the console, then register it in
// Firebase console > App Check. Never ship this flag in a public build.
const isLocalDev = ["localhost", "127.0.0.1"].includes(location.hostname);
if (isLocalDev) self.FIREBASE_APPCHECK_DEBUG_TOKEN = true;
initializeAppCheck(app, {
  provider: new ReCaptchaEnterpriseProvider(recaptchaSiteKey),
  isTokenAutoRefreshEnabled: true,
});

// Agent Platform (Vertex AI) backend: billed through the Blaze plan, not prepaid Gemini API credits.
const ai = getAI(app, { backend: new AgentPlatformBackend() });

// Live API is served from a regional endpoint (Android uses us-central1 too).
let liveAi = null;
export function getLiveAI() {
  liveAi ??= getAI(app, { backend: new AgentPlatformBackend("us-central1") });
  return liveAi;
}

export const MODES = {
  private: InferenceMode.ONLY_ON_DEVICE, // Private Scan: never uses the cloud
  smart: InferenceMode.PREFER_ON_DEVICE, // Smart Scan: on-device, cloud fallback (needs consent)
  cloud: InferenceMode.ONLY_IN_CLOUD, // Deep Audit
};

function modelFor(modeKey, cloudModel, outputSchema = offerSchema) {
  return getGenerativeModel(ai, {
    mode: MODES[modeKey],
    onDeviceParams: {
      createOptions: {
        expectedInputs: [{ type: "text" }, { type: "image" }],
        expectedOutputs: [{ type: "text", languages: ["en"] }],
      },
      promptOptions: { responseConstraint: outputSchema },
    },
    inCloudParams: {
      model: cloudModel,
      generationConfig: { responseMimeType: "application/json", responseJsonSchema: outputSchema },
    },
  });
}

// Retry only on server-busy codes (500, 503). Anything else, including 429 billing or quota errors, stops at once.
const RETRYABLE = /\[(500|503) /;
// A model name that doesn't exist in the project: skip it instead of stopping the whole chain.
const NOT_FOUND = /\[404 |not found/i;
const ATTEMPTS_PER_MODEL = 2;
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

// Tries each cloud model in order. Retries a busy model briefly before moving on.
async function generateWithFallback(modeKey, parts, sayRaw = () => {}, outputSchema = offerSchema) {
  const t0 = performance.now();
  const elapsed = () => ((performance.now() - t0) / 1000).toFixed(1);
  // Progress lines only for Cloud audit: Smart scan may answer on-device, so cloud steps would mislead.
  const say = modeKey === "cloud" ? (msg) => sayRaw(`${elapsed()}s · ${msg}`) : () => {};
  let lastErr;
  const failures = new Map(); // model name -> last error text, shown if all fail
  for (const name of CLOUD_MODELS) {
    const model = modelFor(modeKey, name, outputSchema);
    for (let attempt = 1; attempt <= ATTEMPTS_PER_MODEL; attempt++) {
      say(`Asking ${name} (attempt ${attempt} of ${ATTEMPTS_PER_MODEL})…`);
      try {
        const result = await model.generateContent(parts);
        if (name !== CLOUD_MODELS[0]) console.info(`Answered by fallback model ${name}`);
        return result;
      } catch (err) {
        lastErr = err;
        const msg = String(err?.message ?? err);
        failures.set(name, msg);
        if (NOT_FOUND.test(msg)) {
          console.warn(`${name} is not available in this project, skipping`);
          break;
        }
        if (!RETRYABLE.test(msg)) throw err;
        console.warn(`${name} busy (attempt ${attempt}/${ATTEMPTS_PER_MODEL})`);
        say(`${name} is busy${attempt < ATTEMPTS_PER_MODEL ? ", retrying" : ", trying the next model"}…`);
        if (attempt < ATTEMPTS_PER_MODEL) await sleep(1500 * attempt);
      }
    }
  }
  const detail = CLOUD_MODELS.map((n) => `${n}: ${failures.get(n) ?? "no response"}`).join("\n");
  throw new Error(`Cloud AI failed for every model after ${elapsed()}s. ${detail}`, { cause: lastErr });
}


// Keep only the schema's keys so stray fields (e.g. evidence_2d) never reach the UI.
const ALLOWED = Object.keys(offerSchema.properties);
const EVIDENCE_KEYS = Object.keys(offerSchema.properties.evidence.items.properties);
function sanitize(terms, sourceText = "") {
  const out = {};
  for (const k of ALLOWED) out[k] = terms[k] ?? null;
  out.evidence = (Array.isArray(terms.evidence) ? terms.evidence : [])
    .filter((e) => e && typeof e === "object")
    .map((e) => Object.fromEntries(EVIDENCE_KEYS.map((k) => [k, e[k] ?? ""])));
  // Evidence recovery (text only): when the model gives a value but no quote, find the wording in the offer text.
  // Recovered quotes are copied from the text, so they still have to pass the grounding check below.
  if (sourceText) {
    const amt = (v) => `(?<![\\d.])(?:${String(v)}|${String(v).replace(/\B(?=(\d{3})+(?!\d))/g, ",")})(?!\\d)`;
    const find = (re) => { const m = sourceText.match(new RegExp(re, "i")); return m ? m[0] : null; };
    const RECOVER = {
      advertised_price: (v) => find(`(?:₹|US\\$|\\$|Rs\\.?\\s?|INR\\s?)\\s?${amt(v)}(?:\\s*\\/\\s*(?:month|year|mo)|\\s+(?:per|a)\\s+(?:month|year))?`),
      intro_price: (v) => find(`(?:₹|Rs\\.?\\s?)\\s?${amt(v)}[^.\\n]{0,40}first\\s+\\d+\\s+months?`),
      billing_period: (v) => find({ monthly: "per month|a month|\\/\\s?month|monthly", yearly: "per year|a year|\\/\\s?year|yearly|annually", one_time: "one[- ]time" }[v] ?? "(?!)"),
      tax_excluded_percent: (v) => v === 0
        ? find("[^.\\n]{0,40}inclusive of (?:all )?(?:GST|tax(?:es)?)[^.\\n]{0,10}")
        : find(`[^.\\n]{0,40}(?:plus|excluding|exclusive of|excl\\.|\\+)\\s*${v}\\s?(?:%|per ?cent)[^.\\n]{0,15}`),
      cancellation_fee: (v) => v === 0
        ? find("no (?:early )?(?:cancellation|termination|exit) fee|no fee")
        : find(`[^.\\n]*(?:cancel|exit|termination)[^.\\n]*?(?:₹|Rs\\.?\\s?)\\s?${amt(v)}`),
      minimum_commitment_months: (v) => find(`(?:commitment|minimum|contract|term)[^.\\n]{0,30}?${amt(v)}[- ]months?|${amt(v)}[- ]months?[^.\\n]{0,20}?(?:commitment|minimum|contract|term)`),
    };
    for (const f of Object.keys(RECOVER)) {
      const v = out[f];
      if (v == null || out.evidence.some((e) => e.field === f)) continue;
      const q = RECOVER[f](v);
      if (q) out.evidence.push({ field: f, quote: q });
    }
  }
  // Deterministic guards: these fields are cleared unless their own quote shows the wording.
  const quoteFor = (f) => out.evidence.find((e) => e.field === f)?.quote ?? "";
  if (out.auto_renews !== true || !/automatic|auto-?renew/i.test(quoteFor("auto_renews"))) out.auto_renews = null;
  const introWording = /intro|introductory|first\s+(month|\d+)|discount/i;
  if (out.intro_price != null && !introWording.test(quoteFor("intro_price"))) out.intro_price = null;
  if (out.intro_months != null && !introWording.test(quoteFor("intro_months"))) out.intro_months = null;
  // Tax: a rate is kept only if the offer text states that exact percentage.
  // A 0 is kept only when the quote says tax is included. Checks need the text, so image-only scans skip them.
  if (out.tax_excluded_percent != null) {
    const pct = out.tax_excluded_percent;
    // Checked against the model's own quote, so image scans are covered too.
    const stated = new RegExp(`(^|[^0-9.])${pct}\\s*(%|per ?cent)`, "i").test(quoteFor("tax_excluded_percent"));
    const included = /includ|inclusive/i.test(quoteFor("tax_excluded_percent"));
    const excluded = /plus|\+|exclusive|excluding|excl\.|extra|additional|not included|on top/i.test(quoteFor("tax_excluded_percent"));
    if (pct === 0 ? !included : !(stated && excluded)) out.tax_excluded_percent = null;
  }
  // Currency evidence: the model's own quote must show a currency symbol or code. A bare $ or no symbol clears it.
  // This works for image scans too, because it checks the quote and not the source text.
  if (out.currency != null && !/₹|rs\.?\s?\d|rupee|inr|us\$|usd|a\$|aud|€|£|eur|gbp/i.test(quoteFor("currency"))) {
    out.currency = null;
  }
  // Billing evidence: the quote must name the period. "per day" or "weekly" wording clears it.
  const billingWording = { monthly: /month/i, yearly: /year|annual/i, one_time: /one[- ]?time|one[- ]off|single payment|lifetime/i };
  if (out.billing_period != null && billingWording[out.billing_period] && !billingWording[out.billing_period].test(quoteFor("billing_period"))) {
    out.billing_period = null;
  }
  // Minimum commitment evidence: the quote must name a commitment, minimum, contract or term.
  // "Billed per year" alone does not state a commitment length.
  if (out.minimum_commitment_months != null && !/commitment|minimum|contract|term|lock/i.test(quoteFor("minimum_commitment_months"))) {
    out.minimum_commitment_months = null;
  }
  // Zero fee: keep 0 only when the text says there is no cancellation fee.
  // Checks the model's own quote, so this also covers image scans.
  if (out.cancellation_fee === 0 && !/no (early )?(cancellation|termination|exit) fee|no fee/i.test(quoteFor("cancellation_fee"))) {
    out.cancellation_fee = null;
  }
  // Tax included: if the text says prices include all taxes and the model left tax null, set 0.
  if (sourceText && out.tax_excluded_percent == null) {
    const inc = sourceText.match(/(prices?|fees?|amount)\s+(are\s+|is\s+)?(include|inclusive of)\s+(all\s+)?tax(es)?/i);
    if (inc) {
      out.tax_excluded_percent = 0;
      out.evidence = out.evidence.filter((e) => e.field !== "tax_excluded_percent");
      out.evidence.push({ field: "tax_excluded_percent", quote: inc[0] });
    }
  }
  // Commitment length: if the text states "N-month contract/minimum/commitment", use that N.
  // The model sometimes takes the intro period instead.
  if (sourceText) {
    const c = sourceText.match(/(\d+)[- ]months?\s+(contract|minimum|commitment|term)/i);
    if (c && Number(c[1]) !== out.minimum_commitment_months) {
      out.minimum_commitment_months = Number(c[1]);
      out.evidence = out.evidence.filter((e) => e.field !== "minimum_commitment_months");
      out.evidence.push({ field: "minimum_commitment_months", quote: c[0] });
    }
  }
  // Currency: only keep it if the text shows a currency symbol or code. No symbol means no currency.
  if (sourceText && !/₹|rs\.?\s?\d|rupee|us\$|usd|aud|a\$|inr|€|£|eur|gbp/i.test(sourceText)) {
    out.currency = null;
  }
  // Intro price: take "₹N [/month] for the first M months" from the text when the model missed it,
  // and use the "then ₹P" figure as the standard price.
  if (sourceText && out.intro_price == null) {
    const intro = sourceText.match(/₹\s*([\d,]+)\s*(\/\s*month|per month|a month)?\s*for the first\s+(\d+)\s+months?/i);
    if (intro) {
      out.intro_price = Number(intro[1].replace(/,/g, ""));
      out.intro_months = Number(intro[3]);
      out.evidence = out.evidence.filter((e) => e.field !== "intro_price" && e.field !== "intro_months");
      out.evidence.push({ field: "intro_price", quote: intro[0] }, { field: "intro_months", quote: intro[0] });
      const then = sourceText.match(/then\s*₹\s*([\d,]+)/i);
      if (then) {
        out.advertised_price = Number(then[1].replace(/,/g, ""));
        out.evidence = out.evidence.filter((e) => e.field !== "advertised_price");
        out.evidence.push({ field: "advertised_price", quote: then[0] });
      }
    }
  }
  // Intro period: if the text says "for the first N months" and the model missed it, take N from the text.
  // The intro price stays null, so the user has to confirm it.
  if (sourceText && out.intro_months == null) {
    const m = sourceText.match(/for the first\s+(\d+)\s+months?/i);
    if (m) {
      out.intro_months = Number(m[1]);
      if (!out.evidence.some((e) => e.field === "intro_months")) out.evidence.push({ field: "intro_months", quote: m[0] });
    }
  }
  // Grounding: a quote only counts if it appears in the offer text (ignoring case and spacing).
  // A value with no supporting quote is cleared, so the app asks the user instead of showing it.
  const norm = (x) => String(x).toLowerCase().replace(/\s+/g, " ").trim();
  if (sourceText) {
    const src = norm(sourceText);
    out.evidence = out.evidence.filter((e) => e.quote.trim() && src.includes(norm(e.quote)));
  }
  for (const f of ALLOWED.filter((k) => k !== "evidence")) {
    if (out[f] != null && !out.evidence.some((e) => e.field === f)) out[f] = null;
  }
  // Keep only evidence for fields that still have a value, so no row contradicts a null field.
  out.evidence = out.evidence.filter((e) => out[e.field] != null);
  return out;
}

// Call after a user click. Downloads the on-device model if needed.
export async function prepareDevice(modeKey, onProgress) {
  const m = modelFor(modeKey, CLOUD_MODELS[0]);
  if (typeof m.initializeDeviceModel === "function") await m.initializeDeviceModel(onProgress);
}

export async function extractTerms(requestedMode, { text, imageFile }, say = () => {}) {
  // Smart mode: screenshots go to cloud when the user has allowed cloud, because on-device reads screenshots less reliably.
  // Text stays on-device. Private mode never uses cloud.
  const modeKey = requestedMode === "smart" && imageFile && cloudAllowed() ? "cloud" : requestedMode;
  if (modeKey === "cloud" && !cloudAllowed()) throw new Error("Cloud is off. Allow cloud on the terms page first.");
  const parts = [PROMPT + (text ? `\n\nOffer:\n"""${text}"""` : "\n\nThe offer is in the image.")];
  if (imageFile) {
    if (!["image/png", "image/jpeg"].includes(imageFile.type)) throw new Error("Use a PNG or JPEG screenshot.");
    parts.push(await fileToPart(imageFile));
  }
  const started = performance.now();
  const result = await generateWithFallback(modeKey, parts, say);
  const raw = result.response.text().replace(/^```json\s*|\s*```$/g, "");
  return {
    terms: sanitize(JSON.parse(raw), text ?? ""),
    source: result.response.inferenceSource ?? (modeKey === "cloud" ? "in_cloud" : "unknown"),
    ms: Math.round(performance.now() - started),
  };
}

const auditSchema = {
  type: "object",
  properties: {
    findings: {
      type: "array",
      items: {
        type: "object",
        properties: {
          title: { type: "string" },
          quote: { type: "string" },
          page: { type: "integer", minimum: 1 },
        },
        required: ["title", "quote", "page"],
      },
    },
  },
  required: ["findings"],
};

// Deep audit is cloud-only and keeps page citations as separate findings.
export async function auditPdf(file) {
  if (!cloudAllowed()) throw new Error("Cloud is off. Review the cloud terms before sending this PDF.");
  if (!file || (file.type && file.type !== "application/pdf") || !/\.pdf$/i.test(file.name)) throw new Error("Choose a PDF terms document.");
  // Firebase AI Logic caps a request at 20 MB; leave room for base64 expansion and prompt text.
  if (file.size > 14 * 1024 * 1024) throw new Error("This PDF is too large. Choose a file smaller than 14 MB.");
  const header = new Uint8Array(await file.slice(0, 5).arrayBuffer());
  if (new TextDecoder().decode(header) !== "%PDF-") throw new Error("This file does not look like a readable PDF.");

  const pdf = await fileToPart(file);
  pdf.inlineData.mimeType = "application/pdf";
  const prompt = `Audit this terms PDF for additional costs, automatic renewal, cancellation deadlines or fees, payment obligations, and restrictions that were not clear in the offer. Only report a clause if it adds a cost, a fee, a penalty, an automatic commitment, or a limit on something the member would reasonably expect to get. Do NOT report ordinary terms that are standard for any membership: opening hours, access with a valid card, routine conduct or staff-instruction rules, guest passes offered at no charge, and plain contact details. Return only concrete findings supported by exact quotes. For every finding include its page number as printed in the PDF (use the PDF page number, starting at 1). Do not guess. If no additional terms are found, return an empty findings array.`;
  const started = performance.now();
  const result = await generateWithFallback("cloud", [prompt, pdf], () => {}, auditSchema);
  const raw = result.response.text().replace(/^```json\s*|\s*```$/g, "");
  const parsed = JSON.parse(raw);
  const findings = Array.isArray(parsed.findings) ? parsed.findings
    .filter((f) => f && typeof f.title === "string" && typeof f.quote === "string" && Number.isInteger(f.page) && f.page > 0)
    .map((f) => ({ title: f.title.slice(0, 180), quote: f.quote.slice(0, 1200), page: f.page })) : [];
  return { findings, ms: Math.round(performance.now() - started) };
}

const expenseSchema = {
  type: "object",
  properties: {
    amount: { type: "number", minimum: 0 },
    category: { type: "string", enum: ["Groceries", "Dining", "Transport", "Utilities", "Shopping", "Health", "Other"] },
    note: { type: "string" },
  },
  required: ["amount", "category", "note"],
};

// Add expense: the model reads the amount and note on this device. Category is only a suggestion.
// The date is set by the app, not the model. Callers fall back to rule-based parsing when this throws.
export async function extractExpense(text) {
  const prompt = `Read this one spending sentence. Return the amount in rupees as a number (no currency symbol), a category from the allowed list, and a short note. If no amount is stated, return 0. Sentence: """${text}"""`;
  const result = await generateWithFallback("private", [prompt], () => {}, expenseSchema);
  const raw = result.response.text().replace(/^```json\s*|\s*```$/g, "");
  const parsed = JSON.parse(raw);
  const rupees = Number(parsed.amount);
  if (!Number.isFinite(rupees) || rupees <= 0) throw new Error("No amount found");
  return {
    amountPaise: Math.round(rupees * 100),
    category: expenseSchema.properties.category.enum.includes(parsed.category) ? parsed.category : "Other",
    note: String(parsed.note ?? "").slice(0, 120),
    source: result.response.inferenceSource ?? "unknown",
  };
}

// Text to speech (Firebase AI Logic, preview). Cloud only: the text is sent to the cloud model,
// so it needs the same cloud consent as the other cloud features. Returns a WAV blob.
export const TTS_MODEL = "gemini-3.8-flash-tts";
const TTS_MAX_CHARS = 1500; // our own cap; the docs don't state a text length limit

export async function speakText(text, opts = {}) {
  if (!cloudAllowed()) throw new Error("Cloud is off. Turn on cloud in Settings to listen.");
  const clean = String(text ?? "").trim().slice(0, TTS_MAX_CHARS);
  if (!clean) throw new Error("Nothing to read.");
  // Voice and language come from Settings unless the caller passes its own.
  const prefs = getVoicePrefs();
  const voiceName = opts.voiceName ?? prefs.voiceName;
  const language = opts.language ?? prefs.language;
  const style = opts.style ?? speechStyle(voiceName, language);
  const model = getGenerativeModel(ai, {
    model: TTS_MODEL,
    generationConfig: {
      responseModalities: [ResponseModality.AUDIO],
      speechConfig: { voiceConfig: { prebuiltVoiceConfig: { voiceName } }, languageCode: language.bcp47 },
    },
  });
  const part = { type: "text", text: clean };
  if (style) part.speechMetadata = { style };
  const result = await model.generateContent([part]);
  const inline = result.response.inlineDataParts?.() ?? [];
  if (!inline[0]) throw new Error("No audio came back. Try again.");
  const bytes = Uint8Array.from(atob(inline[0].inlineData.data), (c) => c.charCodeAt(0));
  return new Blob([bytes], { type: "audio/wav" });
}

// Plays a WAV blob. Returns the audio element so the caller can stop it.
export function playWav(blob) {
  const audio = new Audio(URL.createObjectURL(blob));
  audio.addEventListener("ended", () => URL.revokeObjectURL(audio.src), { once: true });
  audio.play();
  return audio;
}

async function fileToPart(file) {
  const data = await new Promise((resolve, reject) => {
    const r = new FileReader();
    r.onload = () => resolve(String(r.result).split(",")[1]);
    r.onerror = reject;
    r.readAsDataURL(file);
  });
  return { inlineData: { data, mimeType: file.type } };
}
