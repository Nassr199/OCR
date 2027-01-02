package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.0.51: several regions of one video: where each is, and their lines in one subtitle. */
class RegionsTest {
    private val bottom = Regions.Span(0.70f, 0.98f)
    private val top = Regions.Span(0.02f, 0.28f)
    private val middle = Regions.Span(0.36f, 0.62f)

    private fun e(a: Long, b: Long, t: String) = SubEntry(a, b, t)

    @Test
    fun topIsAboveAnother() {
        assertFalse(Regions.atTop(listOf(bottom), 0))
        // 3.0.52: one region alone is the top when all of it is in the upper half
        assertTrue(Regions.atTop(listOf(top), 0))
        assertFalse(Regions.atTop(listOf(Regions.Span(0f, 0.7f)), 0))
        assertFalse(Regions.atTop(listOf(Regions.Span(0f, 1f)), 0))
        assertFalse(Regions.atTop(listOf(middle), 0))
        assertTrue(Regions.atTop(listOf(bottom, top), 1))
        assertFalse(Regions.atTop(listOf(bottom, top), 0))
        // the order they were made in does not matter
        assertTrue(Regions.atTop(listOf(top, bottom), 0))
        assertFalse(Regions.atTop(listOf(bottom, middle), 1))
        // the whole picture is not its top
        assertFalse(Regions.atTop(listOf(bottom, Regions.Span(0f, 1f)), 1))
    }

    /** A picture's name keeps its place in whole pixels; the regions are shares of the height. */
    @Test
    fun aPicturesPlaceIsItsRegions() {
        val all = listOf(top, middle, bottom)
        for ((n, r) in all.withIndex()) {
            val y = (r.top * 720).toInt(); val name = FrameComposite.vsfFileName(0, 900, 0, y, 1280, (r.bottom * 720).toInt() - y, 1280, 720, "jpeg")
            assertEquals(n, Regions.nearest(all, Timestamps.parseVsfPlace(name)!!))
        }
    }

    @Test
    fun aNewRegionGoesWhereThereIsRoom() {
        assertEquals(top, Regions.place(listOf(bottom)))
        assertEquals(bottom, Regions.place(listOf(top)))
        assertEquals(middle, Regions.place(listOf(bottom, top)))
        assertEquals(top, Regions.place(listOf(Regions.Span(0f, 1f))))
    }

    @Test
    fun linesOfTwoRegionsKeepTheirTimes() {
        val main = listOf(e(1000, 5000, "السطر الأول"), e(6000, 8000, "السطر الثاني"))
        val second = listOf(e(2000, 7000, "شخصية ثانية"))
        val r = Regions.together(listOf(Regions.Lines(main), Regions.Lines(second, Regions.TOP)))
        assertEquals(listOf(e(1000, 5000, "السطر الأول"), e(2000, 7000, "{\\an8}شخصية ثانية"), e(6000, 8000, "السطر الثاني")), r)
        // without the mark when it is off
        assertEquals("شخصية ثانية", Regions.together(listOf(Regions.Lines(main), Regions.Lines(second)))[1].text)
    }

    @Test
    fun atTheSameTimeTheFirstRegionComesFirst() {
        val r = Regions.together(listOf(Regions.Lines(listOf(e(1000, 2000, "أسفل"))), Regions.Lines(listOf(e(1000, 2000, "أعلى")), Regions.TOP)))
        assertEquals(listOf("أسفل", "{\\an8}أعلى"), r.map { it.text })
    }

    @Test
    fun aLineReadInTwoCrossingRegionsIsOne() {
        val main = listOf(e(1000, 5000, "نفس السطر"))
        val r = Regions.together(listOf(Regions.Lines(main), Regions.Lines(listOf(e(1040, 5000, "نفس السطر"), e(9000, 9900, "نفس السطر")), Regions.TOP)))
        assertEquals(listOf(e(1000, 5000, "نفس السطر"), e(9000, 9900, "{\\an8}نفس السطر")), r)
        // the same words twice in one region are two lines of it
        val twice = listOf(e(1000, 2000, "لا"), e(1500, 2500, "لا"))
        assertEquals(twice, Regions.together(listOf(Regions.Lines(twice), Regions.Lines(emptyList(), Regions.TOP))))
    }

    /** 3.0.61: each with its own mark: the lines of a region at the top, and the texts of the picture itself. */
    @Test
    fun theTextsOfThePictureHaveAMarkOfTheirOwn() {
        val r = Regions.together(listOf(Regions.Lines(listOf(e(1000, 5000, "حوار"))), Regions.Lines(listOf(e(2000, 7000, "شخصية ثانية")), Regions.TOP), Regions.Lines(listOf(e(2500, 6000, "يتبع"), e(1000, 5000, "حوار")), Regions.MIDDLE)))
        assertEquals(listOf("حوار", "{\\an8}شخصية ثانية", "{\\an5}يتبع"), r.map { it.text })
        // three places: none is over another in time at its own
        assertTrue(r.indices.none { SubEdit.Flag.OVERLAP in SubEdit.flags(r, it) })
    }

    @Test
    fun marksOfTheTop() {
        assertTrue(Regions.isTop("{\\an8}نص"))
        assertTrue(Regions.isTop("{\\fad(100,0)\\an7}نص"))
        assertFalse(Regions.isTop("{\\an2}نص"))
        assertFalse(Regions.isTop("نص {\\an8}"))
        assertFalse(Regions.isTop("{\\i1}نص {\\an8}"))
        assertFalse(Regions.isTop(""))
        // 3.0.61: the picture's own texts, in the middle
        assertFalse(Regions.isTop("{\\an5}نص")); assertEquals(Regions.Place.MIDDLE, Regions.placeOf("{\\an5}نص")); assertEquals(Regions.Place.BOTTOM, Regions.placeOf("نص")); assertEquals(Regions.Place.BOTTOM, Regions.placeOf("{\\an2}نص"))
        // a mark already there is not written twice
        val r = Regions.together(listOf(Regions.Lines(emptyList()), Regions.Lines(listOf(e(0, 1000, "{\\an8}نص")), Regions.TOP)))
        assertEquals("{\\an8}نص", r[0].text)
    }

    @Test
    fun placeOfAPictureByItsName() {
        val name = FrameComposite.vsfFileName(12_345, 15_000, 25, 504, 1229, 201, 1280, 720, "jpeg")
        // (3.0.64: its end is the subtitle's, when the first frame without it is shown)
        assertEquals(12_345L to 15_000L, Timestamps.parseVsfName(name))
        val p = Timestamps.parseVsfPlace(name)!!
        assertEquals(0.70f, p.top, 0.001f)
        assertEquals(705f / 720, p.bottom, 0.001f)
        // VideoSubFinder's own, and names without a place
        assertEquals(Regions.Span(0.5f, 1f), Timestamps.parseVsfPlace("0_00_10_000__0_00_12_000_0000003601280036012800720.png"))
        assertNull(Timestamps.parseVsfPlace("0_00_10_000__0_00_12_000.png"))
        assertNull(Timestamps.parseVsfPlace("صورة.png"))
    }

    @Test
    fun linesAtTwoPlacesDoNotOverlap() {
        val list = listOf(e(0, 10_000, "السطر الأول"), e(2000, 6000, "{\\an8}شخصية ثانية"), e(8000, 12_000, "السطر الثاني"), e(12_500, 14_000, "السطر الثالث"))
        assertFalse(SubEdit.Flag.OVERLAP in SubEdit.flags(list, 1))
        // with the line before it at its own place
        assertTrue(SubEdit.Flag.OVERLAP in SubEdit.flags(list, 2))
        assertFalse(SubEdit.Flag.OVERLAP in SubEdit.flags(list, 3))
    }

    /**
     * A further region across the picture is followed by its middle: a logo at a side is there when no one talks, and
     * changes by itself. One drawn at a side is followed whole, as the first region always is.
     */
    @Test
    fun a_further_region_is_followed_by_the_middle_of_the_picture() {
        assertEquals(170 until 830, Regions.middle(0f, 1f, 1000))
        // its own columns: the picture's 17 % is the region's 8.75 % when it begins at 10 % and is 80 % wide
        assertEquals(88 until 913, Regions.middle(0.1f, 0.9f, 1000))
        assertEquals("narrower than the sides", 0 until 1000, Regions.middle(0.2f, 0.8f, 1000))
        assertEquals("at one side", null, Regions.middle(0f, 0.4f, 1000))
        assertEquals(null, Regions.middle(0.5f, 1f, 1000))
        val ink = 0xFF000000.toInt()
        val mask = IntArray(20) { ink }
        assertTrue(Regions.only(mask, 10, null) === mask)
        assertEquals(null, Regions.only(null, 10, 2 until 8))
        val kept = Regions.only(mask, 10, 2 until 8)!!
        assertEquals((0 until 20).map { if (it % 10 in 2..7) ink else -1 }, kept.toList())
    }

    /** Letters (30 high, their foot on row 79) from [from] to [to] of a picture 720×120, a word and a space in turn. */
    private fun letters(px: IntArray, from: Int, to: Int) {
        fun fill(x0: Int, y0: Int, x1: Int, y1: Int, c: Int) { for (y in y0..y1) for (x in x0..x1) px[y * 720 + x] = c }
        var x = from; var n = 0
        while (x + 5 <= to) {
            fill(x - 2, 48, x + 7, 81, 0xFF202020.toInt()); fill(x, 50, x + 5, 79, 0xFFF0F0F0.toInt())
            x += if (++n % 4 == 0) 30 else 14
        }
    }

    /** A logo beside the line is not read with it, whether the line ends inside the columns it was followed by or goes on past them. */
    @Test
    fun a_logo_is_not_read_with_the_line() {
        val keep = Regions.middle(0f, 1f, 720)!!
        fun read(from: Int, to: Int): Triple<IntArray, IntArray, IntArray> {
            val alone = IntArray(720 * 120) { 0xFF5A78A0.toInt() }; letters(alone, from, to)
            val px = alone.copyOf(); letters(px, 690, 710)
            val box = intArrayOf(240, 240, 240, 30, maxOf(from, keep.first), 50, minOf(to, keep.last), 79)
            return Triple(alone, px, Regions.cleared(px, 720, listOf(box), keep))
        }
        for ((from, to) in listOf(240 to 480, 84 to 636)) {
            val (alone, _, got) = read(from, to)
            for (y in 0 until 120) {
                for (x in from - 2..to + 2) assertEquals("$x,$y of a line from $from to $to", alone[y * 720 + x], got[y * 720 + x])
                for (x in 685 until 720) assertEquals("the logo at $x,$y", 0xFF808080.toInt(), got[y * 720 + x])
            }
        }
        // a line seen further to one side than to the other: a part of it may not have been seen, and nothing is taken away
        val (_, px, got) = read(84, 420)
        assertTrue(px === got)
    }

    /** 3.0.60: a region whose dark lines are followed too is there twice and is one place; 3.0.61: the picture's own texts are at the top never: that is for a region set there. */
    @Test
    fun a_region_twice_is_one_place_and_the_pictures_texts_are_not_at_the_top() {
        val low = Regions.Span(0.7f, 0.98f); val high = Regions.Span(0.02f, 0.28f); val s = Regions.SCREEN
        assertEquals(listOf(false, false, false), List(3) { Regions.atTop(listOf(low, low, s), it) })
        assertEquals(listOf(false, true, false, true, false), List(5) { Regions.atTop(listOf(low, high, low, high, s), it) })
        // a region in the lower half alone is not at the top because texts are looked for too
        assertEquals(false, Regions.atTop(listOf(low, s), 0)); assertEquals(true, Regions.atTop(listOf(high, s), 0))
    }

    /** 3.0.60: a logo beside a line is filled in from what is at its sides, up to the line's own letters and never over them. */
    @Test
    fun a_logo_beside_a_line_is_filled_in() {
        val w = 200; val h = 60; val row = intArrayOf(240, 240, 240, 20, 90, 20, 190, 45)
        assertEquals(listOf(listOf(7, 17, 53, 43)), Regions.fills(w, h, listOf(intArrayOf(10, 20, 50, 40)), listOf(row)).map { it.toList() })
        // it reaches to the line: up to its first letter
        assertEquals(listOf(listOf(7, 17, 89, 43)), Regions.fills(w, h, listOf(intArrayOf(10, 20, 88, 40)), listOf(row)).map { it.toList() })
        // in the line itself: left as it is
        assertTrue(Regions.fills(w, h, listOf(intArrayOf(100, 20, 140, 40)), listOf(row)).isEmpty())
        val px = IntArray(w * h) { i -> if (i % w in 10..50 && i / w in 20..40) -1 else if (i % w < 30) 0xFF204060.toInt() else 0xFF406080.toInt() }
        val out = Regions.filled(px, w, listOf(intArrayOf(7, 17, 53, 43)))
        for (y in 0 until h) for (x in 0 until w) {
            val c = out[y * w + x]
            if (x in 7..53 && y in 17..43) assertTrue((c shr 16 and 255) in 0x20..0x40 && (c and 255) in 0x60..0x80) else assertEquals(px[y * w + x], c)
        }
        assertTrue(Regions.filled(px, w, emptyList()) === px)
        // a logo known by several boxes, one inside another: none is filled in from the logo's own letters
        val two = Regions.filled(px, w, listOf(intArrayOf(7, 17, 53, 43), intArrayOf(30, 25, 45, 35), intArrayOf(48, 25, 60, 35)))
        assertTrue((25..35).all { y -> (7..60).all { x -> (two[y * w + x] shr 16 and 255) in 0x20..0x40 } })
    }

    /** 3.0.60: where a picture was cut is told by its name. */
    @Test
    fun the_place_of_a_picture_is_in_its_name() {
        val name = FrameComposite.vsfFileName(1_000, 2_500, 64, 412, 512, 96, 640, 480, "jpeg")
        assertEquals(name, listOf(64, 412, 512, 96), Timestamps.parseVsfBox(name)!!.toList())
        assertEquals(null, Timestamps.parseVsfBox("0_00_01_000__0_00_02_500.jpeg"))
    }
}
