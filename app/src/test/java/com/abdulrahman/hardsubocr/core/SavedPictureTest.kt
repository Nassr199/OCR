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

    private val origin = SavedPicture.Origin(
        true, 1, listOf(Regions.Span(0.7f, 0.98f), Regions.Span(0.02f, 0.28f)), 1_351_017_000L, 1_353_728_375L,
        listOf(SavedPicture.Link(1_349_015_000L, true), SavedPicture.Link(1_347_000_000L, false)), 217..1062
    )
    private fun same(a: SavedPicture.Origin, b: SavedPicture.Origin) {
        assertEquals(a.copy(regions = emptyList()), b.copy(regions = emptyList()))
        assertEquals(a.regions.size, b.regions.size)
        for ((x, y) in a.regions.zip(b.regions)) { assertEquals(x.top, y.top, 1e-4f); assertEquals(x.bottom, y.bottom, 1e-4f) }
    }

    /** 3.0.60: the logos beside a line and that it is a text of the picture itself are known too; a picture of a version before has neither. */
    @Test fun carries_the_logos_beside_it() {
        val picture = jpeg(30_000); val fills = listOf(intArrayOf(12, 40, 210, 96), intArrayOf(0, 0, 60, 30))
        val saved = SavedPicture.with(picture, SavedPicture.Reading(jpeg(5_000, 2), inks), origin.copy(fills = fills))
        val got = SavedPicture.origin(saved)!!
        assertEquals(2, got.fills.size); for (i in 0..1) assertArrayEquals(fills[i], got.fills[i])
        assertEquals(origin.keep, got.keep); assertEquals(origin.links, got.links); assertEquals(false, got.onScreen)
        val text = SavedPicture.origin(SavedPicture.with(picture, null, origin.copy(region = 2, regions = origin.regions + Regions.SCREEN)))!!
        assertTrue(text.onScreen); assertTrue(text.fills.isEmpty())
        // as 3.0.59 wrote it: what it did not write is not there, and nothing of what follows is taken for it
        val with = SavedPicture.with(picture, SavedPicture.Reading(jpeg(5_000, 2), inks), origin)
        assertTrue(SavedPicture.origin(with)!!.fills.isEmpty())
    }

    /** What the video said of the line is there with what it is read from, or alone, and the head of the file is enough to know it. */
    @Test fun carries_what_its_video_said_of_it() {
        val picture = jpeg(30_000); val blend = jpeg(150_000, 2)
        val saved = SavedPicture.with(picture, SavedPicture.Reading(blend, inks), origin)
        same(origin, SavedPicture.origin(saved)!!); same(origin, SavedPicture.origin(saved.copyOf(SavedPicture.HEAD))!!)
        assertArrayEquals(blend, SavedPicture.of(saved)!!.jpeg); assertArrayEquals(picture, SavedPicture.bare(saved))
        val alone = SavedPicture.with(picture, null, origin.copy(byLetters = false, region = 0, regions = emptyList(), links = emptyList(), keep = null))
        val got = SavedPicture.origin(alone)!!
        assertEquals(false, got.byLetters); assertNull(got.keep); assertTrue(got.regions.isEmpty() && got.links.isEmpty())
        assertNull("nothing to read the line from but the picture", SavedPicture.of(alone)); assertArrayEquals(picture, SavedPicture.bare(alone))
        // nothing known
        assertNull(SavedPicture.origin(picture)); assertNull(SavedPicture.origin(ByteArray(3))); assertSame(picture, SavedPicture.with(picture, null, null))
        assertNull(SavedPicture.origin(SavedPicture.with(picture, SavedPicture.Reading(blend, inks))))
        assertNull(SavedPicture.origin(saved.copyOf(60)))
        // a picture edited since is still of the same line, and is read as it is now
        val changed = saved.copyOf(); changed[changed.size - 5] = (changed[changed.size - 5] + 1).toByte()
        assertNull(SavedPicture.of(changed)); same(origin, SavedPicture.origin(changed)!!)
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
