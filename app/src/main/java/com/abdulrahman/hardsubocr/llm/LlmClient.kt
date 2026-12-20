package com.abdulrahman.hardsubocr.llm

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Build
import android.os.DeadObjectException
import android.os.IBinder
import android.os.Parcel
import android.os.RemoteException
import com.abdulrahman.hardsubocr.core.DiagLog
import com.abdulrahman.hardsubocr.core.LlmNative
import com.abdulrahman.hardsubocr.core.LocalModelHost
import com.abdulrahman.hardsubocr.core.OcrError
import com.abdulrahman.hardsubocr.data.LocalModelStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File

/**
 * 3.0.47: the app's side of the local models' process (LlmService, ":llm"). Binds it on the first load, keeps it while
 * readings go on, lets it go on [release] (the process ends, the model's memory goes back to the phone).
 *
 * When that process dies during a call — a native crash, llama.cpp's abort, the system killing it for memory — the
 * call fails with OcrError.Fatal and the reason in words, read from Android's own record of how the process ended
 * (ApplicationExitInfo, Android 11+) and from llama.cpp's last words (the crash note). The app itself goes on.
 */
class LlmClient(context: Context) : LocalModelHost {
    private val app = context.applicationContext

    override suspend fun load(config: LlmNative.Config): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            attempt = config
            onDevice = null
            val b = connect()
            val crashNote = noteFile()
            crashNote.delete()
            call(b, "تحميل النموذج") {
                val data = Parcel.obtain()
                val reply = Parcel.obtain()
                try {
                    data.writeInterfaceToken(LlmService.DESCRIPTOR)
                    data.writeString(config.model); data.writeString(config.mmproj)
                    data.writeInt(config.threads); data.writeInt(config.nCtx); data.writeInt(config.minImageTokens); data.writeInt(config.maxImageTokens)
                    data.writeString(config.device)
                    data.writeString(app.applicationInfo.nativeLibraryDir)
                    data.writeString(File(app.cacheDir, "opencl").apply { mkdirs() }.path)
                    data.writeString(crashNote.path)
                    b.transact(LlmService.LOAD, data, reply, 0)
                    reply.readException()
                    val err = reply.readString()
                    val arch = reply.readString().orEmpty()
                    val device = reply.readString().orEmpty()
                    val devices = reply.readString().orEmpty()
                    val cpu = reply.readString().orEmpty()
                    val ms = reply.readLong()
                    val notes = reply.readString().orEmpty()
                    if (err != null) throw OcrError.Fatal("تعذّر تحميل النموذج المحلي: $err")
                    onDevice = device
                    loadNotes = notes
                    if (lastLoaded != config) {
                        lastLoaded = config
                        DiagLog.i("ai", "local model loaded in $ms ms: $arch · on $device · ${config.threads} threads · picture ${config.minImageTokens}–${config.maxImageTokens} tokens · devices: $devices · $cpu")
                        if (notes.isNotBlank()) DiagLog.i("ai", "llama.cpp load report:\n" + notes.trim())
                    }
                    device
                } finally {
                    data.recycle(); reply.recycle()
                }
            }
        }
    }

    override suspend fun read(image: ByteArray, prompt: String, maxTokens: Int, thinkOff: Boolean): Result<LlmNative.Answer> =
        withContext(Dispatchers.IO) {
            runCatching {
                val b = binder ?: throw OcrError.Fatal("عملية النموذج المحلي غير متصلة")
                // the picture as a file: a binder transaction holds about 1 MB, a picture can be more
                val pic = File(app.cacheDir, "llm-picture.bin")
                pic.writeBytes(image)
                call(b, "قراءة الصورة") {
                    val data = Parcel.obtain()
                    val reply = Parcel.obtain()
                    try {
                        data.writeInterfaceToken(LlmService.DESCRIPTOR)
                        data.writeString(pic.path)
                        data.writeString(prompt)
                        data.writeInt(maxTokens)
                        data.writeInt(if (thinkOff) 1 else 0)
                        b.transact(LlmService.READ, data, reply, 0)
                        reply.readException()
                        if (reply.readInt() == 1) {
                            val text = reply.readString().orEmpty()
                            val s = reply.createIntArray() ?: IntArray(6)
                            LlmNative.Answer(text, s[0], s[1], s[2], s[3], s[4], s[5], s.getOrElse(6) { 0 }, s.getOrElse(7) { 0 })
                        } else {
                            throw OcrError.Failed("النموذج المحلي لم يقرأ الصورة: ${reply.readString()}")
                        }
                    } finally {
                        data.recycle(); reply.recycle()
                    }
                }
            }
        }

    override fun cancel() {
        val b = binder ?: return
        val data = Parcel.obtain()
        try {
            data.writeInterfaceToken(LlmService.DESCRIPTOR)
            b.transact(LlmService.CANCEL, data, null, IBinder.FLAG_ONEWAY)
        } catch (_: RemoteException) {
        } finally {
            data.recycle()
        }
    }

    /** Lets go of the model: its process ends and all its memory goes back to the phone. */
    fun release() = releaseAll(app)

    // ------------------------------------------------------------------ the connection

    private suspend fun connect(): IBinder = gate.withLock {
        binder?.takeIf { it.isBinderAlive }?.let { return it }
        val ready = CompletableDeferred<IBinder>()
        val c = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder) {
                ready.complete(service)
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                binder = null
            }
        }
        withContext(Dispatchers.Main) {
            if (!app.bindService(Intent(app, LlmService::class.java), c, Context.BIND_AUTO_CREATE)) {
                throw OcrError.Fatal("تعذّر تشغيل عملية النموذج المحلي")
            }
        }
        val b = try {
            withTimeout(30_000) { ready.await() }
        } catch (e: Exception) {
            runCatching { app.unbindService(c) }
            throw OcrError.Fatal("عملية النموذج المحلي لم تبدأ خلال 30 ثانية")
        }
        connection = c
        binder = b
        startedAt = System.currentTimeMillis()
        b
    }

    /** A call to the model's process; its death on the way becomes the reason in words. */
    private inline fun <T> call(b: IBinder, what: String, block: () -> T): T {
        val t0 = System.currentTimeMillis()
        try {
            return block()
        } catch (e: DeadObjectException) {
            throw died(what, t0)
        } catch (e: RemoteException) {
            if (!b.isBinderAlive) throw died(what, t0)
            throw OcrError.Fatal("النموذج المحلي: ${e.message}")
        }
    }

    private fun died(what: String, since: Long): OcrError.Fatal {
        binder = null
        connection?.let { c -> runCatching { app.unbindService(c) } }
        connection = null
        lastLoaded = null
        Thread.sleep(300) // the system records how the process ended a moment after it ends
        val why = exitReason(since)
        val note = runCatching { noteFile().takeIf { it.isFile }?.readText()?.trim()?.take(400) }.getOrNull()
        val text = buildString {
            append("توقفت عملية النموذج المحلي أثناء ").append(what).append(": ").append(why)
            if (!note.isNullOrBlank()) append("\nرسالة llama.cpp: ").append(note)
            append("\nالتطبيق نفسه لم يتوقف.")
        }
        DiagLog.w("ai", text.replace('\n', ' '))
        // a GPU or NPU that ended the process (it was loading on one, or reading on one): «تلقائي» keeps to the CPU
        // from now on. A death while the model was on the CPU says nothing about them.
        val on = onDevice
        attempt?.takeIf { it.device != "cpu" && (on == null || !on.startsWith("CPU")) }?.let { runCatching { onAcceleratorDied?.invoke(it) } }
        return OcrError.Fatal(text)
    }

    /** Android's record of how the model's process ended (Android 11+). */
    private fun exitReason(since: Long): String {
        if (Build.VERSION.SDK_INT < 30) return "انتهت العملية (لا يذكر أندرويد قبل 11 السبب)"
        return runCatching {
            val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val info = am.getHistoricalProcessExitReasons(app.packageName, 0, 10)
                .firstOrNull { it.processName.endsWith(":llm") && it.timestamp >= since - 2_000 }
                ?: return@runCatching "لم يسجّل أندرويد السبب بعد"
            val mem = "ذاكرة الجوال ${LocalModelStore.gb(LocalModelStore(app).totalMemory())}"
            when (info.reason) {
                ApplicationExitInfo.REASON_LOW_MEMORY -> "أغلقها النظام لأن الذاكرة لم تكفِ ($mem). جرّب نموذجًا أصغر أو حجم صورة أصغر."
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "انهيار داخل llama.cpp (${info.description ?: "خطأ في الذاكرة أو تعليمة غير مدعومة"})"
                ApplicationExitInfo.REASON_SIGNALED ->
                    if (info.status == 9) "أنهاها النظام (SIGKILL)، غالبًا لنقص الذاكرة ($mem)" else "أنهتها إشارة ${info.status} (${info.description ?: ""})"
                ApplicationExitInfo.REASON_CRASH -> "خطأ في عملية النموذج (${info.description ?: ""})"
                ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "أوقفها النظام لاستهلاكها الكبير ($mem)"
                ApplicationExitInfo.REASON_ANR -> "لم تستجب العملية"
                else -> "السبب ${info.reason}: ${info.description ?: ""}"
            }
        }.getOrElse { "تعذّر معرفة السبب (${it.message})" }
    }

    private fun noteFile() = File(app.filesDir, "llm-last-words.txt")

    companion object {
        private val gate = Mutex()
        @Volatile private var binder: IBinder? = null
        @Volatile private var connection: ServiceConnection? = null
        @Volatile private var lastLoaded: LlmNative.Config? = null
        @Volatile private var startedAt = 0L
        @Volatile private var attempt: LlmNative.Config? = null
        /** Where the model was loaded (llama.cpp's device name, "CPU…" for the processor); null while loading. */
        @Volatile private var onDevice: String? = null

        /** 3.0.48: llama.cpp's report of the last load (each part's device, layers on the GPU, hops, missing operations). */
        @Volatile var loadNotes: String = ""
            private set

        /** Told when the model's process died while a GPU or NPU was asked for (the app remembers it). */
        @Volatile var onAcceleratorDied: ((LlmNative.Config) -> Unit)? = null

        /** Lets go of the model (if any): the service ends, and its process with it. */
        fun releaseAll(context: Context) {
            val c = connection ?: return
            binder = null
            connection = null
            lastLoaded = null
            runCatching { context.applicationContext.unbindService(c) }
        }
    }
}
