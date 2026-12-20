package com.abdulrahman.hardsubocr.llm

import android.app.Service
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.Process
import com.abdulrahman.hardsubocr.core.LlmNative
import java.io.File

/**
 * 3.0.47: the local models' own process (":llm", AndroidManifest). llama.cpp runs only here: when a model aborts
 * (GGML_ASSERT), crashes, or is killed by the system for its memory, this process ends and the app's process does
 * not — LlmClient sees the binder die and tells why (ActivityManager's exit reason, and llama.cpp's last words that
 * the engine wrote to the crash note).
 *
 * A plain Binder with a few calls (no AIDL): load, read (the picture is passed as a file in the app's cache, as
 * pictures can be larger than a binder transaction), cancel (one-way, from another thread while a reading runs).
 * When the app lets go of the model, the service ends and its process with it, so all of the model's memory goes
 * back to the phone.
 */
class LlmService : Service() {

    private val binder = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            when (code) {
                LOAD -> {
                    data.enforceInterface(DESCRIPTOR)
                    val c = LlmNative.Config(
                        model = data.readString().orEmpty(), mmproj = data.readString().orEmpty(),
                        threads = data.readInt(), nCtx = data.readInt(), minImageTokens = data.readInt(), maxImageTokens = data.readInt(),
                        device = data.readString().orEmpty()
                    )
                    val backendDir = data.readString().orEmpty()
                    val cacheDir = data.readString().orEmpty()
                    val crashNote = data.readString().orEmpty()
                    val err = LlmNative.ensure(c, backendDir, cacheDir, crashNote)
                    reply?.apply {
                        writeNoException()
                        writeString(err)
                        writeString(LlmNative.arch)
                        writeString(LlmNative.device)
                        writeString(LlmNative.devices)
                        writeString(LlmNative.cpu)
                        writeLong(LlmNative.loadMs)
                        writeString(LlmNative.notes)
                    }
                    return true
                }
                READ -> {
                    data.enforceInterface(DESCRIPTOR)
                    val path = data.readString().orEmpty()
                    val prompt = data.readString().orEmpty()
                    val maxTokens = data.readInt()
                    val thinkOff = data.readInt() != 0
                    val image = runCatching { File(path).readBytes() }.getOrNull()
                    val r = if (image == null) Result.failure(IllegalStateException("the picture could not be read from $path"))
                    else LlmNative.read(image, prompt, maxTokens, thinkOff)
                    reply?.apply {
                        writeNoException()
                        val a = r.getOrNull()
                        if (a != null) {
                            writeInt(1)
                            writeString(a.text)
                            writeIntArray(intArrayOf(a.imageTokens, a.promptTokens, a.outTokens, a.encodeMs, a.genMs, a.finish, a.visionMs, a.imageDecodeMs))
                        } else {
                            writeInt(0)
                            writeString(r.exceptionOrNull()?.message ?: "error")
                        }
                    }
                    return true
                }
                CANCEL -> {
                    data.enforceInterface(DESCRIPTOR)
                    LlmNative.cancel()
                    reply?.writeNoException()
                    return true
                }
            }
            return super.onTransact(code, data, reply, flags)
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onUnbind(intent: Intent?): Boolean {
        // the app let go of the model: the process ends, and the model's memory with it
        LlmNative.release()
        stopSelf()
        return false
    }

    override fun onDestroy() {
        super.onDestroy()
        Process.killProcess(Process.myPid())
    }

    companion object {
        const val DESCRIPTOR = "com.abdulrahman.hardsubocr.llm.LlmService"
        const val LOAD = IBinder.FIRST_CALL_TRANSACTION
        const val READ = IBinder.FIRST_CALL_TRANSACTION + 1
        const val CANCEL = IBinder.FIRST_CALL_TRANSACTION + 2
    }
}
