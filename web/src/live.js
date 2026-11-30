// Talk to Meya (Live): bidirectional voice with Firebase AI Logic Live API and function calling.
// Cloud only: the microphone audio streams to the Live model, so it needs cloud consent and the mic permission.
import { getLiveGenerativeModel, startAudioConversation, Schema } from "firebase/ai";
import { cloudAllowed } from "./consent.js";
import { getLiveAI } from "./ai.js";
import { runTool } from "./live-tools.js";
import { CATEGORIES } from "./expenses.js";
import { getVoicePrefs, liveLanguageLine } from "./voices.js";

export const LIVE_MODEL = "gemini-live-2.5-flash-native-audio";
const MAX_SESSION_MS = 180_000; // same 3-minute cap as Android, to keep cloud audio predictable

const NONE = () => Schema.object({ properties: {}, optionalProperties: [] });
const TOOLS = [{
  functionDeclarations: [
    {
      name: "get_spending_summary",
      description: "Spending over the last 4 weeks from the user's saved expenses, with totals by category. Use for any question about how much was spent.",
      parameters: NONE(),
    },
    {
      name: "get_active_subscriptions",
      description: "The user's saved subscriptions with monthly cost, next payment and cancel-by date.",
      parameters: NONE(),
    },
    {
      name: "calculate_offer_cost",
      description: "Work out the real cost of an offer from the terms the user gives. Money is calculated by this tool, never by you. If a required term is missing, ask the user for it. Do not guess.",
      parameters: Schema.object({
        properties: {
          advertised_price: Schema.number(),
          billing_period: Schema.enumString({ enum: ["monthly", "yearly", "one_time"] }),
          minimum_commitment_months: Schema.integer(),
          tax_excluded_percent: Schema.number(),
          cancellation_fee: Schema.number(),
          intro_price: Schema.number(),
          intro_months: Schema.integer(),
        },
        optionalProperties: ["minimum_commitment_months", "tax_excluded_percent", "cancellation_fee", "intro_price", "intro_months"],
      }),
    },
    {
      name: "log_spoken_expense",
      description: "Prepare an expense from what the user said. It is saved only after the user confirms it on screen, so tell them to confirm.",
      parameters: Schema.object({
        properties: {
          amount_inr: Schema.number(),
          category: Schema.enumString({ enum: CATEGORIES }),
          note: Schema.string(),
        },
        optionalProperties: ["category", "note"],
      }),
    },
  ],
}];

const SYSTEM = [
  "You are Meya, a calm money companion. Keep replies short and spoken.",
  "Every amount you say must come from a tool result. Never add up or work out money yourself.",
  "If a tool says needs_input, ask the user for the missing term.",
  "You cannot save anything. For an expense, tell the user to confirm it on screen.",
].join(" ");

let session = null;
let controller = null;
let timer = null;

// Starts a live session. Callbacks: onStatus(status), onToolUsed(name), onPendingExpense(draft).
export async function startLiveTalk({ expenses, commitments, onStatus, onToolUsed, onPendingExpense }) {
  if (!cloudAllowed()) throw new Error("Cloud is off. Turn on cloud in Settings to talk to Meya Live.");
  if (!navigator.mediaDevices?.getUserMedia) throw new Error("This browser can't use the microphone.");
  await stopLiveTalk();
  onStatus("connecting");
  // Voice and language come from Settings. Live takes the language in the instruction, not a language code.
  const { voiceName, language } = getVoicePrefs();
  const model = getLiveGenerativeModel(getLiveAI(), {
    model: LIVE_MODEL,
    generationConfig: { speechConfig: { voiceConfig: { prebuiltVoiceConfig: { voiceName } } } },
    tools: TOOLS,
    systemInstruction: `${SYSTEM} ${liveLanguageLine(language)}`,
  });
  session = await model.connect();
  controller = await startAudioConversation(session, {
    // The SDK hands back the calls for one turn. Answer each call with its own tool result.
    functionCallingHandler: async (calls) => {
      const call = calls[0];
      const response = runTool(call.name, call.args, {
        expenses,
        commitments,
        onPendingExpense,
      });
      onToolUsed(call.name);
      return { name: call.name, response };
    },
  });
  onStatus("active");
  timer = setTimeout(async () => {
    await stopLiveTalk();
    onStatus("ended");
  }, MAX_SESSION_MS);
}

export async function stopLiveTalk() {
  clearTimeout(timer);
  timer = null;
  try { await controller?.stop(); } catch { /* already stopped */ }
  try { await session?.close(); } catch { /* already closed */ }
  controller = null;
  session = null;
}
