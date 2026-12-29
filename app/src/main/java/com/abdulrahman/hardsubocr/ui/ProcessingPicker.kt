package com.abdulrahman.hardsubocr.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.abdulrahman.hardsubocr.core.Processing
import com.abdulrahman.hardsubocr.core.RustLetters
import com.abdulrahman.hardsubocr.ui.theme.Label

/**
 * 3.0.60: where a film's frames are processed: one choice of four, the very same in the guided setup and in the video settings
 * ([Processing]). Once the speed was tried on this phone, each says how fast it is here.
 */
@Composable
internal fun ProcessingPicker(vm: MainViewModel, value: Processing, onChange: (Processing) -> Unit) {
    val tried = vm.speeds
    val best = tried?.filter { it.fps > 0 }?.maxByOrNull { it.fps }?.way
    SettingsCard("معالجة الإطارات") {
        ChoiceList(
            Processing.entries.map { p ->
                val r = tried?.firstOrNull { it.way == p }
                val note = when {
                    r == null -> if (p == Processing.RUST && !RustLetters.usable) "غير متاحة على هذا الجوال" else p.note
                    r.fps <= 0 -> r.why ?: "غير متاحة على هذا الجوال"
                    else -> "${Words.num(Math.round(r.fps).toInt())} إطار في الثانية على جوالك" + if (p == best) "، وهي الأسرع" else ""
                }
                ChoiceItem(p, p.title, note)
            },
            value
        ) { onChange(it) }
        Hint("النتيجة نفسها في كل الطرق، والفرق في السرعة فقط. والطريقة التي تختارها هي التي تعمل، ويذكرها سجل الاستخراج مع سرعتها.", Modifier.padding(top = 8.dp, start = 4.dp))
        Spacer(Modifier.height(8.dp))
        LiquidButton(onClick = { vm.trySpeeds() }, enabled = !vm.tryingSpeeds, material = GlassMaterial.Clear, modifier = Modifier.fillMaxWidth()) {
            Label(if (vm.tryingSpeeds) "جارٍ القياس…" else if (tried == null) "قياس السرعة على جوالي" else "إعادة القياس")
        }
    }
}
