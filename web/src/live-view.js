// "Talk to Meya (Live)" screen. The voice session is in live.js; this file only wires the screen.
import { cloudAllowed } from "./consent.js";
import { startLiveTalk, stopLiveTalk } from "./live.js";
import { addExpense, formatINR, getExpenses } from "./expenses.js";
import { getCommitments } from "./commitments.js";

const $ = (id) => document.getElementById(id);
const esc = (s) => String(s).replace(/[&<>"]/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" })[c]);
const STATUS = {
  idle: "Not started.",
  connecting: "Connecting to Meya…",
  active: "Listening. Talk to Meya. Sessions end after 3 minutes.",
  ended: "Session ended.",
};

let pending = null;

function setStatus(status) {
  $("liveStatus").textContent = STATUS[status] ?? status;
  $("liveStart").disabled = status === "connecting" || status === "active";
  $("liveStop").disabled = status !== "active" && status !== "connecting";
}

function log(line) {
  const row = document.createElement("div");
  row.className = "minirow";
  row.innerHTML = `<span>${esc(line)}</span>`;
  $("liveLog").prepend(row);
}

function renderPending() {
  $("livePending").hidden = !pending;
  if (!pending) return;
  $("livePendingText").textContent = `${formatINR(pending.amountPaise)} · ${pending.category}${pending.note ? ` · ${pending.note}` : ""}`;
}

export function renderLive() {
  const on = cloudAllowed();
  $("liveConsent").innerHTML = on
    ? "Your microphone audio is streamed to cloud AI while the session runs. Tools share only your saved totals and subscriptions. Private scans are never shared."
    : 'Cloud is off. <a href="/terms.html">Review terms</a> and turn cloud on in Settings before talking to Meya Live.';
  $("liveStart").disabled = !on;
  renderPending();
}

export function initLive() {
  setStatus("idle");
  $("liveStart").addEventListener("click", async () => {
    $("liveMessage").textContent = "";
    try {
      await startLiveTalk({
        expenses: getExpenses(),
        commitments: getCommitments(),
        onStatus: setStatus,
        onToolUsed: (name) => log(`Used ${name.replaceAll("_", " ")}`),
        onPendingExpense: (draft) => {
          pending = draft;
          renderPending();
          log("Prepared an expense. Confirm it below to save.");
        },
      });
    } catch (e) {
      setStatus("idle");
      // The Firebase web SDK doesn't send the App Check token on the Live socket (firebase-js-sdk#10018).
      const message = e.message.includes("setupComplete")
        ? "Live voice isn't available on the web yet: the Firebase web SDK can't pass App Check on the live connection. Try Talk live in the iOS or Android app."
        : e.message;
      $("liveMessage").innerHTML = `<span class="err">${esc(message)}</span>`;
    }
  });
  $("liveStop").addEventListener("click", async () => {
    await stopLiveTalk();
    setStatus("ended");
  });
  $("liveSaveExpense").addEventListener("click", () => {
    if (!pending) return;
    addExpense({ amountPaise: pending.amountPaise, category: pending.category, note: pending.note, source: "confirmed" });
    log(`Saved ${formatINR(pending.amountPaise)} · ${pending.category}`);
    pending = null;
    renderPending();
  });
  $("liveDiscard").addEventListener("click", () => {
    log("Discarded the prepared expense.");
    pending = null;
    renderPending();
  });
}
