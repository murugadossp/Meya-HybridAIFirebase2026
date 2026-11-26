// Copy this file to firebase-config.js and paste your own values.
// firebase-config.js is git-ignored, so your keys never reach the repo.

// Paste your web app's config from Firebase console > Project settings > Your apps.
export const firebaseConfig = {
  apiKey: "YOUR_API_KEY",
  authDomain: "YOUR_PROJECT_ID.firebaseapp.com",
  projectId: "YOUR_PROJECT_ID",
  storageBucket: "YOUR_PROJECT_ID.firebasestorage.app",
  messagingSenderId: "YOUR_SENDER_ID",
  appId: "YOUR_APP_ID",
  measurementId: "YOUR_MEASUREMENT_ID"
};

// reCAPTCHA Enterprise site key for App Check (Firebase console > App Check > your web app).
export const recaptchaSiteKey = "YOUR_RECAPTCHA_SITE_KEY";

// Cloud models for Smart Scan fallback and Deep Audit, tried in order.
// If a model returns "high demand" (500/503/429), the app retries it, then moves to the next one.
// Check each name is available in your project.
export const CLOUD_MODELS = ["gemini-4-hydrogen", "gemini-3.8-flash", "gemini-3.5-flash-lite"];
