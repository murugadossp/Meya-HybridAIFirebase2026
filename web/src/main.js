import fixture from "../../shared/fixtures/gym-offer.json";
import { extractTerms, prepareDevice } from "./ai.js";
import { commitmentCost, formatINR, matchEvidence } from "./finance.js";

const $ = (id) => document.getElementById(id);
const esc = (s) => String(s).replace(/[&<>"]/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" })[c]);
$("offer").value = fixture.text;

const mode = () => document.querySelector('input[name="mode"]:checked').value;
document.querySelectorAll('input[name="mode"]').forEach((r) =>
  r.addEventListener("change", () => ($("consentRow").hidden = mode() === "private"))
);

const LABELS = { on_device: "● On-device", in_cloud: "☁ Cloud", unknown: "Source unknown" };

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
  const m = mode();
  if (m !== "private" && !$("consent").checked) {
    $("status").innerHTML = '<span class="err">Tick the consent box first: this mode may send the text to cloud AI.</span>';
    return;
  }
  const text = $("offer").value.trim();
  const imageFile = $("img").files[0];
  if (!text && !imageFile) {
    $("status").innerHTML = '<span class="err">Add offer text or a screenshot.</span>';
    return;
  }
  $("status").textContent = "Reading the fine print…";
  $("run").disabled = true;
  try {
    const { terms, source, ms } = await extractTerms(m, { text, imageFile }, (msg) => ($("status").textContent = msg));
    render(terms, source, ms, text);
    $("status").textContent = "";
  } catch (e) {
    const hint = m === "private" ? " On-device AI isn't available here. Try Smart scan." : "";
    $("status").innerHTML = `<span class="err">${esc(e.message)}.${hint}</span>`;
  } finally {
    $("run").disabled = false;
  }
});

function render(t, source, ms, text) {
  $("result").hidden = false;
  $("badge").className = `badge ${source}`;
  $("badge").textContent = LABELS[source] ?? source;
  $("timing").textContent = `${ms} ms`;

  const c = commitmentCost(t);
  if (c.total == null) {
    $("total").textContent = "Needs your input";
    $("breakdown").textContent = `Not stated in the offer: ${c.missing.join(", ")}.`;
  } else if (c.taxUnknown) {
    $("total").textContent = "Needs your input";
    $("breakdown").textContent = `Tax not stated. Before tax: ${formatINR(c.base)} (${c.months} × ₹${t.advertised_price}).`;
  } else {
    $("total").textContent = formatINR(c.total);
    $("breakdown").textContent =
      `${c.months ?? ""} × ₹${t.advertised_price} = ${formatINR(c.base)}` +
      (c.taxUnknown ? " · tax not stated" : ` + ${t.tax_excluded_percent}% tax (${formatINR(c.tax)})`);
  }
  $("fee").textContent = c.conditionalFee ? `⚠ Plus ${formatINR(c.conditionalFee)} if you cancel early (not included above).` : "";

  const EXPECTED = ["advertised_price", "billing_period", "minimum_commitment_months", "tax_excluded_percent", "cancellation_fee", "intro_price", "intro_months", "auto_renews"];
  const cited = new Set((t.evidence ?? []).map((e) => e.field));
  const uncited = EXPECTED.filter((f) => t[f] != null && !cited.has(f)).map((f) => ({ field: f, quote: "", matched: false }));
  const ev = [
    ...(text ? matchEvidence(text, t.evidence) : (t.evidence ?? []).map((e) => ({ ...e, matched: null }))),
    ...uncited,
  ];
  $("evidence").innerHTML = ev
    .map(
      (e) => `<div class="ev"><span><b>${esc(e.field)}</b>: "${esc(e.quote)}"</span><span class="${e.matched ? "ok" : "q"}">${
        e.matched === null ? "Check image" : e.matched ? "Source matched" : "Needs confirmation"
      }</span></div>`
    )
    .join("");
  $("raw").textContent = JSON.stringify(t, null, 2);
}
