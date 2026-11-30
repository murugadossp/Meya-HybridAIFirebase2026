package com.meya.truecost.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meya.truecost.domain.AdComparison
import com.meya.truecost.domain.AuditResult
import com.meya.truecost.domain.Finance
import com.meya.truecost.domain.LoadedDocument
import com.meya.truecost.domain.SavedPdfRecord
import com.meya.truecost.domain.ScanRecord
import com.meya.truecost.ui.ConsentPurpose
import com.meya.truecost.ui.PendingCloudConsent
import com.meya.truecost.ui.components.BadgeKind
import com.meya.truecost.ui.components.GhostOutlineButton
import com.meya.truecost.ui.components.IconCircleBadge
import com.meya.truecost.ui.components.ListenPillButton
import com.meya.truecost.ui.components.MetaFootnote
import com.meya.truecost.ui.components.MeyaCard
import com.meya.truecost.ui.components.PrimaryLimeButton
import com.meya.truecost.ui.components.QuoteBlock
import com.meya.truecost.ui.components.RoundBackButton
import com.meya.truecost.ui.components.SegmentedChoice
import com.meya.truecost.ui.components.SourceBadge
import com.meya.truecost.ui.components.StatusPill
import com.meya.truecost.ui.theme.MeyaColors
import com.meya.truecost.ui.theme.SpaceGroteskFamily
import java.time.LocalDate

/**
 * Screen 11 · Deep audit · Choose PDF (linked to offer or standalone).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AuditChoosePdfScreen(
    selectedPdf: LoadedDocument?,
    isPdfLoading: Boolean,
    linkedOffer: ScanRecord?,
    savedPdfs: List<SavedPdfRecord> = emptyList(),
    onBack: () -> Unit,
    onPickPdf: (android.net.Uri) -> Unit,
    onSelectSavedPdf: (SavedPdfRecord) -> Unit = {},
    onOpenSavedPdf: (String) -> Unit = {},
    onDeleteSavedPdf: (SavedPdfRecord) -> Unit = {},
    onUseSamplePdf: () -> Unit,
    onContinue: () -> Unit
) {
    val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onPickPdf(uri)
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
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                RoundBackButton(onClick = onBack)
                Text(
                    text = "Deep audit",
                    color = MeyaColors.White,
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 22.sp,
                    modifier = Modifier.weight(1f)
                )
            }
            SourceBadge(BadgeKind.CLOUD)
        }

        Text(
            text = "Check the full contract for terms the ad left out.",
            color = MeyaColors.Grey,
            fontSize = 14.sp
        )

        // Dashed-style PDF picker card
        Surface(
            color = MeyaColors.Char,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.5.dp, Color(0xFF47494A)),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .clickable { pdfLauncher.launch(arrayOf("application/pdf", "application/octet-stream")) }
        ) {
            Column(
                modifier = Modifier.padding(26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconCircleBadge(icon = Icons.Rounded.Description)
                Text("Choose the contract PDF", color = MeyaColors.White, fontWeight = FontWeight.Medium, fontSize = 15.sp)
                Text(
                    text = when {
                        isPdfLoading -> "Reading PDF pages…"
                        selectedPdf != null -> "${selectedPdf.fileName} · ${selectedPdf.pageCount} ${if (selectedPdf.pageCount == 1) "page" else "pages"}"
                        else -> "Tap to select a PDF file"
                    },
                    color = MeyaColors.Grey,
                    fontSize = 12.sp
                )
            }
        }

        if (selectedPdf?.localFilePath != null && !isPdfLoading) {
            GhostOutlineButton(
                text = "Open saved PDF",
                onClick = { onOpenSavedPdf(selectedPdf.localFilePath) }
            )
        }

        if (selectedPdf == null && !isPdfLoading) {
            GhostOutlineButton(
                text = "Try FitZone sample contract PDF",
                onClick = onUseSamplePdf
            )
        }

        if (savedPdfs.isNotEmpty()) {
            Text(
                text = "Saved contract PDFs (${savedPdfs.size})",
                color = MeyaColors.White,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp
            )
            savedPdfs.forEach { pdf ->
                val isSelected = selectedPdf?.localFilePath == pdf.localFilePath
                val kb = ((pdf.fileSizeBytes + 1023L) / 1024L).coerceAtLeast(1L)
                MeyaCard(radius = 20.dp, padding = 14.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        IconCircleBadge(icon = Icons.Rounded.Description)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = pdf.fileName,
                                color = MeyaColors.White,
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${pdf.pageCount} ${if (pdf.pageCount == 1) "page" else "pages"} · ${kb} KB" + if (isSelected) " · Selected" else "",
                                color = if (isSelected) MeyaColors.Lime else MeyaColors.Grey,
                                fontSize = 12.sp
                            )
                        }
                        IconButton(onClick = { onDeleteSavedPdf(pdf) }) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete ${pdf.fileName}",
                                tint = MeyaColors.Grey
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TextButton(onClick = { onOpenSavedPdf(pdf.localFilePath) }) {
                            Text("Open PDF", color = MeyaColors.White, fontSize = 13.sp, maxLines = 1, softWrap = false)
                        }
                        TextButton(onClick = { onSelectSavedPdf(pdf) }) {
                            Text(
                                text = if (isSelected) "Selected for audit" else "Use for audit",
                                color = MeyaColors.Lime,
                                fontSize = 13.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }

        if (linkedOffer != null) {
            MeyaCard(radius = 22.dp, padding = 16.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Compare with ${linkedOffer.name} scan",
                        color = MeyaColors.White,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        modifier = Modifier.weight(1f)
                    )
                    StatusPill("Linked", isPositive = true)
                }
                Spacer(Modifier.height(4.dp))
                val summary = buildString {
                    linkedOffer.terms.advertisedPrice?.let { append("₹${Finance.plain(it)}/month") }
                    linkedOffer.terms.minimumCommitmentMonths?.let {
                        if (isNotEmpty()) append(" · ")
                        append("$it-month commitment")
                    }
                }.ifEmpty { "Linked scanned offer" }
                Text(summary, color = MeyaColors.Grey, fontSize = 12.sp)
            }
        }

        Text(
            text = "Long contracts need the cloud model. Nothing is sent until you allow it. A scanned PDF with no text can't be read yet.",
            color = MeyaColors.Grey,
            fontSize = 13.sp,
            lineHeight = 19.sp
        )

        Spacer(Modifier.weight(1f))
        PrimaryLimeButton(
            text = if (isPdfLoading) "Loading PDF…" else "Continue",
            enabled = selectedPdf != null && !isPdfLoading,
            onClick = onContinue
        )
    }
}

/**
 * Screen 12 · Cloud Consent (mandatory pre-cloud-send masked-text approval sheet).
 */
@Composable
fun CloudConsentScreen(
    consent: PendingCloudConsent?,
    onEditText: (String) -> Unit,
    onAllowAndSend: () -> Unit,
    onCancel: () -> Unit
) {
    var showEditor by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MeyaColors.Black)
    ) {
        // Dimmed header context
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val isAudit = consent?.purpose != ConsentPurpose.OFFER_SCAN
                Text(
                    text = if (isAudit) "Deep audit" else "Cloud scan",
                    color = MeyaColors.White.copy(alpha = 0.65f),
                    fontFamily = SpaceGroteskFamily,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold
                )
                SourceBadge(BadgeKind.CLOUD)
            }
            MeyaCard(radius = 22.dp, padding = 14.dp, fill = MeyaColors.Char.copy(alpha = 0.65f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconCircleBadge(icon = Icons.Rounded.Description)
                    Column {
                        Text(consent?.title ?: "FitZone_Terms.pdf", color = MeyaColors.White, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                        Text(consent?.subtitle ?: "4 pages · too long for on-device AI", color = MeyaColors.Grey, fontSize = 12.sp)
                    }
                }
            }
        }

        // Bottom-sheet consent panel
        Surface(
            color = MeyaColors.Char,
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(44.dp)
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF3A3B3C))
                )
                Text(
                    text = "Send to cloud?",
                    color = MeyaColors.White,
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 22.sp
                )
                Text(
                    text = "We flagged details that look personal. Check this preview and remove anything else before sending.",
                    color = MeyaColors.Grey,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )

                // Redacted preview box
                Surface(
                    color = MeyaColors.Black,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val removedItems = consent?.redaction?.removed.orEmpty()
                        if (removedItems.isEmpty()) {
                            Text("No personal info patterns detected automatically.", color = MeyaColors.Grey, fontSize = 12.sp)
                        } else {
                            removedItems.take(4).forEach { rem ->
                                Text(
                                    text = buildAnnotatedString {
                                        withStyle(SpanStyle(color = MeyaColors.Grey)) { append("${rem.kind.label}: ") }
                                        withStyle(SpanStyle(color = Color(0xFF888C89), textDecoration = TextDecoration.LineThrough)) {
                                            append(rem.text)
                                        }
                                        withStyle(SpanStyle(color = MeyaColors.Lime)) { append(" [removed]") }
                                    },
                                    fontSize = 13.sp
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Starts: “${consent?.editedText?.take(140).orEmpty()}…”",
                            color = MeyaColors.Grey,
                            fontSize = 12.sp,
                            lineHeight = 18.sp
                        )
                    }
                }

                if (showEditor && consent != null) {
                    OutlinedTextField(
                        value = consent.editedText,
                        onValueChange = onEditText,
                        label = { Text("Exact text sent to Cloud AI") },
                        minLines = 5,
                        maxLines = 10,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MeyaColors.Black,
                            unfocusedContainerColor = MeyaColors.Black,
                            focusedBorderColor = MeyaColors.Lime,
                            unfocusedBorderColor = MeyaColors.Line,
                            focusedTextColor = MeyaColors.White,
                            unfocusedTextColor = MeyaColors.White
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                GhostOutlineButton(
                    text = if (showEditor) "Hide text editor" else "Review and edit the exact text",
                    onClick = { showEditor = !showEditor }
                )
                PrimaryLimeButton(
                    text = "Allow and send",
                    enabled = !consent?.editedText.isNullOrBlank(),
                    onClick = onAllowAndSend
                )
                val cancelLabel = if (consent?.purpose == ConsentPurpose.OFFER_SCAN) "Cancel scan" else "Cancel audit"
                GhostOutlineButton(text = cancelLabel, onClick = onCancel, outlined = false)
            }
        }
    }
}

/**
 * Screen 13 · Cloud Deep Audit Results (findings compared against ad, with quotes & page numbers).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuditResultsScreen(
    result: AuditResult?,
    canSave: Boolean,
    defaultSaveName: String,
    isSpeaking: Boolean,
    speechSourceLabel: String?,
    onToggleSpeakAudit: () -> Unit,
    onOpenSavedPdf: (String) -> Unit = {},
    onSaveCommitment: (name: String, startDate: LocalDate, category: String) -> Unit,
    onBack: () -> Unit
) {
    var showSaveSheet by remember { mutableStateOf(false) }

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
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                RoundBackButton(onClick = onBack)
                Text(
                    text = "Audit results",
                    color = MeyaColors.White,
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 22.sp,
                    modifier = Modifier.weight(1f)
                )
            }
            if (result != null) {
                SourceBadge(BadgeKind.fromSource(result.source))
            }
        }

        if (result == null) {
            MeyaCard(radius = 22.dp, padding = 18.dp) {
                Text(
                    text = "Audit session expired",
                    color = MeyaColors.White,
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 18.sp
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Android cleared the previous audit results from memory. Go back and run the PDF audit again to inspect verified contract findings.",
                    color = MeyaColors.Grey,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
                Spacer(Modifier.height(14.dp))
                PrimaryLimeButton(text = "Restart PDF audit", onClick = onBack)
            }
            return
        }

        ListenPillButton(
            isSpeaking = isSpeaking,
            sourceLabel = speechSourceLabel,
            label = "Listen to findings",
            onClick = onToggleSpeakAudit
        )

        if (result?.isIncomplete == true) {
            com.meya.truecost.ui.components.WarningCard {
                Text(
                    text = "⚠ Partial audit (${result.failedChunks} section${if (result.failedChunks == 1) "" else "s"} failed)",
                    color = MeyaColors.Amber,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                Spacer(Modifier.height(4.dp))
                val pageList = result.unauditedPages.joinToString(", ") { "Page $it" }
                Text(
                    text = "Some parts could not be checked ($pageList). Review those pages directly in the original PDF.",
                    color = MeyaColors.Grey,
                    fontSize = 12.sp
                )
            }
        }

        if (result?.conflicts?.isNotEmpty() == true) {
            com.meya.truecost.ui.components.WarningCard {
                Text(
                    text = "⚠ Conflicting terms found across contract sections",
                    color = MeyaColors.Amber,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Check the original contract for: ${result.conflicts.joinToString(", ") { it.rawValue.replace('_', ' ') }}.",
                    color = MeyaColors.Grey,
                    fontSize = 12.sp
                )
            }
        }

        // Hero summary card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(MeyaColors.HeroGradient)
                .border(1.dp, Color(0xFF2C2D2E), RoundedCornerShape(28.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "${result?.fileName ?: "FitZone_Terms.pdf"} · ${result?.pageCount ?: 4} pages",
                color = MeyaColors.Grey,
                fontSize = 13.sp
            )
            val isStandalone = result?.linkedOfferSummary == null
            val headlineCount = if (isStandalone) (result?.findings?.size ?: 0) else result.newCount
            Text(
                text = if (isStandalone) {
                    "$headlineCount contract term${if (headlineCount == 1) "" else "s"} found"
                } else {
                    "$headlineCount term${if (headlineCount == 1) "" else "s"} not in the ad"
                },
                color = MeyaColors.White,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 28.sp
            )
            Text(
                text = result?.linkedOfferSummary ?: "Standalone contract audit (no ad linked)",
                color = MeyaColors.Grey,
                fontSize = 13.sp
            )
        }

        val findings = result?.findings.orEmpty()
        if (findings.isEmpty()) {
            MeyaCard(radius = 22.dp, padding = 16.dp) {
                Text("No additional terms found in this contract.", color = MeyaColors.White, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(4.dp))
                Text("Check each clause directly in the original PDF to be certain.", color = MeyaColors.Grey, fontSize = 13.sp)
            }
        } else {
            findings.forEach { finding ->
                MeyaCard(radius = 22.dp, padding = 16.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = finding.title,
                            color = MeyaColors.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            modifier = Modifier.weight(1f)
                        )
                        finding.page?.let { pg ->
                            Text("Page $pg", color = MeyaColors.Grey, fontSize = 12.sp)
                        }
                    }
                    when (val cmp = finding.comparison) {
                        AdComparison.NotInAd -> {
                            Spacer(Modifier.height(6.dp))
                            StatusPill("Not in ad", isPositive = false)
                        }
                        is AdComparison.Differs -> {
                            Spacer(Modifier.height(6.dp))
                            StatusPill("Differs · ad said ${cmp.adSaid}", isPositive = false)
                        }
                        AdComparison.MatchesAd -> {
                            Spacer(Modifier.height(6.dp))
                            StatusPill("Matches ad", isPositive = true)
                        }
                        AdComparison.NoAd -> Unit
                    }
                    if (finding.quote.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        QuoteBlock(quote = finding.quote)
                    }
                }
            }
        }

        val savedPdfPath = result?.localFilePath
        if (savedPdfPath != null) {
            Spacer(Modifier.height(4.dp))
            GhostOutlineButton(
                text = "Open saved PDF",
                onClick = { onOpenSavedPdf(savedPdfPath) }
            )
        }

        if (canSave) {
            Spacer(Modifier.height(4.dp))
            PrimaryLimeButton(
                text = "Save to Subscriptions",
                onClick = { showSaveSheet = true }
            )
        }

        Spacer(Modifier.weight(1f, fill = false))
        MetaFootnote(
            when (result?.source) {
                com.meya.truecost.domain.InferenceSourceKind.CLOUD ->
                    "Analysed in the cloud by Gemini · via Firebase AI Logic · sent with your approval"
                com.meya.truecost.domain.InferenceSourceKind.ON_DEVICE ->
                    "Analysed on-device by Gemini Nano · via Firebase AI Logic"
                com.meya.truecost.domain.InferenceSourceKind.LOCAL_DEMO, null ->
                    "Analysed locally in demo mode (no Firebase cloud call)"
            }
        )
        Spacer(Modifier.height(12.dp))
    }

    if (showSaveSheet && result != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var name by remember(defaultSaveName) { mutableStateOf(defaultSaveName) }
        var category by remember { mutableStateOf("Fitness") }
        var startDateText by remember { mutableStateOf(LocalDate.now().toString()) }
        val today = remember { LocalDate.now() }
        val parsedStart = runCatching { LocalDate.parse(startDateText.trim()) }.getOrNull()
            ?.takeIf { !it.isBefore(today.minusYears(5)) && !it.isAfter(today.plusYears(5)) }

        ModalBottomSheet(
            onDismissRequest = { showSaveSheet = false },
            sheetState = sheetState,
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
                            if (parsedStart != null) "Includes verified renewal notice & contract fee quotes"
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
