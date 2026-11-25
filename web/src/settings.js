import { TERMS_VERSION, cloudAllowed, revokeCloud } from "./consent.js";

const $ = (id) => document.getElementById(id);

function paint() {
  const on = cloudAllowed();
  $("cloudPill").textContent = on ? "On" : "Off";
  $("cloudPill").className = "pill" + (on ? " on" : "");
  $("cloudText").textContent = on
    ? "Cloud fallback is on. If this device can't run the model, your offer text and screenshots are sent to Google's cloud AI."
    : "Cloud fallback is off. Scans run on this device only.";
  $("cloudOff").hidden = !on;
  $("cloudOn").textContent = on ? "Review terms" : "Review and turn on";
  $("ver").textContent = TERMS_VERSION;
  try {
    const saved = JSON.parse(localStorage.getItem("truecost.terms"));
    $("when").textContent = saved?.acceptedAt ? `accepted ${new Date(saved.acceptedAt).toLocaleString()}` : "not accepted";
  } catch {
    $("when").textContent = "not accepted";
  }
}

$("cloudOff").addEventListener("click", () => {
  revokeCloud();
  paint();
});

async function checkModel() {
  if (typeof LanguageModel === "undefined") {
    $("modelPill").textContent = "Not available";
    $("modelText").textContent = "This browser doesn't expose the on-device model. Use Chrome desktop 139 or later, with the Gemini Nano flag enabled.";
    return;
  }
  try {
    const status = await LanguageModel.availability({ expectedOutputs: [{ type: "text", languages: ["en"] }] });
    const text = {
      available: ["Ready", "This device can run the model privately."],
      downloadable: ["Download needed", "The model downloads the first time you scan, or when you tap Prepare on the scan page."],
      downloading: ["Downloading", "The model is downloading. Scans will work once it finishes."],
      unavailable: ["Not available", "This device can't run the model. Smart scans will use cloud, if you've turned it on."],
    }[status] ?? ["Unknown", status];
    $("modelPill").textContent = text[0];
    $("modelText").textContent = text[1];
  } catch (e) {
    $("modelPill").textContent = "Error";
    $("modelText").textContent = e.message;
  }
}

paint();
checkModel();
