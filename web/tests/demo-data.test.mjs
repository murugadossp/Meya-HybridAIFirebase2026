import assert from "node:assert/strict";

// Minimal in-memory localStorage so the storage helpers run in Node.
const mem = new Map();
globalThis.localStorage = {
  getItem: (k) => (mem.has(k) ? mem.get(k) : null),
  setItem: (k, v) => mem.set(k, String(v)),
  removeItem: (k) => mem.delete(k),
};

const { getCommitments, clearCommitments, restoreSampleCommitments } = await import("../src/commitments.js");
const { getExpenses, clearExpenses, restoreSampleExpenses, periodSummary } = await import("../src/expenses.js");
const { sampleOffers } = await import("../src/samples.js");

const now = new Date("2026-11-28T12:00:00");

// First run seeds the sample subscriptions, including the new ones.
const seeded = getCommitments();
assert.equal(seeded.length, 5);
assert.ok(seeded.some((c) => c.id === "streamhub"));
assert.ok(seeded.some((c) => c.id === "musicplus"));

// Clear leaves an empty list. It must not come back as samples on the next read.
clearCommitments();
assert.deepEqual(getCommitments(), []);
clearExpenses();
assert.deepEqual(getExpenses(now), []);

// Restore brings the samples back.
assert.equal(restoreSampleCommitments().length, 5);
assert.equal(getCommitments().length, 5);
restoreSampleExpenses(now);
assert.equal(periodSummary(getExpenses(now), now).total, 1245000);

// Sample offers: the gym text plus two new ones, each with a unique id and some text.
const offers = sampleOffers("₹999/month. Membership requires a minimum commitment of 12 months. Prices are exclusive of 18% GST.");
assert.deepEqual(offers.map((o) => o.id), ["gym", "streaming", "phone-emi"]);
assert.ok(offers.every((o) => o.text.length > 40));

console.log("demo data tests passed");
