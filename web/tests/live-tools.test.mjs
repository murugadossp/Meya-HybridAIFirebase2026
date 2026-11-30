import assert from "node:assert/strict";
import { runTool } from "../src/live-tools.js";
import { seedExpenses } from "../src/expenses.js";
import { SAMPLE_COMMITMENTS } from "../src/commitments.js";
import { dueReminders, unnotifiedToday, daysUntil } from "../src/reminders.js";

const now = new Date("2026-11-28T12:00:00");
const ctx = (extra = {}) => ({ expenses: seedExpenses(now), commitments: structuredClone(SAMPLE_COMMITMENTS), now, ...extra });

// Spending summary: same numbers as the Home screen (₹12,450 over 4 weeks, 10.2% lower).
const s = runTool("get_spending_summary", {}, ctx());
assert.equal(s.total, "₹12,450.00");
assert.equal(s.previous_total, "₹13,863.00");
assert.equal(s.change_percent, -10.2);
assert.equal(s.by_category.find((c) => c.category === "Groceries").amount, "₹5,200.00");

// Subscriptions come from saved records.
const subs = runTool("get_active_subscriptions", {}, ctx());
assert.equal(subs.subscriptions[0].name, "FitZone Gym");
assert.equal(subs.subscriptions[0].monthly, "₹1,178.82");

// Offer cost: the FitZone terms from the web scan. Money is computed here, not by the model.
const fz = runTool("calculate_offer_cost", {
  advertised_price: 999, billing_period: "monthly", minimum_commitment_months: 12,
  tax_excluded_percent: 18, cancellation_fee: 2000,
}, ctx());
assert.equal(fz.status, "ok");
assert.equal(fz.real_cost, "₹14,145.84");
assert.equal(fz.early_cancellation_fee, "₹2,000.00");

// Missing terms are reported, never guessed.
assert.deepEqual(runTool("calculate_offer_cost", { billing_period: "monthly", minimum_commitment_months: 12, tax_excluded_percent: 18 }, ctx()).missing, ["price"]);
assert.deepEqual(runTool("calculate_offer_cost", { advertised_price: 999, billing_period: "monthly", minimum_commitment_months: 12 }, ctx()).missing, ["tax rate"]);

// Spoken expense: prepared, handed to the UI, and not saved by the tool.
let drafted = null;
const logged = runTool("log_spoken_expense", { amount_inr: 350, category: "Groceries", note: "vegetables" }, ctx({ onPendingExpense: (d) => (drafted = d) }));
assert.equal(logged.status, "awaiting_user_confirmation");
assert.deepEqual(drafted, { amountPaise: 35000, category: "Groceries", note: "vegetables" });
assert.equal(runTool("log_spoken_expense", { category: "Groceries" }, ctx()).status, "error");
assert.equal(runTool("log_spoken_expense", { amount_inr: 100, category: "Made up" }, ctx({ onPendingExpense: (d) => (drafted = d) })).status, "awaiting_user_confirmation");
assert.equal(drafted.category, "Other");

// Reminders: StreamPlus cancel-by is 2 Dec, 4 days from 28 Nov. A reminder dated yesterday is due.
const sub = structuredClone(SAMPLE_COMMITMENTS);
sub.find((c) => c.id === "phone-emi").reminderDate = "2026-11-27";
const due = dueReminders(sub, now);
assert.ok(due.some((i) => i.id === "streamplus-cancel" && i.days === 4 && i.text === "Cancel by 2026-12-02 · 4 days left"));
assert.ok(due.some((i) => i.id === "phone-emi-reminder" && i.days === -1));
assert.ok(!due.some((i) => i.id === "fitzone-gym-cancel"), "cancel-by more than 14 days away is not due");
assert.equal(daysUntil("2026-12-02", now), 4);

// Notifications fire once per item per day.
const sentToday = [`2026-11-28|streamplus-cancel`];
assert.deepEqual(unnotifiedToday(due, sentToday, now).map((i) => i.id).sort(), ["phone-emi-reminder"]);

console.log("live tools and reminder tests passed");
