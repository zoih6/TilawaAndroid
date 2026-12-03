package com.tilawa.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tilawa.android.engine.CheckerState
import com.tilawa.android.engine.SessionMode
import com.tilawa.android.ui.components.AyahMushafCard
import com.tilawa.android.ui.components.LiveMistakeAlertBanner
import com.tilawa.android.ui.components.PassagePickerSheet
import com.tilawa.android.ui.components.VoiceReciteButton
import com.tilawa.android.ui.components.formatDurationAr
import com.tilawa.android.ui.components.toArabicDigits
import com.tilawa.android.ui.viewmodel.TilawaUiState
import com.tilawa.android.ui.viewmodel.TilawaViewModel

@Composable
fun RecitationScreen(
    uiState: TilawaUiState,
    viewModel: TilawaViewModel,
    onStartRecitationRequested: () -> Unit
) {
    val listState = rememberLazyListState()
    var showPassageSheet by remember { mutableStateOf(false) }

    val currentSurahInfo = remember(uiState.surahs, uiState.currentSurah) {
        uiState.surahs.firstOrNull { it.number == uiState.currentSurah }
    }

    val visibleAyahs = remember(uiState.currentAyahs, uiState.sessionMode, uiState.passage) {
        if (uiState.sessionMode == SessionMode.MEMORIZATION && uiState.passage.surah == uiState.currentSurah) {
            uiState.currentAyahs.filter { it.ayah in uiState.passage.fromAyah..uiState.passage.toAyah }
        } else {
            uiState.currentAyahs
        }
    }

    // Auto-scroll smoothly to the active ayah while reciting
    LaunchedEffect(uiState.currentWord?.ayah) {
        val activeAyah = uiState.currentWord?.ayah ?: return@LaunchedEffect
        val idx = visibleAyahs.indexOfFirst { it.ayah == activeAyah }
        if (idx >= 0) {
            listState.animateScrollToItem(idx)
        }
    }

    if (showPassageSheet && currentSurahInfo != null) {
        PassagePickerSheet(
            surah = currentSurahInfo,
            initialPassage = uiState.passage,
            onConfirm = { passage ->
                viewModel.setMemorizationPassage(passage)
                showPassageSheet = false
            },
            onDismiss = { showPassageSheet = false }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp)
        ) {
            // Top Mushaf Header Bar
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 1.dp
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = currentSurahInfo?.nameArabic ?: "سُورَةُ الْفَاتِحَةِ",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = if (uiState.sessionMode == SessionMode.MEMORIZATION) {
                                    "تسميع من الآية ${toArabicDigits(uiState.passage.fromAyah)} إلى ${toArabicDigits(uiState.passage.toAyah)}"
                                } else {
                                    "تلاوة حرة — يكتشف المحرك موضعك تلقائياً"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = viewModel::toggleHideAyahs) {
                                Icon(
                                    imageVector = if (uiState.hideAyahsForHifz) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = "إخفاء الآيات للتسميع",
                                    tint = if (uiState.hideAyahsForHifz) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (currentSurahInfo != null && !uiState.isListening) {
                                IconButton(onClick = { showPassageSheet = true }) {
                                    Icon(
                                        imageVector = Icons.Rounded.BookmarkBorder,
                                        contentDescription = "تحديد مقطع التسميع",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = uiState.sessionMode == SessionMode.FREE,
                            onClick = { viewModel.setSessionMode(SessionMode.FREE) },
                            enabled = !uiState.isListening,
                            label = { Text("تلاوة حرة") }
                        )
                        FilterChip(
                            selected = uiState.sessionMode == SessionMode.MEMORIZATION,
                            onClick = {
                                viewModel.setSessionMode(SessionMode.MEMORIZATION)
                                showPassageSheet = true
                            },
                            enabled = !uiState.isListening,
                            label = { Text("تسميع مقطع") }
                        )
                        if (uiState.hideAyahsForHifz) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = "إخفاء الحفظ مفعّل",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Download Progress Card (first-time model setup)
            uiState.downloadProgress?.let { progress ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = progress.stageLabelAr,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = "${(progress.fraction * 100).toInt()}%",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { progress.fraction },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Error Banner
            uiState.errorBanner?.let { err ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = viewModel::dismissError) {
                            Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            // Live Mistake Alert
            uiState.latestMistake?.let { mistake ->
                LiveMistakeAlertBanner(
                    mistake = mistake,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }

            // Mushaf Verse List
            if (!uiState.isQuranLoaded) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (uiState.currentSurah != 1 && uiState.currentSurah != 9 &&
                        (uiState.sessionMode == SessionMode.FREE || uiState.passage.fromAyah == 1)
                    ) {
                        item(key = "basmala") {
                            Text(
                                text = "بِسْمِ ٱللَّهِ ٱلرَّحْمَٰنِ ٱلرَّحِيمِ",
                                fontSize = (uiState.settings.mushafFontSizeSp * 0.92f).sp,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp)
                            )
                        }
                    }

                    items(visibleAyahs, key = { "${it.surah}:${it.ayah}" }) { ayah ->
                        AyahMushafCard(
                            ayah = ayah,
                            fontSizeSp = uiState.settings.mushafFontSizeSp,
                            currentWord = uiState.currentWord,
                            expectedWord = uiState.expectedWord,
                            recitedWordKeys = uiState.recitedWordKeys,
                            wordMistakes = uiState.wordMistakes,
                            hideAyahsForHifz = uiState.hideAyahsForHifz
                        )
                    }

                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }
            }

            // Bottom Control Dock
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                shadowElevation = 4.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(horizontalAlignment = Alignment.Start) {
                        Text(
                            text = "مدة التلاوة",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = formatDurationAr(uiState.sessionClockMs),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    VoiceReciteButton(
                        isListening = uiState.isListening,
                        isBusy = uiState.isDownloadingModel,
                        voiceLevelDb = uiState.voiceLevelDb,
                        trackerState = uiState.trackerState,
                        onClick = {
                            if (uiState.isListening) viewModel.stopRecitation()
                            else onStartRecitationRequested()
                        }
                    )

                    val confirmedCount = uiState.wordMistakes.values.count { it.state == CheckerState.CONFIRMED }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "التنبيهات",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = toArabicDigits(confirmedCount),
                            style = MaterialTheme.typography.titleMedium,
                            color = if (confirmedCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}
