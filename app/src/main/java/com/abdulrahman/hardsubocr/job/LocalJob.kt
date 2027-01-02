package com.abdulrahman.hardsubocr.job

import android.content.Context
import android.graphics.Bitmap
import com.abdulrahman.hardsubocr.core.AiUsage
import com.abdulrahman.hardsubocr.core.HttpTransport
import com.abdulrahman.hardsubocr.core.LlmNative
import com.abdulrahman.hardsubocr.core.LocalDeviceRunner
import com.abdulrahman.hardsubocr.core.LocalEngine
import com.abdulrahman.hardsubocr.core.LocalModel
import com.abdulrahman.hardsubocr.core.LocalRuntime
import com.abdulrahman.hardsubocr.core.LocalServerRunner
import com.abdulrahman.hardsubocr.core.OcrError
import com.abdulrahman.hardsubocr.core.PreparedImage
import com.abdulrahman.hardsubocr.core.SubLang
import com.abdulrahman.hardsubocr.data.LocalModelStore
import com.abdulrahman.hardsubocr.llm.LlmClient
import java.io.ByteArrayOutputStream

/**
 * 3.0.46: the local engine as a job builds it — one place for the job and for «تجربة النموذج», so the test reads
 * exactly the way the job will.
 */
object LocalJob {
    /** The context length of the phone's model: room for a picture's tokens (≤ 2560), the instruction and the answer. */
    const val N_CTX = 4096

    fun engine(
        context: Context,
        http: HttpTransport,
        model: LocalModel?,
        runtime: LocalRuntime,
        serverUrl: String,
        serverModel: String,
        serverKey: String,
        workers: Int,
        lang: SubLang,
        usage: AiUsage
    ): LocalEngine {
        val m = model ?: throw OcrError.Fatal("اختر نموذجًا محليًا أولاً")
        val runner = when (runtime) {
            LocalRuntime.DEVICE -> {
                if (!LlmNative.available) throw OcrError.Fatal("تشغيل النماذج على الجوال يحتاج معالجًا 64 بت (ARM64). اختر «على خادم» بدلًا منه.")
                val files = LocalModelStore(context).filesOf(m)
                    ?: throw OcrError.Fatal("ملفات النموذج «${m.name}» غير موجودة أو ناقصة — احذفه وأضِفه من جديد")
                LocalDeviceRunner(
                    LlmNative.Config(
                        files.first.path, files.second.path, LocalModelStore.threads(), N_CTX, m.detail.minTokens, m.detail.maxTokens,
                        device = accelKey(context)
                    ),
                    LlmClient(context)
                )
            }
            LocalRuntime.SERVER -> {
                val url = serverUrl.trim()
                if (url.isEmpty()) throw OcrError.Fatal("أدخل عنوان الخادم أولاً (مثل http://192.168.1.5:8080)")
                if (!url.startsWith("http://") && !url.startsWith("https://")) throw OcrError.Fatal("عنوان الخادم يبدأ بـ http:// أو https://")
                LocalServerRunner(http, url, serverModel, serverKey, workers.coerceAtLeast(1))
            }
        }
        return LocalEngine(runner, m, lang, usage)
    }

    /** Where the model computes, as the settings say (AUTO after a device failed: the CPU). */
    fun accelKey(context: Context): String {
        val s = (context.applicationContext as com.abdulrahman.hardsubocr.App).settings
        val a = s.localAccel
        return if (a == com.abdulrahman.hardsubocr.core.LocalAccel.AUTO && s.localAccelFailed) "cpu" else a.key
    }

    /** What the model test reads: a subtitle line, white Arabic letters on black. */
    const val SAMPLE_TEXT = "مرحبًا بكم"

    fun sample(): PreparedImage {
        val w = 640
        val h = 120
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            b.eraseColor(android.graphics.Color.BLACK)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                textSize = 64f
                textAlign = android.graphics.Paint.Align.CENTER
            }
            android.graphics.Canvas(b).drawText(SAMPLE_TEXT, w / 2f, h / 2f - (paint.descent() + paint.ascent()) / 2f, paint)
            val jpeg = ByteArrayOutputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it); it.toByteArray() }
            return PreparedImage(jpeg, "image/jpeg", w, h, "تجربة النموذج")
        } finally {
            b.recycle()
        }
    }
}
