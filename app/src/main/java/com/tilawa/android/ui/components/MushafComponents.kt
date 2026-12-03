package com.tilawa.android.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tilawa.android.data.DisplayAyah
import com.tilawa.android.data.QuranRepository
import com.tilawa.android.engine.CheckerEvent
import com.tilawa.android.engine.CheckerState
import com.tilawa.android.engine.ErrorClass
import com.tilawa.android.engine.TrackerState
import com.tilawa.android.engine.WordRef
import com.tilawa.android.ui.theme.MistakeAdded
import com.tilawa.android.ui.theme.MistakeAddedBg
import com.tilawa.android.ui.theme.MistakeOmitted
import com.tilawa.android.ui.theme.MistakeOmittedBg
import com.tilawa.android.ui.theme.MistakeSkipped
import com.tilawa.android.ui.theme.MistakeSkippedBg
import com.tilawa.android.ui.theme.MistakeWrong
import com.tilawa.android.ui.theme.MistakeWrongBg
import com.tilawa.android.ui.theme.ResolvedGreen
import com.tilawa.android.ui.theme.ResolvedGreenBg

@Composable
fun mistakeColors(errorClass: ErrorClass, state: CheckerState): Pair<Color, Color> {
    if (state == CheckerState.RESOLVED) return ResolvedGreen to ResolvedGreenBg
    return when (errorClass) {
        ErrorClass.WRONG_WORD -> MistakeWrong to MistakeWrongBg
        ErrorClass.OMITTED_WORD -> MistakeOmitted to MistakeOmittedBg
        ErrorClass.ADDED_WORD -> MistakeAdded to MistakeAddedBg
        ErrorClass.SKIPPED_PASSAGE -> MistakeSkipped to MistakeSkippedBg
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AyahMushafCard(
    ayah: DisplayAyah,
    fontSizeSp: Float,
    currentWord: WordRef?,
    expectedWord: WordRef?,
    recitedWordKeys: Set<String>,
    wordMistakes: Map<String, CheckerEvent>,
    hideAyahsForHifz: Boolean,
    modifier: Modifier = Modifier
) {
    val isCurrentAyah = currentWord?.surah == ayah.surah && currentWord.ayah == ayah.ayah
    val borderColor by animateColorAsState(
        targetValue = if (isCurrentAyah) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
        animationSpec = tween(250),
        label = "ayahBorder"
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (isCurrentAyah) 1.5.dp else 1.dp, borderColor),
        tonalElevation = if (isCurrentAyah) 2.dp else 0.dp
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ayah.words.forEachIndexed { displayIdx, wordText ->
                    val refWordNumber = displayIdx + 1
                    val key = "${ayah.surah}:${ayah.ayah}:$refWordNumber"
                    val isActive = currentWord?.let {
                        it.surah == ayah.surah && it.ayah == ayah.ayah &&
                            QuranRepository.displayIndex(it.surah, it.ayah, it.word) == displayIdx
                    } == true
                    val isExpected = expectedWord?.let {
                        it.surah == ayah.surah && it.ayah == ayah.ayah &&
                            QuranRepository.displayIndex(it.surah, it.ayah, it.word) == displayIdx
                    } == true
                    val isRecited = recitedWordKeys.contains(key)
                    val mistake = wordMistakes[key]

                    val shouldMask = hideAyahsForHifz && !isRecited && !isActive && mistake == null

                    val (fgColor, bgColor) = when {
                        mistake != null -> mistakeColors(mistake.errorClass, mistake.state)
                        isActive -> MaterialTheme.colorScheme.onPrimaryContainer to MaterialTheme.colorScheme.primaryContainer
                        isExpected -> MaterialTheme.colorScheme.onSecondaryContainer to MaterialTheme.colorScheme.secondaryContainer
                        else -> MaterialTheme.colorScheme.onSurface to Color.Transparent
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(bgColor)
                            .then(
                                if (mistake != null) {
                                    Modifier.border(1.dp, fgColor.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                } else Modifier
                            )
                            .padding(horizontal = 5.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (shouldMask) "••••" else wordText,
                            fontSize = fontSizeSp.sp,
                            lineHeight = (fontSizeSp * 1.75f).sp,
                            color = if (shouldMask) MaterialTheme.colorScheme.outline else fgColor,
                            fontWeight = if (isActive || mistake != null) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }

                // End-of-Ayah ornamental badge
                Box(
                    modifier = Modifier
                        .padding(start = 4.dp, top = 6.dp)
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.7f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = toArabicDigits(ayah.ayah),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
fun LiveMistakeAlertBanner(
    mistake: CheckerEvent,
    modifier: Modifier = Modifier
) {
    val (fg, bg) = mistakeColors(mistake.errorClass, mistake.state)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = bg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (mistake.state == CheckerState.RESOLVED) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${mistake.errorClass.arabicLabel} • ${mistake.state.arabicLabel}",
                    style = MaterialTheme.typography.labelLarge,
                    color = fg
                )
                Text(
                    text = "الآية ${toArabicDigits(mistake.location.ayah)} — الكلمة ${toArabicDigits(mistake.location.word)} (${mistake.errorClass.description})",
                    style = MaterialTheme.typography.bodyMedium,
                    color = fg.copy(alpha = 0.85f)
                )
            }
        }
    }
}

@Composable
fun VoiceReciteButton(
    isListening: Boolean,
    isBusy: Boolean,
    voiceLevelDb: Float,
    trackerState: TrackerState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val normalizedLevel = ((voiceLevelDb + 60f) / 45f).coerceIn(0f, 1f)
    val pulseScale by animateFloatAsState(
        targetValue = if (isListening) 1f + (normalizedLevel * 0.28f) else 1f,
        animationSpec = tween(120),
        label = "micPulse"
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (isListening) {
                Box(
                    modifier = Modifier
                        .size(76.dp)
                        .scale(pulseScale)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))
                )
            }
            Surface(
                onClick = onClick,
                enabled = !isBusy,
                shape = CircleShape,
                color = if (isListening) MistakeWrong else MaterialTheme.colorScheme.primary,
                shadowElevation = 6.dp,
                modifier = Modifier.size(64.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                        contentDescription = if (isListening) "إيقاف التلاوة" else "بدء التلاوة",
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (isListening) trackerState.arabicLabel else "اضغط للتلاوة",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

fun toArabicDigits(number: Int): String {
    val arabicChars = charArrayOf('٠', '١', '٢', '٣', '٤', '٥', '٦', '٧', '٨', '٩')
    return number.toString().map { ch ->
        if (ch in '0'..'9') arabicChars[ch - '0'] else ch
    }.joinToString("")
}

fun formatDurationAr(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60
    val sec = totalSec % 60
    return String.format("%02d:%02d", min, sec)
}
