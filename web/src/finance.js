// Money is handled in paise (integers) so totals never pick up floating-point errors.
const toPaise = (rupees) => Math.round(rupees * 100);

export function formatINR(paise) {
  return "₹" + (paise / 100).toLocaleString("en-IN", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

// Expected cost over the commitment. Unknown inputs stay unknown: we return null plus the reason.
export function commitmentCost(t) {
  const missing = [];
  if (t.advertised_price == null) missing.push("price");
  // Amounts must be finite and non-negative; a bad value stays unknown instead of producing a negative total.
  const amounts = [t.advertised_price, t.intro_price, t.cancellation_fee];
  if (amounts.some((v) => v != null && (!Number.isFinite(v) || v < 0))) missing.push("valid amounts");
  if (t.tax_excluded_percent != null && (!Number.isFinite(t.tax_excluded_percent) || t.tax_excluded_percent < 0)) missing.push("valid tax rate");
  if (t.billing_period == null) missing.push("billing period");
  // Totals are shown in rupees only. Other currencies need conversion, so they stay unknown.
  if (t.currency == null) missing.push("currency");
  else if (t.currency !== "INR") missing.push("rupee total (offer is in " + t.currency + ")");
  if (!["monthly", "yearly", "one_time"].includes(t.billing_period)) missing.push("billing period");
  if (missing.length) return { total: null, missing };

  // Never assume a commitment length: if the offer does not state one, the total stays unknown.
  const months = t.minimum_commitment_months ?? null;
  if (t.billing_period !== "one_time" && (!Number.isInteger(months) || months < 1)) return { total: null, missing: ["commitment length"] };
  // Whole months only: a fractional month would make the billing count wrong.
  if (t.intro_price != null && (!Number.isInteger(t.intro_months) || t.intro_months < 0)) return { total: null, missing: ["intro period"] };

  let base;
  let years = 0;
  let introMonths = 0;
  if (t.billing_period === "one_time") base = toPaise(t.advertised_price);
  else if (t.billing_period === "yearly") {
    years = Math.max(1, Math.ceil(months / 12)); // a 13-month yearly commitment is two billing years
    base = toPaise(t.advertised_price) * years;
  } else {
    introMonths = t.intro_price != null ? Math.max(0, Math.min(t.intro_months, months)) : 0;
    const intro = t.intro_price != null ? toPaise(t.intro_price) * introMonths : 0;
    base = intro + toPaise(t.advertised_price) * (months - introMonths);
  }

  const taxPct = t.tax_excluded_percent ?? 0;
  const tax = Math.round((base * taxPct) / 100);
  // Huge inputs can leave the safe-integer range; report unknown rather than a wrong total.
  const fee = t.cancellation_fee != null ? toPaise(t.cancellation_fee) : null;
  if (![base, tax, base + tax, fee ?? 0].every(Number.isSafeInteger)) return { total: null, missing: ["amount too large"] };
  return {
    total: base + tax,
    base,
    tax,
    months,
    years,
    introMonths,
    taxUnknown: t.tax_excluded_percent == null,
    conditionalFee: fee,
    missing: [],
  };
}

// One line showing how the total was built, matching the billing period.
export function breakdownText(t, c) {
  const price = `₹${t.advertised_price}`;
  let equation;
  if (c.total == null) equation = "";
  else if (t.billing_period === "one_time") equation = `${price} one-time = ${formatINR(c.base)}`;
  else if (t.billing_period === "yearly") equation = `${c.years} × ${price} per year = ${formatINR(c.base)}`;
  else if (c.introMonths > 0) {
    equation = `${c.introMonths} × ₹${t.intro_price} intro + ${c.months - c.introMonths} × ${price} = ${formatINR(c.base)}`;
  } else equation = `${c.months} × ${price} = ${formatINR(c.base)}`;
  // Callers already prefix "Tax not stated" when tax is unknown, so no suffix here.
  if (c.taxUnknown) return equation;
  return `${equation} + ${t.tax_excluded_percent}% tax (${formatINR(c.tax)})`;
}

// Evidence check: a quote counts as matched only if it appears in the source text
// (ignoring case and extra spaces). Otherwise it needs the user's confirmation.
const norm = (s) => s.toLowerCase().replace(/\s+/g, " ").trim();
export function matchEvidence(sourceText, evidence = []) {
  const src = norm(sourceText);
  return evidence.map((e) => ({ ...e, matched: e.quote.trim().length > 0 && src.includes(norm(e.quote)) }));
}
