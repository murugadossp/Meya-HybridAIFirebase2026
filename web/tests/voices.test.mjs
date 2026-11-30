import assert from "node:assert/strict";

const mem = new Map();
globalThis.localStorage = {
  getItem: (k) => (mem.has(k) ? mem.get(k) : null),
  setItem: (k, v) => mem.set(k, String(v)),
  removeItem: (k) => mem.delete(k),
};

const { VOICES, LANGUAGES, getVoicePrefs, setVoice, setLanguage, speechStyle, liveLanguageLine } = await import("../src/voices.js");

// Same names as Android (MeyaVoice, MeyaLanguage).
assert.deepEqual(VOICES.map((v) => v.name), ["Aoede", "Puck", "Kore", "Fenrir", "Charon"]);
assert.deepEqual(LANGUAGES.map((l) => l.bcp47), ["en-IN", "ta-IN", "te-IN", "hi-IN", "kn-IN"]);
assert.equal(LANGUAGES.find((l) => l.bcp47 === "ta-IN").nativeLabel, "தமிழ்");

// Defaults match Android: Aoede, English (en-IN).
assert.deepEqual(getVoicePrefs().voiceName, "Aoede");
assert.equal(getVoicePrefs().language.bcp47, "en-IN");

// Choices persist. Unknown values are ignored.
setVoice("Puck");
setLanguage("kn-IN");
assert.equal(getVoicePrefs().voiceName, "Puck");
assert.equal(getVoicePrefs().language.displayName, "Kannada");
setVoice("NotAVoice");
setLanguage("fr-FR");
assert.equal(getVoicePrefs().voiceName, "Puck");
assert.equal(getVoicePrefs().language.bcp47, "kn-IN");

// Speech cue: English gets the pacing note; other languages name the language and keep amounts exact.
const en = speechStyle("Aoede", LANGUAGES[0]);
assert.match(en, /Warm & calm/);
assert.match(en, /pausing slightly before rupee amounts/);
const ta = speechStyle("Kore", LANGUAGES[1]);
assert.match(ta, /Speak naturally in Tamil \(ta-IN\)/);
assert.match(ta, /Keep every rupee amount/);

// Live: the language goes into the instruction (Live takes no language code).
assert.equal(liveLanguageLine(LANGUAGES[2]), "Speak naturally in Telugu (te-IN) unless the user switches languages.");

console.log("voice and language tests passed");
