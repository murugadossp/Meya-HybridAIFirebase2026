// Meya screens that sit beside TrueCost: Home, Activity, Add expense, Insights, Ask Meya, Settings.
// Reuses the core: consent.js for cloud state, ai.js for on-device parsing, expenses.js for the numbers.
import { CATEGORIES, addExpense, askMeya, clearExpenses, formatINR, getExpenses, isoDaysAgo, parseExpenseText, periodSummary, restoreSampleExpenses, thisWeek } from "./expenses.js";
import { TERMS_VERSION, cloudAllowed, revokeCloud } from "./consent.js";
import { extractExpense, playWav, speakText } from "./ai.js";
import { clearCommitments, getCommitments, restoreSampleCommitments } from "./commitments.js";
import { LANGUAGES, VOICES, getVoicePrefs, setLanguage, setVoice } from "./voices.js";
import { dayKey, dueReminders, unnotifiedToday } from "./reminders.js";
import { initLive, renderLive } from "./live-view.js";

const $ = (id) => document.getElementById(id);
const esc = (s) => String(s).replace(/[&<>"]/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" })[c]);
const INR = (paise) => formatINR(paise);

let onConsentChange = () => {};
let pendingQuestion = "";
let draft = null;

// Sparkline / bar chart as SVG. values are oldest to newest.
function trendSvg(values, width, height) {
  const max = Math.max(1, ...values);
  const step = values.length > 1 ? width / (values.length - 1) : width;
  const pts = values.map((v, i) => `${(i * step).toFixed(1)} ${(height - 8 - (v / max) * (height - 18)).toFixed(1)}`);
  const area = `${pts.join(" L ")} L ${width} ${height} L 0 ${height} Z`;
  return `<path d="M ${pts.join(" L ")}" fill="none" stroke="#6BE65B" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"/><path d="M ${area}" fill="#6BE65B" opacity=".12"/>`;
}

function dayLabel(iso, now = new Date()) {
  const today = isoDaysAgo(0, now);
  if (iso === today) return "Today";
  if (iso === isoDaysAgo(1, now)) return "Yesterday";
  return "Earlier";
}

function renderHome(now = new Date()) {
  const expenses = getExpenses(now);
  const p = periodSummary(expenses, now);
  $("homeTotal").textContent = INR(p.total);
  $("homeDelta").textContent = p.deltaPct == null
    ? "No earlier period to compare yet."
    : `${p.deltaPct < 0 ? "↘" : "↗"} ${Math.abs(p.deltaPct).toFixed(1)}% ${p.deltaPct < 0 ? "lower" : "higher"} than the previous 4 weeks (sample)`;
  $("homeCount").textContent = `${p.count} expenses recorded`;
  $("homeSpark").innerHTML = trendSvg(p.weeks, 300, 70);
  renderReminders(now);
  renderScanSummaries();
}

// Scan summaries come from saved subscriptions (the newest is last). Nothing is hard-coded, so a clear shows empty states.
function renderScanSummaries() {
  const list = getCommitments();
  const last = list.filter((c) => c.totalPaise).at(-1);
  const amount = last ? INR(last.totalPaise) : "—";
  const meta = last ? `${last.name} · ${last.paymentTerms}` : "No offer scanned yet.";
  $("tcLastAmount").textContent = amount;
  $("tcLastMeta").textContent = meta;
  $("homeLastLabel").textContent = last ? `Last check · ${last.name}` : "Last check";
  $("homeLastAmount").textContent = amount;
  $("homeLastMeta").textContent = last ? last.paymentTerms : "No offer scanned yet.";
  $("tcRecent").innerHTML = list.length
    ? list.slice().reverse().slice(0, 5).map((c) => `<div class="minirow"><span><b>${esc(c.name)}</b><br><small class="muted">${esc(c.paymentTerms ?? "")}</small></span><b>${c.totalPaise ? INR(c.totalPaise) : "—"}</b></div>`).join("")
    : '<p class="muted">Nothing saved yet. Scan an offer and save it as a subscription.</p>';
}

// Due reminders on Home. Browser notifications only fire while this page is open (no push server here).
function renderReminders(now = new Date()) {
  const items = dueReminders(getCommitments(), now);
  $("reminderList").innerHTML = items.length
    ? items.map((i) => `<div class="minirow"><span><b>${esc(i.name)}</b><br><small class="muted">${esc(i.text)}</small></span></div>`).join("")
    : '<p class="muted">No reminders due. Cancel-by dates within 14 days show here.</p>';
  const canNotify = "Notification" in window;
  $("notifyOn").hidden = !canNotify || Notification.permission === "granted";
  if (canNotify && Notification.permission === "granted") {
    const sent = JSON.parse(localStorage.getItem("meya.notified") || "[]");
    const fresh = unnotifiedToday(items, sent, now);
    const today = dayKey(now);
    for (const i of fresh) new Notification("Meya reminder", { body: i.text });
    localStorage.setItem("meya.notified", JSON.stringify([...sent, ...fresh.map((i) => `${today}|${i.id}`)].slice(-200)));
  }
}

function renderActivity(now = new Date()) {
  const w = thisWeek(getExpenses(now), now);
  $("weekTotal").textContent = INR(w.total);
  $("weekCount").textContent = `${w.rows.length} confirmed ${w.rows.length === 1 ? "entry" : "entries"}`;
  if (!w.rows.length) {
    $("activityList").innerHTML = '<p class="muted">No expenses this week yet. Add one in a sentence.</p>';
    return;
  }
  let lastGroup = "";
  $("activityList").innerHTML = w.rows.map((e) => {
    const group = dayLabel(e.date, now);
    const head = group !== lastGroup ? `<div class="lbl" style="margin-top:14px">${group}</div>` : "";
    lastGroup = group;
    return `${head}<div class="minirow"><span><b>${esc(e.category)}</b><br><small class="muted">${esc(e.note)}</small></span><b>${INR(e.amountPaise)}</b></div>`;
  }).join("");
}

function renderInsights(now = new Date()) {
  const p = periodSummary(getExpenses(now), now);
  $("insTotal").textContent = INR(p.total);
  $("insDelta").textContent = p.deltaPct == null ? "" : `${p.deltaPct < 0 ? "↘" : "↗"} ${Math.abs(p.deltaPct).toFixed(1)}% ${p.deltaPct < 0 ? "lower" : "higher"} than the previous 4 weeks (sample)`;
  $("insChart").innerHTML = trendSvg(p.weeks, 320, 110);
  $("insAxis").innerHTML = ["Week 1", "Week 2", "Week 3", "This week"].map((l) => `<span>${l}</span>`).join("");
  $("insCategories").innerHTML = p.byCategory.length
    ? p.byCategory.map((r) => `<div class="minirow" style="border:0;padding:6px 0"><span>${esc(r.category)}</span><b>${INR(r.paise)}</b></div><div class="bar"><i style="width:${(r.share * 100).toFixed(1)}%"></i></div>`).join("")
    : '<p class="muted">No categories yet.</p>';
}

function answerQuestion(q, now = new Date()) {
  if (!q.trim()) return;
  const res = askMeya(q, getExpenses(now), now);
  $("askAnswer").hidden = false;
  $("askQ").textContent = q;
  $("askA").textContent = res.answer;
  $("askHow").textContent = res.rows?.length
    ? `Added up by Meya from ${res.count} saved ${res.count === 1 ? "entry" : "entries"}. The total is calculated in app code.`
    : "Nothing to add up for this question. Try asking about a category or this week.";
}

function renderAsk() {
  const input = $("askInput");
  input.value = pendingQuestion;
  if (pendingQuestion) answerQuestion(pendingQuestion);
  pendingQuestion = "";
  input.value = input.value || "";
}

function setExpenseStatus(text, isErr = false) {
  $("expenseStatus").innerHTML = isErr ? `<span class="err">${esc(text)}</span>` : esc(text);
}

function fillDraft(d, sourceLabel) {
  draft = d;
  $("expenseForm").hidden = false;
  $("expAmount").value = d.amountPaise / 100;
  $("expCategory").value = d.category;
  $("expNote").value = d.note;
  $("expSource").textContent = sourceLabel;
}

function renderAddExpense() {
  const sel = $("expCategory");
  if (!sel.options.length) sel.innerHTML = CATEGORIES.map((c) => `<option value="${c}">${c}</option>`).join("");
  $("expDate").textContent = new Date().toLocaleDateString("en-IN", { day: "numeric", month: "short" });
}

async function readExpense() {
  const text = $("expenseText").value.trim();
  if (!text) return setExpenseStatus("Type an expense first, for example “Spent ₹350 on vegetables today”.", true);
  setExpenseStatus("Reading it on this device…");
  $("expenseRead").disabled = true;
  try {
    const d = await extractExpense(text);
    fillDraft(d, "Read on this device by the model. Category is a suggestion.");
    setExpenseStatus("Check the amount and category, then confirm.");
  } catch {
    // The on-device model is unavailable: fall back to the rule-based reader, and say so.
    const d = parseExpenseText(text);
    if (!d) {
      $("expenseForm").hidden = true;
      return setExpenseStatus("No amount found. Add the amount in the sentence, for example ₹350.", true);
    }
    fillDraft(d, "Read by rules, because the on-device model isn't available. Category is a suggestion.");
    setExpenseStatus("Check the amount and category, then confirm.");
  } finally {
    $("expenseRead").disabled = false;
  }
}

function saveExpense() {
  const rupees = Number($("expAmount").value);
  if (!Number.isFinite(rupees) || rupees <= 0) return setExpenseStatus("Enter an amount above zero before confirming.", true);
  const row = addExpense({
    amountPaise: Math.round(rupees * 100),
    category: $("expCategory").value,
    note: $("expNote").value,
    source: "confirmed",
  });
  draft = null;
  $("expenseText").value = "";
  $("expenseForm").hidden = true;
  setExpenseStatus("");
  location.hash = "#activity";
  return row;
}

function renderSettings() {
  const on = cloudAllowed();
  $("cloudPill").textContent = on ? "On" : "Off";
  $("cloudPill").className = "pill" + (on ? " on" : "");
  $("cloudText").textContent = on
    ? "Cloud AI is on. Smart and Cloud scans, Check again in cloud, and PDF audits may send text, screenshots or PDFs to Google's cloud AI."
    : "Cloud AI is off. Scans run on this device only.";
  $("cloudOff").hidden = !on;
  $("cloudOn").textContent = on ? "Review terms" : "Review and turn on";
  $("ver").textContent = TERMS_VERSION;
  try {
    const saved = JSON.parse(localStorage.getItem("truecost.terms"));
    $("when").textContent = saved?.acceptedAt ? `accepted ${new Date(saved.acceptedAt).toLocaleString()}` : "not accepted";
  } catch {
    $("when").textContent = "not accepted";
  }
  renderVoicePickers();
  checkModel();
}

// Voice and language, as on Android. Saved in this browser and used by Listen and Talk to Meya (Live).
function renderVoicePickers() {
  const { voiceName, language } = getVoicePrefs();
  $("voicePicker").innerHTML = VOICES.map((v) => `<button class="chip${v.name === voiceName ? " on" : ""}" type="button" data-voice="${v.name}" aria-pressed="${v.name === voiceName}">${v.name} · ${esc(v.tagline)}</button>`).join("");
  $("langPicker").innerHTML = LANGUAGES.map((l) => `<button class="chip${l.bcp47 === language.bcp47 ? " on" : ""}" type="button" data-lang="${l.bcp47}" aria-pressed="${l.bcp47 === language.bcp47}">${l.displayName} · ${esc(l.nativeLabel)}</button>`).join("");
}

async function checkModel() {
  if (typeof LanguageModel === "undefined") {
    $("modelPill").textContent = "Not available";
    $("modelText").textContent = "This browser doesn't expose the on-device model. Use Chrome desktop 139 or later, with the Gemini Nano flag enabled.";
    return;
  }
  try {
    const status = await LanguageModel.availability({ expectedOutputs: [{ type: "text", languages: ["en"] }] });
    const text = {
      available: ["Ready", "This device can run the model privately."],
      downloadable: ["Download needed", "The model downloads the first time you scan, or when you tap Prepare on the scan page."],
      downloading: ["Downloading", "The model is downloading. Scans will work once it finishes."],
      unavailable: ["Not available", "This device can't run the model. Smart scans will use cloud, if you've turned it on."],
    }[status] ?? ["Unknown", status];
    $("modelPill").textContent = text[0];
    $("modelText").textContent = text[1];
  } catch (e) {
    $("modelPill").textContent = "Error";
    $("modelText").textContent = e.message;
  }
}

export function initMeya({ onConsentChange: changed }) {
  onConsentChange = changed;

  $("homeAskForm").addEventListener("submit", (e) => {
    e.preventDefault();
    pendingQuestion = $("homeAsk").value.trim();
    location.hash = "#askMeya";
  });
  $("askForm").addEventListener("submit", (e) => {
    e.preventDefault();
    answerQuestion($("askInput").value);
  });
  document.querySelectorAll("[data-q]").forEach((b) => b.addEventListener("click", () => {
    $("askInput").value = b.dataset.q;
    answerQuestion(b.dataset.q);
  }));
  $("askListen").addEventListener("click", async () => {
    $("askListenStatus").textContent = "Preparing audio…";
    try {
      playWav(await speakText($("askA").textContent));
      $("askListenStatus").textContent = "Playing.";
    } catch (e) {
      $("askListenStatus").innerHTML = `<span class="err">${esc(e.message)}</span>`;
    }
  });
  $("notifyOn").addEventListener("click", async () => {
    if ("Notification" in window) await Notification.requestPermission();
    renderReminders();
  });
  initLive();
  $("expenseRead").addEventListener("click", readExpense);
  $("expenseSave").addEventListener("click", saveExpense);

  $("cloudOff").addEventListener("click", () => {
    revokeCloud();
    onConsentChange();
    renderSettings();
  });

  $("voicePicker").addEventListener("click", (e) => {
    const b = e.target.closest("[data-voice]");
    if (!b) return;
    setVoice(b.dataset.voice);
    renderVoicePickers();
  });
  $("langPicker").addEventListener("click", (e) => {
    const b = e.target.closest("[data-lang]");
    if (!b) return;
    setLanguage(b.dataset.lang);
    renderVoicePickers();
  });

  // Demo data. Clearing takes two taps so a stray click can't wipe the data.
  const CLEAR_LABEL = "Clear all subscriptions and expenses";
  let clearArmed = false;
  $("clearData").addEventListener("click", () => {
    if (!clearArmed) {
      clearArmed = true;
      $("clearData").textContent = "Tap again to delete everything";
      $("clearStatus").textContent = "This removes all subscriptions and expenses saved in this browser.";
      setTimeout(() => {
        clearArmed = false;
        $("clearData").textContent = CLEAR_LABEL;
      }, 6000);
      return;
    }
    clearArmed = false;
    clearCommitments();
    clearExpenses();
    localStorage.removeItem("meya.notified");
    $("clearData").textContent = CLEAR_LABEL;
    $("clearStatus").textContent = "Cleared. Subscriptions and expenses are empty. Restore sample data to bring them back.";
  });
  $("restoreData").addEventListener("click", () => {
    restoreSampleCommitments();
    restoreSampleExpenses();
    localStorage.removeItem("meya.notified");
    $("clearStatus").textContent = "Sample subscriptions and expenses are back.";
  });
}

export function renderMeya(name) {
  if (name === "home") renderHome();
  if (name === "activity") renderActivity();
  if (name === "insights") renderInsights();
  if (name === "askMeya") renderAsk();
  if (name === "addExpense") renderAddExpense();
  if (name === "settings") renderSettings();
  if (name === "live") renderLive();
  if (name === "truecostHome") renderScanSummaries();
}
