const KEY = "truecost.commitments";

export const SAMPLE_COMMITMENTS = [
  {
    id: "fitzone-gym", name: "FitZone Gym", category: "Fitness", status: "Active",
    monthlyPaise: 117882, nextPayment: "2026-12-05", paymentLabel: "Payment 2 of 12",
    cancelBy: "2027-10-05", paymentTerms: "₹999 + 18% GST per month",
    paidPaise: 117882, totalPaise: 1414584, remainingMonths: 11,
    evidence: [
      { title: "Automatic renewal", quote: "Membership renews automatically for a further 12 months unless cancelled 30 days before expiry.", page: 3 },
      { title: "Early cancellation fee", quote: "Cancellation before the end of the commitment attracts an additional ₹2,000 fee.", page: 2 },
    ],
  },
  {
    id: "streamplus", name: "StreamPlus", category: "Streaming", status: "Active",
    monthlyPaise: 149900, nextPayment: "2026-12-03", paymentLabel: "Monthly renewal",
    cancelBy: "2026-12-02", paymentTerms: "₹1,499 per month",
    paidPaise: 149900, totalPaise: 1798800,
    evidence: [{ title: "Renewal deadline", quote: "Cancel by 2 December to avoid the next monthly renewal.", page: 1 }],
  },
  {
    id: "phone-emi", name: "Phone EMI", category: "EMI", status: "Active",
    monthlyPaise: 249900, nextPayment: "2026-12-08", paymentLabel: "Payment 3 of 6",
    cancelBy: null, paymentTerms: "₹2,499 monthly installment",
    paidPaise: 499800, totalPaise: 1499400, remainingMonths: 4,
    evidence: [{ title: "Installment schedule", quote: "Six monthly installments of ₹2,499 each.", page: 1 }],
  },
  {
    id: "streamhub", name: "StreamHub Standard", category: "Streaming", status: "Active",
    monthlyPaise: 64900, nextPayment: "2026-12-14", paymentLabel: "Monthly renewal",
    cancelBy: null, paymentTerms: "₹649 per month",
    paidPaise: 259600, totalPaise: 778800,
    evidence: [{ title: "Monthly plan", quote: "Standard plan ₹649 per month, billed monthly.", page: 1 }],
  },
  {
    id: "musicplus", name: "MusicPlus Premium", category: "Music", status: "Active",
    monthlyPaise: 11900, nextPayment: "2026-12-06", paymentLabel: "Monthly renewal",
    cancelBy: "2026-12-20", paymentTerms: "₹119 per month",
    paidPaise: 35700, totalPaise: 35700,
    evidence: [{ title: "Renewal deadline", quote: "Cancel by 20 December to avoid the next monthly renewal.", page: 1 }],
  },
];

// Saved list as stored. An empty list stays empty (after "Clear"); samples come back only on restore or first run.
export function getCommitments() {
  try {
    const saved = JSON.parse(localStorage.getItem(KEY));
    if (Array.isArray(saved)) return saved;
  } catch { /* Unreadable storage: fall back to samples below. */ }
  return restoreSampleCommitments();
}

export function restoreSampleCommitments() {
  const rows = structuredClone(SAMPLE_COMMITMENTS);
  localStorage.setItem(KEY, JSON.stringify(rows));
  return rows;
}

// Cost over the next 12 months. A subscription with a fixed term only counts the months left in that term.
export function nextTwelveMonthsPaise(rows) {
  return rows.reduce((sum, r) => sum + (Number(r.monthlyPaise) || 0) * Math.min(12, remainingMonthsOf(r)), 0);
}

// Months left in the term. Scans saved before the term was stored are worked out from total ÷ monthly.
function remainingMonthsOf(r) {
  if (r.remainingMonths != null) return r.remainingMonths;
  if (r.category === "Scanned" && r.totalPaise && r.monthlyPaise) return Math.max(1, Math.round(r.totalPaise / r.monthlyPaise));
  return 12;
}

export function clearCommitments() {
  localStorage.setItem(KEY, JSON.stringify([]));
}

export function saveCommitments(rows) {
  localStorage.setItem(KEY, JSON.stringify(rows));
}

export function displayDate(iso, options = { day: "numeric", month: "short", year: "numeric" }) {
  if (!iso) return "Not stated";
  return new Date(`${iso}T12:00:00`).toLocaleDateString("en-IN", options);
}

export function dateBefore(iso) {
  if (!iso) return "";
  const d = new Date(`${iso}T12:00:00`);
  d.setDate(d.getDate() - 1);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
}
