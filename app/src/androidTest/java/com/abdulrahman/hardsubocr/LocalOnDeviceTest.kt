package com.abdulrahman.hardsubocr

import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.abdulrahman.hardsubocr.core.AiConsensus
import com.abdulrahman.hardsubocr.core.AiUsage
import com.abdulrahman.hardsubocr.core.CleanMode
import com.abdulrahman.hardsubocr.core.Cleaner
import com.abdulrahman.hardsubocr.core.EngineKind
import com.abdulrahman.hardsubocr.core.Gguf
import com.abdulrahman.hardsubocr.core.HttpRequest
import com.abdulrahman.hardsubocr.core.HttpResponse
import com.abdulrahman.hardsubocr.core.HttpTransport
import com.abdulrahman.hardsubocr.core.LlmNative
import com.abdulrahman.hardsubocr.core.LocalModel
import com.abdulrahman.hardsubocr.core.LocalPresets
import com.abdulrahman.hardsubocr.core.LocalRuntime
import com.abdulrahman.hardsubocr.core.PreparedImage
import com.abdulrahman.hardsubocr.core.ScanParams
import com.abdulrahman.hardsubocr.core.SubLang
import com.abdulrahman.hardsubocr.data.LocalModelStore
import com.abdulrahman.hardsubocr.data.RoiRect
import com.abdulrahman.hardsubocr.img.AndroidImagePreparer
import com.abdulrahman.hardsubocr.job.LocalJob
import com.abdulrahman.hardsubocr.ui.MainViewModel
import com.abdulrahman.hardsubocr.ui.Shell
import com.abdulrahman.hardsubocr.ui.Tab
import com.abdulrahman.hardsubocr.ui.theme.AppTheme
import com.abdulrahman.hardsubocr.video.VideoEngine
import com.abdulrahman.hardsubocr.video.VideoProbe
import com.abdulrahman.hardsubocr.video.VideoScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.BufferedInputStream
import java.io.File

/**
 * 3.0.46: the «محلي» engine on Android itself (ART, JNI, the APK's own llama.cpp libraries; the x86_64 emulator of
 * workflow "mpv check"), with the real Nuqta-Arabic-OCR 0.8B files (downloaded in CI at the preset's revision, pushed
 * into the app's files; never committed):
 *  1. the GGUF reader on the real files; the files in the app's models folder as the app keeps them;
 *  2. the engine as a job builds it (LocalJob) reads the line «تجربة النموذج» draws, then an empty picture;
 *  3. a reading stopped half way stops at once;
 *  4. the subtitles the scanner finds in the clip with lines burnt in by libass (bench/rust/subs.ass, the project's
 *     own lines) read one by one, each with its time — the job's own path: picture → preparer → engine → cleaning;
 *  5. the panel on the screen with the model in it, and «تجربة النموذج» pressed.
 * Everything goes to files/local_result.txt (and dev_L*.png).
 *
 * 3.0.47: the model runs in its own process (":llm"); the engine is reached through LlmClient, as in a job.
 */
@RunWith(AndroidJUnit4::class)
class LocalOnDeviceTest {
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val ctx get() = inst.targetContext
    private val report = StringBuilder()

    private fun note(s: String) {
        report.append(s).append('\n')
        File(ctx.filesDir, "local_result.txt").writeText(report.toString())
    }

    private object NoNetwork : HttpTransport {
        override suspend fun execute(request: HttpRequest): HttpResponse = throw java.io.IOException("no network in this test")
    }

    private fun drawn(lines: List<String>, w: Int = 1280, h: Int = 216): PreparedImage {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            b.eraseColor(android.graphics.Color.rgb(24, 30, 36))
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textAlign = android.graphics.Paint.Align.CENTER; textSize = 58f }
            val c = android.graphics.Canvas(b)
            lines.forEachIndexed { k, line ->
                val y = h * (if (lines.size == 1) 0.62f else 0.42f + 0.38f * k)
                p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = 6f; p.color = android.graphics.Color.BLACK
                c.drawText(line, w / 2f, y, p)
                p.style = android.graphics.Paint.Style.FILL; p.color = android.graphics.Color.WHITE
                c.drawText(line, w / 2f, y, p)
            }
            return PreparedImage(AndroidImagePreparer.toPng(b), "image/png", w, h, "drawn")
        } finally {
            b.recycle()
        }
    }

    @Test
    fun local_models_on_the_phone() {
        note("abi ${Build.SUPPORTED_ABIS.joinToString()} · cores ${Runtime.getRuntime().availableProcessors()} · threads ${LocalModelStore.threads()}")
        note("LlmNative.available = ${LlmNative.available}")
        assertTrue("libhsocr_llm not loaded", LlmNative.available)

        // 1) the files, their headers, the models folder
        val p = LocalPresets.NUQTA_08B
        val pushed = File(ctx.filesDir, "nuqta")
        val store = LocalModelStore(ctx)
        val dir = File(store.root, p.id).apply { mkdirs() }
        for (f in listOf(p.model, p.mmproj)) {
            val src = File(pushed, f.name)
            assertTrue("${f.name} not pushed", src.isFile)
            val dst = File(dir, f.name)
            if (!dst.isFile || dst.length() != f.bytes) src.copyTo(dst, overwrite = true)
        }
        runCatching { pushed.deleteRecursively() }
        val hm = File(dir, p.model.name).inputStream().use { Gguf.read(BufferedInputStream(it, 1 shl 20)) }
        val hp = File(dir, p.mmproj.name).inputStream().use { Gguf.read(BufferedInputStream(it, 1 shl 20)) }
        note("model: ${hm.architecture} ${hm.quantization} thinks=${hm.thinks} · vision file: ${hp.architecture} ${hp.projectorType} vision=${hp.isVisionProjector}")
        assertEquals("qwen35", hm.architecture)
        assertTrue(hp.isVisionProjector && !hm.isVisionProjector)
        val m = LocalModel(
            id = p.id, name = p.name, modelFile = p.model.name, mmprojFile = p.mmproj.name, modelBytes = p.model.bytes, mmprojBytes = p.mmproj.bytes,
            arch = hm.architecture.orEmpty(), quant = hm.quantization.orEmpty(), sha256 = p.model.sha256, preset = p.id, thinks = hm.thinks
        )
        assertNotNull("the store does not see the files", store.filesOf(m))

        runBlocking {
            // 2) the engine as the job builds it
            val usage = AiUsage()
            val engine = LocalJob.engine(ctx, NoNetwork, m, LocalRuntime.DEVICE, "", "", "", 1, SubLang.ARABIC, usage)
            var t0 = SystemClock.elapsedRealtime()
            val sample = engine.recognize(LocalJob.sample())
            note("«${LocalJob.SAMPLE_TEXT}» → «$sample» in ${SystemClock.elapsedRealtime() - t0} ms (load included) · ${engine.last?.let { "picture ${it.imageTokens} tokens, ${it.encodeMs} + ${it.genMs} ms" }}")
            note("the model ran on: ${engine.device} (its own process, llm/LlmService)")
            assertEquals(AiConsensus.key(LocalJob.SAMPLE_TEXT), AiConsensus.key(sample))
            for (lines in listOf(listOf("هل رأيت إلى أين ذهب؟"), listOf("- هل أنت بخير؟", "- نعم، أنا بخير."))) {
                t0 = SystemClock.elapsedRealtime()
                val img = drawn(lines)
                val got = engine.recognize(img)
                note("«${lines.joinToString(" ⏎ ")}» → «${got.replace("\n", " ⏎ ")}» in ${SystemClock.elapsedRealtime() - t0} ms · ${engine.last?.let { "${it.imageTokens} tokens" }}")
            }
            val empty = engine.recognize(drawn(emptyList()))
            note("empty picture → «$empty»")
            assertEquals("", Cleaner.clean(empty, CleanMode.EXACT))

            // 3) a reading stopped half way
            val big = drawn(listOf("كنا نظن أن الشتاء لن ينتهي", "لكن الربيع جاء في موعده"))
            val other = LocalJob.engine(ctx, NoNetwork, m.copy(promptMode = com.abdulrahman.hardsubocr.core.LocalPromptMode.CUSTOM, customPrompt = "Transcribe the Arabic text in this image without any diacritics."), LocalRuntime.DEVICE, "", "", "", 1, SubLang.ARABIC, AiUsage())
            val job = async(Dispatchers.Default) { runCatching { other.recognize(big) } }
            delay(3000) // inside the picture's encoding (the longest part)
            t0 = SystemClock.elapsedRealtime()
            job.cancel()
            job.join()
            val stopMs = SystemClock.elapsedRealtime() - t0
            note("a reading stopped half way: stopped in $stopMs ms")
            assertTrue("the reading did not stop ($stopMs ms)", stopMs < 8_000)

            // 3b) 3.0.47: the model's process killed during a reading (as the system kills it for memory): that
            // reading fails with the reason, the app goes on, and the next reading starts the process again
            val victim = async(Dispatchers.Default) { runCatching { other.recognize(drawn(listOf("سأعود قبل أن تغيب الشمس"))) } }
            delay(3000)
            val am = ctx.getSystemService(android.app.ActivityManager::class.java)
            val pid = am.runningAppProcesses?.firstOrNull { it.processName.endsWith(":llm") }?.pid
            note("the model's process: pid $pid (the app's: ${android.os.Process.myPid()})")
            assertNotNull("no model process", pid)
            android.os.Process.killProcess(pid!!)
            val killed = victim.await()
            note("the reading when its process was killed: ${killed.exceptionOrNull()?.message?.replace('\n', ' ')}")
            assertTrue("not a Fatal with the reason", killed.exceptionOrNull() is com.abdulrahman.hardsubocr.core.OcrError.Fatal)
            t0 = SystemClock.elapsedRealtime()
            val again = engine.recognize(drawn(listOf("هل رأيت إلى أين ذهب؟", "نعم")))
            note("the next reading, its process started again: «${again.replace("\n", " ⏎ ")}» in ${SystemClock.elapsedRealtime() - t0} ms")

            // 4) the clip's subtitles, the job's own path
            val clip = File(ctx.filesDir, "clip_subs.mp4")
            if (clip.exists()) {
                val uri = Uri.fromFile(clip)
                val info = VideoProbe.probe(ctx, uri)
                class Seg(val start: Long, val end: Long, val png: ByteArray)
                val segs = ArrayList<Seg>()
                VideoScanner(
                    ctx, uri, info, RoiRect(0f, 0.70f, 1f, 1f), ScanParams.preset(SubLang.ARABIC, composite = false), 1, false,
                    VideoEngine.LETTERS, false, useRust = true, readText = false,
                    onLog = { }, onProgress = { _, _, _ -> },
                    onSegment = { s, e, img, _ ->
                        val b = Bitmap.createBitmap(img.argb, img.width, img.height, Bitmap.Config.ARGB_8888)
                        val bytes = try { AndroidImagePreparer.toJpeg(b) } finally { b.recycle() }
                        synchronized(segs) { segs.add(Seg(s, e, bytes)) }
                    }
                ).run { true }
                note("--- the clip: ${segs.size} subtitles found by the scanner")
                val preparer = AndroidImagePreparer(enhance = true, cropBand = false)
                var totalMs = 0L
                for (sg in segs.sortedBy { it.start }) {
                    val img = preparer.prepare(sg.png, "clip", EngineKind.LOCAL)
                    t0 = SystemClock.elapsedRealtime()
                    val raw = engine.recognize(PreparedImage(img.bytes, img.mime, img.width, img.height, "clip"))
                    val ms = SystemClock.elapsedRealtime() - t0
                    totalMs += ms
                    val text = Cleaner.clean(raw, CleanMode.EXACT)
                    note("%5.1f–%5.1f s  «%s»  %d ms".format(java.util.Locale.US, sg.start / 1e6, sg.end / 1e6, text.replace("\n", " ⏎ "), ms))
                }
                if (segs.isNotEmpty()) note("average ${totalMs / segs.size} ms a subtitle")
            } else note("no clip_subs.mp4: the clip part skipped")
            note(usage.summary() ?: "")
        }
        com.abdulrahman.hardsubocr.llm.LlmClient.releaseAll(ctx)
        note("released (the model's process ends)")

        // 5) the panel with the model in it, and the test pressed
        val s = (ctx.applicationContext as App).settings
        s.localModels = listOf(m)
        s.localModelId = m.id
        s.localRuntime = LocalRuntime.DEVICE
        s.engine = EngineKind.LOCAL
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            var vm: MainViewModel? = null
            scenario.onActivity { act ->
                val model = ViewModelProvider(act)[MainViewModel::class.java]
                vm = model
                act.enableEdgeToEdge()
                act.setContent {
                    AppTheme {
                        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                            Shell(model, Tab.EXTRACT, onTab = {}, onOpenRoi = {}, onOpenEditor = {})
                        }
                    }
                }
            }
            Thread.sleep(5000)
            shot("dev_L1_next_step")
            if (waitText("محرك القراءة")) {
                tapText("محرك القراءة")
                Thread.sleep(2500)
            }
            val dm = ctx.resources.displayMetrics
            repeat(2) { drag(dm.widthPixels * 0.5f to dm.heightPixels * 0.75f, dm.widthPixels * 0.5f to dm.heightPixels * 0.3f); Thread.sleep(700) }
            Thread.sleep(1200)
            shot("dev_L2_panel")
            inst.runOnMainSync { vm?.local?.runTest() }
            val end = SystemClock.elapsedRealtime() + 240_000
            while (SystemClock.elapsedRealtime() < end && (vm?.local?.testing != false || vm?.local?.test == null)) Thread.sleep(500)
            note("«تجربة النموذج» on the screen: ${vm?.local?.test?.text}")
            repeat(2) { drag(dm.widthPixels * 0.5f to dm.heightPixels * 0.75f, dm.widthPixels * 0.5f to dm.heightPixels * 0.35f); Thread.sleep(700) }
            Thread.sleep(1500)
            shot("dev_L3_test_result")
            assertTrue("the test failed: ${vm?.local?.test?.text}", vm?.local?.test?.ok == true)
        } finally {
            scenario.close()
        }
        note("✓ done")
    }

    // ------------------------------------------------------------------ the screen (as UiOnDeviceTest)

    private fun shot(name: String) {
        Thread.sleep(400)
        var b: Bitmap? = inst.uiAutomation.takeScreenshot()
        if (b == null) { Thread.sleep(700); b = inst.uiAutomation.takeScreenshot() }
        if (b != null) File(ctx.filesDir, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        note("shot $name: ${b != null}")
    }

    private fun touch(action: Int, down: Long, pts: List<Pair<Float, Float>>): MotionEvent {
        val props = Array(pts.size) { i -> MotionEvent.PointerProperties().apply { id = i; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val coords = Array(pts.size) { i -> MotionEvent.PointerCoords().apply { x = pts[i].first; y = pts[i].second; pressure = 1f; size = 1f } }
        return MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, pts.size, props, coords, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
    }

    private fun send(e: MotionEvent) { inst.uiAutomation.injectInputEvent(e, true); e.recycle() }

    private fun drag(from: Pair<Float, Float>, to: Pair<Float, Float>, steps: Int = 24) {
        val down = SystemClock.uptimeMillis()
        send(touch(MotionEvent.ACTION_DOWN, down, listOf(from)))
        for (k in 1..steps) {
            val f = k / steps.toFloat()
            send(touch(MotionEvent.ACTION_MOVE, down, listOf(from.first + (to.first - from.first) * f to from.second + (to.second - from.second) * f)))
            Thread.sleep(12)
        }
        send(touch(MotionEvent.ACTION_UP, down, listOf(to)))
    }

    private fun nodes(label: String): List<android.view.accessibility.AccessibilityNodeInfo> {
        val found = ArrayList<android.view.accessibility.AccessibilityNodeInfo>()
        fun walk(n: android.view.accessibility.AccessibilityNodeInfo?, depth: Int) {
            if (n == null || depth > 60) return
            if (n.text?.toString() == label || n.contentDescription?.toString() == label) found += n
            for (i in 0 until n.childCount) walk(n.getChild(i), depth + 1)
        }
        walk(inst.uiAutomation.apply { if (android.os.Build.VERSION.SDK_INT >= 34) clearCache() }.rootInActiveWindow, 0)
        return found
    }

    private fun waitText(label: String, ms: Long = 15_000): Boolean {
        val end = SystemClock.uptimeMillis() + ms
        while (SystemClock.uptimeMillis() < end) {
            if (nodes(label).isNotEmpty()) return true
            Thread.sleep(300)
        }
        note("«$label» did not come in $ms ms")
        return false
    }

    private fun tapText(label: String): Boolean {
        val r = android.graphics.Rect()
        val node = nodes(label).firstOrNull() ?: return false
        node.getBoundsInScreen(r)
        val p = r.exactCenterX() to r.exactCenterY()
        val down = SystemClock.uptimeMillis()
        send(touch(MotionEvent.ACTION_DOWN, down, listOf(p)))
        Thread.sleep(40)
        send(touch(MotionEvent.ACTION_UP, down, listOf(p)))
        return true
    }
}
