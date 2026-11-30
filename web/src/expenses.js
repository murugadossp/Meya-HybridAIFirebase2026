// Meya expenses: pure logic (no Firebase import) so it can be tested in Node.
// Money is stored in paise. Totals and categories are calculated here, never by the model.
import { formatINR } from "./finance.js";

export const CATEGORIES = ["Groceries", "Dining", "Transport", "Utilities", "Shopping", "Health", "Other"];
const KEY = "meya.expenses";
const DAY = 86400000;

// Keyword rules: used when the on-device model is unavailable, and to check the model's category.
const RULES = [
  ["Groceries", /grocer|vegetable|fruit|milk|vegetables|supermarket|provisions|bread|eggs/i],
  ["Transport", /taxi|cab|uber|ola|bus|metro|fuel|petrol|diesel|train|auto|parking|transport/i],
  ["Dining", /lunch|dinner|breakfast|coffee|restaurant|food|dining|pizza|snack|cafe|meal/i],
  ["Utilities", /electric|electricity|water bill|internet|broadband|gas bill|utilit|mobile recharge|phone bill|wifi/i],
  ["Shopping", /shoe|shoes|cloth|clothes|amazon|flipkart|shopping|gift|shirt|book/i],
  ["Health", /pharmacy|medicine|doctor|clinic|hospital|medical|gym|health/i],
];

const iso = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
export const isoDaysAgo = (n, now = new Date()) => iso(new Date(now.getTime() - n * DAY));

// Rule-based parser. Returns null when no amount is found, so the user must type one.
export function parseExpenseText(text, now = new Date()) {
  const raw = String(text ?? "").trim();
  const m = raw.match(/(?:₹|Rs\.?\s?|INR\s?)?\s?(\d{1,3}(?:,\d{3})+|\d+)(?:\.(\d{1,2}))?/);
  if (!m) return null;
  const rupees = Number(m[1].replace(/,/g, "")) + (m[2] ? Number(m[2].padEnd(2, "0")) / 100 : 0);
  if (!Number.isFinite(rupees) || rupees <= 0) return null;
  const category = RULES.find(([, re]) => re.test(raw))?.[0] ?? "Other";
  const note = raw.replace(m[0], "").replace(/\b(spent|paid|today|yesterday|on|for)\b/gi, " ").replace(/\s+/g, " ").trim();
  return { amountPaise: Math.round(rupees * 100), category, note: note || raw, source: "rules" };
}

// Sample data: 4 weeks, weeks ordered newest (index 0) to oldest. Offsets are days ago.
// Totals: this 4 weeks = ₹12,450; previous 4 weeks = ₹13,863 (about 10% higher), labelled sample in the UI.
const SAMPLE = [
  [0, 350, "Groceries", "Vegetables"], [1, 420, "Transport", "Taxi"], [3, 1800, "Utilities", "Electricity"], [4, 830, "Dining", "Lunch out"], [5, 400, "Groceries", "Milk and bread"],
  [8, 900, "Groceries", "Weekly shop"], [9, 600, "Dining", "Dinner out"], [10, 300, "Transport", "Metro top-up"], [11, 500, "Utilities", "Internet"], [12, 400, "Shopping", "Shoes"],
  [15, 1200, "Groceries", "Weekly shop"], [16, 700, "Dining", "Restaurant"], [17, 400, "Transport", "Fuel"], [18, 500, "Health", "Pharmacy"], [19, 300, "Shopping", "Books"],
  [22, 1600, "Groceries", "Bulk groceries"], [24, 750, "Groceries", "Vegetables"], [26, 500, "Utilities", "Mobile recharge"],
  [29, 1100, "Dining", "Dinner out"], [31, 600, "Groceries", "Weekly shop"], [33, 900, "Shopping", "Clothes"], [36, 700, "Transport", "Fuel"], [40, 3000, "Utilities", "Rent share"], [44, 800, "Health", "Doctor visit"], [48, 863, "Other", "Gifts"],
  [50, 2000, "Shopping", "Furniture"], [52, 1900, "Other", "Repairs"], [53, 2000, "Dining", "Weekend trip"],
].map(([days, rupees, category, note], i) => ({ id: `sample-${i + 1}`, amountPaise: rupees * 100, category, note, daysAgo: days, source: "sample" }));

export function seedExpenses(now = new Date()) {
  return SAMPLE.map(({ daysAgo, ...e }) => ({ ...e, date: isoDaysAgo(daysAgo, now) }));
}

export function getExpenses(now = new Date()) {
  try {
    const saved = JSON.parse(localStorage.getItem(KEY));
    if (Array.isArray(saved)) return saved;
  } catch { /* fall through to seed */ }
  const seeded = seedExpenses(now);
  localStorage.setItem(KEY, JSON.stringify(seeded));
  return seeded;
}

export function saveExpenses(rows) {
  localStorage.setItem(KEY, JSON.stringify(rows));
}

// Demo helpers: clear leaves an empty list (no re-seeding); restore puts the sample entries back.
export function clearExpenses() {
  saveExpenses([]);
}
export function restoreSampleExpenses(now = new Date()) {
  saveExpenses(seedExpenses(now));
}

export function addExpense({ amountPaise, category, note, source }, now = new Date()) {
  const rows = getExpenses(now);
  const row = {
    id: `e-${now.getTime()}`,
    amountPaise,
    category: CATEGORIES.includes(category) ? category : "Other",
    note: String(note || "").slice(0, 120),
    date: iso(now), // set by the app, never by the model
    source: source === "model" ? "model" : "confirmed",
  };
  rows.push(row);
  saveExpenses(rows);
  return row;
}

// Sum of expenses whose date falls in [fromDaysAgo, toDaysAgo) counted back from now.
function inWindow(expenses, now, fromDays, toDays) {
  const lo = isoDaysAgo(toDays - 1, now);
  const hi = isoDaysAgo(fromDays, now);
  return expenses.filter((e) => e.date >= lo && e.date <= hi);
}
const sum = (rows) => rows.reduce((s, e) => s + e.amountPaise, 0);

export function weekTotals(expenses, now = new Date()) {
  // Oldest to newest, so charts read left to right.
  return [3, 2, 1, 0].map((w) => sum(inWindow(expenses, now, w * 7, w * 7 + 7)));
}

export function periodSummary(expenses, now = new Date()) {
  const current = inWindow(expenses, now, 0, 28);
  const previous = inWindow(expenses, now, 28, 56);
  const total = sum(current);
  const prevTotal = sum(previous);
  const deltaPct = prevTotal > 0 ? ((total - prevTotal) / prevTotal) * 100 : null;
  const byCategory = CATEGORIES.map((c) => {
    const paise = sum(current.filter((e) => e.category === c));
    return { category: c, paise, share: total ? paise / total : 0 };
  }).filter((r) => r.paise > 0).sort((a, b) => b.paise - a.paise);
  return { total, prevTotal, deltaPct, count: current.length, byCategory, weeks: weekTotals(expenses, now) };
}

export function thisWeek(expenses, now = new Date()) {
  const rows = inWindow(expenses, now, 0, 7);
  return { total: sum(rows), rows: rows.sort((a, b) => (b.date > a.date ? 1 : -1)) };
}

// Ask Meya: answers come from a query over saved entries. The answer text is built from the numbers.
export function askMeya(question, expenses, now = new Date()) {
  const q = String(question ?? "").toLowerCase();
  const category = CATEGORIES.find((c) => q.includes(c.toLowerCase()) || RULES.some(([name, re]) => name === c && re.test(q)));
  const days = /week/.test(q) ? 7 : 28;
  const period = days === 7 ? "this week" : "the last 4 weeks";
  const rows = inWindow(expenses, now, 0, days).filter((e) => !category || e.category === category);
  const spendingQuestion = /spen|total|how much|cost/.test(q) || category;
  if (!spendingQuestion) {
    return { answer: "I can answer questions about your saved spending, such as “How much did I spend on groceries?”", rows: [], paise: 0 };
  }
  const paise = sum(rows);
  const answer = rows.length
    ? `You spent ${formatINR(paise)}${category ? ` on ${category.toLowerCase()}` : ""} ${period === "this week" ? "this week" : "in the last 4 weeks"}.`
    : `No saved entries ${category ? `for ${category.toLowerCase()} ` : ""}${period === "this week" ? "this week" : "in the last 4 weeks"}.`;
  return { answer, rows, paise, category: category ?? null, period, count: rows.length };
}

export { formatINR };
