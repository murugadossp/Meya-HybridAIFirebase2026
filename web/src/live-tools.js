// Tools the Live voice model can call. Pure functions (no SDK, no storage) so the money math is testable in Node.
// The model never calculates money: it asks a tool, and the tool returns integer paise or formatted rupees.
import { commitmentCost, formatINR } from "./finance.js";
import { CATEGORIES, periodSummary } from "./expenses.js";

const round1 = (n) => Math.round(n * 10) / 10;

export function runTool(name, args = {}, ctx) {
  const now = ctx.now ?? new Date();
  switch (name) {
    case "get_spending_summary": {
      const p = periodSummary(ctx.expenses, now);
      return {
        period: "last 4 weeks",
        total: formatINR(p.total),
        previous_total: formatINR(p.prevTotal),
        change_percent: p.deltaPct == null ? null : round1(p.deltaPct),
        entries: p.count,
        by_category: p.byCategory.map((r) => ({ category: r.category, amount: formatINR(r.paise) })),
      };
    }
    case "get_active_subscriptions":
      return {
        subscriptions: ctx.commitments.map((c) => ({
          name: c.name,
          monthly: formatINR(c.monthlyPaise),
          next_payment: c.nextPayment ?? null,
          cancel_by: c.cancelBy ?? null,
        })),
      };
    case "calculate_offer_cost": {
      const terms = {
        advertised_price: num(args.advertised_price),
        billing_period: args.billing_period ?? null,
        minimum_commitment_months: int(args.minimum_commitment_months),
        tax_excluded_percent: num(args.tax_excluded_percent),
        cancellation_fee: num(args.cancellation_fee),
        intro_price: num(args.intro_price),
        intro_months: int(args.intro_months),
        currency: "INR",
      };
      const c = commitmentCost(terms);
      if (c.total == null) return { status: "needs_input", missing: c.missing };
      if (c.taxUnknown) return { status: "needs_input", missing: ["tax rate"] };
      return {
        status: "ok",
        real_cost: formatINR(c.total),
        early_cancellation_fee: c.conditionalFee ? formatINR(c.conditionalFee) : null,
      };
    }
    case "log_spoken_expense": {
      const rupees = num(args.amount_inr);
      if (!(rupees > 0)) return { status: "error", message: "No amount was given. Ask the user for the amount." };
      const draft = {
        amountPaise: Math.round(rupees * 100),
        category: CATEGORIES.includes(args.category) ? args.category : "Other",
        note: String(args.note ?? "").slice(0, 120),
      };
      ctx.onPendingExpense?.(draft);
      return { status: "awaiting_user_confirmation", amount: formatINR(draft.amountPaise), category: draft.category };
    }
    default:
      return { status: "error", message: `Unknown tool ${name}` };
  }
}

const num = (v) => (v == null || v === "" ? null : Number.isFinite(Number(v)) ? Number(v) : null);
const int = (v) => (Number.isInteger(num(v)) ? num(v) : null);
