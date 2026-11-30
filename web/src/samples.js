// Demo offers for the scan screen. Names and terms are invented for demonstration, not taken from real companies.
// Each offer is a complete enough text that the scan can work out the real cost without guessing.
export const SAMPLE_OFFERS = [
  {
    id: "streaming",
    label: "Streaming",
    text: "StreamHub Standard plan: ₹649 per month, billed monthly. Membership requires a minimum commitment of 12 months. Prices are inclusive of all taxes. Cancellation before the end of the commitment attracts no fee.",
  },
  {
    id: "phone-emi",
    label: "Phone EMI",
    text: "Phone EMI: six monthly installments of ₹2,499 each. Membership requires a minimum commitment of 6 months. Prices are inclusive of all taxes. Cancellation before the end of the commitment attracts an additional ₹1,000 fee.",
  },
];

// The gym offer comes from the shared fixture (passed in), so every app reads the same text.
export function sampleOffers(gymText) {
  return [{ id: "gym", label: "Gym", text: gymText }, ...SAMPLE_OFFERS];
}
