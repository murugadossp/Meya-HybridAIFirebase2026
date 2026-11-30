import assert from "node:assert/strict";
import { seedExpenses, parseExpenseText, periodSummary, thisWeek, askMeya, weekTotals } from "../src/expenses.js";

// Fixed "now" so the sample dates are stable.
const now = new Date("2026-11-27T12:00:00");
const rows = seedExpenses(now);

// Sample numbers match the Meya v2 web screens: ₹12,450 over 4 weeks vs ₹13,863 before (about 10% lower).
const p = periodSummary(rows, now);
assert.equal(p.total, 1245000);
assert.equal(p.prevTotal, 1386300);
assert.equal(Math.abs(p.deltaPct + 10.2) < 0.1, true);
assert.deepEqual(weekTotals(rows, now), [285000, 310000, 270000, 380000]);
const groceries = p.byCategory.find((c) => c.category === "Groceries");
assert.equal(groceries.paise, 520000);
assert.equal(Math.round(groceries.share * 1000) / 10, 41.8);
// Category totals add up exactly to the period total.
assert.equal(p.byCategory.reduce((s, c) => s + c.paise, 0), p.total);
assert.equal(thisWeek(rows, now).total, 380000);

// Parser: amount, category suggestion, note; no amount means no guess.
const a = parseExpenseText("Spent ₹350 on vegetables today", now);
assert.deepEqual([a.amountPaise, a.category], [35000, "Groceries"]);
assert.equal(parseExpenseText("Taxi home, ₹1,250.50", now).amountPaise, 125050);
assert.equal(parseExpenseText("Taxi home, ₹1,250.50", now).category, "Transport");
assert.equal(parseExpenseText("bought a thing", now), null);
assert.equal(parseExpenseText("Paid 400 for mystery", now).category, "Other");

// Ask Meya: answers are built from the saved rows.
const g = askMeya("How much did I spend on groceries?", rows, now);
assert.equal(g.paise, 520000);
assert.equal(g.answer, "You spent ₹5,200.00 on groceries in the last 4 weeks.");
assert.equal(askMeya("How much this week?", rows, now).paise, 380000);
assert.match(askMeya("what is the weather", rows, now).answer, /saved spending/);

console.log("expenses tests passed");
