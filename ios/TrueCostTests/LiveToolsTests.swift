import FirebaseAILogic
import Foundation
import Testing
@testable import TrueCost

/// Tests the Live talk tools without saving anything: every save path here must be refused.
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

    @Test func calculatesTheTotalInPaiseFromTheUsersNumbers() async {
        await withTools { tools, _ in
            let result = await tools.run(name: "calculate_offer_cost", args: [
                "price_rupees": .number(999), "months": .number(12), "tax_percent": .number(18),
            ])
            #expect(text(result, "status") == "ok")
            #expect(number(result, "total_paise") == 1_414_584)
        }
    }

    @Test func rejectsImpossibleCalculatorInput() async {
        await withTools { tools, _ in
            let zeroPrice = await tools.run(name: "calculate_offer_cost", args: [
                "price_rupees": .number(0), "months": .number(12),
            ])
            #expect(text(zeroPrice, "status") == "invalid_input")

            let fractionalMonths = await tools.run(name: "calculate_offer_cost", args: [
                "price_rupees": .number(499), "months": .number(1.5),
            ])
            #expect(text(fractionalMonths, "status") == "invalid_input")

            let badTax = await tools.run(name: "calculate_offer_cost", args: [
                "price_rupees": .number(499), "months": .number(3), "tax_percent": .number(250),
            ])
            #expect(text(badTax, "status") == "invalid_input")
        }
    }

    @Test func unknownToolNamesAreReported() async {
        await withTools { tools, _ in
            #expect(text(await tools.run(name: "delete_everything", args: [:]), "status") == "unknown_tool")
        }
    }

    @Test func saveWithoutAStagedOfferIsRefused() async {
        await withTools { tools, _ in
            let result = await tools.run(name: "confirm_save_subscription", args: ["user_confirmed": .bool(true)])
            #expect(text(result, "status") == "no_pending_offer")
        }
    }

    @Test func expenseNeedsAClearSpokenYesEvenWhenTheModelSaysConfirmed() async {
        await withTools { tools, model in
            let before = model.expenses.count
            let args: JSONObject = ["amount_rupees": .number(350), "category": .string("Groceries"), "user_confirmed": .bool(true)]

            // The model sets user_confirmed before the user has said anything: refused.
            let first = await tools.run(name: "log_spoken_expense", args: args)
            #expect(text(first, "status") == "awaiting_confirmation")

            // Something that isn't a yes doesn't count.
            tools.noteUserSpeech("maybe later")
            let second = await tools.run(name: "log_spoken_expense", args: args)
            #expect(text(second, "status") == "awaiting_confirmation")
            #expect(model.expenses.count == before)
        }
    }

    @Test func aNegatedReplyNeverCountsAsAYes() async {
        await withTools { tools, model in
            let before = model.expenses.count
            let args: JSONObject = ["amount_rupees": .number(350), "category": .string("Groceries"), "user_confirmed": .bool(true)]
            _ = await tools.run(name: "log_spoken_expense", args: args)
            // "save" is in the yes list, but "don't" negates it.
            tools.noteUserSpeech("no, don't save it")
            #expect(text(await tools.run(name: "log_spoken_expense", args: args), "status") == "awaiting_confirmation")
            #expect(model.expenses.count == before)
        }
    }

    @Test func aChangedAmountIsReadBackAgainInsteadOfSaved() async {
        await withTools { tools, model in
            let before = model.expenses.count
            let stated: JSONObject = ["amount_rupees": .number(350), "category": .string("Groceries")]
            _ = await tools.run(name: "log_spoken_expense", args: stated)
            tools.noteUserSpeech("yes")
            // The model now confirms a different amount than the one read back.
            let changed: JSONObject = ["amount_rupees": .number(5_000), "category": .string("Groceries"), "user_confirmed": .bool(true)]
            #expect(text(await tools.run(name: "log_spoken_expense", args: changed), "status") == "awaiting_confirmation")
            #expect(model.expenses.count == before)
        }
    }

    @Test func aSpecificQuestionReturnsOnlyItsOwnAnswer() async {
        await withTools { tools, _ in
            let unclear = await tools.run(name: "get_spending_summary", args: ["query": .string("zzz qqq")])
            #expect(text(unclear, "query_status") == "not_understood")
            #expect(number(unclear, "this_week_paise") == nil)
            #expect(number(unclear, "last_four_weeks_paise") == nil)
            #expect(unclear["category_share"] == nil)
        }
    }

    @Test func invalidExpenseAmountIsRejectedBeforeAnyConfirmation() async {
        await withTools { tools, _ in
            let result = await tools.run(name: "log_spoken_expense", args: ["amount_rupees": .number(-20)])
            #expect(text(result, "status") == "invalid_input")
        }
    }
}
