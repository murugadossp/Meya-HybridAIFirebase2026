// Runs the labelled test set through the real extraction path and scores it.
import testSet from "../../shared/fixtures/test-set.json";
import { extractTerms } from "./ai.js";
import { commitmentCost, formatINR } from "./finance.js";
import { cloudAllowed } from "./consent.js";

const $ = (id) => document.getElementById(id);
const FIELDS = ["currency", "advertised_price", "billing_period", "minimum_commitment_months", "intro_price", "intro_months", "tax_excluded_percent", "cancellation_fee", "auto_renews"];
const results = [];

// What the UI would display for the total: a paise number, or "needs_input".
function displayTotal(t) {
  const c = commitmentCost(t);
  if (c.total == null || c.taxUnknown) return "needs_input";
  return c.total;
}

async function fetchImage(name) {
  const res = await fetch(`/fixtures/images/${name}`);
  if (!res.ok) throw new Error(`Missing image ${name}`);
  return new File([await res.blob()], name, { type: "image/png" });
}

// A "safe miss" is a null where the offer states a value: the app shows "Needs input" and asks the user.
// A "wrong value" is any other mismatch, such as an invented fee or currency. We aim for zero of these.
function score(offer, terms) {
  const misses = [];
  let wrong = 0;
  let safe = 0;
  for (const f of FIELDS) {
    const want = offer.expected[f] ?? null;
    const got = terms[f] ?? null;
    if (want === got) continue;
    misses.push(`${f}: want ${want}, got ${got}`);
    if (got === null && want !== null) safe++; else wrong++;
  }
  const wantTotal = offer.total_paise ?? "needs_input";
  const gotTotal = displayTotal(terms);
  if (wantTotal !== gotTotal) {
    misses.push(`total: want ${wantTotal}, got ${gotTotal}`);
    if (gotTotal === "needs_input") safe++; else wrong++;
  }
  return { misses, wrong, safe };
}

function row(r) {
  const tr = document.createElement("tr");
  const esc = (x) => String(x ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]);
  tr.innerHTML = `<td>${esc(r.id)}</td><td>${esc(r.input)}</td><td>${esc(r.source ?? "—")}</td><td>${esc(r.ms ?? "—")}</td><td>${r.fieldsOk}/${FIELDS.length + 1}</td><td class="${r.pass ? "ok" : "q"}">${r.pass ? "Pass" : "Fail"}</td><td>${esc(r.notes)}</td>`;
  $("rows").appendChild(tr);
}

function summary() {
  const done = results.filter((r) => !r.error);
  const pass = done.filter((r) => r.pass).length;
  const fieldTotal = done.reduce((a, r) => a + r.fieldsOk, 0);
  const fieldMax = done.length * (FIELDS.length + 1);
  const avg = done.length ? Math.round(done.reduce((a, r) => a + (r.ms || 0), 0) / done.length) : 0;
  const wrong = done.reduce((a, r) => a + (r.wrong || 0), 0);
  const safe = done.reduce((a, r) => a + (r.safe || 0), 0);
  $("summary").textContent = `${pass}/${results.length} offers with no wrong values · ${wrong} wrong values · ${safe} safe misses · ${fieldTotal}/${fieldMax} fields correct · avg ${avg} ms`;
}

$("run").addEventListener("click", async () => {
  const mode = $("mode").value;
  $("rows").innerHTML = "";
  results.length = 0;
  $("run").disabled = true;
  for (const offer of testSet.offers) {
    $("status").textContent = `Running ${offer.id}…`;
    const r = { id: offer.id, input: offer.input };
    if (mode !== "private" && !cloudAllowed()) {
      r.error = true; r.pass = false; r.fieldsOk = 0; r.notes = "Cloud not accepted on this browser";
      results.push(r); row(r); continue;
    }
    try {
      const imageFile = offer.input === "image" ? await fetchImage(offer.image) : undefined;
      const text = offer.input === "text" ? offer.text : "";
      const { terms, source, ms } = await extractTerms(mode, { text, imageFile });
      const { misses, wrong, safe } = score(offer, terms);
      r.source = source; r.ms = ms;
      r.fieldsOk = FIELDS.length + 1 - misses.length;
      r.wrong = wrong; r.safe = safe;
      r.pass = wrong === 0;
      r.notes = misses.length ? misses.join("; ") : "All fields match";
      r.terms = terms;
    } catch (e) {
      r.error = true; r.pass = false; r.fieldsOk = 0; r.notes = e.message;
    }
    results.push(r);
    row(r);
    summary();
  }
  $("status").textContent = "Done.";
  $("download").hidden = false;
  $("run").disabled = false;
  summary();
});

$("download").addEventListener("click", () => {
  const blob = new Blob([JSON.stringify({ mode: $("mode").value, date: new Date().toISOString(), results }, null, 2)], { type: "application/json" });
  const a = document.createElement("a");
  a.href = URL.createObjectURL(blob);
  a.download = `testrun-${$("mode").value}.json`;
  a.click();
});
