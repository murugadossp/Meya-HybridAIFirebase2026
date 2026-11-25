// One-time cloud consent. Stored per browser. Bump TERMS_VERSION when what is sent changes.
export const TERMS_VERSION = "2026-11-25";
const KEY = "truecost.terms";

export function cloudAllowed() {
  try {
    return JSON.parse(localStorage.getItem(KEY))?.version === TERMS_VERSION;
  } catch {
    return false;
  }
}

export function acceptCloud() {
  localStorage.setItem(KEY, JSON.stringify({ version: TERMS_VERSION, acceptedAt: new Date().toISOString() }));
}

export function revokeCloud() {
  localStorage.removeItem(KEY);
}
