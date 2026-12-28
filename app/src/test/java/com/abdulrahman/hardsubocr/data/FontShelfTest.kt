package com.abdulrahman.hardsubocr.data

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import androidx.test.core.app.ApplicationProvider
import com.abdulrahman.hardsubocr.core.AssFonts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors

/**
 * 3.0.59: the fonts brought to the app and those inside a script. The file a face was made of is read by it as long as it is drawn
 * with: written over under it, the program ends (SIGBUS), and that of these tests with it.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class FontShelfTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Context>()
    private val file by lazy { listOf(System.getenv("HSOCR_PHONE_FONTS"), "/usr/share/fonts").filterNotNull().flatMap { File(it).walkTopDown().toList() }.firstOrNull { it.name in setOf("Roboto-Regular.ttf", "DejaVuSans.ttf") } }
    private fun wide(t: Typeface, size: Float) = Paint().apply { typeface = t; textSize = size }.measureText("Hamburgefonts 0123456789")

    @Test fun `one face of a script's font, whoever asks for it and however many at once`() {
        assumeTrue(file != null)
        val shelf = FontShelf(ctx).apply { FontShelf.phones = emptyList(); ready() }
        shelf.script(AssFonts.with(null, listOf("a_0.ttf" to file!!.readBytes())) { _, _ -> false })
        val pool = Executors.newFixedThreadPool(8)
        try {
            var last: Typeface? = null
            for (turn in 0 until 40) {
                val font = shelf.inside.single()
                val go = CountDownLatch(1)
                val all = (0 until 8).map { k -> pool.submit(Callable { go.await(); shelf.face(font)!!.also { wide(it, 10f + turn * 8 + k) } }) }
                go.countDown()
                val faces = all.map { it.get() }
                faces.forEach { assertSame(faces[0], it) }
                // (the one before is still drawn with somewhere)
                last?.let { assertNotSame(it, faces[0]); assertTrue(wide(it, 300f + turn) > 0f) }
                last = faces[0]
                // read anew: another script with a font of that name
                shelf.script(null); shelf.script(AssFonts.with(null, listOf("a_0.ttf" to file!!.readBytes())) { _, _ -> false })
            }
        } finally { pool.shutdownNow() }
        assertEquals("nothing is left behind", emptyList<String>(), ctx.cacheDir.list().orEmpty().filter { it.startsWith("font") })
    }

    @Test fun `a font brought again while it is in use`() {
        assumeTrue(file != null)
        val shelf = FontShelf(ctx).apply { FontShelf.phones = emptyList() }
        val data = file!!.readBytes()
        val name = shelf.add(data)!!.first()
        val first = shelf.face(shelf.find(name)!!)!!
        val pool = Executors.newFixedThreadPool(4)
        try {
            val reads = (0 until 3).map { k -> pool.submit(Callable { for (s in 1..400) assertTrue(wide(first, 5f + s + k * 0.25f) > 0f) }) }
            for (k in 0 until 60) assertNotNull(shelf.add(data))
            reads.forEach { it.get() }
        } finally { pool.shutdownNow() }
        assertEquals(1, shelf.added.size); assertEquals(1, File(ctx.filesDir, "fonts").list()!!.size)
        shelf.remove(shelf.added.single()); assertTrue(shelf.added.isEmpty()); assertTrue(wide(first, 12f) > 0f)
        assertEquals("not a font", null, shelf.add(ByteArray(4_000)))
        assertEquals(0, File(ctx.filesDir, "fonts").list()!!.size)
    }
}
