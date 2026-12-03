package com.tilawa.android.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tilawa.android.data.ReadingTheme
import com.tilawa.android.engine.PreferredTier
import com.tilawa.android.ui.components.toArabicDigits
import com.tilawa.android.ui.viewmodel.TilawaUiState
import com.tilawa.android.ui.viewmodel.TilawaViewModel
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    uiState: TilawaUiState,
    viewModel: TilawaViewModel
) {
    val settings = uiState.settings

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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "الإعدادات والنماذج المحلية",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )

            // 1. Reading Theme & Typography
            SettingsSectionCard(title = "مظهر المصحف والقراءة") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ReadingTheme.entries.forEach { theme ->
                        FilterChip(
                            selected = settings.readingTheme == theme,
                            onClick = { viewModel.updateTheme(theme) },
                            label = { Text(theme.arabicLabel, style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "حجم خط الآيات: ${toArabicDigits(settings.mushafFontSizeSp.roundToInt())}",
                    style = MaterialTheme.typography.bodyMedium
                )
                Slider(
                    value = settings.mushafFontSizeSp,
                    onValueChange = viewModel::updateFontSize,
                    valueRange = 20f..40f
                )
            }

            // 2. Offline ONNX Acoustic Model Manager
            SettingsSectionCard(title = "محرك الذكاء الاصطناعي (يعمل بدون إنترنت)") {
                Text(
                    text = "الصوت لا يغادر جهازك أبداً. يتم تنزيل نموذج Zipformer2 ONNX وفهرس ref-v3 لمرة واحدة والتحقق من بصمتهما SHA-256.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))

                PreferredTier.entries.forEach { tier ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(tier.arabicLabel, style = MaterialTheme.typography.bodyMedium)
                        FilterChip(
                            selected = settings.preferredTier == tier,
                            onClick = { viewModel.updatePreferredTier(tier) },
                            label = { Text(if (settings.preferredTier == tier) "مفعّل" else "اختيار") }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                val cachedMb = String.format(java.util.Locale.US, "%.1f MB", uiState.cachedSizeBytes / (1024.0 * 1024.0))
                Text(
                    text = "النموذج النشط: ${uiState.activeTierSpec?.id ?: "—"} • التخزين المحلي: $cachedMb",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )

                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = viewModel::prepareModelNow,
                        enabled = !uiState.isDownloadingModel && !uiState.isListening,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (uiState.isEngineReady) "النموذج جاهز" else "تجهيز النموذج الآن")
                    }
                    OutlinedButton(
                        onClick = viewModel::clearModelCache,
                        enabled = !uiState.isDownloadingModel && !uiState.isListening && uiState.cachedSizeBytes > 0L,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("مسح الذاكرة المؤقتة")
                    }
                }
            }

            // 3. Checker & Audio Policy
            SettingsSectionCard(title = "سياسة تدقيق الأخطاء والصوت") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("تأكيد الخطأ عند الكلمة التالية", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "الافتراضي ينتظر 2.5 ثانية لإتاحة التصحيح الذاتي",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.confirmOnNextWord,
                        onCheckedChange = viewModel::updateConfirmOnNextWord
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("تصفية الصمت التلقائية (VAD)", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "يوقف المعالجة أثناء الصمت لتوفير البطارية",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.enableVad,
                        onCheckedChange = viewModel::updateEnableVad
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "عتبة الثقة الدنيا لتأكيد الخطأ: ${(settings.minConfidence * 100).roundToInt()}%",
                    style = MaterialTheme.typography.bodyMedium
                )
                Slider(
                    value = settings.minConfidence,
                    onValueChange = viewModel::updateMinConfidence,
                    valueRange = 0.4f..0.85f
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}
