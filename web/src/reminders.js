// Reminder rules for subscriptions. Pure functions so they can be tested in Node.
// A cancel-by date within 14 days is a warning. A saved in-app reminder date that has arrived is due.
import { formatINR } from "./finance.js";

const DAY = 86400000;
export const dayKey = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;

// Whole days from today's date to the given ISO date (negative when it has passed).
export function daysUntil(iso, now = new Date()) {
  const target = new Date(`${iso}T12:00:00`);
  const today = new Date(`${dayKey(now)}T12:00:00`);
  return Math.round((target - today) / DAY);
}

export function dueReminders(commitments, now = new Date()) {
  const items = [];
  for (const c of commitments) {
    if (c.cancelBy) {
      const days = daysUntil(c.cancelBy, now);
      if (days >= 0 && days <= 14) {
        items.push({ id: `${c.id}-cancel`, name: c.name, kind: "cancel_by", date: c.cancelBy, days, text: `Cancel by ${c.cancelBy} · ${days === 0 ? "today" : `${days} day${days === 1 ? "" : "s"} left`}` });
      }
    }
    if (c.reminderDate && daysUntil(c.reminderDate, now) <= 0) {
      items.push({ id: `${c.id}-reminder`, name: c.name, kind: "reminder", date: c.reminderDate, days: daysUntil(c.reminderDate, now), text: `Your reminder for ${formatINR(c.monthlyPaise)} is today` });
    }
  }
  return items.sort((a, b) => a.days - b.days);
}

// Notifications fire once per item per day, so a page reload doesn't repeat them.
export function unnotifiedToday(items, sentKeys, now = new Date()) {
  const today = dayKey(now);
  return items.filter((i) => !sentKeys.includes(`${today}|${i.id}`));
}
