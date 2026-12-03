package com.abdulrahman.hardsubocr.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.abdulrahman.hardsubocr.job.Background
import com.abdulrahman.hardsubocr.ui.theme.Amber
import com.abdulrahman.hardsubocr.ui.theme.Good
import com.abdulrahman.hardsubocr.ui.theme.swashTitle

/** What this app can read of its background setup, read again each time the app comes back. */
data class BackgroundStatus(val notifications: Boolean, val battery: Boolean) {
    val ready: Boolean get() = notifications && battery
}

@Composable
fun rememberBackgroundStatus(): BackgroundStatus {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    // a system page (permission, battery) returns to the app: read again
    LifecycleResumeEffect(Unit) {
        tick++
        onPauseOrDispose { }
    }
    return remember(tick) { BackgroundStatus(Background.notificationsAllowed(context), Background.batteryExempt(context)) }
}

/**
 * The two things the app can ask for itself — the job's notification and the battery exemption —
 * each with its state and one button.
 */
@Composable
fun BackgroundChecklist(status: BackgroundStatus) {
    val context = LocalContext.current
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // refused for good, the system asks no more: its settings page
        if (!granted) Background.openNotificationSettings(context)
    }
    StatusRow(
        ok = status.notifications,
        title = "إشعار الاستخراج",
        okText = "مسموح",
        needText = "يُظهر التقدّم، ومعه يُبقي النظام الاستخراج قائمًا",
        action = "السماح"
    ) {
        if (Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        else Background.openNotificationSettings(context)
    }
    StatusRow(
        ok = status.battery,
        title = "تحسين البطارية",
        okText = "التطبيق مستثنى",
        needText = "بدونه قد يوقف النظام الاستخراج حين تنطفئ الشاشة",
        action = "استثناء"
    ) { Background.askBatteryExemption(context) }
}

/** One thing to set: a green check when it is set, else an amber dot, what it does, and its button. */
@Composable
private fun StatusRow(ok: Boolean, title: String, okText: String, needText: String, action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
            if (ok) Icon(Icons.Filled.CheckCircle, null, tint = Good, modifier = Modifier.size(20.dp))
            else Box(Modifier.size(10.dp).background(Amber, CircleShape))
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(swashTitle(title), style = MaterialTheme.typography.bodyLarge)
            Hint(if (ok) okText else needText)
        }
        if (!ok) {
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(onClick = onClick) { Text(action, maxLines = 1) }
        }
    }
}

/**
 * First run (and until set or put away): a card on the extraction tab that asks, once, for what keeps
 * a job running with the screen off.
 */
@Composable
fun BackgroundCard(status: BackgroundStatus, onLater: () -> Unit, modifier: Modifier = Modifier) {
    val maker = remember { Background.maker() }
    SectionCard(
        "الاستخراج والشاشة مطفأة", "🔋", modifier,
        subtitle = "اضبطه مرة واحدة ليكمل الاستخراج في الخلفية"
    ) {
        BackgroundChecklist(status)
        if (maker != Background.Maker.OTHER) {
            Hint("ولأجهزة ${maker.label} إعداد إضافي في الإعدادات ← العمل في الخلفية.", Modifier.padding(top = 4.dp))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onLater) { Text("لاحقًا") }
        }
    }
}

/** The settings page «العمل في الخلفية». */
@Composable
fun BackgroundPage(vm: MainViewModel) {
    val status = rememberBackgroundStatus()
    val maker = remember { Background.maker() }
    SettingsCard(null) {
        Hint(
            "يعمل الاستخراج في خدمة ظاهرة بإشعار، ويُبقي المعالج يقظًا والشاشة مطفأة" +
                (if (Build.VERSION.SDK_INT < 34) "، ويُبقي Wi‑Fi نشطًا. " else ". ") +
                "لكن كثيرًا من الشركات توقف التطبيقات في الخلفية رغم ذلك ما لم يُستثنَ التطبيق. إذن الإنترنت يمنحه أندرويد عند التثبيت ولا يحتاج طلبًا."
        )
    }
    SettingsCard("الحالة") {
        BackgroundChecklist(status)
    }
    SettingsCard(if (maker == Background.Maker.OTHER) "إعدادات جهازك" else "إعدادات ${maker.label}") {
        Hint(Background.makerSteps(maker))
        Spacer(Modifier.height(8.dp))
        val context = LocalContext.current
        val uri = LocalUriHandler.current
        RowSpaced {
            OutlinedButton(onClick = { Background.openMakerSettings(context, maker) }, modifier = Modifier.weight(1f)) {
                Text(if (maker == Background.Maker.XIAOMI) "التشغيل التلقائي" else "إعدادات التطبيق", maxLines = 1)
            }
            OutlinedButton(onClick = { runCatching { uri.openUri(Background.guideUrl(maker)) } }, modifier = Modifier.weight(1f)) {
                Text("دليل جهازك ↖", maxLines = 1)
            }
        }
        if (maker == Background.Maker.XIAOMI) {
            TextButton(onClick = { Background.openAppDetails(context) }) { Text("إعدادات التطبيق (توفير البطارية)") }
        }
    }
    SettingsCard("أثناء الاستخراج") {
        SwitchRow(
            "إبقاء الشاشة مضاءة",
            "ما دام التطبيق مفتوحًا والاستخراج جاريًا. يستهلك البطارية، وتنفع حين لا تستجيب إعدادات جهازك.",
            vm.keepScreenOn
        ) { vm.setKeepScreen(it) }
    }
}
