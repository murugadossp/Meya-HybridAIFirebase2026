import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { commitmentCost, matchEvidence } from "../src/finance.js";
const fx = JSON.parse(readFileSync(new URL("../../shared/fixtures/gym-offer.json", import.meta.url)));
const c = commitmentCost(fx.expected);
assert.equal(c.total, fx.expected_total_paise);
assert.equal(c.conditionalFee, 200000);
assert.equal(commitmentCost({ ...fx.expected, tax_excluded_percent: null }).taxUnknown, true);
assert.deepEqual(commitmentCost({ ...fx.expected, advertised_price: null }).missing, ["price"]);
const ev = matchEvidence(fx.text, [{ field: "tax", quote: "prices are exclusive of 18% GST" }, { field: "x", quote: "free installation" }]);
assert.deepEqual(ev.map((e) => e.matched), [true, false]);
console.log("finance tests passed");
// Review round 1: no rupee total for other currencies, unknown billing periods, or impossible durations.
const base = { currency: "INR", advertised_price: 999, billing_period: "monthly", minimum_commitment_months: 12, intro_price: null, intro_months: null, tax_excluded_percent: 0, cancellation_fee: null };
assert.equal(commitmentCost({ ...base, currency: "USD" }).total, null);
assert.equal(commitmentCost({ ...base, currency: null }).total, null);
assert.equal(commitmentCost({ ...base, billing_period: "daily" }).total, null);
assert.equal(commitmentCost({ ...base, minimum_commitment_months: 0 }).total, null);
assert.equal(commitmentCost({ ...base, intro_price: 1, intro_months: 99 }).total, 999 * 100 * 12 - 999 * 100 * 12 + 1 * 100 * 12);
console.log("finance review tests passed");

// Review round 2: no assumed commitment length, unknown intro duration stays unknown, breakdown matches billing period.
import { breakdownText } from "../src/finance.js";
const yearly = { currency: "INR", advertised_price: 9999, billing_period: "yearly", minimum_commitment_months: null, intro_price: null, intro_months: null, tax_excluded_percent: 0, cancellation_fee: null };
assert.equal(commitmentCost(yearly).total, null);
assert.deepEqual(commitmentCost(yearly).missing, ["commitment length"]);
assert.equal(commitmentCost({ ...yearly, minimum_commitment_months: 12 }).total, 9999 * 100);
assert.equal(commitmentCost({ ...base, intro_price: 1, intro_months: null }).total, null);
assert.deepEqual(commitmentCost({ ...base, intro_price: 1, intro_months: null }).missing, ["intro period"]);
const introCost = commitmentCost({ ...base, intro_price: 499, intro_months: 3, minimum_commitment_months: 12 });
assert.equal(introCost.total, (499 * 3 + 999 * 9) * 100);
assert.equal(breakdownText({ ...base, intro_price: 499 }, introCost), "3 × ₹499 intro + 9 × ₹999 = ₹10,488.00 + 0% tax (₹0.00)");
assert.equal(breakdownText({ ...yearly, minimum_commitment_months: 12 }, commitmentCost({ ...yearly, minimum_commitment_months: 12 })), "1 × ₹9999 per year = ₹9,999.00 + 0% tax (₹0.00)");
assert.equal(commitmentCost({ ...yearly, minimum_commitment_months: 13 }).total, 9999 * 100 * 2);
assert.equal(breakdownText({ ...base, tax_excluded_percent: null }, commitmentCost({ ...base, tax_excluded_percent: null })), "12 × ₹999 = ₹11,988.00");
console.log("finance review round 2 tests passed");
