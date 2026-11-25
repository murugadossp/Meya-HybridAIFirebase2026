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

