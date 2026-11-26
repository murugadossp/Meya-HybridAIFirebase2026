import sample from "../../shared/fixtures/gym-offer.json";
import { auditPdf, extractTerms, prepareDevice } from "./ai.js";
import { breakdownText, commitmentCost, formatINR, matchEvidence } from "./finance.js";
import { cloudAllowed, revokeCloud } from "./consent.js";
import { dateBefore, displayDate, getCommitments, saveCommitments } from "./commitments.js";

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

// Session state: the last extraction, so later screens can use it.
const state = { text: "", imageFile: null, terms: null, source: null, ms: 0, edited: false, cloud: null, commitmentId: null };

// ---- Views ----------------------------------------------------------------
function show(name) {
  document.querySelectorAll(".view").forEach((v) => v.classList.toggle("on", v.dataset.view === name));
  window.scrollTo({ top: 0 });
}
document.querySelectorAll("[data-go]").forEach((b) => b.addEventListener("click", () => show(b.dataset.go)));

function refreshConsent() {
  const on = cloudAllowed();
  $("fallbackState").textContent = on ? "Cloud: on" : "Cloud: off";
  $("fallbackState").className = "pill" + (on ? " on" : "");
  $("revoke").hidden = !on;
}
$("revoke").addEventListener("click", () => {
  revokeCloud();
  refreshConsent();
  $("status").textContent = "Cloud is off. Scans stay on this device.";
});
$("sample").addEventListener("click", () => { $("offer").value = sample.text; });

// Welcome shows once; after that the app opens on the scan screen.
show(localStorage.getItem("truecost.welcomed") ? "scan" : "welcome");
document.querySelector('[data-view="welcome"] [data-go="scan"]').addEventListener("click", () => {
  localStorage.setItem("truecost.welcomed", "1");
});
refreshConsent();

// ---- Scan -> scanning -> confirm -------------------------------------------
const mode = () => (cloudAllowed() ? "smart" : "private");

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
  document.querySelectorAll("#scanSteps li").forEach((li) => li.classList.remove("done"));
  show("scanning");
  setStep("st-read");
  try {
    setStep("st-terms");
    const { terms, source, ms } = await extractTerms(m, { text, imageFile: state.imageFile ?? undefined });
    setStep("st-check");
    Object.assign(state, { terms, source, ms });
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
  show("reveal");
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
  $("toDeepAudit").hidden = false;
  renderEvidence();
}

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
}

$("toDeepAudit").addEventListener("click", () => {
  $("deepAuditFile").value = "";
  $("deepAuditStatus").innerHTML = cloudAllowed()
    ? "Choose a PDF terms document to send for cloud analysis."
    : 'Cloud is off. <a href="/terms.html">Review and turn on cloud</a> to enable PDF audits.';
  $("deepAuditResults").innerHTML = "";
  show("deepAudit");
});
$("openDeepAudit").addEventListener("click", () => $("toDeepAudit").click());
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
  $("deepAuditResults").innerHTML = "";
  try {
    const { findings, ms } = await auditPdf(file);
    renderDeepAudit(findings, file.name, false, ms);
    $("deepAuditStatus").textContent = "Review each quote and page in the original PDF.";
  } catch (e) {
    const message = !navigator.onLine ? "Network unavailable. Reconnect and try the audit again." : e.message;
    $("deepAuditStatus").textContent = `PDF audit failed: ${message}`;
  } finally {
    $("deepAuditRun").disabled = false;
  }
});

// ---- Sample commitments and in-app reminders -------------------------------
let commitments = getCommitments();
function renderCommitments() {
  const monthly = commitments.reduce((sum, row) => sum + (Number(row.monthlyPaise) || 0), 0);
  const ordered = [...commitments].sort((a, b) => (a.nextPayment || "9999").localeCompare(b.nextPayment || "9999"));
  const cancelSoon = ordered.filter((row) => {
    if (!row.cancelBy) return false;
    const days = (new Date(`${row.cancelBy}T23:59:59`) - Date.now()) / 86400000;
    return days >= 0 && days <= 14;
  }).length;
  $("commitmentTotals").innerHTML = `<p class="muted">Estimated monthly cost</p><div class="big">${formatINR(monthly)}</div><p class="muted">${formatINR(monthly * 12)} / year · ${commitments.length} active commitments</p><p class="warn">${cancelSoon ? `${cancelSoon} cancel-by date${cancelSoon === 1 ? "" : "s"} within 14 days` : "No cancel-by dates within 14 days"}</p>`;
  $("commitmentList").innerHTML = ordered.map((row) => `<button class="commitment-card" data-commit-id="${esc(row.id)}"><span><b>${esc(row.name)}</b><small>${esc(row.category)} · ${esc(row.paymentLabel)} · ${displayDate(row.nextPayment)}</small><small class="${row.cancelBy ? "warn" : "muted"}">${row.cancelBy ? `Cancel by ${displayDate(row.cancelBy)}` : "No cancel-by date in sample"}</small></span><strong>${formatINR(row.monthlyPaise)}<small>/ month</small></strong></button>`).join("");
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
    : '<b>No cancel-by date in this sample</b><p class="muted">Check the original agreement for cancellation conditions.</p>';
  $("commitmentPaid").textContent = `${formatINR(row.paidPaise)} of ${formatINR(row.totalPaise)}`;
  $("commitmentEvidence").innerHTML = row.evidence.map((e) => `<article class="evrow"><div><b>${esc(e.title)}</b><q>“${esc(e.quote)}”</q></div><span class="page-tag">Page ${e.page}</span></article>`).join("");
  const reminder = row.reminderDate || "";
  const input = $("reminderDate");
  input.value = reminder;
  input.min = new Date().toISOString().slice(0, 10);
  input.max = row.cancelBy ? dateBefore(row.cancelBy) : "";
  $("reminderStatus").textContent = reminder ? `In-app reminder date: ${displayDate(reminder)}` : "No in-app reminder set.";
  show("commitmentDetail");
}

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
$("openCommitments").addEventListener("click", () => {
  commitments = getCommitments();
  renderCommitments();
  show("commitments");
});
$("commitmentBack").addEventListener("click", () => {
  renderCommitments();
  show("commitments");
});
renderCommitments();

// Start on the right screen when the page opens.
