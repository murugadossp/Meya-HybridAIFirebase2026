// Money is handled in paise (integers) so totals never pick up floating-point errors.
const toPaise = (rupees) => Math.round(rupees * 100);

export function formatINR(paise) {
  return "₹" + (paise / 100).toLocaleString("en-IN", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

// Expected cost over the commitment. Unknown inputs stay unknown: we return null plus the reason.
export function commitmentCost(t) {
  const missing = [];
  if (t.advertised_price == null) missing.push("price");
  if (t.billing_period == null) missing.push("billing period");
  if (t.currency == null) missing.push("currency");
  if (missing.length) return { total: null, missing };

  const months = t.minimum_commitment_months ?? (t.billing_period === "yearly" ? 12 : null);
  if (t.billing_period === "monthly" && months == null) return { total: null, missing: ["commitment length"] };

  let base;
  if (t.billing_period === "one_time") base = toPaise(t.advertised_price);
  else if (t.billing_period === "yearly") base = toPaise(t.advertised_price) * Math.max(1, Math.round((months ?? 12) / 12));
  else {
    const introMonths = Math.min(t.intro_months ?? 0, months);
    const intro = t.intro_price != null ? toPaise(t.intro_price) * introMonths : 0;
    base = intro + toPaise(t.advertised_price) * (months - (t.intro_price != null ? introMonths : 0));
  }

  const taxPct = t.tax_excluded_percent ?? 0;
  const tax = Math.round((base * taxPct) / 100);
  return {
    total: base + tax,
    base,
    tax,
    months,
    taxUnknown: t.tax_excluded_percent == null,
    conditionalFee: t.cancellation_fee != null ? toPaise(t.cancellation_fee) : null,
    missing: [],
  };
}

// Evidence check: a quote counts as matched only if it appears in the source text
// (ignoring case and extra spaces). Otherwise it needs the user's confirmation.
const norm = (s) => s.toLowerCase().replace(/\s+/g, " ").trim();
export function matchEvidence(sourceText, evidence = []) {
  const src = norm(sourceText);
  return evidence.map((e) => ({ ...e, matched: e.quote.trim().length > 0 && src.includes(norm(e.quote)) }));
}
