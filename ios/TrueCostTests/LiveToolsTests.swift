import FirebaseAILogic
import Foundation
import Testing
@testable import TrueCost

/// The tools match the Android app: voice only stages cards, and saving needs a tap on screen. Nothing here saves.
@MainActor
struct LiveToolsTests {
    /// MeyaLiveTools holds its model weakly, so the model stays alive for the whole check.
    private func withTools(_ check: (MeyaLiveTools, AppModel) async -> Void) async {
        let model = AppModel()
        await check(MeyaLiveTools(model: model), model)
        withExtendedLifetime(model) {}
    }

    private func number(_ result: JSONObject, _ key: String) -> Double? {
        if case .number(let value)? = result[key] { return value }
        return nil
    }

    private func text(_ result: JSONObject, _ key: String) -> String? {
        if case .string(let value)? = result[key] { return value }
        return nil
    }

    @Test func declaresTheSevenSwiftTools() {
        #expect(MeyaLiveTools.declarations.count == 7)
    }

    @Test func calculatesTheTotalAndShowsItOnTheCard() async {
        await withTools { tools, _ in
            let result = await tools.run(name: "calculate_offer_cost", args: [
                "offer_name": .string("FitZone"), "price_rupees": .number(999), "months": .number(12),
                "tax_percent": .number(18), "cancellation_fee": .number(2_000), "cancel_after_months": .number(3),
            ])
            #expect(text(result, "real_cost_inr") == Money.format(1_414_584))
            #expect(text(result, "early_cancel_total_inr") != nil)
            #expect(tools.pendingOffer?.name == "FitZone")
            #expect(tools.pendingOffer?.cost.total == 1_414_584)
        }
    }

    @Test func rejectsImpossibleCalculatorInput() async {
        await withTools { tools, _ in
            for args: JSONObject in [
                ["price_rupees": .number(0), "months": .number(12)],
                ["price_rupees": .number(499), "months": .number(1.5)],
                ["price_rupees": .number(499), "months": .number(3), "tax_percent": .number(250)],
            ] {
                #expect(text(await tools.run(name: "calculate_offer_cost", args: args), "status") == "invalid_input")
            }
            #expect(tools.pendingOffer == nil)
        }
    }

    /// The simulator has no on-device model, so this also proves the spoken numbers are enough on their own.
    @Test func aSpokenOfferUsesTheNumbersMeyaPassedAlong() async {
        await withTools { tools, _ in
            let result = await tools.run(name: "analyze_spoken_offer", args: [
                "offer_name": .string("Gym Cult"), "offer_text": .string("300 per month for 6 months"),
                "price_rupees": .number(300), "months": .number(6),
            ])
            #expect(text(result, "offer_name") == "Gym Cult")
            #expect(tools.pendingOffer?.cost.total == 180_000)
        }
    }

    @Test func aFollowUpAnswerKeepsTheEarlierDetails() async {
        await withTools { tools, _ in
            _ = await tools.run(name: "analyze_spoken_offer", args: [
                "offer_name": .string("Gym Cult"), "offer_text": .string("300 per month plus 18% tax"),
                "price_rupees": .number(300), "tax_percent": .number(18),
            ])
            // Meya asks how long the commitment is, and only that comes back.
            _ = await tools.run(name: "analyze_spoken_offer", args: [
                "offer_name": .string("Gym"), "offer_text": .string("6 months"), "months": .number(6),
            ])
            #expect(tools.pendingOffer?.record.terms.advertisedPrice == 300)
            #expect(tools.pendingOffer?.cost.total == 212_400)

            // A correction replaces just that detail.
            _ = await tools.run(name: "analyze_spoken_offer", args: [
                "offer_name": .string("Gym Cult"), "offer_text": .string("actually 12 months"), "months": .number(12),
            ])
            #expect(tools.pendingOffer?.cost.total == 424_800)
        }
    }

    @Test func aDifferentOfferTakesNothingFromTheLastOne() async {
        await withTools { tools, _ in
            _ = await tools.run(name: "calculate_offer_cost", args: [
                "offer_name": .string("Gym Cult"), "price_rupees": .number(300), "months": .number(6), "tax_percent": .number(18),
            ])
            _ = await tools.run(name: "analyze_spoken_offer", args: [
                "offer_name": .string("Netflix"), "offer_text": .string("12 months"), "months": .number(12),
            ])
            #expect(tools.pendingOffer?.record.terms.advertisedPrice == nil)
            #expect(tools.pendingOffer?.record.terms.taxExcludedPercent == nil)
            #expect(tools.pendingOffer?.cost.total == nil)
        }
    }

    @Test func voiceNeverSavesASubscription() async {
        await withTools { tools, model in
            let before = model.commitments.count
            _ = await tools.run(name: "calculate_offer_cost", args: ["price_rupees": .number(300), "months": .number(6)])
            let result = await tools.run(name: "confirm_save_subscription", args: [
                "name": .string("Cult Fit"), "start_date_iso": .string("2026-12-01"),
            ])
            #expect(text(result, "status") == "awaiting_user_tap")
            #expect(text(result, "start_date") == "2026-12-01")
            #expect(tools.pendingOffer?.name == "Cult Fit")
            #expect(tools.pendingOffer?.isSaved == false)
            #expect(model.commitments.count == before)
        }
    }

    @Test func voiceNeverSavesAnExpense() async {
        await withTools { tools, model in
            let before = model.expenses.count
            let result = await tools.run(name: "log_spoken_expense", args: [
                "amount_rupees": .number(350), "category": .string("Groceries"), "note": .string("Vegetables"),
            ])
            #expect(text(result, "status") == "awaiting_user_tap")
            #expect(tools.pendingExpense?.amountPaise == 35_000)
            #expect(tools.pendingExpense?.category == .groceries)
            #expect(model.expenses.count == before)
        }
    }

    @Test func invalidExpenseAmountStagesNothing() async {
        await withTools { tools, _ in
            let result = await tools.run(name: "log_spoken_expense", args: ["amount_rupees": .number(-20)])
            #expect(text(result, "status") == "invalid_input")
            #expect(tools.pendingExpense == nil)
        }
    }

    @Test func confirmingWithoutAnOfferIsRefused() async {
        await withTools { tools, _ in
            let result = await tools.run(name: "confirm_save_subscription", args: ["name": .string("Anything")])
            #expect(text(result, "status") == "no_pending_offer")
        }
    }

    @Test func unknownToolNamesAreReported() async {
        await withTools { tools, _ in
            #expect(text(await tools.run(name: "delete_everything", args: [:]), "status") == "unknown_tool")
        }
    }

    @Test func aSpecificQuestionReturnsOnlyItsOwnAnswer() async {
        await withTools { tools, _ in
            let unclear = await tools.run(name: "get_spending_summary", args: ["query": .string("zzz qqq")])
            #expect(text(unclear, "query_status") == "not_understood")
            #expect(unclear["this_week_total_inr"] == nil)
            #expect(unclear["four_week_total_inr"] == nil)
            #expect(unclear["category_share"] == nil)
        }
    }
}
