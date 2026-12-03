package com.abdulrahman.hardsubocr.job

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/**
 * 3.0.13: what keeps an extraction running with the screen off, and the system pages that change it.
 *
 * The job already runs in a foreground service (its notification) holding a partial wake lock, which
 * stock Android honours in Doze. Many phone makers stop such apps anyway — unless the app is exempt
 * from battery optimisation, and on some phones also allowed in the maker's own settings
 * (dontkillmyapp.com keeps a guide per maker).
 */
object Background {

    /** The phone maker's family, for its own background settings. */
    enum class Maker(val label: String, val guide: String) {
        XIAOMI("Xiaomi", "xiaomi"),
        SAMSUNG("Samsung", "samsung"),
        HUAWEI("Huawei / Honor", "huawei"),
        ONEPLUS("OnePlus", "oneplus"),
        OPPO("OPPO", "oppo"),
        REALME("realme", "realme"),
        VIVO("vivo", "vivo"),
        OTHER("", "")
    }

    fun maker(manufacturer: String = Build.MANUFACTURER, brand: String = Build.BRAND): Maker {
        val m = (manufacturer + " " + brand).lowercase()
        return when {
            "xiaomi" in m || "redmi" in m || "poco" in m -> Maker.XIAOMI
            "samsung" in m -> Maker.SAMSUNG
            "huawei" in m || "honor" in m -> Maker.HUAWEI
            "oneplus" in m -> Maker.ONEPLUS
            "realme" in m -> Maker.REALME
            "oppo" in m -> Maker.OPPO
            "vivo" in m || "iqoo" in m -> Maker.VIVO
            else -> Maker.OTHER
        }
    }

    /** Where this maker hides the switch that lets an app work with the screen off. */
    fun makerSteps(maker: Maker): String = when (maker) {
        Maker.XIAOMI -> "إعدادات التطبيق ← «توفير البطارية» (Battery saver): «بلا قيود» (No restrictions)، وفعّل «التشغيل التلقائي» (Autostart). ويفيد أيضًا قفل التطبيق في قائمة التطبيقات الأخيرة."
        Maker.SAMSUNG -> "إعدادات التطبيق ← البطارية: «غير مقيد» (Unrestricted)، وتأكد أنه ليس ضمن «التطبيقات النائمة» في العناية بالجهاز ← البطارية ← حدود استخدام الخلفية."
        Maker.HUAWEI -> "الإعدادات ← البطارية ← تشغيل التطبيقات (App launch): أوقف الإدارة التلقائية للتطبيق وفعّل «التشغيل في الخلفية»."
        Maker.ONEPLUS, Maker.OPPO, Maker.REALME -> "إعدادات التطبيق ← استخدام البطارية: فعّل «السماح بالنشاط في الخلفية» (Allow background activity)."
        Maker.VIVO -> "الإعدادات ← البطارية ← استهلاك الطاقة في الخلفية: اسمح للتطبيق (High background power consumption)."
        Maker.OTHER -> "إعدادات التطبيق ← البطارية: «غير مقيد» (Unrestricted) إن وُجد الخيار."
    }

    fun guideUrl(maker: Maker): String = "https://dontkillmyapp.com/" + maker.guide

    /** Exempt from battery optimisation (Doze's allow list): the system keeps its work and network going. */
    fun batteryExempt(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return runCatching { pm.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false)
    }

    /** The job's notification can show (Android 13+ asks; before it, the user can still turn them off). */
    fun notificationsAllowed(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    /** Everything this app can check is set (the maker's own switches cannot be read). */
    fun ready(context: Context): Boolean = batteryExempt(context) && notificationsAllowed(context)

    /** The system's question «allow this app to run in the background?»; the list of apps if it has none. */
    fun askBatteryExemption(context: Context): Boolean =
        open(context, Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + context.packageName))) ||
            open(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) ||
            openAppDetails(context)

    /** The app's notification settings (after the permission was refused for good). */
    fun openNotificationSettings(context: Context): Boolean =
        open(context, Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) ||
            openAppDetails(context)

    /** The app's page in the system settings (battery, autostart and the rest of the maker's switches). */
    fun openAppDetails(context: Context): Boolean =
        open(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName)))

    /** The maker's own page for background apps, where one is known; else the app's page. */
    fun openMakerSettings(context: Context, maker: Maker): Boolean {
        val own = when (maker) {
            Maker.XIAOMI -> Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"))
            Maker.HUAWEI -> Intent().setComponent(ComponentName("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"))
            else -> null
        }
        return (own != null && open(context, own)) || openAppDetails(context)
    }

    private fun open(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }
}
