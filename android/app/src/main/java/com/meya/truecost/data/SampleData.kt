package com.meya.truecost.data

import com.meya.truecost.domain.BillingPeriod
import com.meya.truecost.domain.ContractExtraFinding
import com.meya.truecost.domain.Currency
import com.meya.truecost.domain.Expense
import com.meya.truecost.domain.ExpenseCategory
import com.meya.truecost.domain.InferenceSourceKind
import com.meya.truecost.domain.LoadedDocument
import com.meya.truecost.domain.OfferTerms
import com.meya.truecost.domain.ScanRecord
import com.meya.truecost.domain.TermEvidence
import com.meya.truecost.domain.TrackedCommitment
import java.time.LocalDate

/**
 * Seeded sample data matching docs/product_v2.html so every screen is immediately rich and verifiable.
 */
object SampleData {

    const val FITZONE_OFFER_TEXT =
        "₹999/month. Start your fitness journey today. Membership requires a minimum commitment of 12 months. " +
            "Prices are exclusive of 18% GST. Cancellation before the end of the commitment attracts an additional ₹2,000 fee. " +
            "Plan may be renewed on expiry."

    const val STREAMPLUS_OFFER_TEXT =
        "₹1 first month. Unlimited movies and shows on StreamPlus. Cancel anytime before renewal."

    val fitZoneTerms = OfferTerms(
        currency = Currency.INR,
        advertisedPrice = 999.0,
        billingPeriod = BillingPeriod.MONTHLY,
        minimumCommitmentMonths = 12,
        taxExcludedPercent = 18.0,
        cancellationFee = 2000.0,
        autoRenews = null,
        evidence = listOf(
            TermEvidence("currency", "₹999/month"),
            TermEvidence("advertised_price", "₹999/month"),
            TermEvidence("billing_period", "₹999/month"),
            TermEvidence("minimum_commitment_months", "Membership requires a minimum commitment of 12 months."),
            TermEvidence("tax_excluded_percent", "Prices are exclusive of 18% GST."),
            TermEvidence("cancellation_fee", "Cancellation before the end of the commitment attracts an additional ₹2,000 fee.")
        )
    )

    val streamPlusIncompleteTerms = OfferTerms(
        currency = Currency.INR,
        advertisedPrice = null,
        billingPeriod = BillingPeriod.MONTHLY,
        minimumCommitmentMonths = null,
        introPrice = 1.0,
        introMonths = 1,
        taxExcludedPercent = null,
        cancellationFee = null,
        autoRenews = null,
        evidence = listOf(
            TermEvidence("currency", "₹1 first month"),
            TermEvidence("intro_price", "₹1 first month"),
            TermEvidence("intro_months", "₹1 first month")
        )
    )

    val fitZoneSampleContract = LoadedDocument(
        fileName = "FitZone_Terms.pdf",
        pages = listOf(
            "This membership agreement is between FitZone Wellness Pvt. Ltd. and Member: Priya M. (Phone: 98•••••210, Email: priya.m@example.com).\n\n" +
                "Standard monthly dues are ₹999/month with a minimum commitment of 12 months. Prices are exclusive of 18% GST.",
            "Section 4: Facility Charges.\n\n" +
                "An annual facility maintenance fee of ₹1,500 is payable at joining and on each anniversary date.",
            "Section 7: Renewal and Cancellation.\n\n" +
                "Membership renews automatically for a further 12 months unless cancelled 30 days before expiry. " +
                "Cancellation before the end of the commitment attracts an additional ₹2,000 fee.",
            "Section 9: General Provisions.\n\n" +
                "All disputes are subject to local jurisdiction. Member acknowledges receipt of these terms."
        )
    )

    val initialScans: List<ScanRecord> = listOf(
        ScanRecord(
            id = "scan-fitzone",
            name = "FitZone Gym",
            category = "Gym",
            text = FITZONE_OFFER_TEXT,
            terms = fitZoneTerms,
            source = InferenceSourceKind.ON_DEVICE,
            seconds = 1.4
        ),
        ScanRecord(
            id = "scan-streamplus",
            name = "StreamPlus trial",
            category = "Streaming",
            text = STREAMPLUS_OFFER_TEXT,
            terms = streamPlusIncompleteTerms,
            source = InferenceSourceKind.ON_DEVICE,
            seconds = 1.1
        ),
        ScanRecord(
            id = "scan-phone-emi",
            name = "Phone EMI",
            category = "EMI",
            text = "₹2,499/month for a 6-month minimum commitment. Prices include all taxes. No cancellation fee.",
            terms = OfferTerms(
                currency = Currency.INR,
                advertisedPrice = 2499.0,
                billingPeriod = BillingPeriod.MONTHLY,
                minimumCommitmentMonths = 6,
                taxExcludedPercent = 0.0,
                cancellationFee = 0.0,
                autoRenews = null,
                evidence = listOf(
                    TermEvidence("currency", "₹2,499/month"),
                    TermEvidence("advertised_price", "₹2,499/month"),
                    TermEvidence("billing_period", "₹2,499/month"),
                    TermEvidence("minimum_commitment_months", "6-month minimum commitment"),
                    TermEvidence("tax_excluded_percent", "Prices include all taxes"),
                    TermEvidence("cancellation_fee", "No cancellation fee")
                )
            ),
            source = InferenceSourceKind.ON_DEVICE,
            seconds = 0.9
        )
    )

    fun initialCommitments(today: LocalDate = LocalDate.now()): List<TrackedCommitment> = listOf(
        TrackedCommitment(
            id = "sub-streamplus",
            name = "StreamPlus",
            category = "Streaming",
            text = "₹1,499/year. 12-month minimum commitment. Prices include all taxes. Renews automatically each year.",
            terms = OfferTerms(
                currency = Currency.INR,
                advertisedPrice = 1499.0,
                billingPeriod = BillingPeriod.YEARLY,
                minimumCommitmentMonths = 12,
                taxExcludedPercent = 0.0,
                cancellationFee = null,
                autoRenews = true,
                evidence = listOf(
                    TermEvidence("currency", "₹1,499/year"),
                    TermEvidence("advertised_price", "₹1,499/year"),
                    TermEvidence("billing_period", "₹1,499/year"),
                    TermEvidence("minimum_commitment_months", "12-month minimum commitment"),
                    TermEvidence("tax_excluded_percent", "Prices include all taxes"),
                    TermEvidence("auto_renews", "Renews automatically each year")
                )
            ),
            source = InferenceSourceKind.ON_DEVICE,
            startDateIso = today.minusYears(1).plusDays(5).toString(),
            remindersOn = true
        ),
        TrackedCommitment(
            id = "sub-fitzone",
            name = "FitZone Gym",
            category = "Fitness",
            text = FITZONE_OFFER_TEXT,
            terms = fitZoneTerms.copy(autoRenews = true),
            source = InferenceSourceKind.ON_DEVICE,
            startDateIso = today.minusMonths(1).plusDays(8).toString(),
            remindersOn = true,
            renewalNoticeDays = 30,
            contractFindings = listOf(
                ContractExtraFinding(
                    title = "₹1,500 yearly maintenance fee",
                    quote = "An annual facility maintenance fee of ₹1,500 is payable at joining.",
                    page = 2,
                    note = "Not included in the scan total."
                )
            )
        ),
        TrackedCommitment(
            id = "sub-phone-emi",
            name = "Phone EMI",
            category = "EMI",
            text = "₹2,499/month for a 6-month minimum commitment. Prices include all taxes. No cancellation fee.",
            terms = OfferTerms(
                currency = Currency.INR,
                advertisedPrice = 2499.0,
                billingPeriod = BillingPeriod.MONTHLY,
                minimumCommitmentMonths = 6,
                taxExcludedPercent = 0.0,
                cancellationFee = 0.0,
                autoRenews = null,
                evidence = listOf(
                    TermEvidence("currency", "₹2,499/month"),
                    TermEvidence("advertised_price", "₹2,499/month"),
                    TermEvidence("billing_period", "₹2,499/month"),
                    TermEvidence("minimum_commitment_months", "6-month minimum commitment"),
                    TermEvidence("tax_excluded_percent", "Prices include all taxes"),
                    TermEvidence("cancellation_fee", "No cancellation fee")
                )
            ),
            source = InferenceSourceKind.ON_DEVICE,
            startDateIso = today.minusMonths(2).plusDays(11).toString(),
            remindersOn = false
        )
    )

    /**
     * Exact 4-week sample dataset matching product_v2.html:
     * Week 1: ₹2,850 | Week 2: ₹3,100 | Week 3: ₹2,700 | Week 4 (this week): ₹3,800 -> Total ₹12,450 (18 entries)
     * Groceries ₹5,200 (41.8%) | Transport ₹3,150 (25.3%) | Eating out ₹2,100 (16.9%) | Other ₹2,000 (16.1%)
     * Prior 4 weeks: ₹13,864 (~10.2% lower)
     */
    fun initialExpenses(today: LocalDate = LocalDate.now()): List<Expense> = listOf(
        // Week 4 (this week, sum = ₹3,800, 5 entries)
        Expense("exp-1", 35000, ExpenseCategory.GROCERIES, today.toString(), "Vegetables"),
        Expense("exp-2", 42000, ExpenseCategory.TRANSPORT, today.minusDays(1).toString(), "Taxi"),
        Expense("exp-3", 125000, ExpenseCategory.GROCERIES, today.minusDays(2).toString(), "Weekly supermarket"),
        Expense("exp-4", 78000, ExpenseCategory.EATING_OUT, today.minusDays(3).toString(), "Dinner with friends"),
        Expense("exp-5", 100000, ExpenseCategory.OTHER, today.minusDays(5).toString(), "Electricity & broadband"),

        // Week 3 (days -7..-13, sum = ₹2,700, 4 entries)
        Expense("exp-6", 110000, ExpenseCategory.GROCERIES, today.minusDays(8).toString(), "Fruits & dairy"),
        Expense("exp-7", 65000, ExpenseCategory.TRANSPORT, today.minusDays(9).toString(), "Airport cab"),
        Expense("exp-8", 45000, ExpenseCategory.EATING_OUT, today.minusDays(11).toString(), "Coffee & lunch"),
        Expense("exp-9", 50000, ExpenseCategory.OTHER, today.minusDays(12).toString(), "Pharmacy"),

        // Week 2 (days -14..-20, sum = ₹3,100, 5 entries)
        Expense("exp-10", 140000, ExpenseCategory.GROCERIES, today.minusDays(15).toString(), "Monthly staples"),
        Expense("exp-11", 58000, ExpenseCategory.TRANSPORT, today.minusDays(16).toString(), "Metro & auto"),
        Expense("exp-12", 52000, ExpenseCategory.EATING_OUT, today.minusDays(17).toString(), "Weekend brunch"),
        Expense("exp-13", 30000, ExpenseCategory.OTHER, today.minusDays(18).toString(), "Household supplies"),
        Expense("exp-14", 30000, ExpenseCategory.GROCERIES, today.minusDays(19).toString(), "Fresh produce"),

        // Week 1 (days -21..-27, sum = ₹2,850, 4 entries)
        Expense("exp-15", 80000, ExpenseCategory.GROCERIES, today.minusDays(22).toString(), "Pantry restock"),
        Expense("exp-16", 150000, ExpenseCategory.TRANSPORT, today.minusDays(23).toString(), "Fuel refill"),
        Expense("exp-17", 35000, ExpenseCategory.EATING_OUT, today.minusDays(25).toString(), "Snacks"),
        Expense("exp-18", 20000, ExpenseCategory.OTHER, today.minusDays(26).toString(), "Laundry"),

        // Prior 4 weeks (for -10.2% delta comparison)
        Expense("exp-p1", 650000, ExpenseCategory.GROCERIES, today.minusDays(32).toString(), "Prior month groceries"),
        Expense("exp-p2", 386400, ExpenseCategory.TRANSPORT, today.minusDays(39).toString(), "Prior month commute"),
        Expense("exp-p3", 350000, ExpenseCategory.OTHER, today.minusDays(46).toString(), "Prior month bills")
    )
}
