import sample from "../../shared/fixtures/gym-offer.json";
import { extractTerms, prepareDevice } from "./ai.js";
import { breakdownText, commitmentCost, formatINR, matchEvidence } from "./finance.js";
import { cloudAllowed, revokeCloud } from "./consent.js";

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
const state = { text: "", imageFile: null, terms: null, source: null, ms: 0, edited: false, cloud: null };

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
    $("status").innerHTML = `<span class="err">${esc(e.message)}</span>`;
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

// Start on the right screen when the page opens.
