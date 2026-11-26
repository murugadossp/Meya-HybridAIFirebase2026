# Mobile Screens: Deep Audit and Commitments

## Summary

Add mobile-friendly screens for PDF deep audits, AI fallback choices, and commitment tracking to the existing TrueCost web app. Match the visual language of `docs/mockup-ui/mobile/TrueCost_screens.html` and connect the new screens to the current scan flow.

## Implementation

- Add a **Deep audit** entry from the cost reveal. Let the user select a terms PDF, send it to cloud parsing, and display additional terms with quoted evidence and page numbers. Use the existing cloud consent from setup; do not prompt again. Include the supplied FitZone audit as representative sample content.
- Update the **AI fallback** screen to explain when private scanning is unavailable and offer Smart scan or Private scan only. Smart scan uses existing cloud consent and does not trigger another consent prompt.
- Add **My commitments** and **Commitment detail** screens using project sample data. Show active commitments, monthly and annual costs, upcoming payments, cancel-by dates, and supporting terms evidence.
- Connect navigation from cost reveal to Deep audit, fallback to scan mode choice, and app navigation to My commitments and commitment detail.
- Store commitments and reminder selections in browser-local storage. “Remind me before” saves and displays an in-app reminder date; no notification delivery or account sync in this pass.
- Keep desktop screens usable while adapting the new screens to the mobile mockup.

## Acceptance Checks

- Every new screen has a working entry point and back path.
- PDF upload invokes cloud parsing, shows page references, and handles unsupported or unreadable PDFs clearly.
- Deep audit and Smart scan use existing cloud consent without another prompt.
- Commitment totals, payment dates, cancel-by dates, evidence links, and reminder selections display and persist after reload.
- Screens remain usable at mobile and desktop widths and follow the mobile mockup’s visual style.

## Assumptions

- The supplied FitZone audit and commitment details are representative sample content.
- Commitment data comes from project samples; this pass does not add account storage or infer commitments from arbitrary scans.
- Cloud consent is obtained during initial setup and authorizes later cloud-based Smart scans and deep audits until revoked.
- Reminder setup saves an in-app date only.
