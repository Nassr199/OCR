package com.abdulrahman.hardsubocr.core

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * 3.0.48: no subtitle is lost to a passing problem. An AI engine's empty answer is read once more
 * (Gemini 4 Hydrogen answered nothing for one real subtitle in two readings of three); a picture that
 * failed is read once more after every picture had its turn; the classic engines are not read twice.
 */
class PipelineRereadTest {

    /** An engine answering from a script per picture: each call takes the next answer, the last one repeats. */
    private class Scripted(override val kind: EngineKind, private val script: Map<String, List<() -> String>>) : OcrEngine {
        override val cacheId = "test"
        val calls = ConcurrentHashMap<String, AtomicInteger>()
        override suspend fun recognize(image: PreparedImage): String {
            val n = calls.getOrPut(image.name) { AtomicInteger() }.getAndIncrement()
            val answers = script.getValue(image.name)
            return answers[minOf(n, answers.size - 1)]()
        }
    }

    private fun item(name: String, at: Long) = OcrItem(name, name, at, at + 1000) { ByteArray(1) }

    private fun run(engine: OcrEngine, vararg names: String): OcrPipeline {
        val p = OcrPipeline(
            engine = engine,
            preparer = { b, n, _ -> PreparedImage(b, "image/png", 1, 1, n) },
            cleanMode = CleanMode.EXACT,
            stripDiacritics = false,
            concurrency = 2,
            retry = RetryPolicy(maxRetries = 0),
            secondPassPauseMs = 0
        )
        runBlocking {
            val ch = Channel<OcrItem>(Channel.UNLIMITED)
            names.forEachIndexed { i, n -> ch.trySend(item(n, i * 2000L)) }
            ch.close()
            p.run(ch)
        }
        return p
    }

    private fun fail(): String = throw OcrError.Failed("الخدمة مزدحمة")

    @Test
    fun emptyAiAnswerIsReadAgain() {
        val e = Scripted(EngineKind.OPENROUTER, mapOf("a" to listOf({ "" }, { "مرحبا" }), "b" to listOf({ "" })))
        val p = run(e, "a", "b")
        assertEquals(listOf("مرحبا"), p.results.map { it.text })
        assertEquals(2, e.calls.getValue("a").get())
        assertEquals(2, e.calls.getValue("b").get()) // a picture with no subtitle costs one more reading, no more
        assertEquals(2, p.stats.reread.get())
        assertEquals(1, p.stats.rereadFound.get())
        assertEquals(1, p.stats.empty.get())
    }

    @Test
    fun classicEnginesAreNotReadTwice() {
        for (kind in listOf(EngineKind.LENS, EngineKind.VISION, EngineKind.LOCAL)) {
            val e = Scripted(kind, mapOf("a" to listOf({ "" }, { "مرحبا" })))
            val p = run(e, "a")
            assertEquals(kind.name, 1, e.calls.getValue("a").get())
            assertEquals(0, p.stats.reread.get())
        }
    }

    @Test
    fun failedPictureIsReadAgainAtTheEnd() {
        val e = Scripted(EngineKind.GEMINI, mapOf("a" to listOf(::fail, { "أهلا" }), "b" to listOf({ "مرحبا" })))
        val p = run(e, "a", "b")
        assertEquals(setOf("أهلا", "مرحبا"), p.results.map { it.text }.toSet())
        assertTrue(p.failures.isEmpty())
        assertEquals(0, p.stats.failed.get())
        assertEquals(2, p.stats.ok.get())
        assertEquals(2, p.stats.processed.get()) // progress never counts a picture twice
        assertEquals(1, p.stats.secondPass.get())
        assertEquals(1, p.stats.secondPassOk.get())
    }

    @Test
    fun secondPassStopsWhenTheServiceStillRefuses() {
        val names = (1..6).map { "p$it" }.toTypedArray()
        val e = Scripted(EngineKind.OPENROUTER, names.associateWith { listOf(::fail) })
        val p = run(e, *names)
        assertEquals(6, p.failures.size)
        assertEquals(6, p.stats.failed.get())
        assertEquals(6, p.stats.processed.get())
        val total = e.calls.values.sumOf { it.get() }
        assertTrue("second pass read $total pictures", total in 9..10) // 6 + 3 (+1 already started by the other worker)
    }

    @Test
    fun lensFailureIsAlsoReadAgain() {
        val e = Scripted(EngineKind.LENS, mapOf("a" to listOf(::fail, { "مرحبا" })))
        val p = run(e, "a")
        assertEquals(listOf("مرحبا"), p.results.map { it.text })
        assertEquals(0, p.stats.failed.get())
    }
}
