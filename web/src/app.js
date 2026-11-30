import sample from "../../shared/fixtures/gym-offer.json";
import { auditPdf, extractTerms, prepareDevice, playWav, speakText } from "./ai.js";
import { breakdownText, commitmentCost, formatINR, matchEvidence } from "./finance.js";
import { cloudAllowed, revokeCloud } from "./consent.js";
import { dateBefore, displayDate, getCommitments, nextTwelveMonthsPaise, saveCommitments } from "./commitments.js";
import { initMeya, renderMeya } from "./meya.js";
import { sampleOffers } from "./samples.js";

const $ = (id) => document.getElementById(id);
const esc = (s) => String(s).replace(/[&<>"]/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" })[c]);
const LABELS = { on_device: "● On-device", in_cloud: "☁ Cloud", unknown: "Source unknown" };
const EXPECTED = ["advertised_price", "billing_period", "minimum_commitment_months", "tax_excluded_percent", "cancellation_fee", "intro_price", "intro_months", "auto_renews"];
const MONTH_FIELDS = ["minimum_commitment_months", "intro_months"];
const FIELD_LABELS = {
  advertised_price: "Price (₹ per period)",
  billing_period: "Billing period",
  minimum_commitment_months: "Minimum commitment (months)",
  tax_excluded_percent: "Tax not included (%)",
  cancellation_fee: "Early-cancellation fee (₹)",
  intro_price: "Intro price (₹)",
  intro_months: "Intro period (months)",
  auto_renews: "Renews automatically?",
};

// Which bottom/side tab each view belongs to. Welcome has no tab.
const NAV_OF = {
  home: "home", truecostHome: "home", scan: "home", scanning: "home", confirm: "home", needs: "home", reveal: "home",
  evidence: "home", audit: "home", fallback: "home", deepAudit: "home", deepAuditResults: "home",
  activity: "activity", addExpense: "activity", insights: "activity", askMeya: "home", live: "home",
  commitments: "subs", commitmentDetail: "subs",
  settings: "settings",
};
const NAV_TARGET = { home: "home", activity: "activity", subs: "commitments", settings: "settings" };
const VIEWS = ["welcome", ...Object.keys(NAV_OF)];

// Session state: the last extraction, so later screens can use it.
const state = { text: "", imageFile: null, terms: null, source: null, ms: 0, edited: false, cloud: null, commitmentId: null, deepFile: null };

// ---- Views and routing -----------------------------------------------------
function show(name, { fromHash = false } = {}) {
  if (!VIEWS.includes(name)) name = "home";
  document.querySelectorAll(".view").forEach((v) => v.classList.toggle("on", v.dataset.view === name));
  document.body.classList.toggle("bare", name === "welcome");
  const tab = NAV_OF[name];
  document.querySelectorAll("[data-nav]").forEach((b) => {
    const on = b.dataset.nav === tab;
    b.classList.toggle("on", on);
    if (on) b.setAttribute("aria-current", "page"); else b.removeAttribute("aria-current");
  });
  if (!fromHash && location.hash !== `#${name}`) history.pushState(null, "", `#${name}`);
  if (name === "commitments") renderCommitments();
  if (name === "deepAudit") prepareDeepAudit();
  renderMeya(name);
  window.scrollTo({ top: 0 });
}
window.addEventListener("hashchange", () => show(location.hash.slice(1) || "home", { fromHash: true }));

document.querySelectorAll("[data-go]").forEach((b) => b.addEventListener("click", () => show(b.dataset.go)));
document.querySelectorAll("[data-nav]").forEach((b) => b.addEventListener("click", () => show(NAV_TARGET[b.dataset.nav])));

function refreshConsent() {
  const on = cloudAllowed();
  $("fallbackState").textContent = on ? "Cloud: on" : "Cloud: off";
  $("fallbackState").className = "pill" + (on ? " on" : "");
  $("cloudHint").textContent = on ? "on" : "off";
  $("revoke").hidden = !on;
}
$("revoke").addEventListener("click", () => {
  revokeCloud();
  refreshConsent();
  renderMeya("settings");
});
const SAMPLES = sampleOffers(sample.text);
document.querySelectorAll("[data-sample]").forEach((chip) => chip.addEventListener("click", () => {
  const offer = SAMPLES.find((s) => s.id === chip.dataset.sample);
  if (offer) $("offer").value = offer.text;
}));
$("commitmentBack").addEventListener("click", () => show("commitments"));

initMeya({ onConsentChange: refreshConsent });
refreshConsent();
document.querySelector('[data-view="welcome"] [data-go="home"]').addEventListener("click", () => {
  localStorage.setItem("meya.welcomed", "1");
});
document.querySelectorAll("[data-nav]").forEach((b) => b.addEventListener("click", () => localStorage.setItem("meya.welcomed", "1")));

// ---- Scan -> reading -> confirm -------------------------------------------
const mode = () => (cloudAllowed() ? "smart" : "private");

// Badge on the scanning screen: where the scan runs. Pending shows the expected route; final shows the reported source.
const BADGE_TEXT = { on_device: "● On-device", in_cloud: "☁ Cloud", unknown: "Source unknown" };
function setScanBadge(source, pending = false) {
  const key = BADGE_TEXT[source] ? source : "unknown";
  $("scanBadge").className = `badge ${key}`;
  $("scanBadge").textContent = pending ? `${BADGE_TEXT[key]} · running` : BADGE_TEXT[key];
}

function setStep(id) {
  document.querySelectorAll("#scanSteps li").forEach((li) => li.classList.toggle("done", false));
  const order = ["st-read", "st-terms", "st-tax", "st-check"];
  order.slice(0, order.indexOf(id) + 1).forEach((s) => $(s).classList.add("done"));
}

$("prep").addEventListener("click", async () => {
  $("status").textContent = "Preparing on-device model…";
  try {
    await prepareDevice("private", (p) => ($("status").textContent = `Downloading model: ${Math.round(p * 100)}%`));
    $("status").textContent = "On-device model ready.";
  } catch (e) {
    $("status").innerHTML = `<span class="err">${esc(e.message)}</span>`;
  }
});

$("run").addEventListener("click", async () => {
  const text = $("offer").value.trim();
  const imageFile = $("img").files[0];
  if (!text && !imageFile) {
    $("status").innerHTML = '<span class="err">Add offer text or a screenshot.</span>';
    return;
  }
  state.text = text;
  state.imageFile = imageFile ?? null;
  state.edited = false;
  state.cloud = null;
  const m = mode();
  $("scanMode").textContent = m === "smart" ? "Reading your offer." : "Running on this device. Nothing is sent.";
  // Expected route: a screenshot in Smart mode goes to cloud when cloud is allowed; everything else starts on device.
  setScanBadge(m === "smart" && imageFile && cloudAllowed() ? "in_cloud" : "on_device", true);
  document.querySelectorAll("#scanSteps li").forEach((li) => li.classList.remove("done"));
  show("scanning");
  setStep("st-read");
  try {
    setStep("st-terms");
    const { terms, source, ms } = await extractTerms(m, { text, imageFile: state.imageFile ?? undefined });
    setStep("st-check");
    Object.assign(state, { terms, source, ms });
    setScanBadge(source);
    buildFields();
    show("confirm");
  } catch (e) {
    // Private mode with no on-device model: offer the fallback screen.
    show("fallback");
    $("fallbackTitle").textContent = m === "private" ? "This device can't run the AI privately" : "Smart scan couldn't finish";
    retryMode = m === "smart" ? "private" : (cloudAllowed() ? "smart" : "private");
    $("fallbackSmart").classList.toggle("selected", retryMode === "smart");
    $("fallbackPrivate").classList.toggle("selected", retryMode === "private");
    $("fallbackMessage").textContent = e.message;
  }
});

// When private scanning is unavailable, let the user choose a mode and retry the same offer.
let retryMode = null;
function retryScan(modeKey) {
  if (modeKey === "smart" && !cloudAllowed()) {
    $("fallbackMessage").innerHTML = 'Cloud is off. <a href="/terms.html">Review and turn on cloud</a> to use Smart scan.';
    return;
  }
  retryMode = modeKey;
  $("fallbackMessage").textContent = modeKey === "smart"
    ? "Smart scan tries this device first and can use cloud AI with your existing consent."
    : "Private scan stays on this device and needs a supported browser and model.";
  $("fallbackSmart").classList.toggle("selected", modeKey === "smart");
  $("fallbackPrivate").classList.toggle("selected", modeKey === "private");
}
$("fallbackSmart").addEventListener("click", () => retryScan("smart"));
$("fallbackPrivate").addEventListener("click", () => retryScan("private"));
$("fallbackContinue").addEventListener("click", async () => {
  if (!retryMode) retryMode = cloudAllowed() ? "smart" : "private";
  const m = retryMode;
  $("fallbackContinue").disabled = true;
  $("fallbackMessage").textContent = m === "smart" ? "Running Smart scan…" : "Trying Private scan…";
  try {
    const { terms, source, ms } = await extractTerms(m, { text: state.text, imageFile: state.imageFile ?? undefined });
    Object.assign(state, { terms, source, ms, edited: false });
    setScanBadge(source);
    buildFields();
    show("confirm");
  } catch (e) {
    $("fallbackMessage").textContent = e.message;
  } finally {
    $("fallbackContinue").disabled = false;
  }
});

// ---- Confirm details -------------------------------------------------------
function evidenceFor(field) {
  const hit = (state.terms.evidence ?? []).find((e) => e.field === field);
  return hit?.quote ?? "";
}

function buildFields() {
  const t = state.terms;
  const options = {
    billing_period: [["", "Not stated"], ["monthly", "Monthly"], ["yearly", "Yearly"], ["one_time", "One-time"]],
    auto_renews: [["", "Not stated"], ["true", "Yes, automatically"], ["false", "No"]],
  };
  $("fields").innerHTML = EXPECTED.map((f) => {
    const v = t[f];
    const quote = evidenceFor(f);
    // Screenshot values cannot be checked against text, so they always ask the user to confirm.
    const status = v == null ? "" : state.imageFile && !state.text ? "Read from screenshot, please confirm" : quote ? "Source matched" : "Needs confirmation";
    let input;
    if (options[f]) {
      input = `<select id="f-${f}">${options[f].map(([val, label]) => `<option value="${val}" ${String(v ?? "") === val ? "selected" : ""}>${label}</option>`).join("")}</select>`;
    } else {
      const step = MONTH_FIELDS.includes(f) ? "1" : "any";
      const min = f === "minimum_commitment_months" ? "1" : "0";
      input = `<input id="f-${f}" type="number" step="${step}" min="${min}" value="${v ?? ""}" placeholder="Not stated">`;
    }
    return `<div class="field"><label for="f-${f}">${FIELD_LABELS[f]}</label>${input}<small>${v == null ? "Not stated in the offer." : `${status}${quote ? ` · "${esc(quote)}"` : ""}`}</small></div>`;
  }).join("");
}

function readFields() {
  const out = { ...state.terms };
  for (const f of EXPECTED) {
    const el = $(`f-${f}`);
    if (!el) continue;
    if (f === "billing_period") out[f] = el.value || null;
    else if (f === "auto_renews") out[f] = el.value === "" ? null : el.value === "true";
    else out[f] = el.value === "" ? null : Number(el.value);
  }
  return out;
}

$("showCost").addEventListener("click", () => {
  const edited = readFields();
  state.edited = EXPECTED.some((f) => edited[f] !== state.terms[f]);
  state.terms = edited;
  renderReveal();
  const c = commitmentCost(state.terms);
  // Never show a total that guesses: missing inputs go to the Needs your input screen first.
  if (c.total == null || c.taxUnknown) {
    renderNeeds(c);
    show("needs");
  } else {
    show("reveal");
  }
});

// ---- Needs your input ------------------------------------------------------
function renderNeeds(c) {
  const missing = c.total == null ? c.missing : ["tax rate"];
  $("needsList").innerHTML = missing.map((m) => `<div class="minirow"><span><b>${esc(m)}</b><br><small class="muted">Not stated in the offer</small></span><span class="q">Needs input</span></div>`).join("")
    || '<p class="muted">Nothing missing.</p>';
}
$("needsFix").addEventListener("click", () => {
  buildFields();
  show("confirm");
});

// ---- Reveal ----------------------------------------------------------------
function renderReveal() {
  const t = state.terms;
  const cls = { on_device: "on", in_cloud: "in" }[state.source] ?? "unknown";
  $("badge").className = `badge ${cls}`;
  $("badge").textContent = LABELS[state.source] ?? state.source;
  $("timing").textContent = `${state.ms} ms`;
  const c = commitmentCost(t);
  if (c.total == null) {
    $("total").textContent = "Needs your input";
    $("breakdown").textContent = `Not stated in the offer: ${c.missing.join(", ")}.`;
  } else if (c.taxUnknown) {
    $("total").textContent = "Needs your input";
    $("breakdown").textContent = `Tax not stated. Before tax: ${breakdownText(t, c)}`;
  } else {
    $("total").textContent = formatINR(c.total);
    $("breakdown").textContent = breakdownText(t, c);
  }
  $("fee").textContent = c.conditionalFee ? `⚠ Plus ${formatINR(c.conditionalFee)} if you cancel early (not included above).` : "";
  $("edited").textContent = state.edited ? "You changed some details. The cost uses your numbers." : "";
  $("toAudit").hidden = !cloudAllowed();
  $("saveStatus").textContent = "";
  renderEvidence();
}

// Save a scanned offer as a commitment (feeds Subscriptions). Only when the total is known.
$("saveCommitment").addEventListener("click", () => {
  const t = state.terms;
  const c = commitmentCost(t);
  if (c.total == null || c.taxUnknown) {
    $("saveStatus").textContent = "Add the missing details before saving this subscription.";
    return;
  }
  const rows = getCommitments();
  const monthlyPaise = t.billing_period === "monthly" ? Math.round(t.advertised_price * 100) : Math.round(c.total / Math.max(1, c.months ?? 1));
  const today = new Date().toISOString().slice(0, 10);
  rows.push({
    id: `scan-${Date.now()}`, name: `Scanned offer · ${today}`, category: "Scanned", status: "Active",
    monthlyPaise, nextPayment: null, paymentLabel: t.billing_period === "monthly" ? "Monthly" : "Scanned offer",
    cancelBy: null, paymentTerms: `${formatINR(Math.round((t.advertised_price ?? 0) * 100))} ${t.billing_period ?? ""}`.trim(),
    paidPaise: 0, totalPaise: c.total, remainingMonths: c.months ?? null,
    evidence: (t.evidence ?? []).map((e) => ({ title: FIELD_LABELS[e.field] ?? e.field, quote: e.quote, page: null })),
  });
  saveCommitments(rows);
  $("saveStatus").innerHTML = 'Saved to Subscriptions. <a href="#commitments">View it</a>';
});

// Read the real cost aloud. Cloud only; the text is the total and breakdown already on screen.
$("listenCost").addEventListener("click", async () => {
  const text = [`Real cost ${$("total").textContent}.`, $("breakdown").textContent, $("fee").textContent].filter(Boolean).join(" ");
  $("listenStatus").textContent = "Preparing audio…";
  $("listenCost").disabled = true;
  try {
    playWav(await speakText(text));
    $("listenStatus").textContent = "Playing.";
  } catch (e) {
    $("listenStatus").innerHTML = `<span class="err">${esc(e.message)}</span>`;
  } finally {
    $("listenCost").disabled = false;
  }
});

// ---- Evidence --------------------------------------------------------------
function renderEvidence() {
  const t = state.terms;
  const cited = new Set((t.evidence ?? []).map((e) => e.field));
  const uncited = EXPECTED.filter((f) => t[f] != null && !cited.has(f)).map((f) => ({ field: f, quote: "", matched: false }));
  const ev = [
    ...(state.text ? matchEvidence(state.text, t.evidence ?? []) : (t.evidence ?? []).map((e) => ({ ...e, matched: null }))),
    ...uncited,
  ];
  $("evidence").innerHTML = ev
    .map((e) => `<div class="evrow"><div><b>${esc(FIELD_LABELS[e.field] ?? e.field)}</b><q>${esc(e.quote || "No quote given")}</q></div><span class="${e.matched ? "ok" : "q"}">${e.matched === null ? "Check image" : e.matched ? "Source matched" : "Needs confirmation"}</span></div>`)
    .join("");
  $("raw").textContent = JSON.stringify(t, null, 2);
}

// ---- Cloud check (audit results) -------------------------------------------
$("toAudit").addEventListener("click", async () => {
  show("audit");
  $("auditBody").innerHTML = "";
  $("auditIntro").textContent = "Running the same offer through cloud AI…";
  try {
    const { terms, ms } = await extractTerms("cloud", { text: state.text, imageFile: state.imageFile ?? undefined });
    state.cloud = { terms, ms };
    renderAudit();
  } catch (e) {
    $("auditIntro").innerHTML = `<span class="err">Cloud check failed: ${esc(e.message)}</span>`;
  }
});

function renderAudit() {
  const local = state.terms;
  const cloud = state.cloud.terms;
  const rows = [...EXPECTED, "currency"].map((f) => {
    const a = local[f] ?? null;
    const b = cloud[f] ?? null;
    const same = String(a) === String(b);
    return `<tr><td>${esc(FIELD_LABELS[f] ?? "Currency")}</td><td>${esc(a ?? "Not stated")}</td><td>${esc(b ?? "Not stated")}</td><td class="${same ? "" : "diff"}">${same ? "Same" : "Differs"}</td></tr>`;
  });
  const diffs = rows.filter((r) => r.includes("Differs")).length;
  $("auditIntro").textContent = diffs ? `${diffs} field${diffs === 1 ? "" : "s"} differ. Check those against the offer.` : "Cloud and on-device agree on every field.";
  $("auditBody").innerHTML = `<table class="cmp"><thead><tr><th>Field</th><th>On-device</th><th>Cloud</th><th>Result</th></tr></thead><tbody>${rows.join("")}</tbody></table><p class="muted" style="margin-top:12px">Cloud took ${state.cloud.ms} ms.</p>`;
}

// ---- PDF deep audit --------------------------------------------------------
const FITZONE_FINDINGS = [
  { title: "Auto-renews for 12 months", quote: "Membership renews automatically for a further 12 months unless cancelled 30 days before expiry.", page: 3 },
  { title: "₹1,500 yearly maintenance fee", quote: "An annual facility maintenance fee of ₹1,500 is payable at joining.", page: 2 },
  { title: "Freeze limited to 30 days", quote: "Membership freeze is limited to 30 days in any membership year.", page: 4 },
];

function renderDeepAudit(findings, filename, sampleMode = false, ms = null) {
  $("deepAuditIntro").textContent = `${filename}${sampleMode ? " · sample results" : " · cloud processed"}${ms == null ? "" : ` · ${ms} ms`}`;
  $("deepAuditResults").innerHTML = findings.length
    ? findings.map((f) => `<article class="evrow"><div><b>${esc(f.title)}</b><q>“${esc(f.quote)}”</q></div><span class="page-tag">Page ${f.page}</span></article>`).join("")
    : '<p class="muted">No additional terms were found in this PDF. Check the original document before relying on that result.</p>';
  show("deepAuditResults");
}

function prepareDeepAudit() {
  $("deepAuditFile").value = "";
  $("deepAuditStatus").innerHTML = cloudAllowed()
    ? "Choose a PDF terms document to send for cloud analysis."
    : 'Cloud is off. <a href="/terms.html">Review and turn on cloud</a> to enable PDF audits.';
  $("deepAuditResults").innerHTML = "";
}
$("toDeepAudit").addEventListener("click", () => show("deepAudit"));
// Made-up sample contracts: put the chosen one in the file input, so Send still starts the upload.
document.querySelectorAll("[data-sample]").forEach((button) => button.addEventListener("click", async () => {
  const name = button.dataset.sample;
  try {
    const response = await fetch(`/samples/${name}`);
    if (!response.ok) throw new Error(String(response.status));
    const files = new DataTransfer();
    files.items.add(new File([await response.blob()], name, { type: "application/pdf" }));
    $("deepAuditFile").files = files.files;
    $("deepAuditStatus").textContent = `${name} is ready. Press Send PDF for audit.`;
  } catch {
    $("deepAuditStatus").textContent = "Couldn't load that sample. Try the Download link instead.";
  }
}));
$("deepAuditSample").addEventListener("click", () => {
  renderDeepAudit(FITZONE_FINDINGS, "FitZone_Terms.pdf", true);
});
$("deepAuditRun").addEventListener("click", async () => {
  const file = $("deepAuditFile").files[0];
  if (!cloudAllowed()) {
    $("deepAuditStatus").innerHTML = 'Cloud is off. <a href="/terms.html">Review and turn on cloud</a> before sending a PDF.';
    return;
  }
  if (!file) {
    $("deepAuditStatus").textContent = "Choose a PDF first.";
    return;
  }
  if (!navigator.onLine) {
    $("deepAuditStatus").textContent = "Network unavailable. Reconnect and try the audit again.";
    return;
  }
  $("deepAuditRun").disabled = true;
  $("deepAuditStatus").textContent = "Sending the PDF to cloud AI and checking its terms…";
  try {
    const { findings, ms } = await auditPdf(file);
    renderDeepAudit(findings, file.name, false, ms);
  } catch (e) {
    const message = !navigator.onLine ? "Network unavailable. Reconnect and try the audit again." : e.message;
    $("deepAuditStatus").textContent = `PDF audit failed: ${message}`;
  } finally {
    $("deepAuditRun").disabled = false;
  }
});

// ---- Subscriptions and in-app reminders ------------------------------------
let commitments = getCommitments();
function renderCommitments() {
  commitments = getCommitments();
  const monthly = commitments.reduce((sum, row) => sum + (Number(row.monthlyPaise) || 0), 0);
  const ordered = [...commitments].sort((a, b) => (a.nextPayment || "9999").localeCompare(b.nextPayment || "9999"));
  const cancelSoon = ordered.filter((row) => {
    if (!row.cancelBy) return false;
    const days = (new Date(`${row.cancelBy}T23:59:59`) - Date.now()) / 86400000;
    return days >= 0 && days <= 14;
  }).length;
  $("commitmentTotals").innerHTML = `<p class="muted">Estimated monthly cost</p><div class="big">${formatINR(monthly)}</div><p class="muted">${formatINR(nextTwelveMonthsPaise(commitments))} over the next 12 months · ${commitments.length} active subscriptions</p><p class="warn">${cancelSoon ? `${cancelSoon} cancel-by date${cancelSoon === 1 ? "" : "s"} within 14 days` : "No cancel-by dates within 14 days"}</p>`;
  $("commitmentList").innerHTML = ordered.map((row) => `<button class="commitment-card" data-commit-id="${esc(row.id)}"><span><b>${esc(row.name)}</b><small>${esc(row.category)} · ${esc(row.paymentLabel)} · ${displayDate(row.nextPayment)}</small><small class="${row.cancelBy ? "warn" : "muted"}">${row.cancelBy ? `Cancel by ${displayDate(row.cancelBy)}` : "No cancel-by date"}</small></span><strong>${formatINR(row.monthlyPaise)}<small>/ month</small></strong></button>`).join("");
}

function renderCommitmentDetail(id) {
  const row = commitments.find((item) => item.id === id);
  if (!row) return;
  state.commitmentId = id;
  $("commitmentDetailName").textContent = row.name;
  $("commitmentDetailMeta").textContent = `${row.category} · ${row.paymentLabel}`;
  $("commitmentNextAmount").textContent = formatINR(row.monthlyPaise);
  $("commitmentNextMeta").textContent = `${displayDate(row.nextPayment)} · ${row.paymentTerms}`;
  $("commitmentCancel").innerHTML = row.cancelBy
    ? `<b>Cancel by ${displayDate(row.cancelBy)}</b><p class="muted">Use this date to avoid the next renewal. Confirm the deadline in your original terms.</p>`
    : '<b>No cancel-by date</b><p class="muted">Check the original agreement for cancellation conditions.</p>';
  $("commitmentPaid").textContent = `${formatINR(row.paidPaise)} of ${formatINR(row.totalPaise)}`;
  $("commitmentEvidence").innerHTML = row.evidence.map((e) => `<article class="evrow"><div><b>${esc(e.title)}</b><q>“${esc(e.quote)}”</q></div>${e.page ? `<span class="page-tag">Page ${e.page}</span>` : ""}</article>`).join("");
  const reminder = row.reminderDate || "";
  const input = $("reminderDate");
  input.value = reminder;
  input.min = new Date().toISOString().slice(0, 10);
  input.max = row.cancelBy ? dateBefore(row.cancelBy) : "";
  $("reminderStatus").textContent = reminder ? `In-app reminder date: ${displayDate(reminder)}` : "No in-app reminder set.";
  show("commitmentDetail");
}

// Remove one subscription. Two taps, so a stray click can't delete it.
let removeArmed = false;
$("commitmentRemove").addEventListener("click", () => {
  if (!removeArmed) {
    removeArmed = true;
    $("commitmentRemove").textContent = "Tap again to remove";
    setTimeout(() => {
      removeArmed = false;
      $("commitmentRemove").textContent = "Remove subscription";
    }, 6000);
    return;
  }
  removeArmed = false;
  saveCommitments(getCommitments().filter((c) => c.id !== state.commitmentId));
  state.commitmentId = null;
  $("commitmentRemove").textContent = "Remove subscription";
  show("commitments");
});

$("commitmentList").addEventListener("click", (event) => {
  const button = event.target.closest("[data-commit-id]");
  if (button) renderCommitmentDetail(button.dataset.commitId);
});
$("reminderSave").addEventListener("click", () => {
  const row = commitments.find((item) => item.id === state.commitmentId);
  const date = $("reminderDate").value;
  if (!row) return;
  if (date && (date < $("reminderDate").min || ($("reminderDate").max && date > $("reminderDate").max))) {
    $("reminderStatus").textContent = "Choose a date from today through the day before the cancel-by date.";
    return;
  }
  row.reminderDate = date || null;
  saveCommitments(commitments);
  $("reminderStatus").textContent = date ? `In-app reminder date saved: ${displayDate(date)}` : "Reminder cleared.";
});

// First launch shows Welcome once. After that the hash picks the screen, default Home.
// Runs last so every module-level binding above is initialised before the first render.
const hashView = location.hash.slice(1);
const welcomed = localStorage.getItem("meya.welcomed") || localStorage.getItem("truecost.welcomed");
if (hashView && VIEWS.includes(hashView)) show(hashView, { fromHash: true });
else show(welcomed ? "home" : "welcome", { fromHash: true });
