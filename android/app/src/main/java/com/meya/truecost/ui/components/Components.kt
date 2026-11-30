package com.meya.truecost.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meya.truecost.domain.InferenceSourceKind
import com.meya.truecost.ui.theme.InterFamily
import com.meya.truecost.ui.theme.MeyaColors
import com.meya.truecost.ui.theme.SpaceGroteskFamily

enum class BadgeKind(val label: String, val isLime: Boolean) {
    ON_DEVICE("● On-device", true),
    ON_DEVICE_OFFLINE("● On-device · offline", true),
    LOCAL_DEMO("● Local demo", true),
    CLOUD("☁ Cloud", false),
    UNAVAILABLE("○ On-device unavailable", false);

    companion object {
        fun fromSource(source: InferenceSourceKind): BadgeKind = when (source) {
            InferenceSourceKind.ON_DEVICE -> ON_DEVICE
            InferenceSourceKind.CLOUD -> CLOUD
            InferenceSourceKind.LOCAL_DEMO -> LOCAL_DEMO
        }
    }
}

@Composable
fun MeyaWordmark(fontSizeSp: Int = 26, modifier: Modifier = Modifier) {
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = MeyaColors.Lime, fontSize = (fontSizeSp - 8).sp)) {
                append("✦ ")
            }
            withStyle(
                SpanStyle(
                    color = MeyaColors.Ink,
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = fontSizeSp.sp
                )
            ) {
                append("meya")
            }
        },
        modifier = modifier
    )
}

@Composable
fun MeyaTopBar(
    hasUpcomingReminder: Boolean,
    onBellClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        MeyaWordmark(
            fontSizeSp = 26,
            modifier = Modifier.align(Alignment.Center)
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .size(40.dp)
                .clip(CircleShape)
                .clickable(onClick = onBellClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.NotificationsNone,
                contentDescription = "Reminders",
                tint = MeyaColors.Ink,
                modifier = Modifier.size(24.dp)
            )
            if (hasUpcomingReminder) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 7.dp, end = 8.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(MeyaColors.Amber)
                        .border(1.5.dp, MeyaColors.Black, CircleShape)
                )
            }
        }
    }
}

enum class MeyaTab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Rounded.Home),
    ACTIVITY("Activity", Icons.Rounded.Schedule),
    SUBSCRIPTIONS("Subscriptions", Icons.Rounded.GridView),
    SETTINGS("Settings", Icons.Rounded.Settings)
}

@Composable
fun MeyaBottomBar(
    activeTab: MeyaTab,
    onSelect: (MeyaTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color(0xFF121513),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        border = BorderStroke(1.dp, Color(0xFF27362A)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MeyaTab.entries.forEach { tab ->
                val selected = tab == activeTab
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onSelect(tab) }
                        .padding(vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = tab.label,
                        tint = if (selected) MeyaColors.White else MeyaColors.Grey,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = tab.label,
                        fontFamily = InterFamily,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) MeyaColors.White else MeyaColors.Grey
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (selected) MeyaColors.Lime else Color.Transparent)
                    )
                }
            }
        }
    }
}

@Composable
fun SourceBadge(kind: BadgeKind, modifier: Modifier = Modifier) {
    Surface(
        color = if (kind.isLime) MeyaColors.Lime else MeyaColors.Char2,
        shape = CircleShape,
        modifier = modifier
    ) {
        Text(
            text = kind.label,
            color = if (kind.isLime) MeyaColors.Black else MeyaColors.White,
            fontFamily = InterFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
fun StatusPill(
    text: String,
    isPositive: Boolean = true,
    modifier: Modifier = Modifier
) {
    val fg = if (isPositive) MeyaColors.Lime else MeyaColors.Amber
    Surface(
        color = fg.copy(alpha = 0.14f),
        shape = CircleShape,
        modifier = modifier
    ) {
        Text(
            text = text,
            color = fg,
            fontFamily = InterFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun RoundBackButton(onClick: () -> Unit, isClose: Boolean = false) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(MeyaColors.Char2)
    ) {
        Icon(
            imageVector = if (isClose) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = if (isClose) "Close" else "Back",
            tint = MeyaColors.White,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun PrimaryLimeButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = MeyaColors.Lime,
            contentColor = MeyaColors.Black,
            disabledContainerColor = MeyaColors.Char2,
            disabledContentColor = MeyaColors.Grey
        ),
        contentPadding = PaddingValues(vertical = 15.dp, horizontal = 20.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            fontFamily = InterFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp
        )
    }
}

@Composable
fun GhostOutlineButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    outlined: Boolean = true
) {
    OutlinedButton(
        onClick = onClick,
        shape = CircleShape,
        border = if (outlined) BorderStroke(1.dp, Color(0xFF3A3B3C)) else null,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MeyaColors.White),
        contentPadding = PaddingValues(vertical = 14.dp, horizontal = 18.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            fontFamily = InterFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 15.sp
        )
    }
}

@Composable
fun MeyaCard(
    modifier: Modifier = Modifier,
    radius: Dp = 24.dp,
    fill: Color = MeyaColors.Char,
    border: BorderStroke? = null,
    padding: Dp = 18.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        color = fill,
        shape = RoundedCornerShape(radius),
        border = border,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(padding), content = content)
    }
}

@Composable
fun WarningCard(
    modifier: Modifier = Modifier,
    padding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        color = MeyaColors.Amber.copy(alpha = 0.08f),
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.5.dp, MeyaColors.Amber),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(padding), content = content)
    }
}

@Composable
fun StatGradientCard(
    modifier: Modifier = Modifier,
    gradient: Brush = MeyaColors.StatCardGradient,
    borderColor: Color = MeyaColors.StatBorder,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(gradient)
            .border(1.dp, borderColor, RoundedCornerShape(24.dp))
            .padding(20.dp),
        content = content
    )
}

@Composable
fun SegmentedChoice(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(MeyaColors.Black)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(if (selected) MeyaColors.Char2 else Color.Transparent)
                    .clickable { onSelect(idx) }
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = if (selected) MeyaColors.White else MeyaColors.Grey,
                    fontFamily = InterFamily,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    fontSize = 12.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

data class QuoteHighlight(
    val quote: String,
    val isLime: Boolean = false,
    val emphasized: Boolean = false
)

@Composable
fun OfferPaperCard(
    text: String,
    highlights: List<QuoteHighlight> = emptyList(),
    modifier: Modifier = Modifier
) {
    val trimmed = text.trim()
    val dotIdx = trimmed.indexOf('.')
    val hasHeading = dotIdx in 1..28 && trimmed.substring(0, dotIdx).any { it.isDigit() }
    val heading = if (hasHeading) trimmed.substring(0, dotIdx) else null
    val body = if (hasHeading) trimmed.substring(dotIdx + 1).trim() else trimmed

    val annotated = remember(body, highlights) {
        buildAnnotatedString {
            append(body)
            val lowerBody = body.lowercase()
            highlights.forEach { hl ->
                val q = hl.quote.trim()
                if (q.isEmpty()) return@forEach
                val idx = lowerBody.indexOf(q.lowercase())
                if (idx >= 0) {
                    val bg = when {
                        hl.isLime -> MeyaColors.Lime.copy(alpha = 0.45f)
                        hl.emphasized -> MeyaColors.Amber.copy(alpha = 0.65f)
                        else -> MeyaColors.Amber.copy(alpha = 0.35f)
                    }
                    addStyle(
                        style = SpanStyle(
                            background = bg,
                            fontWeight = if (hl.emphasized) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        start = idx,
                        end = (idx + q.length).coerceAtMost(body.length)
                    )
                }
            }
        }
    }

    Surface(
        color = MeyaColors.Paper,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            if (heading != null) {
                Text(
                    text = heading,
                    color = MeyaColors.PaperInk,
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 21.sp
                )
                Spacer(Modifier.height(6.dp))
            }
            Text(
                text = annotated,
                color = MeyaColors.PaperInk,
                fontFamily = InterFamily,
                fontSize = 13.sp,
                lineHeight = 20.sp
            )
        }
    }
}

@Composable
fun MetaFootnote(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = MeyaColors.Grey,
        fontFamily = InterFamily,
        fontSize = 11.sp,
        textAlign = TextAlign.Center,
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
fun IconCircleBadge(
    icon: ImageVector,
    size: Dp = 44.dp,
    fill: Color = MeyaColors.Char2,
    tint: Color = MeyaColors.White
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(fill),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size * 0.46f)
        )
    }
}

@Composable
fun QuoteBlock(quote: String, modifier: Modifier = Modifier) {
    Surface(
        color = MeyaColors.Black,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        Text(
            text = "“$quote”",
            color = MeyaColors.QuoteText,
            fontFamily = InterFamily,
            fontSize = 13.sp,
            lineHeight = 19.sp,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
        )
    }
}

@Composable
fun ListenPillButton(
    isSpeaking: Boolean,
    sourceLabel: String?,
    label: String = "Listen",
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = if (isSpeaking) MeyaColors.Lime.copy(alpha = 0.18f) else MeyaColors.Char2,
        shape = CircleShape,
        border = BorderStroke(1.dp, if (isSpeaking) MeyaColors.Lime else Color(0xFF3A3B3C)),
        modifier = modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = if (isSpeaking) Icons.Rounded.StopCircle else Icons.AutoMirrored.Rounded.VolumeUp,
                contentDescription = if (isSpeaking) "Stop speaking" else label,
                tint = if (isSpeaking) MeyaColors.Lime else MeyaColors.White,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = if (isSpeaking) (sourceLabel ?: "Speaking… tap to stop") else label,
                color = if (isSpeaking) MeyaColors.Lime else MeyaColors.White,
                fontFamily = InterFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp
            )
        }
    }
}
