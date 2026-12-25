package com.abdulrahman.hardsubocr

import android.app.ActivityManager
import android.app.Application
import android.os.Build
import com.abdulrahman.hardsubocr.core.DiagLog
import com.abdulrahman.hardsubocr.core.stackTraceOf
import com.abdulrahman.hardsubocr.data.FileOcrCache
import com.abdulrahman.hardsubocr.data.Settings
import com.abdulrahman.hardsubocr.job.Notifications
import com.abdulrahman.hardsubocr.net.Net
import java.io.File

class App : Application() {

    lateinit var settings: Settings
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        com.abdulrahman.hardsubocr.core.LlmNative.libraryDir = applicationInfo.nativeLibraryDir.orEmpty()
        settings = Settings(this)
        // 3.0.47: the local models' own process (llm/LlmService) runs llama.cpp and nothing else: no log file shared
        // with the app's process, no clean-up of the job's temporary files (a job is running when it starts)
        if (processName().endsWith(":llm")) return
        // a GPU or NPU that ended the model's process: «تلقائي» keeps to the CPU until the user picks a device again
        com.abdulrahman.hardsubocr.llm.LlmClient.onAcceleratorDied = { settings.localAccelFailed = true }
        // 3.0.56: the saved keys are deciphered away from the screen's thread, which asks for them as the first page is made
        Thread({ runCatching { settings.geminiKey; settings.openRouterKey; settings.visionKey } }, "keys").start()
        com.abdulrahman.hardsubocr.ui.theme.Appearance.mode = settings.themeMode
        com.abdulrahman.hardsubocr.ui.theme.Appearance.design = settings.design
        com.abdulrahman.hardsubocr.ui.theme.Appearance.black = settings.themeBlack
        com.abdulrahman.hardsubocr.ui.theme.Appearance.clarity = settings.glassClarity
        com.abdulrahman.hardsubocr.ui.theme.Appearance.touchLight = settings.glassTouchLight
        com.abdulrahman.hardsubocr.ui.theme.Appearance.aura = settings.aura
        DiagLog.enabled = settings.diagnostics
        DiagLog.init(File(filesDir, "diagnostics"), deviceInfo())
        installCrashReporter()
        Notifications.createChannels(this)
        Net.init(this)
        // frames of a job the system killed: nothing is running yet in a fresh process
        Thread({ runCatching { FileOcrCache.cleanTemp(this) } }, "temp-cleanup").apply { isDaemon = true }.start()
    }

    private fun processName(): String =
        if (Build.VERSION.SDK_INT >= 28) Application.getProcessName().orEmpty()
        else runCatching { File("/proc/self/cmdline").readText().trimEnd('\u0000') }.getOrDefault("")

    /** App, device and memory facts written at the top of every session of the diagnostic log. */
    fun deviceInfo(): String {
        val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val soc = if (Build.VERSION.SDK_INT >= 31) "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else Build.HARDWARE
        return buildString {
            appendLine("الإصدار: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("الجهاز: ${Build.MANUFACTURER} ${Build.MODEL} • المعالج: $soc")
            appendLine("أندرويد ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) • ${Build.SUPPORTED_ABIS.joinToString()}")
            appendLine(
                "الذاكرة: ${mi.totalMem / 1048576} MB، المتاح ${mi.availMem / 1048576} MB • حد التطبيق ${Runtime.getRuntime().maxMemory() / 1048576} MB" +
                    " (largeHeap ${am.largeMemoryClass} MB)"
            )
        }
    }

    /** Keeps the stack trace of an unexpected crash so the next start can show / copy / send it. */
    private fun installCrashReporter() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching { DiagLog.crash(thread.name, e) }
            runCatching {
                getSharedPreferences("hardsubocr_settings", MODE_PRIVATE).edit()
                    .putString("last_error_report", "Thread: ${thread.name}\n" + stackTraceOf(e))
                    .commit()
            }
            previous?.uncaughtException(thread, e)
        }
    }

    companion object {
        lateinit var instance: App
            private set
    }
}
