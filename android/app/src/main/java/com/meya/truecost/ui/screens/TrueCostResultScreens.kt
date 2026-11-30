package com.meya.truecost.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meya.truecost.domain.BillingPeriod
import com.meya.truecost.domain.Currency
import com.meya.truecost.domain.Finance
import com.meya.truecost.domain.OfferTerms
import com.meya.truecost.domain.TermField
import com.meya.truecost.ui.ActiveScanSession
import com.meya.truecost.ui.components.BadgeKind
import com.meya.truecost.ui.components.GhostOutlineButton
import com.meya.truecost.ui.components.ListenPillButton
import com.meya.truecost.ui.components.MetaFootnote
import com.meya.truecost.ui.components.MeyaCard
import com.meya.truecost.ui.components.OfferPaperCard
import com.meya.truecost.ui.components.PrimaryLimeButton
import com.meya.truecost.ui.components.QuoteBlock
import com.meya.truecost.ui.components.QuoteHighlight
import com.meya.truecost.ui.components.RoundBackButton
import com.meya.truecost.ui.components.SegmentedChoice
import com.meya.truecost.ui.components.SourceBadge
import com.meya.truecost.ui.components.StatusPill
import com.meya.truecost.ui.components.WarningCard
import com.meya.truecost.ui.theme.InterFamily
import com.meya.truecost.ui.theme.MeyaColors
import com.meya.truecost.ui.theme.SpaceGroteskFamily
import java.time.LocalDate

/**
 * Screen 06 · TrueCost Confirm details (human-in-the-loop review before cost calculation).
 */
@Composable
fun TrueCostConfirmScreen(
    session: ActiveScanSession,
    onUpdateTerms: (OfferTerms) -> Unit,
    onContinue: () -> Unit
) {
    val terms = session.terms
    var autoRenewIdx by remember(terms.autoRenews) {
        mutableStateOf(
            when (terms.autoRenews) {
                true -> 0
                false -> 1
                null -> 2
            }
        )
    }
    val hasIncompleteIntro = terms.introPrice != null && terms.introMonths == null
    var editingAll by remember(session.id, hasIncompleteIntro) { mutableStateOf(session.fromScreenshot || hasIncompleteIntro) }

    var priceInput by remember(session.id) { mutableStateOf(terms.advertisedPrice?.let(Finance::plain).orEmpty()) }
    var monthsInput by remember(session.id) { mutableStateOf(terms.minimumCommitmentMonths?.toString().orEmpty()) }
    var introPriceInput by remember(session.id) { mutableStateOf(terms.introPrice?.let(Finance::plain).orEmpty()) }
    var introMonthsInput by remember(session.id) { mutableStateOf(terms.introMonths?.toString().orEmpty()) }
    var taxInput by remember(session.id) { mutableStateOf(terms.taxExcludedPercent?.let(Finance::plain).orEmpty()) }
    var feeInput by remember(session.id) { mutableStateOf(terms.cancellationFee?.let(Finance::plain).orEmpty()) }

    val matchedCount = listOfNotNull(
        terms.advertisedPrice,
        terms.minimumCommitmentMonths,
        terms.taxExcludedPercent,
        terms.cancellationFee
    ).size

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (session.fromScreenshot) "Check extracted details" else "Check 2 details",
                color = MeyaColors.White,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 22.sp,
                modifier = Modifier.weight(1f)
            )
            SourceBadge(BadgeKind.fromSource(session.source))
        }

        Text(
            text = if (session.fromScreenshot) {
                "Read from your screenshot. Confirm each value so the total stays accurate."
            } else {
                "From your pasted text. We found these, but the offer isn't clear. Confirm them so the total stays accurate."
            },
            color = MeyaColors.Grey,
            fontSize = 13.sp,
            lineHeight = 19.sp
        )

        // Auto-renew unclear card
        MeyaCard(radius = 22.dp, padding = 16.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Does it renew automatically?", color = MeyaColors.White, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                StatusPill(if (terms.autoRenews == null) "Unclear" else "Confirmed", isPositive = terms.autoRenews != null)
            }
            val renewQuote = terms.quoteFor(TermField.AUTO_RENEWS)
            if (renewQuote.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                QuoteBlock(quote = renewQuote)
            } else {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "No explicit automatic-renewal wording was matched in the offer.",
                    color = MeyaColors.Grey,
                    fontSize = 12.sp
                )
            }
            Spacer(Modifier.height(10.dp))
            SegmentedChoice(
                options = listOf("Yes", "No", "Not stated"),
                selectedIndex = autoRenewIdx,
                onSelect = { idx ->
                    autoRenewIdx = idx
                    val nextVal = when (idx) {
                        0 -> true
                        1 -> false
                        else -> null
                    }
                    onUpdateTerms(terms.copy(autoRenews = nextVal))
                }
            )
        }

        // GST on cancellation fee (read-only honest disclosure so no unpersisted toggle misleads the user)
        MeyaCard(radius = 22.dp, padding = 16.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Is GST charged on the cancellation fee?", color = MeyaColors.White, fontWeight = FontWeight.Medium, fontSize = 14.sp, modifier = Modifier.weight(1f))
                StatusPill("Not stated", isPositive = false)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "The offer doesn't state whether tax applies to the cancellation fee, so Meya keeps it unknown rather than guessing.",
                color = MeyaColors.Grey,
                fontSize = 12.sp
            )
        }

        // Matched summary + inline editor
        MeyaCard(radius = 22.dp, padding = 16.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Price, lock-in, GST, cancellation fee", color = MeyaColors.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
                StatusPill("$matchedCount matched", isPositive = true)
            }
            if (editingAll) {
                Spacer(Modifier.height(12.dp))
                NumericField("Advertised price (₹)", priceInput) { v ->
                    priceInput = v
                    onUpdateTerms(terms.copy(advertisedPrice = v.toDoubleOrNull()))
                }
                Spacer(Modifier.height(8.dp))
                NumericField("Minimum commitment (months)", monthsInput) { v ->
                    monthsInput = v
                    onUpdateTerms(terms.copy(minimumCommitmentMonths = v.toIntOrNull()))
                }
                Spacer(Modifier.height(8.dp))
                NumericField("Introductory price (₹, optional)", introPriceInput) { v ->
                    introPriceInput = v
                    onUpdateTerms(terms.copy(introPrice = v.toDoubleOrNull()))
                }
                Spacer(Modifier.height(8.dp))
                NumericField("Introductory duration (months)", introMonthsInput) { v ->
                    introMonthsInput = v
                    onUpdateTerms(terms.copy(introMonths = v.toIntOrNull()))
                }
                Spacer(Modifier.height(8.dp))
                NumericField("Tax excluded (%)", taxInput) { v ->
                    taxInput = v
                    onUpdateTerms(terms.copy(taxExcludedPercent = v.toDoubleOrNull()))
                }
                Spacer(Modifier.height(8.dp))
                NumericField("Cancellation fee (₹)", feeInput) { v ->
                    feeInput = v
                    onUpdateTerms(terms.copy(cancellationFee = v.toDoubleOrNull()))
                }
            } else {
                Spacer(Modifier.height(12.dp))
                GhostOutlineButton(
                    text = "Edit matched details",
                    onClick = { editingAll = true }
                )
            }
        }

        Spacer(Modifier.height(6.dp))
        PrimaryLimeButton(text = "See the real cost", onClick = onContinue)
        MetaFootnote("Unknown details stay unknown. We never guess them.")
        Spacer(Modifier.height(12.dp))
    }
}

/**
 * Screen 07 · TrueCost Reveal (total in integer paise, tappable condition chips, early cancel toggle, Save as commitment).
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun TrueCostRevealScreen(
    session: ActiveScanSession,
    isSpeaking: Boolean,
    speechSourceLabel: String?,
    onToggleSpeakReveal: () -> Unit,
    onOpenEvidence: () -> Unit,
    onOpenAuditPdf: () -> Unit,
    onSaveCommitment: (name: String, startDate: LocalDate, category: String) -> Unit
) {
    val terms = session.terms
    val cost = remember(terms) { Finance.commitmentCost(terms) }
    var selectedFlag by remember { mutableStateOf<String?>(null) }
    var simulateCancel by remember { mutableStateOf(false) }
    var showSaveSheet by remember { mutableStateOf(false) }

    val chips = buildList {
        terms.taxExcludedPercent?.takeIf { it > 0 }?.let {
            add(Triple("gst", "${Finance.plain(it)}% GST excluded", terms.quoteFor(TermField.TAX_EXCLUDED_PERCENT)))
        }
        terms.cancellationFee?.takeIf { it > 0 }?.let {
            add(Triple("fee", "₹${Finance.plain(it)} cancellation fee", terms.quoteFor(TermField.CANCELLATION_FEE)))
        }
        terms.minimumCommitmentMonths?.let {
            add(Triple("lock", "$it-month commitment", terms.quoteFor(TermField.MINIMUM_COMMITMENT_MONTHS)))
        }
    }

    val highlights = chips.mapNotNull { (key, _, quote) ->
        if (quote.isBlank()) null
        else QuoteHighlight(
            quote = quote,
            isLime = key == "lock" && selectedFlag != key,
            emphasized = selectedFlag == key
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "TrueCost reveal",
                color = MeyaColors.White,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 22.sp,
                modifier = Modifier.weight(1f)
            )
            SourceBadge(BadgeKind.fromSource(session.source))
        }

        ListenPillButton(
            isSpeaking = isSpeaking,
            sourceLabel = speechSourceLabel,
            label = "Listen to summary",
            onClick = onToggleSpeakReveal
        )

        // Main total card
        MeyaCard(radius = 28.dp, padding = 20.dp) {
            Text("Advertised", color = MeyaColors.Grey, fontSize = 13.sp)
            Text(
                text = terms.advertisedPrice?.let { "₹${Finance.plain(it)}/${terms.billingPeriod?.wireName ?: "month"}" } ?: "Not stated",
                color = MeyaColors.Grey,
                fontSize = 18.sp,
                textDecoration = TextDecoration.LineThrough
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "${cost.months}-month commitment",
                color = MeyaColors.Grey,
                fontSize = 13.sp
            )
            Text(
                text = cost.total?.let { Finance.formatINR(it) } ?: "Needs input",
                color = MeyaColors.White,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 42.sp
            )
            Text(
                text = if (cost.taxUnknown) {
                    "${Finance.breakdownText(terms, cost)} · before tax (tax not stated)"
                } else {
                    Finance.breakdownText(terms, cost)
                },
                color = if (cost.taxUnknown) MeyaColors.Amber else MeyaColors.Grey,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val segs = cost.months.coerceIn(1, 12)
                repeat(segs) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(8.dp)
                            .clip(CircleShape)
                            .background(MeyaColors.Lime)
                    )
                }
            }
        }

        // Amber conditions warning card
        if (chips.isNotEmpty()) {
            WarningCard {
                Text(
                    text = "⚠ ${chips.size} conditions you might have missed",
                    color = MeyaColors.Amber,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                Spacer(Modifier.height(6.dp))
                val feeNote = terms.cancellationFee?.takeIf { it > 0 }?.let {
                    "The ₹${Finance.plain(it)} fee is not included in the total. "
                }.orEmpty()
                Text(
                    text = "${feeNote}Tap one to see where the offer says it.",
                    color = MeyaColors.Grey,
                    fontSize = 13.sp
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    chips.forEach { (key, label, _) ->
                        val active = selectedFlag == key
                        Surface(
                            color = if (active) MeyaColors.Amber else MeyaColors.Amber.copy(alpha = 0.14f),
                            shape = CircleShape,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { selectedFlag = if (active) null else key }
                        ) {
                            Text(
                                text = label,
                                color = if (active) MeyaColors.Black else MeyaColors.Amber,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        // Simulate early cancellation toggle
        MeyaCard(radius = 22.dp, padding = 14.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Simulate early cancellation", color = MeyaColors.White, fontSize = 14.sp)
                Switch(
                    checked = simulateCancel,
                    onCheckedChange = { simulateCancel = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MeyaColors.Black,
                        checkedTrackColor = MeyaColors.Amber
                    )
                )
            }
        }

        if (simulateCancel) {
            val totalStr = cost.total?.let { Finance.formatINR(it) } ?: "the full commitment"
            val cancelMsg = when (val fee = terms.cancellationFee) {
                null -> "$totalStr is the full ${cost.months} months. No early-cancellation fee was stated in the offer, so Meya does not assume one."
                0.0 -> "$totalStr is the full ${cost.months} months. The offer states there is no early-cancellation fee."
                else -> "$totalStr is the full ${cost.months} months. Cancelling early adds a ₹${Finance.plain(fee)} fee; what you would pay in total depends on when you cancel, so Meya does not guess it."
            }
            Text(
                text = cancelMsg,
                color = MeyaColors.Amber,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }

        // Source offer paper card
        OfferPaperCard(
            text = session.rawText,
            highlights = highlights,
            modifier = Modifier.clickable(onClick = onOpenEvidence)
        )

        PrimaryLimeButton(
            text = "Save to Subscriptions",
            onClick = { showSaveSheet = true }
        )
        GhostOutlineButton(
            text = "Check the full contract (PDF)",
            onClick = onOpenAuditPdf
        )
        GhostOutlineButton(
            text = "Where it says that (Evidence)",
            onClick = onOpenEvidence,
            outlined = false
        )
        Spacer(Modifier.height(12.dp))
    }

    if (showSaveSheet) {
        var name by remember { mutableStateOf(session.offerName) }
        var category by remember { mutableStateOf("Fitness") }
        var startDateText by remember { mutableStateOf(LocalDate.now().toString()) }
        val today = remember { LocalDate.now() }
        val parsedStart = runCatching { LocalDate.parse(startDateText.trim()) }.getOrNull()
            ?.takeIf { !it.isBefore(today.minusYears(5)) && !it.isAfter(today.plusYears(5)) }
        ModalBottomSheet(
            onDismissRequest = { showSaveSheet = false },
            containerColor = MeyaColors.Char
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Save to Subscriptions", color = MeyaColors.White, fontFamily = SpaceGroteskFamily, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                SegmentedChoice(
                    options = listOf("Fitness", "Streaming", "EMI"),
                    selectedIndex = listOf("Fitness", "Streaming", "EMI").indexOf(category).coerceAtLeast(0),
                    onSelect = { category = listOf("Fitness", "Streaming", "EMI")[it] }
                )
                OutlinedTextField(
                    value = startDateText,
                    onValueChange = { startDateText = it },
                    label = { Text("Start / billing date (YYYY-MM-DD)") },
                    supportingText = {
                        Text(
                            if (parsedStart != null) "Used to compute upcoming payments & renewal dates"
                            else "Enter a valid date like ${LocalDate.now()}",
                            color = if (parsedStart != null) MeyaColors.Grey else MeyaColors.Amber
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                PrimaryLimeButton(
                    text = "Confirm and save",
                    enabled = parsedStart != null,
                    onClick = {
                        if (parsedStart != null) {
                            onSaveCommitment(name, parsedStart, category)
                            showSaveSheet = false
                        }
                    }
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

/**
 * Screen 08 · TrueCost Needs your input (honesty state when required terms are missing).
 */
@Composable
fun TrueCostNeedsInputScreen(
    session: ActiveScanSession,
    onUpdateTerms: (OfferTerms) -> Unit,
    onRevealReady: () -> Unit,
    onEditAll: () -> Unit
) {
    val terms = session.terms
    var priceText by remember(session.id) { mutableStateOf(terms.advertisedPrice?.let(Finance::plain).orEmpty()) }
    var monthsText by remember(session.id) { mutableStateOf(terms.minimumCommitmentMonths?.toString().orEmpty()) }
    var introPriceText by remember(session.id) { mutableStateOf(terms.introPrice?.let(Finance::plain).orEmpty()) }
    var introMonthsText by remember(session.id) { mutableStateOf(terms.introMonths?.toString().orEmpty()) }
    val cost = remember(terms) { Finance.commitmentCost(terms) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "TrueCost reveal",
                color = MeyaColors.White,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 22.sp,
                modifier = Modifier.weight(1f)
            )
            SourceBadge(BadgeKind.fromSource(session.source))
        }

        MeyaCard(radius = 28.dp, padding = 20.dp) {
            Text("${session.offerName} · advertised", color = MeyaColors.Grey, fontSize = 13.sp)
            Text(
                text = terms.introPrice?.let { "₹${Finance.plain(it)} first month" } ?: "Incomplete offer",
                color = MeyaColors.Grey,
                fontSize = 18.sp,
                textDecoration = TextDecoration.LineThrough
            )
            Spacer(Modifier.height(12.dp))
            Text("Real cost", color = MeyaColors.Grey, fontSize = 13.sp)
            Text(
                text = cost.total?.let { Finance.formatINR(it) } ?: "Needs your input",
                color = if (cost.total != null) MeyaColors.Lime else MeyaColors.Amber,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 34.sp
            )
            Text(
                text = if (cost.total != null) {
                    if (cost.taxUnknown) "${Finance.breakdownText(terms, cost)} (tax not stated)"
                    else Finance.breakdownText(terms, cost)
                } else {
                    "Not stated in the offer: ${cost.missing.joinToString(", ")}."
                },
                color = MeyaColors.Grey,
                fontSize = 12.sp
            )
        }

        MeyaCard(radius = 22.dp, padding = 16.dp) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Price after the first month", color = MeyaColors.White, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                StatusPill(if (terms.advertisedPrice == null) "Not stated" else "Added", isPositive = terms.advertisedPrice != null)
            }
            Spacer(Modifier.height(8.dp))
            NumericField("₹ per month", priceText) { v ->
                priceText = v
                onUpdateTerms(terms.copy(advertisedPrice = v.toDoubleOrNull()))
            }
            Spacer(Modifier.height(10.dp))
            Text("Currency", color = MeyaColors.Grey, fontSize = 11.sp)
            Spacer(Modifier.height(4.dp))
            val curOptions = listOf(Currency.INR, Currency.USD, Currency.AUD)
            SegmentedChoice(
                options = curOptions.map { it.wireName },
                selectedIndex = curOptions.indexOf(terms.currency).let { if (it < 0) -1 else it },
                onSelect = { idx -> onUpdateTerms(terms.copy(currency = curOptions[idx])) }
            )
            Spacer(Modifier.height(10.dp))
            Text("Billing period", color = MeyaColors.Grey, fontSize = 11.sp)
            Spacer(Modifier.height(4.dp))
            val periodOptions = listOf(BillingPeriod.MONTHLY, BillingPeriod.YEARLY, BillingPeriod.ONE_TIME)
            SegmentedChoice(
                options = listOf("Monthly", "Yearly", "One-time"),
                selectedIndex = periodOptions.indexOf(terms.billingPeriod).let { if (it < 0) -1 else it },
                onSelect = { idx -> onUpdateTerms(terms.copy(billingPeriod = periodOptions[idx])) }
            )
        }

        if (terms.introPrice != null || terms.introMonths != null) {
            MeyaCard(radius = 22.dp, padding = 16.dp) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Introductory offer", color = MeyaColors.White, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                    StatusPill(
                        if (terms.introPrice != null && terms.introMonths == null) "Missing months" else "Added",
                        isPositive = terms.introMonths != null
                    )
                }
                Spacer(Modifier.height(8.dp))
                NumericField("Intro price (₹)", introPriceText) { v ->
                    introPriceText = v
                    onUpdateTerms(terms.copy(introPrice = v.toDoubleOrNull()))
                }
                Spacer(Modifier.height(8.dp))
                NumericField("Intro duration (months)", introMonthsText) { v ->
                    introMonthsText = v
                    onUpdateTerms(terms.copy(introMonths = v.toIntOrNull()))
                }
                Spacer(Modifier.height(8.dp))
                GhostOutlineButton(
                    text = "Clear introductory offer",
                    onClick = {
                        introPriceText = ""
                        introMonthsText = ""
                        onUpdateTerms(terms.copy(introPrice = null, introMonths = null))
                    }
                )
            }
        }

        MeyaCard(radius = 22.dp, padding = 16.dp) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Minimum commitment (months)", color = MeyaColors.White, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                StatusPill(if (terms.minimumCommitmentMonths == null) "Not stated" else "Added", isPositive = terms.minimumCommitmentMonths != null)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Add these if you know them. Once both are in, you see the cost before tax. Tax stays unknown until you add it.",
                color = MeyaColors.Grey,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(8.dp))
            NumericField("Months", monthsText) { v ->
                monthsText = v
                onUpdateTerms(terms.copy(minimumCommitmentMonths = v.toIntOrNull()))
            }
        }

        MeyaCard(radius = 22.dp, padding = 16.dp) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Tax", color = MeyaColors.White, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                StatusPill(
                    text = terms.taxExcludedPercent?.let { "${Finance.plain(it)}%" } ?: "Tax not stated",
                    isPositive = terms.taxExcludedPercent != null
                )
            }
        }

        if (cost.total != null) {
            PrimaryLimeButton(text = "See full reveal", onClick = onRevealReady)
        }
        GhostOutlineButton(text = "Edit all details", onClick = onEditAll)
        MetaFootnote("Unknown details stay unknown. We never guess them.")
        Spacer(Modifier.height(12.dp))
    }
}

/**
 * Screen 09 · TrueCost Evidence ("Where it says that" with deterministic source-matched verification).
 */
@Composable
fun TrueCostEvidenceScreen(
    session: ActiveScanSession,
    onBack: () -> Unit
) {
    val terms = session.terms
    val cost = remember(terms) { Finance.commitmentCost(terms) }
    val matched = remember(session.rawText, terms.evidence) {
        Finance.matchEvidence(session.rawText, terms.evidence)
    }

    val highlights = matched.mapNotNull { item ->
        if (!item.matched) null
        else QuoteHighlight(
            quote = item.evidence.quote,
            isLime = item.evidence.field == TermField.MINIMUM_COMMITMENT_MONTHS.rawValue,
            emphasized = item.evidence.field == TermField.TAX_EXCLUDED_PERCENT.rawValue
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            RoundBackButton(onClick = onBack)
            Text(
                text = "Where it says that",
                color = MeyaColors.White,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 20.sp
            )
            Spacer(Modifier.padding(horizontal = 22.dp))
        }

        OfferPaperCard(text = session.rawText, highlights = highlights)

        val rows = listOfNotNull(
            terms.taxExcludedPercent?.takeIf { it > 0 }?.let { tax ->
                Triple(
                    "${Finance.plain(tax)}% GST not included",
                    "Adds ${Finance.formatINR(cost.tax)} over ${cost.months} months.",
                    matched.any { it.evidence.field == TermField.TAX_EXCLUDED_PERCENT.rawValue && it.matched }
                )
            },
            terms.cancellationFee?.takeIf { it > 0 }?.let { fee ->
                Triple(
                    "₹${Finance.plain(fee)} cancellation fee",
                    "Only if you cancel before ${cost.months} months.",
                    matched.any { it.evidence.field == TermField.CANCELLATION_FEE.rawValue && it.matched }
                )
            },
            terms.minimumCommitmentMonths?.let { m ->
                val detailText = when (terms.billingPeriod) {
                    BillingPeriod.YEARLY -> {
                        val y = kotlin.math.max(1, kotlin.math.ceil(m / 12.0).toInt())
                        "$m-month minimum term ($y annual payment${if (y == 1) "" else "s"})."
                    }
                    BillingPeriod.MONTHLY -> "You're committing to $m monthly payments."
                    else -> "$m-month minimum commitment."
                }
                Triple(
                    "$m-month lock-in",
                    detailText,
                    matched.any { it.evidence.field == TermField.MINIMUM_COMMITMENT_MONTHS.rawValue && it.matched }
                )
            }
        )

        rows.forEachIndexed { idx, (title, detail, isMatched) ->
            MeyaCard(
                radius = 20.dp,
                padding = 14.dp,
                border = if (idx == 0) BorderStroke(1.5.dp, MeyaColors.Amber) else null
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(title, color = MeyaColors.White, fontWeight = FontWeight.Medium, fontSize = 15.sp)
                    StatusPill(
                        text = if (isMatched) "Source matched" else "Needs confirmation",
                        isPositive = isMatched
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(detail, color = MeyaColors.Grey, fontSize = 13.sp)
            }
        }

        Spacer(Modifier.weight(1f, fill = false))
        MetaFootnote(
            when (session.source) {
                com.meya.truecost.domain.InferenceSourceKind.ON_DEVICE ->
                    "Read on-device by Gemini Nano via Firebase AI Logic"
                com.meya.truecost.domain.InferenceSourceKind.CLOUD ->
                    "Read in the cloud by Gemini via Firebase AI Logic"
                com.meya.truecost.domain.InferenceSourceKind.LOCAL_DEMO ->
                    "Read locally in demo mode (no Firebase cloud call)"
            }
        )
    }
}

@Composable
private fun NumericField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, fontSize = 12.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MeyaColors.Black,
            unfocusedContainerColor = MeyaColors.Black,
            focusedBorderColor = MeyaColors.Lime,
            unfocusedBorderColor = Color(0xFF3A3B3C),
            focusedTextColor = MeyaColors.White,
            unfocusedTextColor = MeyaColors.White
        ),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    )
}
