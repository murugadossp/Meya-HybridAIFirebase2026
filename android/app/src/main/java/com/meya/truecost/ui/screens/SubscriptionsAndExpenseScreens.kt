package com.meya.truecost.ui.screens

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meya.truecost.domain.BillingPeriod
import com.meya.truecost.domain.DayCount
import com.meya.truecost.domain.Expense
import com.meya.truecost.domain.ExpenseAnalytics
import com.meya.truecost.domain.ExpenseCategory
import com.meya.truecost.domain.ExpenseDraft
import com.meya.truecost.domain.Finance
import com.meya.truecost.domain.InferenceSourceKind
import com.meya.truecost.domain.MeyaVoice
import com.meya.truecost.domain.ScanMode
import com.meya.truecost.domain.TrackedCommitment
import com.meya.truecost.ui.components.GhostOutlineButton
import com.meya.truecost.ui.components.IconCircleBadge
import com.meya.truecost.ui.components.MeyaCard
import com.meya.truecost.ui.components.PrimaryLimeButton
import com.meya.truecost.ui.components.QuoteBlock
import com.meya.truecost.ui.components.RoundBackButton
import com.meya.truecost.ui.components.SegmentedChoice
import com.meya.truecost.ui.components.StatGradientCard
import com.meya.truecost.ui.components.StatusPill
import com.meya.truecost.ui.components.WarningCard
import com.meya.truecost.ui.theme.InterFamily
import com.meya.truecost.ui.theme.MeyaColors
import com.meya.truecost.ui.theme.SpaceGroteskFamily
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToLong

private val shortDateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM")
private val fullDateFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy")

/**
 * Screen 14 · Subscriptions (Commitments list with monthly paise total and cancel-by alerts).
 */
@Composable
fun SubscriptionsScreen(
    commitments: List<TrackedCommitment>,
    onScanOffer: () -> Unit,
    onOpenDetail: (String) -> Unit
) {
    var selectedCategory by remember { mutableStateOf("All") }
    val categories = listOf("All", "Fitness", "Streaming", "EMI")
    val filtered = remember(commitments, selectedCategory) {
        if (selectedCategory == "All") commitments
        else commitments.filter { it.category.equals(selectedCategory, ignoreCase = true) }
    }

    val activeCommitments = remember(commitments) {
        commitments.filter { it.schedule?.isActive() == true }
    }
    val totalMonthlyPaise = remember(activeCommitments) {
        activeCommitments.mapNotNull { it.schedule?.monthlyPaise() }.sum()
    }
    val cancelSoonCount = remember(commitments) {
        commitments.count { c ->
            val cb = c.effectiveCancelBy ?: return@count false
            DayCount.days(cb) in 0..14
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Subscriptions",
                    color = MeyaColors.White,
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 24.sp
                )
                Text("Everything you've signed up for", color = MeyaColors.Grey, fontSize = 13.sp)
            }
            IconCircleBadge(icon = Icons.Rounded.NotificationsNone, size = 44.dp)
        }

        // Hero monthly cost card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(30.dp))
                .background(MeyaColors.HeroGradient)
                .border(1.dp, Color(0xFF2C2D2E), RoundedCornerShape(30.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (cancelSoonCount > 0) {
                StatusPill("$cancelSoonCount cancel-by soon", isPositive = false)
            }
            Text("Monthly cost from saved scans", color = MeyaColors.Grey, fontSize = 13.sp)
            Text(
                text = Finance.formatINR(totalMonthlyPaise),
                color = MeyaColors.White,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 38.sp
            )
            val anyTaxUnknown = activeCommitments.any { it.terms.taxExcludedPercent == null }
            Text(
                text = if (anyTaxUnknown) {
                    "${activeCommitments.size} active · excludes unstated GST · yearly shown per month"
                } else {
                    "${activeCommitments.size} active · incl. GST · yearly plans shown per month"
                },
                color = MeyaColors.Grey,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                IconCircleBadge(icon = Icons.Rounded.Tune, size = 50.dp)
                PrimaryLimeButton(
                    text = "+ Scan an offer",
                    onClick = onScanOffer,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Filter tabs
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            categories.forEach { cat ->
                val count = if (cat == "All") commitments.size else commitments.count { it.category.equals(cat, ignoreCase = true) }
                val active = cat == selectedCategory
                Text(
                    text = "$cat ($count)",
                    color = if (active) MeyaColors.White else Color(0xFF7B807D),
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    fontSize = 14.sp,
                    modifier = Modifier.clickable { selectedCategory = cat }
                )
            }
        }

        Text("Coming up", color = MeyaColors.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            filtered.forEach { item ->
                val schedule = item.schedule
                val cancelBy = item.effectiveCancelBy
                val next = schedule?.nextPayment()
                val urgent = cancelBy != null && DayCount.days(cancelBy) in 0..14
                val icon = when (item.category) {
                    "Fitness" -> Icons.Rounded.FitnessCenter
                    "Streaming" -> Icons.Rounded.PlayCircleOutline
                    else -> Icons.Rounded.PhoneAndroid
                }
                Surface(
                    color = Color(0xFF1C1D1E),
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, if (urgent) MeyaColors.Amber.copy(alpha = 0.6f) else Color(0xFF262728)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .clickable { onOpenDetail(item.id) }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        IconCircleBadge(icon = icon)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.name, color = MeyaColors.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            val subtitle = when {
                                urgent -> "Cancel by ${cancelBy.format(shortDateFmt)} to avoid renewal"
                                next != null -> "${next.date.format(shortDateFmt)} · payment ${next.number} of ${schedule.paymentCount}"
                                else -> "Completed"
                            }
                            Text(
                                text = subtitle,
                                color = if (urgent) MeyaColors.Amber else MeyaColors.Grey,
                                fontSize = 12.sp
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            val amountLabel = when (schedule?.period) {
                                BillingPeriod.YEARLY -> "${Finance.formatINR(schedule.amounts.firstOrNull() ?: 0L, false)}/yr"
                                BillingPeriod.MONTHLY -> "${Finance.formatINR(next?.paise ?: schedule.amounts.lastOrNull() ?: 0L)}/mo"
                                else -> Finance.formatINR(schedule?.totalPaise ?: 0L, false)
                            }
                            Text(amountLabel, color = MeyaColors.White, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            val daysLabel = (if (urgent) cancelBy else next?.date)?.let { DayCount.phrase(it) }.orEmpty()
                            Text(daysLabel, color = MeyaColors.Grey, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

/**
 * Screen 15 · Subscription detail (next payment, progress bar, renewal notice warning, reminders).
 */
@Composable
fun SubscriptionDetailScreen(
    commitment: TrackedCommitment?,
    globalRemindersEnabled: Boolean = true,
    onBack: () -> Unit,
    onToggleReminder: (String) -> Unit,
    onSeeOriginalTerms: (TrackedCommitment) -> Unit,
    onOpenContractPdf: (String) -> Unit = {}
) {
    if (commitment == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Subscription not found.", color = MeyaColors.Grey)
        }
        return
    }
    val schedule = commitment.schedule
    val next = schedule?.nextPayment()
    val paidPaise = schedule?.paidSoFarPaise() ?: 0L
    val totalPaise = schedule?.totalPaise ?: 0L
    val icon = when (commitment.category) {
        "Fitness" -> Icons.Rounded.FitnessCenter
        "Streaming" -> Icons.Rounded.PlayCircleOutline
        else -> Icons.Rounded.PhoneAndroid
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            RoundBackButton(onClick = onBack)
            StatusPill(
                text = when (commitment.source) {
                    InferenceSourceKind.ON_DEVICE -> "Active · on-device"
                    InferenceSourceKind.CLOUD -> "Active · cloud"
                    InferenceSourceKind.LOCAL_DEMO -> "Active · local demo"
                },
                isPositive = true
            )
            Spacer(Modifier.width(44.dp))
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IconCircleBadge(icon = icon, size = 64.dp, fill = MeyaColors.Lime, tint = MeyaColors.Black)
            Text(commitment.name, color = MeyaColors.White, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.SemiBold, fontSize = 24.sp)
            val subtitleLine = when {
                commitment.terms.billingPeriod == com.meya.truecost.domain.BillingPeriod.ONE_TIME ->
                    "One-time payment · ${commitment.startDate.format(fullDateFmt)}"
                commitment.terms.minimumCommitmentMonths != null ->
                    "${commitment.terms.minimumCommitmentMonths}-month commitment · billed on day ${commitment.startDate.dayOfMonth} (you confirmed)"
                else ->
                    "Billed on day ${commitment.startDate.dayOfMonth} (you confirmed)"
            }
            Text(
                text = subtitleLine,
                color = MeyaColors.Grey,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
        }

        // Next payment card
        MeyaCard(radius = 26.dp, padding = 20.dp) {
            Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Next payment", color = MeyaColors.Grey, fontSize = 13.sp)
                val isRenewingAfterTerm = next == null && commitment.terms.autoRenews == true
                Text(
                    text = next?.let { Finance.formatINR(it.paise) }
                        ?: if (isRenewingAfterTerm) "Auto-renewing" else "Finished",
                    color = MeyaColors.White,
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = if (isRenewingAfterTerm) 30.sp else 38.sp
                )
                val taxNote = commitment.terms.taxExcludedPercent?.takeIf { it > 0 }?.let { " + ${Finance.plain(it)}% GST" }.orEmpty()
                val dateNote = next?.date?.format(fullDateFmt)
                    ?: if (isRenewingAfterTerm) "Initial term complete · ongoing renewal billing not confirmed" else "All payments complete"
                Text(
                    text = "$dateNote · ₹${Finance.plain(commitment.terms.advertisedPrice ?: 0.0)}$taxNote",
                    color = MeyaColors.Grey,
                    fontSize = 12.sp
                )
            }
        }

        // Renewal notice warning card (only when auto-renews is confirmed; derive deadline & expiry from the SAME cycle)
        val cancelCycle = commitment.effectiveCancelCycle()
        if (commitment.terms.autoRenews == true && cancelCycle != null) {
            val (deadlineDate, refDate) = cancelCycle
            val noticeDays = commitment.renewalNoticeDays
            WarningCard {
                Text(
                    text = if (noticeDays != null) {
                        "Renewal notice by ${deadlineDate.format(fullDateFmt)}"
                    } else {
                        "Cancel before ${deadlineDate.format(fullDateFmt)}"
                    },
                    color = MeyaColors.Amber,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                Spacer(Modifier.height(4.dp))
                val feeClause = commitment.terms.cancellationFee?.takeIf { it > 0 }?.let {
                    " Stated early-cancellation fee ₹${Finance.plain(it)}. GST on the fee is not stated."
                }.orEmpty()
                val noticeLine = if (noticeDays != null) {
                    val refWord = if (commitment.renewalNoticeFromRenewalDate) "renewal" else "expiry"
                    "Notice $noticeDays days before $refWord (${refDate.format(fullDateFmt)})."
                } else {
                    "Offer states automatic renewal on ${refDate.format(fullDateFmt)} (advance notice period not stated)."
                }
                Text(
                    text = "$noticeLine$feeClause",
                    color = MeyaColors.Grey,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            }
        }

        // Paid so far card
        MeyaCard(radius = 22.dp, padding = 16.dp) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Estimated paid so far", color = MeyaColors.White, fontSize = 14.sp)
                Text(
                    text = "${Finance.formatINR(paidPaise)} of ${Finance.formatINR(totalPaise)}",
                    color = MeyaColors.White,
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
            }
        }

        // Saved contract PDF access
        val savedPdfPath = commitment.contractPdfPath
        if (savedPdfPath != null) {
            GhostOutlineButton(
                text = "Open contract PDF (${commitment.contractPdfName ?: "Contract.pdf"})",
                onClick = { onOpenContractPdf(savedPdfPath) }
            )
        }

        // Contract extra findings
        commitment.contractFindings.forEach { extra ->
            MeyaCard(radius = 22.dp, padding = 16.dp) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(extra.title, color = MeyaColors.White, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                    extra.page?.let { Text("Contract, page $it", color = MeyaColors.Grey, fontSize = 12.sp) }
                }
                Spacer(Modifier.height(8.dp))
                QuoteBlock(quote = extra.quote)
                extra.note?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, color = MeyaColors.Grey, fontSize = 12.sp)
                }
            }
        }

        val notifPermissionLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            if (granted) onToggleReminder(commitment.id)
        }
        PrimaryLimeButton(
            text = when {
                commitment.remindersOn && !globalRemindersEnabled -> "Reminder paused in Settings (tap to turn off)"
                commitment.remindersOn -> "Reminder active ✓ (tap to turn off)"
                else -> "Remind me before renewal"
            },
            onClick = {
                if (!commitment.remindersOn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    onToggleReminder(commitment.id)
                }
            }
        )
        GhostOutlineButton(
            text = "See the original terms",
            onClick = { onSeeOriginalTerms(commitment) },
            outlined = false
        )
        Spacer(Modifier.height(12.dp))
    }
}

/**
 * Screen 16 · Add Expense (natural language input -> hybrid AI parse -> editable confirmation).
 */
@Composable
fun AddExpenseScreen(
    draft: ExpenseDraft,
    onParseSentence: (String) -> Unit,
    onInvalidateParse: () -> Unit,
    onConfirmSave: (amountPaise: Long, category: ExpenseCategory, note: String) -> Unit
) {
    var sentence by remember(draft) { mutableStateOf(draft.rawInput) }
    var amountText by remember(draft) {
        mutableStateOf(draft.amountPaise?.let { Finance.plain(it / 100.0) } ?: "")
    }
    var category by remember(draft) { mutableStateOf(draft.suggestedCategory) }
    var note by remember(draft) { mutableStateOf(draft.note) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column {
            Text("Add an expense", color = MeyaColors.Ink, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.SemiBold, fontSize = 28.sp)
            Text("Type naturally. Review before saving.", color = MeyaColors.Muted, fontSize = 13.sp)
        }

        MeyaCard(
            fill = Color(0xFF141F16),
            border = BorderStroke(1.dp, Color(0xFF38513B)),
            radius = 20.dp,
            padding = 16.dp
        ) {
            Text("✦ You said", color = MeyaColors.Ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = sentence,
                onValueChange = { updated ->
                    sentence = updated
                    onInvalidateParse()
                    // Clear stale parsed values when user edits the sentence so old amounts aren't accidentally saved.
                    if (updated != draft.rawInput) {
                        amountText = ""
                        note = ""
                    }
                },
                placeholder = { Text("Spent ₹350 on vegetables today") },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Color(0xFF253228),
                    unfocusedContainerColor = Color(0xFF253228),
                    focusedBorderColor = MeyaColors.Lime,
                    unfocusedBorderColor = Color.Transparent,
                    focusedTextColor = MeyaColors.Ink,
                    unfocusedTextColor = MeyaColors.Ink
                ),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            GhostOutlineButton(
                text = "Read with Meya AI",
                onClick = { onParseSentence(sentence) }
            )
        }

        Text(
            text = "MEYA FOUND",
            color = Color(0xFFB7CEB8),
            fontWeight = FontWeight.Bold,
            fontSize = 11.sp,
            letterSpacing = 1.2.sp
        )

        MeyaCard(fill = Color(0xFF1B271D), border = BorderStroke(1.dp, Color(0xFF3B4D3E)), radius = 16.dp, padding = 14.dp) {
            Text("AMOUNT (₹)", color = MeyaColors.Muted, fontSize = 10.sp, letterSpacing = 1.sp)
            OutlinedTextField(
                value = amountText,
                onValueChange = {
                    amountText = it
                    onInvalidateParse()
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
        }

        MeyaCard(fill = Color(0xFF1B271D), border = BorderStroke(1.dp, Color(0xFF3B4D3E)), radius = 16.dp, padding = 14.dp) {
            Text("CATEGORY · SUGGESTED", color = MeyaColors.Muted, fontSize = 10.sp, letterSpacing = 1.sp)
            Spacer(Modifier.height(8.dp))
            SegmentedChoice(
                options = ExpenseCategory.entries.map { it.label },
                selectedIndex = ExpenseCategory.entries.indexOf(category),
                onSelect = {
                    category = ExpenseCategory.entries[it]
                    onInvalidateParse()
                }
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MeyaCard(
                fill = Color(0xFF1B271D),
                border = BorderStroke(1.dp, Color(0xFF3B4D3E)),
                radius = 16.dp,
                padding = 14.dp,
                modifier = Modifier.weight(1f)
            ) {
                Text("DATE · SET BY APP", color = MeyaColors.Muted, fontSize = 10.sp, letterSpacing = 1.sp)
                Spacer(Modifier.height(6.dp))
                Text("Today, ${LocalDate.now().format(shortDateFmt)}", color = MeyaColors.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
            MeyaCard(
                fill = Color(0xFF1B271D),
                border = BorderStroke(1.dp, Color(0xFF3B4D3E)),
                radius = 16.dp,
                padding = 14.dp,
                modifier = Modifier.weight(1f)
            ) {
                Text("NOTE", color = MeyaColors.Muted, fontSize = 10.sp, letterSpacing = 1.sp)
                OutlinedTextField(
                    value = note,
                    onValueChange = {
                        note = it
                        onInvalidateParse()
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Text("Please confirm the amount and category before adding this expense.", color = MeyaColors.Muted, fontSize = 12.sp)

        val parsedRupees = amountText.replace(",", "").toDoubleOrNull()
        val paise = if (parsedRupees != null && parsedRupees.isFinite() && parsedRupees > 0.0 && parsedRupees <= 1_000_000_000.0) {
            (parsedRupees * 100.0).roundToLong()
        } else {
            null
        }
        PrimaryLimeButton(
            text = "Confirm expense",
            enabled = paise != null && paise > 0L,
            onClick = {
                if (paise != null && paise > 0L) onConfirmSave(paise, category, note)
            }
        )
        Spacer(Modifier.height(12.dp))
    }
}

/**
 * Screen 17 · Activity (recent confirmed expenses with integer-paise weekly total).
 */
@Composable
fun ActivityScreen(
    expenses: List<Expense>,
    onAddExpense: () -> Unit,
    onOpenInsights: () -> Unit,
    onDeleteExpense: (String) -> Unit
) {
    val weekTotal = remember(expenses) { ExpenseAnalytics.thisWeekTotalPaise(expenses) }
    val today = LocalDate.now()
    val context = LocalContext.current
    val shareExpenseText: (String) -> Unit = { text ->
        runCatching {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            context.startActivity(Intent.createChooser(sendIntent, "Share expense"))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Activity", color = MeyaColors.Ink, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.SemiBold, fontSize = 28.sp)
                Text("Your recent spending", color = MeyaColors.Muted, fontSize = 13.sp)
            }
            TextButton(onClick = onOpenInsights) {
                Text("Insights →", color = MeyaColors.Lime, fontWeight = FontWeight.SemiBold)
            }
        }

        StatGradientCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("THIS WEEK", color = Color(0xFFB7CEB8), fontWeight = FontWeight.Bold, fontSize = 10.sp, letterSpacing = 1.2.sp)
                Surface(
                    color = Color(0xFF29482B),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, Color(0xFF3E6342)),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable {
                            shareExpenseText(ExpenseAnalytics.formatDailySummaryShareText(expenses, today))
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "Share today",
                            tint = MeyaColors.Lime,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Share today",
                            color = MeyaColors.Lime,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = Finance.formatINR(weekTotal, alwaysShowPaise = false),
                color = MeyaColors.Ink,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 38.sp
            )
            val weekCount = expenses.count { !it.date.isBefore(today.minusDays(6)) }
            Text("$weekCount confirmed expenses", color = MeyaColors.Muted, fontSize = 13.sp)
        }

        PrimaryLimeButton(text = "+ Add expense", onClick = onAddExpense)

        expenses.take(15).forEach { exp ->
            val dayLabel = when (exp.date) {
                today -> "Today"
                today.minusDays(1) -> "Yesterday"
                else -> exp.date.format(shortDateFmt)
            }
            MeyaCard(
                fill = Color(0xFF1B271D),
                border = BorderStroke(1.dp, Color(0xFF3B4D3E)),
                radius = 16.dp,
                padding = 14.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${dayLabel.uppercase()} · ${exp.category.label.uppercase()}",
                            color = MeyaColors.Muted,
                            fontSize = 10.sp,
                            letterSpacing = 1.sp
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(exp.note, color = MeyaColors.White, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                        Text("Confirmed entry", color = MeyaColors.Muted, fontSize = 12.sp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = Finance.formatINR(exp.amountPaise, alwaysShowPaise = false),
                            color = MeyaColors.White,
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        IconButton(onClick = { shareExpenseText(ExpenseAnalytics.formatExpenseShareText(exp)) }) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share expense", tint = MeyaColors.Grey, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { onDeleteExpense(exp.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = MeyaColors.Grey, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

/**
 * Screen 18 · Insights (4-week Compose Canvas spline trend chart + donut chart + Meya noticed card).
 */
@Composable
fun InsightsScreen(expenses: List<Expense>) {
    val summary = remember(expenses) { ExpenseAnalytics.buildInsights(expenses) }
    val sliceColors = listOf(MeyaColors.Lime, Color(0xFFA8DF89), MeyaColors.AmberBright, Color(0xFF4E7660))

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column {
            Text("Your insights", color = MeyaColors.Ink, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.SemiBold, fontSize = 28.sp)
            Text("A little more clarity, every week.", color = MeyaColors.Muted, fontSize = 13.sp)
        }

        // Spending trend card
        StatGradientCard(gradient = MeyaColors.TrendCardGradient, borderColor = Color(0xFF35533B)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Spending trend", color = MeyaColors.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                val delta = summary.deltaPercentVsPrior4Weeks
                if (delta != null) {
                    Surface(color = Color(0xFF29482B), shape = CircleShape) {
                        Text(
                            text = if (delta < 0) "↓ ${abs(delta)}% vs prior 4 weeks" else "↑ $delta% vs prior 4 weeks",
                            color = Color(0xFFA9F2A2),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = Finance.formatINR(summary.totalLast4WeeksPaise, alwaysShowPaise = false),
                color = MeyaColors.Ink,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 32.sp
            )
            Text("Last four weeks · ${summary.entryCount} entries", color = MeyaColors.Muted, fontSize = 12.sp)
            Spacer(Modifier.height(12.dp))
            WeeklyTrendChart(
                values = summary.weekly.map { it.totalPaise.toFloat() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(130.dp)
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                summary.weekly.forEach { w ->
                    Text(w.label, color = Color(0xFF8FA891), fontSize = 10.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = summary.weekly.joinToString(" → ") { Finance.formatINR(it.totalPaise, false) },
                color = Color(0xFFB4C6B3),
                fontSize = 11.sp
            )
        }

        // Where it went donut card
        StatGradientCard(gradient = MeyaColors.TrendCardGradient, borderColor = Color(0xFF35533B)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Where it went", color = MeyaColors.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text("${summary.entryCount} entries", color = MeyaColors.Muted, fontSize = 12.sp)
            }
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(modifier = Modifier.size(116.dp), contentAlignment = Alignment.Center) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val total = summary.totalLast4WeeksPaise.coerceAtLeast(1L).toFloat()
                        var startAngle = -90f
                        summary.categories.forEachIndexed { idx, cat ->
                            val sweep = (cat.totalPaise.toFloat() / total) * 360f
                            drawArc(
                                color = sliceColors[idx % sliceColors.size],
                                startAngle = startAngle,
                                sweepAngle = sweep,
                                useCenter = false,
                                style = Stroke(width = 24f),
                                size = Size(size.width - 24f, size.height - 24f),
                                topLeft = Offset(12f, 12f)
                            )
                            startAngle += sweep
                        }
                    }
                    Text(
                        text = "${Finance.formatINR(summary.totalLast4WeeksPaise, false)}\ntotal",
                        color = MeyaColors.Ink,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        lineHeight = 14.sp
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    summary.categories.forEachIndexed { idx, cat ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(sliceColors[idx % sliceColors.size])
                                )
                                Text(cat.category.label, color = Color(0xFFCFDFCF), fontSize = 12.sp)
                            }
                            Text(
                                text = Finance.formatINR(cat.totalPaise, false),
                                color = MeyaColors.White,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            summary.topCategory?.let { top ->
                Text(
                    text = "${top.category.label} accounts for ${top.sharePercent}% of recorded spending.",
                    color = MeyaColors.Muted,
                    fontSize = 12.sp
                )
            }
        }

        // Meya noticed card
        MeyaCard(
            fill = Color(0xFF141F16),
            border = BorderStroke(1.dp, Color(0xFF38513B)),
            radius = 20.dp,
            padding = 16.dp
        ) {
            Text("✦ Meya noticed", color = MeyaColors.Ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.height(6.dp))
            val hw = summary.highestWeek
            val tc = summary.topCategory
            val note = buildString {
                if (hw != null) append("${hw.label} was your highest-spend week (${Finance.formatINR(hw.totalPaise, false)}). ")
                if (tc != null) append("${tc.category.label} was your largest category. ")
                append("All figures are calculated directly in Kotlin from your confirmed entries.")
            }
            Text(note, color = MeyaColors.Muted, fontSize = 13.sp, lineHeight = 19.sp)
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun WeeklyTrendChart(values: List<Float>, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        if (values.size < 2) return@Canvas
        val minVal = (values.minOrNull() ?: 0f) * 0.8f
        val maxVal = (values.maxOrNull() ?: 1f).coerceAtLeast(minVal + 1f) * 1.05f
        val stepX = size.width / (values.size - 1)

        // Gridlines
        listOf(0.25f, 0.55f, 0.85f).forEach { frac ->
            drawLine(
                color = Color(0xFF344638),
                start = Offset(0f, size.height * frac),
                end = Offset(size.width, size.height * frac),
                strokeWidth = 2f
            )
        }

        val pts = values.mapIndexed { idx, v ->
            val ratio = (v - minVal) / (maxVal - minVal)
            Offset(idx * stepX, size.height * (0.9f - ratio * 0.78f))
        }

        val path = Path().apply {
            moveTo(pts.first().x, pts.first().y)
            for (i in 0 until pts.size - 1) {
                val midX = (pts[i].x + pts[i + 1].x) / 2f
                cubicTo(midX, pts[i].y, midX, pts[i + 1].y, pts[i + 1].x, pts[i + 1].y)
            }
        }
        val fillPath = Path().apply {
            addPath(path)
            lineTo(pts.last().x, size.height)
            lineTo(pts.first().x, size.height)
            close()
        }
        drawPath(fillPath, color = MeyaColors.Lime.copy(alpha = 0.2f))
        drawPath(path, color = MeyaColors.Lime, style = Stroke(width = 7f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        pts.forEach { p ->
            drawCircle(color = Color(0xFF142719), radius = 12f, center = p)
            drawCircle(color = MeyaColors.Lime, radius = 8f, center = p)
        }
    }
}

/**
 * Screen 19 · Settings (Cloud AI toggle, default scan mode, Gemini Nano/Firebase status, Reminders, Terms).
 */
@Composable
fun SettingsScreen(
    allowCloudAi: Boolean,
    allowCloudVoice: Boolean,
    defaultScanMode: ScanMode,
    remindersEnabled: Boolean,
    selectedVoice: MeyaVoice,
    selectedLanguage: com.meya.truecost.domain.MeyaLanguage,
    isCloudConfigured: Boolean,
    onToggleCloudAi: (Boolean) -> Unit,
    onToggleCloudVoice: (Boolean) -> Unit,
    onSelectDefaultMode: (ScanMode) -> Unit,
    onSelectVoice: (MeyaVoice) -> Unit,
    onSelectLanguage: (com.meya.truecost.domain.MeyaLanguage) -> Unit,
    onToggleReminders: (Boolean) -> Unit
) {
    var showTerms by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column {
            Text("Settings", color = MeyaColors.Ink, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.SemiBold, fontSize = 28.sp)
            Text("Privacy and how Meya reads your offers", color = MeyaColors.Muted, fontSize = 13.sp)
        }

        MeyaCard(fill = Color(0xFF1B271D), border = BorderStroke(1.dp, Color(0xFF3B4D3E)), radius = 16.dp, padding = 16.dp) {
            Text("CLOUD AI", color = MeyaColors.Muted, fontSize = 10.sp, letterSpacing = 1.sp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Allow cloud AI", color = MeyaColors.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Switch(
                    checked = allowCloudAi,
                    onCheckedChange = onToggleCloudAi,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF0A180B),
                        checkedTrackColor = MeyaColors.Lime
                    )
                )
            }
            Text(
                text = "Offer scans and PDF audits always show masked text and wait for Allow and send. Voice summaries follow your one-time Cloud Voice toggle below.",
                color = MeyaColors.Muted,
                fontSize = 12.sp,
                lineHeight = 18.sp
            )
        }

        MeyaCard(fill = Color(0xFF1B271D), border = BorderStroke(1.dp, Color(0xFF3B4D3E)), radius = 16.dp, padding = 16.dp) {
            Text("DEFAULT SCAN", color = MeyaColors.Muted, fontSize = 10.sp, letterSpacing = 1.sp)
            Spacer(Modifier.height(8.dp))
            SegmentedChoice(
                options = ScanMode.entries.map { it.label },
                selectedIndex = ScanMode.entries.indexOf(defaultScanMode),
                onSelect = { onSelectDefaultMode(ScanMode.entries[it]) }
            )
        }

        MeyaCard(fill = Color(0xFF1B271D), border = BorderStroke(1.dp, Color(0xFF3B4D3E)), radius = 16.dp, padding = 16.dp) {
            Text("FIREBASE AI LOGIC", color = MeyaColors.Muted, fontSize = 10.sp, letterSpacing = 1.sp)
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (isCloudConfigured) "Firebase configured · App Check active" else "On-device & sample mode (add google-services.json for cloud)",
                color = MeyaColors.White,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "Hybrid SDK: Gemini Nano (AICore) + Agent Platform Gemini 4 / 3.8 fallback chain.",
                color = MeyaColors.Muted,
                fontSize = 12.sp
            )
        }

        MeyaCard(fill = Color(0xFF1B271D), border = BorderStroke(1.dp, Color(0xFF3B4D3E)), radius = 16.dp, padding = 16.dp) {
            Text("MEYA VOICE (GEMINI TTS)", color = MeyaColors.Muted, fontSize = 10.sp, letterSpacing = 1.sp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Allow Cloud Voice", color = MeyaColors.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Switch(
                    checked = allowCloudAi && allowCloudVoice,
                    enabled = allowCloudAi,
                    onCheckedChange = onToggleCloudVoice,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF0A180B),
                        checkedTrackColor = MeyaColors.Lime
                    )
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "${selectedVoice.voiceName} · ${selectedVoice.tagline}",
                color = MeyaColors.White,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp
            )
            Spacer(Modifier.height(8.dp))
            SegmentedChoice(
                options = MeyaVoice.entries.map { it.voiceName },
                selectedIndex = MeyaVoice.entries.indexOf(selectedVoice),
                onSelect = { onSelectVoice(MeyaVoice.entries[it]) }
            )
            Spacer(Modifier.height(10.dp))
            Text("VOICE LANGUAGE", color = MeyaColors.Muted, fontSize = 10.sp, letterSpacing = 1.sp)
            Spacer(Modifier.height(6.dp))
            SegmentedChoice(
                options = com.meya.truecost.domain.MeyaLanguage.entries.map { it.nativeLabel },
                selectedIndex = com.meya.truecost.domain.MeyaLanguage.entries.indexOf(selectedLanguage),
                onSelect = { onSelectLanguage(com.meya.truecost.domain.MeyaLanguage.entries[it]) }
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "One-time standing consent: when enabled, Listen streams summaries via Firebase AI Logic Gemini TTS in ${selectedLanguage.displayName} (${selectedLanguage.bcp47}). Private scans always stay on-device.",
                color = MeyaColors.Muted,
                fontSize = 12.sp
            )
        }

        val settingsNotifLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission()
        ) { granted ->
            onToggleReminders(granted)
        }
        MeyaCard(fill = Color(0xFF1B271D), border = BorderStroke(1.dp, Color(0xFF3B4D3E)), radius = 16.dp, padding = 16.dp) {
            Text("REMINDERS", color = MeyaColors.Muted, fontSize = 10.sp, letterSpacing = 1.sp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Notifications before payments & cancel-by dates", color = MeyaColors.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Switch(
                    checked = remindersEnabled,
                    onCheckedChange = { wantOn ->
                        if (wantOn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            settingsNotifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            onToggleReminders(wantOn)
                        }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color(0xFF0A180B),
                        checkedTrackColor = MeyaColors.Lime
                    )
                )
            }
        }

        MeyaCard(
            fill = Color(0xFF1B271D),
            border = BorderStroke(1.dp, Color(0xFF3B4D3E)),
            radius = 16.dp,
            padding = 16.dp,
            modifier = Modifier.clickable { showTerms = true }
        ) {
            Text("Terms of use", color = MeyaColors.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            Text("Privacy-first hybrid AI architecture & disclaimer", color = MeyaColors.Muted, fontSize = 12.sp)
        }
        Spacer(Modifier.height(12.dp))
    }

    if (showTerms) {
        AlertDialog(
            onDismissRequest = { showTerms = false },
            containerColor = MeyaColors.Char,
            title = { Text("Terms of use", color = MeyaColors.White) },
            text = {
                Text(
                    text = "Meya reads offer text and contracts to highlight terms you might miss. " +
                        "All money calculations are performed locally in integer paise after you confirm the extracted fields. " +
                        "Private scans never leave your device. Cloud scans and PDF Deep Audits show masked text for your explicit approval before sending via Firebase AI Logic with App Check.",
                    color = MeyaColors.Grey,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            },
            confirmButton = {
                TextButton(onClick = { showTerms = false }) {
                    Text("Close", color = MeyaColors.Lime)
                }
            }
        )
    }
}
