package com.tilawa.android.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.tilawa.android.data.SurahSummary
import com.tilawa.android.engine.MemorizationPassage
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PassagePickerSheet(
    surah: SurahSummary,
    initialPassage: MemorizationPassage,
    onConfirm: (MemorizationPassage) -> Unit,
    onDismiss: () -> Unit
) {
    val maxAyah = surah.ayahCount.coerceAtLeast(1)
    var fromAyah by remember(surah.number) {
        mutableIntStateOf(
            if (initialPassage.surah == surah.number) initialPassage.fromAyah.coerceIn(1, maxAyah) else 1
        )
    }
    var toAyah by remember(surah.number) {
        mutableIntStateOf(
            if (initialPassage.surah == surah.number) initialPassage.toAyah.coerceIn(fromAyah, maxAyah)
            else minOf(10, maxAyah)
        )
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Text(
                text = "تحديد مقطع التسميع — ${surah.nameArabic}",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "في وضع التسميع، يلتزم المحرك بالمقطع المحدد ويُنبّهك فورًا عند أي خطأ أو نسيان أو تجاوز.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "من الآية: ${toArabicDigits(fromAyah)}",
                style = MaterialTheme.typography.titleMedium
            )
            Slider(
                value = fromAyah.toFloat(),
                onValueChange = {
                    fromAyah = it.roundToInt().coerceIn(1, maxAyah)
                    if (toAyah < fromAyah) toAyah = fromAyah
                },
                valueRange = 1f..maxAyah.toFloat().coerceAtLeast(1f)
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "إلى الآية: ${toArabicDigits(toAyah)}",
                style = MaterialTheme.typography.titleMedium
            )
            Slider(
                value = toAyah.toFloat(),
                onValueChange = {
                    toAyah = it.roundToInt().coerceIn(fromAyah, maxAyah)
                },
                valueRange = fromAyah.toFloat()..maxAyah.toFloat().coerceAtLeast(fromAyah.toFloat())
            )

            Spacer(modifier = Modifier.height(20.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("إلغاء")
                }
                Button(
                    onClick = { onConfirm(MemorizationPassage(surah.number, fromAyah, toAyah)) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("اعتماد المقطع")
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}
