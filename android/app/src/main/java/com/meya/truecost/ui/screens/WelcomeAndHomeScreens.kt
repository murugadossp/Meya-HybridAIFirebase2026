package com.meya.truecost.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import com.meya.truecost.data.LiveVoiceState
import com.meya.truecost.data.LiveVoiceStatus
import com.meya.truecost.data.PendingLiveExpense
import com.meya.truecost.data.PendingLiveOffer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meya.truecost.domain.AskMeyaAnswer
import com.meya.truecost.domain.Expense
import com.meya.truecost.domain.ExpenseAnalytics
import com.meya.truecost.domain.Finance
import com.meya.truecost.ui.components.GhostOutlineButton
import com.meya.truecost.ui.components.ListenPillButton
import com.meya.truecost.ui.components.MeyaCard
import com.meya.truecost.ui.components.MeyaWordmark
import com.meya.truecost.ui.components.PrimaryLimeButton
import com.meya.truecost.ui.components.StatGradientCard
import com.meya.truecost.ui.components.StatusPill
import com.meya.truecost.ui.theme.InterFamily
import com.meya.truecost.ui.theme.MeyaColors
import com.meya.truecost.ui.theme.SpaceGroteskFamily
import kotlin.math.abs

/**
 * Screen 01 · Welcome (shown on first launch, no bottom nav).
 */
@Composable
fun WelcomeScreen(
    onGetStarted: () -> Unit,
    onSkip: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF2F8A4E), Color(0xFF1F5A33), MeyaColors.Bg),
                        center = Offset(size.width * 0.5f, size.height * 0.32f),
                        radius = size.maxDimension * 0.72f
                    )
                )
            }
            .padding(horizontal = 24.dp, vertical = 48.dp)
    ) {
        MeyaWordmark(
            fontSizeSp = 34,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 48.dp)
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Your money.\nMade clearer.",
                color = MeyaColors.Ink,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 36.sp,
                lineHeight = 40.sp
            )
            Text(
                text = "Check the real cost of an offer before you pay, and keep track of what you've signed up for. Meya reads on your phone where it can.",
                color = Color(0xFFD7E8D9),
                fontFamily = InterFamily,
                fontSize = 15.sp,
                lineHeight = 22.sp
            )
            Spacer(Modifier.height(8.dp))
            PrimaryLimeButton(text = "Get started", onClick = onGetStarted)
            GhostOutlineButton(text = "Skip", onClick = onSkip, outlined = false)
        }
    }
}

/**
 * Screen 02 · Meya Home (companion shell with 4-week sparkline, 2x2 action tiles, and Ask Meya bar).
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    expenses: List<Expense>,
    askAnswer: AskMeyaAnswer?,
    isSpeaking: Boolean,
    speechSourceLabel: String?,
    liveVoiceState: LiveVoiceState,
    allowCloudAi: Boolean,
    allowLiveTalk: Boolean,
    onOpenTrueCost: () -> Unit,
    onOpenAddExpense: () -> Unit,
    onOpenSubscriptions: () -> Unit,
    onOpenInsights: () -> Unit,
    onAskMeya: (String) -> Unit,
    onToggleSpeakAskMeya: () -> Unit,
    onDismissAskMeya: () -> Unit,
    onStartLiveVoice: () -> Unit,
    onEnableCloudVoiceAndStartLive: () -> Unit,
    onStopLiveVoice: () -> Unit,
    onDismissLiveVoiceError: () -> Unit,
    onConfirmSaveLiveOffer: (String) -> Unit,
    onConfirmSaveLiveExpense: (String) -> Unit,
    onOpenLiveOfferReveal: () -> Unit,
    onMicPermissionDenied: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val latestLiveStatus by androidx.compose.runtime.rememberUpdatedState(liveVoiceState.status)
    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onStartLiveVoice() else onMicPermissionDenied()
    }
    val consentMicPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        // Ignore stale permission callback if the user canceled/backgrounded Live Talk while the dialog was open.
        if (latestLiveStatus != LiveVoiceStatus.CONSENT_REQUIRED) return@rememberLauncherForActivityResult
        if (granted) {
            onEnableCloudVoiceAndStartLive()
        } else {
            onDismissLiveVoiceError()
            onMicPermissionDenied()
        }
    }
    val launchLiveTalk = {
        if (!allowCloudAi || !allowLiveTalk) {
            // Show the in-app Live Talk consent disclosure first before asking Android for mic permission.
            onStartLiveVoice()
        } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            onStartLiveVoice()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    val approveAndLaunchLiveTalk = {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            onEnableCloudVoiceAndStartLive()
        } else {
            consentMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    val insights = remember(expenses) { ExpenseAnalytics.buildInsights(expenses) }
    var query by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Good morning.",
                color = MeyaColors.Ink,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 30.sp
            )
            Text(
                text = "Let's make sense of your money.",
                color = MeyaColors.Muted,
                fontFamily = InterFamily,
                fontSize = 14.sp
            )
        }

        // 4-week spending stat card with sparkline
        StatGradientCard(modifier = Modifier.clickable(onClick = onOpenInsights)) {
            Text(
                text = "LAST FOUR WEEKS",
                color = Color(0xFFB7CEB8),
                fontFamily = InterFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                letterSpacing = 1.2.sp
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = Finance.formatINR(insights.totalLast4WeeksPaise, alwaysShowPaise = false),
                color = MeyaColors.Ink,
                fontFamily = SpaceGroteskFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 38.sp
            )
            Text(
                text = "${insights.entryCount} expenses recorded",
                color = MeyaColors.Muted,
                fontFamily = InterFamily,
                fontSize = 13.sp
            )
            Spacer(Modifier.height(10.dp))
            MiniSparkline(
                values = insights.weekly.map { it.totalPaise.toFloat() },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            )
            Spacer(Modifier.height(6.dp))
            val delta = insights.deltaPercentVsPrior4Weeks
            val deltaLabel = when {
                delta == null -> "Tracked locally in integer paise"
                delta < 0 -> "↘ ${abs(delta)}% lower than the previous 4 weeks"
                delta > 0 -> "↗ $delta% higher than the previous 4 weeks"
                else -> "Unchanged vs previous 4 weeks"
            }
            Text(
                text = deltaLabel,
                color = Color(0xFF97B49A),
                fontFamily = InterFamily,
                fontSize = 12.sp
            )
        }

        // 2x2 Action tiles
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ActionTile(
                    title = "TrueCost",
                    subtitle = "Check before paying",
                    icon = Icons.Rounded.DocumentScanner,
                    isPrimary = true,
                    onClick = onOpenTrueCost,
                    modifier = Modifier.weight(1f)
                )
                ActionTile(
                    title = "Add expense",
                    subtitle = "Type naturally",
                    icon = Icons.Rounded.AddCircleOutline,
                    isPrimary = false,
                    onClick = onOpenAddExpense,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ActionTile(
                    title = "Subscriptions",
                    subtitle = "Recurring payments",
                    icon = Icons.Rounded.Autorenew,
                    isPrimary = false,
                    onClick = onOpenSubscriptions,
                    modifier = Modifier.weight(1f)
                )
                ActionTile(
                    title = "Insights",
                    subtitle = "Spot a pattern",
                    icon = Icons.Rounded.BarChart,
                    isPrimary = false,
                    onClick = onOpenInsights,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Ask Meya card
        MeyaCard(
            fill = Color(0xFF141F16),
            border = BorderStroke(1.dp, Color(0xFF38513B)),
            radius = 20.dp,
            padding = 16.dp
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "✦ Ask Meya",
                    color = MeyaColors.Ink,
                    fontFamily = InterFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                Surface(
                    color = Color(0xFF1F3822),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, MeyaColors.Lime.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { launchLiveTalk() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = "Talk to Meya Live",
                            tint = MeyaColors.Lime,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Talk live",
                            color = MeyaColors.Lime,
                            fontFamily = InterFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = {
                    Text(
                        text = "How much did I spend on groceries?",
                        color = Color(0xFFA9BAA9),
                        fontSize = 13.sp
                    )
                },
                singleLine = true,
                shape = CircleShape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Color(0xFF253228),
                    unfocusedContainerColor = Color(0xFF253228),
                    focusedBorderColor = MeyaColors.Lime,
                    unfocusedBorderColor = Color.Transparent,
                    focusedTextColor = MeyaColors.Ink,
                    unfocusedTextColor = MeyaColors.Ink
                ),
                trailingIcon = {
                    IconButton(
                        onClick = {
                            if (query.isBlank()) launchLiveTalk() else onAskMeya(query)
                        }
                    ) {
                        Icon(
                            imageVector = if (query.isBlank()) Icons.Rounded.Mic else Icons.AutoMirrored.Rounded.Send,
                            contentDescription = if (query.isBlank()) "Talk to Meya Live" else "Ask Meya",
                            tint = MeyaColors.Lime
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(Modifier.height(12.dp))
    }

    if (askAnswer != null) {
        ModalBottomSheet(
            onDismissRequest = onDismissAskMeya,
            containerColor = MeyaColors.Char
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "✦ Ask Meya",
                        color = MeyaColors.Lime,
                        fontFamily = InterFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                    ListenPillButton(
                        isSpeaking = isSpeaking,
                        sourceLabel = speechSourceLabel,
                        label = "Read aloud",
                        onClick = onToggleSpeakAskMeya
                    )
                }
                Text(
                    text = "“${askAnswer.query}”",
                    color = MeyaColors.White,
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 20.sp
                )
                StatGradientCard {
                    Text(
                        text = askAnswer.headline,
                        color = Color(0xFFB7CEB8),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = Finance.formatINR(askAnswer.totalPaise, alwaysShowPaise = false),
                        color = MeyaColors.Ink,
                        fontFamily = SpaceGroteskFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 34.sp
                    )
                    val shareText = askAnswer.sharePercent?.let { " · $it% of spending" }.orEmpty()
                    Text(
                        text = "${askAnswer.matchingCount} confirmed entries$shareText",
                        color = MeyaColors.Muted,
                        fontSize = 13.sp
                    )
                }
                Text(
                    text = askAnswer.explanation,
                    color = MeyaColors.Grey,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
                PrimaryLimeButton(text = "Done", onClick = onDismissAskMeya)
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (liveVoiceState.status != LiveVoiceStatus.IDLE) {
        ModalBottomSheet(
            onDismissRequest = {
                if (liveVoiceState.status == LiveVoiceStatus.ERROR ||
                    liveVoiceState.status == LiveVoiceStatus.CONSENT_REQUIRED
                ) onDismissLiveVoiceError()
                else onStopLiveVoice()
            },
            containerColor = MeyaColors.Char
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "✦ Talk to Meya · Live",
                        color = MeyaColors.Lime,
                        fontFamily = InterFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                    Surface(
                        color = Color(0xFF1F3822),
                        shape = CircleShape
                    ) {
                        Text(
                            text = "☁ ${liveVoiceState.voiceName} · ${liveVoiceState.languageLabel}",
                            color = MeyaColors.Lime,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .clip(CircleShape)
                        .background(
                            if (liveVoiceState.status == LiveVoiceStatus.ERROR) MeyaColors.Amber.copy(alpha = 0.18f)
                            else MeyaColors.Lime.copy(alpha = 0.18f)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = "Live voice waveform",
                        tint = if (liveVoiceState.status == LiveVoiceStatus.ERROR) MeyaColors.Amber else MeyaColors.Lime,
                        modifier = Modifier.size(40.dp)
                    )
                }

                Text(
                    text = when (liveVoiceState.status) {
                        LiveVoiceStatus.CONSENT_REQUIRED ->
                            if (!allowCloudAi) "Enable Cloud AI & Live Talk" else "Allow Live Talk"
                        LiveVoiceStatus.CONNECTING -> "Connecting to Gemini Live…"
                        LiveVoiceStatus.ACTIVE -> "Listening — speak naturally"
                        LiveVoiceStatus.ERROR -> "Couldn't start Live Talk"
                        LiveVoiceStatus.IDLE -> ""
                    },
                    color = MeyaColors.White,
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 20.sp
                )

                if (liveVoiceState.status == LiveVoiceStatus.ACTIVE) {
                    val mins = liveVoiceState.remainingSeconds / 60
                    val secs = liveVoiceState.remainingSeconds % 60
                    val isLowTime = liveVoiceState.remainingSeconds <= 30
                    Surface(
                        color = if (isLowTime) MeyaColors.Amber.copy(alpha = 0.16f) else Color(0xFF1F3822),
                        shape = CircleShape,
                        border = BorderStroke(
                            1.dp,
                            if (isLowTime) MeyaColors.Amber.copy(alpha = 0.6f) else MeyaColors.Lime.copy(alpha = 0.4f)
                        )
                    ) {
                        Text(
                            text = "⏱ %d:%02d left".format(mins, secs),
                            color = if (isLowTime) MeyaColors.Amber else MeyaColors.Lime,
                            fontFamily = SpaceGroteskFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }

                liveVoiceState.errorMessage?.let { err ->
                    Text(
                        text = err,
                        color = if (liveVoiceState.status == LiveVoiceStatus.ERROR) MeyaColors.Amber else MeyaColors.Grey,
                        fontSize = 13.sp,
                        lineHeight = 19.sp
                    )
                }

                liveVoiceState.lastToolUsed?.let { toolName ->
                    Surface(
                        color = Color(0xFF1B271D),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, Color(0xFF3B4D3E))
                    ) {
                        Text(
                            text = "⚡ Kotlin tool: $toolName",
                            color = MeyaColors.Lime,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }

                liveVoiceState.pendingLiveOffer?.let { pending ->
                    LivePendingOfferCard(
                        pending = pending,
                        onConfirmSave = { onConfirmSaveLiveOffer(pending.id) },
                        onOpenFullReveal = onOpenLiveOfferReveal
                    )
                }

                liveVoiceState.pendingLiveExpense?.let { pendingExpense ->
                    LivePendingExpenseCard(
                        pending = pendingExpense,
                        onConfirmLog = { onConfirmSaveLiveExpense(pendingExpense.id) }
                    )
                }

                if (liveVoiceState.userTranscript.isNotBlank()) {
                    MeyaCard(radius = 16.dp, padding = 12.dp) {
                        Text("YOU", color = MeyaColors.Muted, fontSize = 10.sp, letterSpacing = 1.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(liveVoiceState.userTranscript, color = MeyaColors.White, fontSize = 14.sp)
                    }
                }

                if (liveVoiceState.meyaTranscript.isNotBlank()) {
                    MeyaCard(radius = 16.dp, padding = 12.dp) {
                        Text("MEYA", color = MeyaColors.Lime, fontSize = 10.sp, letterSpacing = 1.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(liveVoiceState.meyaTranscript, color = MeyaColors.White, fontSize = 14.sp)
                    }
                }

                Text(
                    text = "All rupee math runs locally in Kotlin via Function Calling. Private scans & private subscriptions are excluded. Auto-stops after 3 min.",
                    color = MeyaColors.Grey,
                    fontSize = 11.sp
                )

                if (liveVoiceState.status == LiveVoiceStatus.CONSENT_REQUIRED ||
                    (liveVoiceState.status == LiveVoiceStatus.ERROR && (!allowCloudAi || !allowLiveTalk))
                ) {
                    PrimaryLimeButton(
                        text = if (!allowCloudAi) "Enable Cloud AI & Live Talk" else "Allow Live Mic & Financial Tools",
                        onClick = approveAndLaunchLiveTalk
                    )
                    GhostOutlineButton(
                        text = "Not now",
                        onClick = onDismissLiveVoiceError
                    )
                } else {
                    PrimaryLimeButton(
                        text = if (liveVoiceState.status == LiveVoiceStatus.ERROR) "Close" else "End live talk",
                        onClick = {
                            if (liveVoiceState.status == LiveVoiceStatus.ERROR) onDismissLiveVoiceError()
                            else onStopLiveVoice()
                        }
                    )
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LivePendingOfferCard(
    pending: PendingLiveOffer,
    onConfirmSave: () -> Unit,
    onOpenFullReveal: () -> Unit
) {
    val breakdown = remember(pending.terms, pending.cost) {
        Finance.breakdownText(pending.terms, pending.cost)
    }
    MeyaCard(
        fill = Color(0xFF141F16),
        border = BorderStroke(1.dp, MeyaColors.Lime.copy(alpha = 0.45f)),
        radius = 18.dp,
        padding = 14.dp
    ) {
        Text(
            text = "LIVE OFFER CHECK",
            color = MeyaColors.Lime,
            fontFamily = InterFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            letterSpacing = 1.1.sp
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = pending.offerName,
            color = MeyaColors.White,
            fontFamily = SpaceGroteskFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 17.sp
        )
        Spacer(Modifier.height(4.dp))
        val costText = pending.cost.total?.let { Finance.formatINR(it) } ?: "Needs your input"
        Text(
            text = costText,
            color = if (pending.cost.total != null) MeyaColors.Ink else MeyaColors.Amber,
            fontFamily = SpaceGroteskFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 26.sp
        )
        if (breakdown.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = breakdown,
                color = MeyaColors.Muted,
                fontFamily = InterFamily,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )
        } else if (pending.cost.missing.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Missing: ${pending.cost.missing.joinToString(", ")}",
                color = MeyaColors.Amber,
                fontFamily = InterFamily,
                fontSize = 12.sp
            )
        }

        Spacer(Modifier.height(10.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val taxPct = pending.terms.taxExcludedPercent
            when {
                pending.cost.taxUnknown || taxPct == null -> StatusPill(text = "Tax not stated", isPositive = false)
                taxPct > 0.0 -> StatusPill(
                    text = "+${Finance.plain(taxPct)}% GST",
                    isPositive = false
                )
                else -> StatusPill(text = "Tax included", isPositive = true)
            }
            val fee = pending.terms.cancellationFee
            if (fee != null && fee > 0.0) {
                StatusPill(text = "Cancel fee ₹${Finance.plain(fee)}", isPositive = false)
            } else if (fee == 0.0) {
                StatusPill(text = "No cancel fee", isPositive = true)
            }
            if (pending.terms.autoRenews == true) {
                StatusPill(text = "Auto-renews", isPositive = false)
            }
        }

        Spacer(Modifier.height(12.dp))
        if (pending.saved) {
            Surface(
                color = MeyaColors.Lime.copy(alpha = 0.16f),
                shape = CircleShape,
                border = BorderStroke(1.dp, MeyaColors.Lime.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Saved to Subscriptions ✓",
                    color = MeyaColors.Lime,
                    fontFamily = InterFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        } else if (pending.cost.total != null) {
            PrimaryLimeButton(
                text = "Confirm & Save to Subscriptions",
                onClick = onConfirmSave
            )
        }

        Spacer(Modifier.height(8.dp))
        GhostOutlineButton(
            text = "Open full Reveal",
            onClick = onOpenFullReveal
        )
    }
}

@Composable
private fun LivePendingExpenseCard(
    pending: PendingLiveExpense,
    onConfirmLog: () -> Unit
) {
    MeyaCard(
        fill = Color(0xFF141F16),
        border = BorderStroke(1.dp, MeyaColors.Lime.copy(alpha = 0.45f)),
        radius = 18.dp,
        padding = 14.dp
    ) {
        Text(
            text = "LIVE EXPENSE DRAFT",
            color = MeyaColors.Lime,
            fontFamily = InterFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            letterSpacing = 1.1.sp
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = Finance.formatINR(pending.amountPaise, alwaysShowPaise = false),
            color = MeyaColors.Ink,
            fontFamily = SpaceGroteskFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 26.sp
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "${pending.category.label} · ${pending.note}",
            color = MeyaColors.Muted,
            fontFamily = InterFamily,
            fontSize = 13.sp
        )
        Spacer(Modifier.height(12.dp))
        if (pending.saved) {
            Surface(
                color = MeyaColors.Lime.copy(alpha = 0.16f),
                shape = CircleShape,
                border = BorderStroke(1.dp, MeyaColors.Lime.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Logged to Activity ✓",
                    color = MeyaColors.Lime,
                    fontFamily = InterFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        } else {
            PrimaryLimeButton(
                text = "Confirm & Log Expense",
                onClick = onConfirmLog
            )
        }
    }
}

@Composable
private fun ActionTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    isPrimary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (isPrimary) MeyaColors.Lime else MeyaColors.Panel2,
        shape = RoundedCornerShape(18.dp),
        border = if (isPrimary) null else BorderStroke(1.dp, Color(0xFF344439)),
        modifier = modifier
            .height(112.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isPrimary) Color(0xFF123315) else MeyaColors.Lime,
                modifier = Modifier.size(24.dp)
            )
            Column {
                Text(
                    text = title,
                    color = if (isPrimary) Color(0xFF0A180B) else MeyaColors.Ink,
                    fontFamily = InterFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Text(
                    text = subtitle,
                    color = if (isPrimary) Color(0xFF2C4B2D) else MeyaColors.Muted,
                    fontFamily = InterFamily,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
private fun MiniSparkline(values: List<Float>, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        if (values.size < 2) return@Canvas
        val minVal = values.minOrNull() ?: 0f
        val maxVal = (values.maxOrNull() ?: 1f).coerceAtLeast(minVal + 1f)
        val stepX = size.width / (values.size - 1)
        val pts = values.mapIndexed { idx, v ->
            val ratio = (v - minVal) / (maxVal - minVal)
            val y = size.height * (0.85f - ratio * 0.7f)
            Offset(idx * stepX, y)
        }
        val linePath = Path().apply {
            moveTo(pts.first().x, pts.first().y)
            pts.drop(1).forEach { lineTo(it.x, it.y) }
        }
        val fillPath = Path().apply {
            addPath(linePath)
            lineTo(pts.last().x, size.height)
            lineTo(pts.first().x, size.height)
            close()
        }
        drawPath(fillPath, color = MeyaColors.Lime.copy(alpha = 0.14f))
        drawPath(
            linePath,
            color = MeyaColors.Lime,
            style = Stroke(width = 7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}
