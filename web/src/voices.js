// Voices and languages, matching the Android app (MeyaVoice and MeyaLanguage).
// Used by speech (Listen) and by Talk to Meya (Live). Preference is stored in this browser.
export const VOICES = [
  { name: "Aoede", tagline: "Warm & calm" },
  { name: "Puck", tagline: "Upbeat & friendly" },
  { name: "Kore", tagline: "Clear & balanced" },
  { name: "Fenrir", tagline: "Deep & steady" },
  { name: "Charon", tagline: "Composed & formal" },
];

export const LANGUAGES = [
  { bcp47: "en-IN", isoLang: "en", displayName: "English", nativeLabel: "English" },
  { bcp47: "ta-IN", isoLang: "ta", displayName: "Tamil", nativeLabel: "தமிழ்" },
  { bcp47: "te-IN", isoLang: "te", displayName: "Telugu", nativeLabel: "తెలుగు" },
  { bcp47: "hi-IN", isoLang: "hi", displayName: "Hindi", nativeLabel: "हिन्दी" },
  { bcp47: "kn-IN", isoLang: "kn", displayName: "Kannada", nativeLabel: "ಕನ್ನಡ" },
];

const KEY = "meya.voice";
const LANG_KEY = "meya.language";
const DEFAULT_VOICE = "Aoede"; // Android default
const DEFAULT_LANG = "en-IN";

export function getVoicePrefs() {
  const voice = localStorage.getItem(KEY);
  const lang = localStorage.getItem(LANG_KEY);
  return {
    voiceName: VOICES.some((v) => v.name === voice) ? voice : DEFAULT_VOICE,
    language: LANGUAGES.find((l) => l.bcp47 === lang) ?? LANGUAGES[0],
  };
}

export function setVoice(name) {
  if (VOICES.some((v) => v.name === name)) localStorage.setItem(KEY, name);
}

export function setLanguage(bcp47) {
  if (LANGUAGES.some((l) => l.bcp47 === bcp47)) localStorage.setItem(LANG_KEY, bcp47);
}

// Speech: the director cue, as Android's SpeechScriptBuilder gives it. Rupee amounts are never recalculated.
export function speechStyle(voiceName, language) {
  const voice = VOICES.find((v) => v.name === voiceName);
  const base = `${voice?.tagline ?? "Warm, calm"}, clear financial companion`;
  return language.bcp47 === "en-IN"
    ? `${base}. Speak clearly at a natural pace, pausing slightly before rupee amounts.`
    : `${base}. Speak naturally in ${language.displayName} (${language.bcp47}) at a calm pace. Keep every rupee amount, percentage and page number exact.`;
}

// Live: Android sets the language in the system instruction. Live doesn't take a language code.
export function liveLanguageLine(language) {
  return `Speak naturally in ${language.displayName} (${language.bcp47}) unless the user switches languages.`;
}
