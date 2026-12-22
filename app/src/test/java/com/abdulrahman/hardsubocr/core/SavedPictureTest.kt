package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SavedPictureTest {
    /** The head of a JPEG (its JFIF segment), and [n] bytes that stand for the rest. */
    private fun jpeg(n: Int, seed: Int = 1): ByteArray {
        val head = byteArrayOf(-1, -40, -1, -32, 0, 16, 74, 70, 73, 70, 0, 1, 1, 0, 0, 1, 0, 1, 0, 0)
        val rest = ByteArray(n).also { java.util.Random(seed.toLong()).nextBytes(it) }
        return head + byteArrayOf(-1, -37) + rest
    }
    private val inks = listOf(intArrayOf(240, 238, 239, 42, 610, 120, 905, 171), intArrayOf(219, 141, 149, 40, -3, 0, 2999, 1080))

    @Test fun carries_what_its_line_is_read_from() {
        for (n in intArrayOf(10, 60_000, 65_600, 131_072, 400_000)) {
            val picture = jpeg(30_000); val blend = jpeg(n, 2)
            val saved = SavedPicture.with(picture, SavedPicture.Reading(blend, inks))
            val got = SavedPicture.of(saved)!!
            assertArrayEquals(blend, got.jpeg)
            assertEquals(2, got.inks.size); for (i in 0..1) assertArrayEquals(inks[i], got.inks[i])
            // everything else sees the same picture, and an engine that reads it as it is gets it as it was
            assertArrayEquals(picture, SavedPicture.bare(saved))
            assertArrayEquals(picture.copyOf(20), saved.copyOf(20))
        }
    }

    @Test fun a_picture_without_it_is_as_it_is() {
        val picture = jpeg(5_000)
        assertNull(SavedPicture.of(picture)); assertSame(picture, SavedPicture.bare(picture))
        assertNull(SavedPicture.of(ByteArray(0))); assertNull(SavedPicture.of(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)))
        val png = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10); assertSame(png, SavedPicture.with(png, SavedPicture.Reading(jpeg(9), inks)))
    }

    @Test fun a_picture_changed_since_is_read_as_it_is_now() {
        val saved = SavedPicture.with(jpeg(30_000), SavedPicture.Reading(jpeg(90_000, 2), inks))
        val changed = saved.copyOf(); changed[changed.size - 5] = (changed[changed.size - 5] + 1).toByte()
        assertNull(SavedPicture.of(changed))
        // a part of it lost on the way
        assertNull(SavedPicture.of(saved.copyOf(20_000)))
        assertTrue(SavedPicture.of(saved) != null)
    }
}
