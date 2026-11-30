package com.meya.truecost.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meya.truecost.data.SampleData
import com.meya.truecost.domain.Finance
import com.meya.truecost.domain.ScanMode
import com.meya.truecost.domain.ScanRecord
import com.meya.truecost.ui.ActiveScanSession
import com.meya.truecost.ui.components.BadgeKind
import com.meya.truecost.ui.components.IconCircleBadge
import com.meya.truecost.ui.components.MetaFootnote
import com.meya.truecost.ui.components.MeyaCard
import com.meya.truecost.ui.components.PrimaryLimeButton
import com.meya.truecost.ui.components.RoundBackButton
import com.meya.truecost.ui.components.SegmentedChoice
import com.meya.truecost.ui.components.SourceBadge
import com.meya.truecost.ui.components.StatusPill
import com.meya.truecost.ui.theme.InterFamily
import com.meya.truecost.ui.theme.MeyaColors
import com.meya.truecost.ui.theme.SpaceGroteskFamily
import kotlin.math.roundToInt

/**
 * Screen 03 · TrueCost Home (scan hub, animated artwork, last reveal hero, recent scans).
 */
@Composable
fun TrueCostHomeScreen(
    scans: List<ScanRecord>,
    onScanOffer: () -> Unit,
    onAuditPdf: () -> Unit,
    onOpenScan: (ScanRecord) -> Unit,
    onBack: () -> Unit
) {
    var selectedCategory by remember { mutableStateOf("All") }
    val categories = listOf("All", "Gym", "Streaming", "EMI")
    val filtered = remember(scans, selectedCategory) {
        if (selectedCategory == "All") scans else scans.filter { it.category.equals(selectedCategory, ignoreCase = true) }
    }
    val latest = scans.firstOrNull()
    val latestCost = latest?.let { Finance.commitmentCost(it.terms) }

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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "TrueCost",
                        color = MeyaColors.White,
                        fontFamily = SpaceGroteskFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 24.sp
                    )
                    Text(
                        text = "Know the real price before you pay",
                        color = MeyaColors.Grey,
                        fontSize = 13.sp
                    )
                }
            }
            SourceBadge(latest?.let { BadgeKind.fromSource(it.source) } ?: BadgeKind.ON_DEVICE)
        }

        // Animated scanner document preview
        ScanArtworkBanner()

        // Last reveal hero card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(30.dp))
                .background(MeyaColors.HeroGradient)
                .border(1.dp, Color(0xFF2C2D2E), RoundedCornerShape(30.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Last reveal · ${latest?.name ?: "FitZone Gym"}",
                    color = MeyaColors.Grey,
                    fontSize = 13.sp
                )
                val latestFlags = latest?.terms?.let { t ->
                    listOfNotNull(
                        t.taxExcludedPercent?.takeIf { it > 0 },
                        t.cancellationFee?.takeIf { it > 0 },
                        t.minimumCommitmentMonths
                    ).size
                } ?: 0
                Surface(color = Color(0xFF2F3031), shape = CircleShape) {
                    Text(
                        text = "$latestFlags condition${if (latestFlags == 1) "" else "s"}",
                        color = MeyaColors.White,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            Text(
                text = latestCost?.total?.let { Finance.formatINR(it) } ?: "Needs input",
                color = MeyaColors.White,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 38.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                latest?.terms?.advertisedPrice?.let { price ->
                    Text(
                        text = "₹${Finance.plain(price)}/month",
                        color = MeyaColors.Grey,
                        fontSize = 13.sp,
                        textDecoration = TextDecoration.LineThrough
                    )
                }
                latest?.terms?.minimumCommitmentMonths?.let { m ->
                    Text(text = "· $m-month commitment", color = MeyaColors.Grey, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onScanOffer,
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .background(MeyaColors.Char2)
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = "Import screenshot", tint = MeyaColors.White)
                }
                IconButton(
                    onClick = onScanOffer,
                    modifier = Modifier
                        .size(50.dp)
                        .clip(CircleShape)
                        .background(MeyaColors.Char2)
                ) {
                    Icon(Icons.Rounded.ContentPaste, contentDescription = "Paste text", tint = MeyaColors.White)
                }
                PrimaryLimeButton(
                    text = "+ Scan offer",
                    onClick = onScanOffer,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        TextButton(
            onClick = onAuditPdf,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            Text(
                text = "Audit a contract PDF",
                color = MeyaColors.Lime,
                fontFamily = InterFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp
            )
        }

        // Category tabs
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            categories.forEach { cat ->
                val count = if (cat == "All") scans.size else scans.count { it.category.equals(cat, ignoreCase = true) }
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

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = "Recently scanned", color = MeyaColors.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(text = "Tap to inspect", color = MeyaColors.Grey, fontSize = 12.sp)
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            filtered.forEach { record ->
                val cost = Finance.commitmentCost(record.terms)
                val icon = when (record.category) {
                    "Gym", "Fitness" -> Icons.Rounded.FitnessCenter
                    "Streaming" -> Icons.Rounded.PlayCircleOutline
                    else -> Icons.Rounded.PhoneAndroid
                }
                Surface(
                    color = Color(0xFF1C1D1E),
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, Color(0xFF262728)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .clickable { onOpenScan(record) }
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        IconCircleBadge(icon = icon)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(record.name, color = MeyaColors.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            val curSym = when (record.terms.currency) {
                                com.meya.truecost.domain.Currency.INR -> "₹"
                                com.meya.truecost.domain.Currency.USD -> "US$"
                                com.meya.truecost.domain.Currency.AUD -> "A$"
                                com.meya.truecost.domain.Currency.OTHER, null -> ""
                            }
                            val periodLabel = when (record.terms.billingPeriod) {
                                com.meya.truecost.domain.BillingPeriod.MONTHLY -> "/month"
                                com.meya.truecost.domain.BillingPeriod.YEARLY -> "/year"
                                com.meya.truecost.domain.BillingPeriod.ONE_TIME -> " one-time"
                                null -> ""
                            }
                            val adv = record.terms.advertisedPrice?.let { "Advertised $curSym${Finance.plain(it)}$periodLabel" }
                                ?: record.terms.introPrice?.let { "Advertised $curSym${Finance.plain(it)} intro" }
                                ?: "Tap to view details"
                            Text(adv, color = MeyaColors.Grey, fontSize = 12.sp)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            if (cost.total != null) {
                                Text(
                                    text = Finance.formatINR(cost.total),
                                    color = MeyaColors.White,
                                    fontFamily = SpaceGroteskFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp
                                )
                                val flags = listOfNotNull(
                                    record.terms.taxExcludedPercent?.takeIf { it > 0 },
                                    record.terms.cancellationFee?.takeIf { it > 0 },
                                    record.terms.minimumCommitmentMonths
                                ).size
                                Text("$flags conditions", color = MeyaColors.Amber, fontSize = 11.sp)
                            } else {
                                Text("Needs input", color = MeyaColors.Amber, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                Text(cost.missing.firstOrNull().orEmpty(), color = MeyaColors.Grey, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun ScanArtworkBanner() {
    val transition = rememberInfiniteTransition(label = "scanline")
    val offsetY by transition.animateFloat(
        initialValue = -55f,
        targetValue = 55f,
        animationSpec = infiniteRepeatable(tween(2400), RepeatMode.Reverse),
        label = "sweep"
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(155.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .width(142.dp)
                .height(138.dp)
                .rotate(-6f)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF282A2B))
                .border(1.dp, Color(0xFF4A4C4D), RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("₹999/mo", color = MeyaColors.White, fontFamily = SpaceGroteskFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Box(Modifier.fillMaxWidth(0.9f).height(6.dp).clip(CircleShape).background(Color(0xFF5B5E5C)))
            Box(Modifier.fillMaxWidth(0.75f).height(6.dp).clip(CircleShape).background(Color(0xFF5B5E5C)))
            Box(Modifier.fillMaxWidth(0.7f).height(6.dp).clip(CircleShape).background(MeyaColors.Amber))
            Box(Modifier.fillMaxWidth(0.85f).height(6.dp).clip(CircleShape).background(Color(0xFF5B5E5C)))
            Box(Modifier.fillMaxWidth(0.55f).height(6.dp).clip(CircleShape).background(MeyaColors.Amber))
        }
        Box(
            modifier = Modifier
                .offset { IntOffset(0, offsetY.roundToInt()) }
                .width(196.dp)
                .height(3.dp)
                .clip(CircleShape)
                .background(MeyaColors.Lime)
        )
    }
}

/**
 * Screen 04 · TrueCost Scan (camera OCR, photo/PDF/text import, paste text, mode selector).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TrueCostScanScreen(
    defaultMode: ScanMode,
    onBack: () -> Unit,
    onSubmitText: (text: String, mode: ScanMode, name: String) -> Unit,
    onImageSelected: (android.net.Uri, ScanMode) -> Unit,
    onCameraBitmap: (android.graphics.Bitmap, ScanMode) -> Unit,
    onCameraError: (String) -> Unit,
    onTextFileSelected: (android.net.Uri, ScanMode) -> Unit,
    onOpenAuditPdf: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var modeName by androidx.compose.runtime.saveable.rememberSaveable(defaultMode.name) { mutableStateOf(defaultMode.name) }
    val mode = remember(modeName) { runCatching { ScanMode.valueOf(modeName) }.getOrDefault(defaultMode) }
    var showPasteEditor by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    var pastedText by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(SampleData.FITZONE_OFFER_TEXT) }
    var pendingCameraUriStr by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    var pendingCameraFilePath by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        val capturedUri = pendingCameraUriStr?.let(android.net.Uri::parse)
        val tempPath = pendingCameraFilePath
        pendingCameraUriStr = null
        pendingCameraFilePath = null
        if (saved && capturedUri != null) {
            onImageSelected(capturedUri, mode)
        } else if (tempPath != null) {
            runCatching { java.io.File(tempPath).delete() }
        }
    }
    val photoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onImageSelected(uri, mode)
    }
    val textLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onTextFileSelected(uri, mode)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RoundBackButton(onClick = onBack)
            Text(
                text = "Scan an offer",
                color = MeyaColors.White,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 24.sp
            )
        }

        // 3 primary intake options
        ScanOptionRow(
            icon = Icons.Rounded.CameraAlt,
            title = "Scan with camera",
            subtitle = "Full-resolution ML Kit OCR on your phone",
            onClick = {
                var createdFile: java.io.File? = null
                runCatching {
                    val dir = java.io.File(context.cacheDir, "camera_scans").apply { mkdirs() }
                    val photoFile = java.io.File(dir, "scan_${System.currentTimeMillis()}.jpg")
                    createdFile = photoFile
                    val uri = androidx.core.content.FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        photoFile
                    )
                    pendingCameraUriStr = uri.toString()
                    pendingCameraFilePath = photoFile.absolutePath
                    cameraLauncher.launch(uri)
                }.onFailure {
                    pendingCameraUriStr = null
                    pendingCameraFilePath = null
                    createdFile?.let { f -> runCatching { f.delete() } }
                    onCameraError("No camera app available on this device. Try importing a photo or pasting text.")
                }
            }
        )
        ScanOptionRow(
            icon = Icons.Rounded.Image,
            title = "Import a photo or screenshot",
            subtitle = "Read on-device with ML Kit OCR",
            onClick = {
                photoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
        )
        ScanOptionRow(
            icon = Icons.Rounded.ContentPaste,
            title = "Paste text or import file",
            subtitle = "Paste an ad, fine print, or load a .txt file",
            onClick = { showPasteEditor = !showPasteEditor }
        )

        if (showPasteEditor) {
            MeyaCard(radius = 22.dp, padding = 16.dp) {
                Text("Offer text", color = MeyaColors.Grey, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = pastedText,
                    onValueChange = { pastedText = it },
                    minLines = 4,
                    maxLines = 8,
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
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TextButton(onClick = { pastedText = SampleData.FITZONE_OFFER_TEXT }) {
                        Text("Sample gym offer", color = MeyaColors.Lime, fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }
                    TextButton(onClick = { pastedText = SampleData.STREAMPLUS_OFFER_TEXT }) {
                        Text("Sample ₹1 trial", color = MeyaColors.Amber, fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }
                    TextButton(onClick = { textLauncher.launch(arrayOf("text/plain", "text/*", "application/octet-stream", "*/*")) }) {
                        Text("Load .txt", color = MeyaColors.White, fontSize = 12.sp, maxLines = 1, softWrap = false)
                    }
                }
                Spacer(Modifier.height(6.dp))
                PrimaryLimeButton(
                    text = "Read the fine print",
                    enabled = pastedText.isNotBlank(),
                    onClick = {
                        val name = when {
                            pastedText.contains("StreamPlus", ignoreCase = true) -> "StreamPlus trial"
                            pastedText.contains("StreamMax", ignoreCase = true) -> "StreamMax"
                            pastedText.contains("PulseFit", ignoreCase = true) -> "PulseFit Gym"
                            pastedText.contains("Creative Studio", ignoreCase = true) -> "Creative Studio Pro"
                            pastedText.contains("CloudVault", ignoreCase = true) -> "CloudVault Pro"
                            pastedText.contains("FitZone", ignoreCase = true) -> "FitZone Gym"
                            else -> pastedText.lineSequence()
                                .map { it.trim() }
                                .firstOrNull { it.isNotEmpty() && !it.startsWith("http", ignoreCase = true) }
                                ?.take(32)
                                ?: "Scanned offer"
                        }
                        onSubmitText(pastedText, mode, name)
                    }
                )
            }
        } else {
            // Quick sample CTA for fast testing
            PrimaryLimeButton(
                text = "Try sample FitZone Gym offer",
                onClick = { onSubmitText(SampleData.FITZONE_OFFER_TEXT, mode, "FitZone Gym") }
            )
            TextButton(
                onClick = onOpenAuditPdf,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) {
                Text("Have a full contract PDF? Open Deep audit", color = MeyaColors.Lime, fontSize = 13.sp)
            }
        }

        // Scan mode selector
        MeyaCard(radius = 22.dp, padding = 16.dp) {
            Text(
                text = "How should Meya read it?",
                color = MeyaColors.White,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp
            )
            Spacer(Modifier.height(10.dp))
            SegmentedChoice(
                options = ScanMode.entries.map { it.label },
                selectedIndex = ScanMode.entries.indexOf(mode),
                onSelect = { modeName = ScanMode.entries[it].name }
            )
            Spacer(Modifier.height(10.dp))
            Text(text = mode.description, color = MeyaColors.Grey, fontSize = 12.sp, lineHeight = 18.sp)
        }

        Spacer(Modifier.weight(1f, fill = false))
        MetaFootnote(
            when (mode) {
                ScanMode.PRIVATE -> "Private · On-device Gemini Nano via Firebase AI Logic"
                ScanMode.SMART -> "Smart · Gemini Nano on-device, Cloud fallback with consent"
                ScanMode.CLOUD -> "Cloud · Gemini via Firebase AI Logic (only after consent)"
            }
        )
    }
}

@Composable
private fun ScanOptionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        color = MeyaColors.Char,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            IconCircleBadge(icon = icon)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = MeyaColors.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text(subtitle, color = MeyaColors.Grey, fontSize = 12.sp)
            }
        }
    }
}

/**
 * Screen 05 · TrueCost Reading (progress viewfinder + 3-step checklist).
 */
@Composable
fun TrueCostReadingScreen(
    session: ActiveScanSession,
    onClose: () -> Unit
) {
    val badge = if (session.mode == ScanMode.CLOUD) BadgeKind.CLOUD else BadgeKind.ON_DEVICE_OFFLINE
    val transition = rememberInfiniteTransition(label = "readingSweep")
    val sweepY by transition.animateFloat(
        initialValue = -70f,
        targetValue = 70f,
        animationSpec = infiniteRepeatable(tween(2000), RepeatMode.Reverse),
        label = "line"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            RoundBackButton(onClick = onClose, isClose = true)
            SourceBadge(badge)
        }

        // Viewfinder with paper preview and animated scanline
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(28.dp))
                .background(Color(0xFF191917)),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                color = MeyaColors.Paper,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .width(250.dp)
                    .rotate(-2.5f)
            ) {
                Text(
                    text = session.rawText.take(260),
                    color = MeyaColors.PaperInk,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(16.dp)
                )
            }
            Box(
                modifier = Modifier
                    .offset { IntOffset(0, sweepY.roundToInt()) }
                    .width(260.dp)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(MeyaColors.Lime)
            )
        }

        // 3-step checklist
        MeyaCard(radius = 24.dp, padding = 18.dp) {
            ReadingStepRow(
                label = "Text captured on your phone",
                state = if (session.readingStep >= 1) 2 else 1
            )
            Spacer(Modifier.height(12.dp))
            ReadingStepRow(
                label = "Reading the fine print…",
                state = when {
                    session.readingStep > 2 -> 2
                    session.readingStep == 2 -> 1
                    else -> 0
                }
            )
            Spacer(Modifier.height(12.dp))
            ReadingStepRow(
                label = "Calculating the real cost",
                state = if (session.readingStep >= 3) 1 else 0
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Lock, contentDescription = null, tint = MeyaColors.Grey, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (session.mode == ScanMode.CLOUD) "Running in cloud with your approval" else "Nothing leaves this phone",
                color = MeyaColors.Grey,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun ReadingStepRow(label: String, state: Int) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        when (state) {
            2 -> Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(MeyaColors.Lime),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = MeyaColors.Black, modifier = Modifier.size(15.dp))
            }
            1 -> CircularProgressIndicator(
                color = MeyaColors.Lime,
                strokeWidth = 2.dp,
                modifier = Modifier.size(24.dp)
            )
            else -> Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .border(2.dp, Color(0xFF3A3B3C), CircleShape)
            )
        }
        Text(
            text = label,
            color = if (state == 0) MeyaColors.Grey else MeyaColors.White,
            fontSize = 14.sp
        )
    }
}

/**
 * Screen 10 · TrueCost No on-device AI fallback screen.
 */
@Composable
fun TrueCostFallbackScreen(
    errorDetail: String?,
    onContinueSmart: () -> Unit,
    onStayPrivate: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "TrueCost",
                color = MeyaColors.White,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 24.sp
            )
            SourceBadge(BadgeKind.UNAVAILABLE)
        }

        MeyaCard(radius = 26.dp, padding = 20.dp) {
            IconCircleBadge(
                icon = Icons.Rounded.Smartphone,
                fill = MeyaColors.Amber.copy(alpha = 0.14f),
                tint = MeyaColors.Amber
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = "This device can't run the AI privately",
                color = MeyaColors.White,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 21.sp
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = errorDetail ?: "Your phone doesn't have an on-device Gemini Nano model via AICore. You can still get the real cost using cloud AI.",
                color = MeyaColors.Grey,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
        }

        Surface(
            color = Color(0xFF1C1D1E),
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.5.dp, MeyaColors.Lime),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .clickable(onClick = onContinueSmart)
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                IconCircleBadge(icon = Icons.Rounded.Cloud)
                Column(modifier = Modifier.weight(1f)) {
                    Text("Smart scan", color = MeyaColors.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text("Cloud AI · you review and remove personal info before sending", color = MeyaColors.Grey, fontSize = 12.sp)
                }
                StatusPill("Recommended", isPositive = true)
            }
        }

        Surface(
            color = Color(0xFF1C1D1E),
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, Color(0xFF2B2C2D)),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .clickable(onClick = onStayPrivate)
        ) {
            Row(
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                IconCircleBadge(icon = Icons.Rounded.Lock)
                Column(modifier = Modifier.weight(1f)) {
                    Text("Private scan only", color = MeyaColors.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text("Needs an AICore / Gemini Nano supported Android phone", color = MeyaColors.Grey, fontSize = 12.sp)
                }
            }
        }

        Spacer(Modifier.weight(1f, fill = false))
        PrimaryLimeButton(text = "Continue with Smart scan", onClick = onContinueSmart)
        MetaFootnote("You'll see exactly what is sent before anything leaves")
    }
}
