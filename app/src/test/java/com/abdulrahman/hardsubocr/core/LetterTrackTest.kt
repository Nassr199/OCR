package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3.0.21: the subtitle followed by its own letters. Synthetic frames only (no picture of a release here): light
 * letter strokes in a dark outline, over scenes that change behind them.
 */
class LetterTrackTest {
    private val w = 640
    private val h = 108
    private val f = 41_708L

    /** A scene: a grey gradient, or bands of another grey, or a scene of light shapes in dark lines. */
    private fun scene(kind: Int): IntArray = IntArray(w * h) { i ->
        val x = i % w; val y = i / w
        val g = when (kind) {
            0 -> 60 + x * 60 / w
            1 -> if ((y / 9) % 2 == 0) 95 else 75
            else -> if ((x / 37 + y / 23) % 2 == 0) 100 else 55
        }
        (0xFF shl 24) or (g shl 16) or (g shl 8) or g
    }

    /** Letters: tall and short strokes of [fill] in a 2-pixel dark outline, starting at [x0], line at [y0]. */
    private fun write(px: IntArray, x0: Int, y0: Int, strokes: List<Int>, fill: Int = 0xFFE8D8D8.toInt(), outline: Int = 0xFF101010.toInt()) {
        var x = x0
        for (hgt in strokes) {
            for (y in y0 - hgt - 2 until y0 + 2) for (xx in x - 2 until x + 6) if (y in 0 until h && xx in 0 until w) px[y * w + xx] = outline
            for (y in y0 - hgt until y0) for (xx in x until x + 4) if (y in 0 until h && xx in 0 until w) px[y * w + xx] = fill
            x += 12
        }
    }

    private val lineA = listOf(30, 14, 30, 14, 14, 30, 14, 22, 30, 14)
    private val lineB = listOf(14, 30, 30, 14, 22, 14, 30, 30)

    private fun frame(kind: Int, text: List<Int>?, x0: Int = 260): IntArray = scene(kind).also { if (text != null) write(it, x0, 90, text) }

    private fun run(frames: List<IntArray>, fu: Long = f): List<LetterTrack.Line> {
        val t = LetterTrack(w, h, 440_000L, fu)
        val out = ArrayList<LetterTrack.Line>()
        for ((n, px) in frames.withIndex()) out += t.push(n * fu, px, ClassicViews.engineLetters(px, w, h))
        out += t.finish(frames.size * fu)
        return out
    }

    /** 3.0.22: the GPU's stage (here its CPU twin) and [ClassicViews.lettersFromRoots] give [ClassicViews.letters]' own mask. */
    @Test
    fun letters_from_the_gpu_stage_are_the_letters() {
        val rnd = java.util.Random(7)
        var compared = 0
        for (k in 0 until 12) {
            val px = when (k % 3) {
                0 -> frame(k % 3, if (k % 2 == 0) lineA else lineB, 120 + k * 17)
                1 -> scene(2).also { write(it, 40, 60, lineA); write(it, 300, 100, lineB, 0xFFF0E060.toInt()) }
                else -> IntArray(w * h) { val g = 30 + rnd.nextInt(200); (0xFF shl 24) or (g shl 16) or ((g * 7 / 8) shl 8) or (g / 2) }
            }
            val want = ClassicViews.engineLetters(px, w, h)
            val got = ClassicViews.lettersFromRoots(ClassicViews.letterRoots(px, w, h), w, h)
            assertEquals("frame $k", want == null, got == null)
            if (want != null) { assertTrue("frame $k", want.contentEquals(got!!)); compared++ }
        }
        assertTrue(compared >= 8)
    }

    @Test
    fun one_line_over_a_scene_cut_is_one_line() {
        // 12 frames over one scene, 12 over another: the same letters
        val frames = List(12) { frame(0, lineA) } + List(12) { frame(2, lineA) }
        val lines = run(frames)
        assertEquals(1, lines.size)
        assertEquals(0L, lines[0].startUs)
        assertEquals(24 * f, lines[0].endUs)
    }

    @Test
    fun another_line_begins_where_the_first_ends() {
        val frames = List(4) { frame(1, null) } + List(10) { frame(0, lineA) } + List(10) { frame(0, lineB, 300) } + List(4) { frame(0, null) }
        val lines = run(frames)
        assertEquals(2, lines.size)
        assertEquals(4 * f, lines[0].startUs); assertEquals(14 * f, lines[0].endUs)
        assertEquals(14 * f, lines[1].startUs); assertEquals(24 * f, lines[1].endUs)
    }

    @Test
    fun letters_shown_for_fewer_frames_than_a_line_needs_are_no_line_and_a_flash_does_not_cut_one() {
        assertTrue(run(List(3) { frame(0, null) } + List(LetterTrack.CONFIRM - 1) { frame(0, lineA) } + List(3) { frame(0, null) }).isEmpty())
        // one white-out frame in the middle of a line: still one line
        val flash = List(8) { frame(0, lineA) } + listOf(IntArray(w * h) { -1 }) + List(8) { frame(0, lineA) }
        assertEquals(1, run(flash).size)
    }

    /**
     * 3.0.25: a live-action series: «أبي» under credits that faded in and out beside it came out in six pieces.
     * Text that fades in is no subtitle's coming: the stretch of «أبي» is one, its picture the whole area.
     */
    @Test
    fun a_credit_fading_in_beside_a_line_does_not_cut_it() {
        val frames = List(40) { n ->
            frame(0, lineA).also { px ->
                if (n in 4 until 30) {
                    val g = if (n < 16) 60 + (n - 4) * 15 else 232
                    write(px, 20, 90, lineB, (0xFF shl 24) or (g shl 16) or (g shl 8) or g)
                }
            }
        }
        val lines = run(frames)
        assertEquals(1, lines.size)
        assertEquals(0L, lines[0].startUs)
        assertEquals(40 * f, lines[0].endUs)
        // the picture is the whole area: the credit beside is in it, nothing blacked out
        assertTrue(lines[0].argb.size == w * h && lines[0].argb[60 * w + 30] != 0xFF000000.toInt())
    }

    /** 3.0.23: an advert scrolling across the bottom (it ended a 60 fps episode) never stays: no line. */
    @Test
    fun scrolling_text_is_no_line() {
        val fu = 16_667L
        val frames = List(60) { n -> frame(0, lineA, 600 - (n / 2) * 8) }
        assertTrue(run(frames, fu).isEmpty())
    }

    /** 3.0.23: a line needs 200 ms of the same letters at any frame rate: 5 frames at 24 fps, 12 at 60. */
    @Test
    fun at_60_fps_a_line_needs_the_same_time_not_the_same_frames() {
        val fu = 16_667L
        assertTrue(run(List(3) { frame(0, null) } + List(6) { frame(0, lineA) } + List(6) { frame(0, null) }, fu).isEmpty())
        val lines = run(List(3) { frame(0, null) } + List(14) { frame(0, lineA) } + List(8) { frame(0, null) }, fu)
        assertEquals(1, lines.size)
        assertEquals(3 * fu, lines[0].startUs)
        assertEquals(17 * fu, lines[0].endUs)
        // at 24 fps 4 frames (167 ms) are no line, 5 are one
        assertTrue(run(List(3) { frame(0, null) } + List(4) { frame(0, lineA) } + List(3) { frame(0, null) }).isEmpty())
        assertEquals(1, run(List(3) { frame(0, null) } + List(5) { frame(0, lineA) } + List(3) { frame(0, null) }).size)
    }

    /**
     * 3.0.25: white letters with a one-pixel grey outline over a white wall (a 720×400 fansub): at 70 the white ran
     * out through the outline into the wall and no letter was seen; a thin line darker than both sides is outline.
     */
    @Test
    fun white_letters_in_a_thin_grey_outline_over_a_white_wall_are_seen() {
        val px = IntArray(w * h) { 0xFFE1E1E1.toInt() }
        var x = 260
        for (hgt in lineA) {
            for (y in 90 - hgt - 1 until 91) for (xx in x - 1 until x + 5) px[y * w + xx] = 0xFF787878.toInt()
            for (y in 90 - hgt until 90) for (xx in x until x + 4) px[y * w + xx] = 0xFFF4F4F4.toInt()
            x += 12
        }
        assertTrue(ClassicViews.letters(px, w, h, byColour = false) == null)
        val m = ClassicViews.engineLetters(px, w, h)!!
        assertTrue(m.count { it != -1 } >= lineA.sum() * 4 * 9 / 10)
    }

    /**
     * 3.0.25: once the subtitles' alignment is known (centred, here), a shape of the scene that comes at once far
     * from it, taller than their letters, neither cuts the line on screen nor makes a picture of its own (a hand
     * and a sleeve moving above «أنا آكلها حسب الطبقات…» of a Lucky Star episode cut it in nine).
     */
    @Test
    fun a_shape_away_from_the_subtitles_alignment_neither_cuts_a_line_nor_makes_a_picture() {
        val shape = listOf(40, 40, 40)
        val learn = (0 until 7).flatMap { k -> List(16) { frame(0, if (k % 2 == 0) lineA else lineB, if (k % 2 == 0) 260 else 272) } + List(4) { frame(0, null) } } +
            List(12) { frame(0, null) }
        val test = List(30) { n -> frame(0, lineA).also { px -> if (n in 10 until 20) write(px, 20, 90, shape) } } +
            List(4) { frame(0, null) } + List(15) { frame(0, null).also { write(it, 20, 90, shape) } } + List(4) { frame(0, null) }
        val lines = run(learn + test)
        assertEquals(8, lines.size)
        val t0 = learn.size * f
        assertEquals(t0, lines[7].startUs)
        assertEquals(t0 + 30 * f, lines[7].endUs)
    }

    /**
     * 3.0.23: «ما..» (small shapes) said beside a larger shape of the scene that stayed on screen: an open line
     * holds only the letters that lie on its own, so the new ones begin a line of their own, on time, and the
     * stretch they are on screen in is one of its own.
     */
    @Test
    fun a_small_line_beside_a_shape_that_stays_begins_on_time() {
        val small = listOf(26, 14, 26)
        val frames = List(30) { n -> frame(0, lineB, 200).also { px -> if (n in 10 until 20) write(px, 330, 90, small) } }
        val lines = run(frames)
        // stretches: the shape alone, the shape and «ما..», the shape alone
        assertEquals(3, lines.size)
        assertEquals(10 * f, lines[1].startUs)
        assertEquals(20 * f, lines[1].endUs)
        assertTrue(lines[1].box[2] >= 330)
    }

    /**
     * 3.0.35: letters in a thin grey outline (a fansub's pink song lines) seen while the wall behind them is light;
     * over a mid-grey one the outline no longer parts them from it and no letter is seen, yet the letters' own
     * pixels never change: the line goes on to the frame they leave (Lucky Star: «الاستنتاج» over a moving dress
     * ended half a second early).
     */
    private fun greyOutlined(bg: Int, text: List<Int>?, x0: Int = 260): IntArray {
        val px = IntArray(w * h) { (0xFF shl 24) or (bg shl 16) or (bg shl 8) or bg }
        if (text != null) write(px, x0, 90, text, outline = 0xFF646464.toInt())
        return px
    }

    @Test
    fun a_line_the_scene_hides_lasts_until_its_letters_leave() {
        assertTrue(ClassicViews.engineLetters(greyOutlined(200, lineA), w, h) != null)
        assertTrue(ClassicViews.engineLetters(greyOutlined(130, lineA), w, h) == null)
        val frames = List(30) { greyOutlined(200, lineA) } + List(10) { greyOutlined(130, lineA) } + List(10) { greyOutlined(130, null) }
        val lines = run(frames)
        assertEquals(1, lines.size)
        assertEquals(0L, lines[0].startUs)
        assertEquals(40 * f, lines[0].endUs)
    }

    @Test
    fun other_letters_in_its_place_do_not_make_a_hidden_line_last() {
        // in the frames the line is not seen, other letters stand where it was: its own pixels changed, it ended
        val frames = List(30) { greyOutlined(200, lineA) } + List(10) { greyOutlined(130, lineB, 264) } + List(10) { greyOutlined(130, null) }
        val lines = run(frames)
        assertEquals(1, lines.size)
        assertEquals(30 * f, lines[0].endUs)
    }

    /** Seven centred lines over the light wall: the subtitles' alignment and size are known after them. */
    private val learnGrey = (0 until 7).flatMap { k ->
        List(16) { greyOutlined(200, if (k % 2 == 0) lineA else lineB, if (k % 2 == 0) 260 else 272) } + List(4) { greyOutlined(200, null) }
    } + List(12) { greyOutlined(200, null) }

    @Test
    fun once_the_alignment_is_known_a_line_on_it_still_lasts_while_hidden() {
        val frames = learnGrey + List(30) { greyOutlined(200, lineA) } + List(10) { greyOutlined(130, lineA) } + List(10) { greyOutlined(130, null) }
        val lines = run(frames)
        assertEquals(8, lines.size)
        val t0 = learnGrey.size * f
        assertEquals(t0, lines[7].startUs)
        assertEquals(t0 + 40 * f, lines[7].endUs)
    }

    /**
     * 3.0.35: a shape that came at once over the subtitles' centre but whose own centre lies off it (the edges of
     * desks above an A-Channel subtitle) is not kept on while unseen: it ends when it is no longer seen, as before.
     */
    @Test
    fun a_shape_off_the_alignment_does_not_last_while_hidden() {
        val frames = learnGrey + List(30) { greyOutlined(200, lineA, 300) } + List(10) { greyOutlined(130, lineA, 300) } + List(10) { greyOutlined(130, null) }
        val lines = run(frames)
        val t0 = learnGrey.size * f
        val last = lines.last()
        assertEquals(t0, last.startUs)
        assertEquals(t0 + 30 * f, last.endUs)
    }

    // ------------------------------------------------------------------ 3.0.51: how the subtitles are drawn

    private val fill = 0xFFE8D8D8.toInt()

    /** [n] letters, tall and short, centred on the picture with their foot at [y0]. */
    private fun say(px: IntArray, n: Int, y0: Int = 90, colour: Int = fill, letters: List<Int> = List(n) { k -> intArrayOf(30, 14, 22)[k % 3] }) =
        write(px, 320 - (n * 12 - 8) / 2, y0, letters, colour)
    private fun line(n: Int): IntArray = scene(0).also { say(it, n) }
    private fun empty(n: Int) = List(n) { scene(0) }

    /** Four centred lines of different lengths: how the subtitles are drawn is known after them. */
    private val spoken = listOf(10, 7, 12, 8).flatMap { n -> List(16) { line(n) } + empty(4) }

    /** The lines after those of [spoken], their times counted from its end, in frames. */
    private fun after(frames: List<IntArray>): List<Pair<Long, Long>> {
        val t0 = spoken.size * f
        return run(spoken + frames).filter { it.startUs >= t0 }.map { (it.startUs - t0) / f to (it.endUs - t0) / f }
    }

    /**
     * 3.0.51: a light shape of the scene that comes and goes while a line is on screen — in another colour, or in the
     * subtitles' own but shaded, or as thick as no letter of theirs — leaves it one line, with its own times (a collar, a
     * sock, a desk: 68 lines of a Lucky Star episode came out in pieces, some of them starting late).
     */
    @Test
    fun a_shape_of_the_scene_does_not_cut_a_line() {
        fun with(shape: (IntArray) -> Unit) = after(empty(2) + List(30) { n -> line(9).also { if (n in 10 until 20) shape(it) } } + empty(4))
        assertEquals(listOf(2L to 32L), with { say(it, 5, 45, 0xFFD0A060.toInt()) })
        assertEquals(listOf(2L to 32L), with { px ->
            // the subtitles' colour, light above and darker below
            say(px, 5, 45)
            for (i in px.indices) if (px[i] == fill && i / w < 50) { val g = 232 - (i / w - 15) * 3; px[i] = (0xFF shl 24) or (g shl 16) or ((g - 16) shl 8) or (g - 16) }
        })
        assertEquals(listOf(2L to 32L), with { px ->
            for (y in 18 until 46) for (x in 290 until 350) px[y * w + x] = 0xFF101010.toInt()
            for (y in 20 until 44) for (x in 292 until 348) px[y * w + x] = fill
        })
    }

    /** 3.0.51: the first line of a video is judged once the subtitles' look is known: a shape does not cut it either. */
    @Test
    fun the_first_line_waits_to_be_judged() {
        val first = List(30) { n -> line(9).also { if (n in 10 until 20) say(it, 5, 45, 0xFFD0A060.toInt()) } }
        val lines = run(first + empty(4) + spoken + empty(4))
        assertEquals(5, lines.size)
        assertEquals(0L, lines[0].startUs)
        assertEquals(30 * f, lines[0].endUs)
    }

    /** 3.0.51: a word of low letters only («نجت») is a line, and so is one letter tall as the subtitles' («لا»). */
    @Test
    fun a_short_word_is_a_line() {
        val low = List(12) { scene(0).also { say(it, 3, letters = listOf(13, 14, 13)) } }
        assertEquals(listOf(3L to 15L), after(empty(3) + low + empty(4)))
        val la = List(12) { scene(0).also { say(it, 2, letters = listOf(30, 28)) } }
        assertEquals(listOf(3L to 15L), after(empty(3) + la + empty(4)))
    }

    /** 3.0.51: a line of another speaker, in a colour not seen before, is a line. */
    @Test
    fun a_line_in_a_new_colour_is_a_line() {
        val other = List(14) { scene(0).also { say(it, 7, colour = 0xFFF0E040.toInt()) } }
        assertEquals(listOf(3L to 17L), after(empty(3) + other + empty(4)))
    }

    /** A second line over the first: the picture with both begins where it comes, and the first goes on after it. */
    @Test
    fun a_second_line_above_makes_a_picture_of_its_own() {
        val frames = List(40) { n -> line(9).also { if (n in 15 until 30) say(it, 7, 50) } }
        assertEquals(listOf(0L to 15L, 15L to 30L, 30L to 40L), after(frames + empty(4)))
    }

    /** 3.0.51: two lines on screen together for two frames only: the second begins where it comes. */
    @Test
    fun a_line_that_comes_as_another_leaves_begins_on_its_own_frame() {
        val frames = List(40) { n -> scene(0).also { if (n < 20) say(it, 9); if (n >= 18) say(it, 7, 50) } }
        assertEquals(listOf(0L to 18L, 18L to 40L), after(frames + empty(4)))
    }

    /** 3.0.51: the first frame of a line, blurred by the video's compression as after a scene cut, is its start all the same. */
    @Test
    fun a_blurred_first_frame_is_the_lines_start() {
        fun blur(px: IntArray): IntArray = IntArray(w * h) { i ->
            var g = 0; var n = 0
            for (dy in -2..2) for (dx in -2..2) { val x = i % w + dx; val y = i / w + dy; if (x in 0 until w && y in 0 until h) { g += (px[y * w + x] shr 16) and 255; n++ } }
            g /= n; (0xFF shl 24) or (g shl 16) or (g shl 8) or g
        }
        val soft = blur(line(9))
        assertEquals(listOf(3L to 24L), after(empty(3) + listOf(soft) + List(20) { line(9) } + empty(4)))
    }

    /** [n] letters at [alpha] of their strength over the scene: a line fading in or out. */
    private fun faded(n: Int, alpha: Float): IntArray {
        val a = scene(0); val b = line(n)
        fun mix(s: Int, i: Int) = (((a[i] shr s) and 255) * (1 - alpha) + ((b[i] shr s) and 255) * alpha).toInt() shl s
        return IntArray(w * h) { i -> (0xFF shl 24) or mix(16, i) or mix(8, i) or mix(0, i) }
    }

    /**
     * 3.0.51: subtitles that fade in and out, each after the other with no gap (a fansub's \fad): each its own line, from
     * when it shows to when it no longer does — they came out joined, cut or not at all.
     */
    @Test
    fun lines_that_fade_in_and_out_are_lines() {
        val sizes = listOf(10, 7, 12, 8, 11, 9)
        val frames = empty(4) + sizes.flatMap { n -> List(26) { k -> faded(n, minOf(1f, (k + 0.5f) / 6, (26 - k - 0.5f) / 5)) } } + empty(6)
        val lines = run(frames)
        assertEquals(sizes.size, lines.size)
        for ((k, l) in lines.withIndex()) {
            val from = 4 + 26L * k
            assertTrue("start of ${k + 1}: ${l.startUs / f - from}", l.startUs / f - from in 0..2)
            assertTrue("end of ${k + 1}: ${l.endUs / f - from - 26}", l.endUs / f - from - 26 in -2..0)
        }
    }

    /** 3.0.51: credits drawn as the subtitles are, but fading in, on their rows or beside them, never cut one. */
    @Test
    fun credits_in_the_subtitles_colour_do_not_cut_a_line() {
        val frames = List(60) { n ->
            line(9).also { px ->
                val g = if (n in 5 until 50) minOf(1f, (n - 4) / 10f) else 0f
                if (g > 0f) for (y0 in listOf(45, 90)) {
                    val was = px.copyOf()
                    write(px, 40, y0, centredLetters(8))
                    for (i in px.indices) if (px[i] != was[i]) {
                        fun mix(s: Int) = (((was[i] shr s) and 255) * (1 - g) + ((px[i] shr s) and 255) * g).toInt() shl s
                        px[i] = (0xFF shl 24) or mix(16) or mix(8) or mix(0)
                    }
                }
            }
        }
        assertEquals(listOf(2L to 62L), after(empty(2) + frames + empty(4)))
    }
    private fun centredLetters(n: Int) = List(n) { k -> intArrayOf(30, 14, 22)[k % 3] }

    /** 3.0.51: each line knows the frame before its first and its last, for times that hold in any player. */
    @Test
    fun a_line_knows_the_frames_around_it() {
        val l = run(empty(3) + List(12) { line(9) } + empty(6)).single()
        assertEquals(3 * f, l.startUs); assertEquals(2 * f, l.beforeUs)
        assertEquals(15 * f, l.endUs); assertEquals(14 * f, l.lastUs)
        assertTrue(l.shotUs in l.startUs..l.lastUs)
        // from the very first frame there is none before
        assertEquals(0L, run(List(12) { line(9) } + empty(6)).single().beforeUs)
    }

    /**
     * 3.0.51: for Google Lens and Vision a line comes with its frames laid over one another: its letters as they are, the
     * scene that changes behind them an even ground; and with how its letters are drawn. Asked for only: the lines are the
     * same with it and without.
     */
    @Test
    fun a_line_comes_with_its_frames_laid_over_one_another() {
        fun lines(on: Boolean): List<LetterTrack.Line> {
            // the scene behind the letters goes from dark to light, a step a frame
            val frames = empty(3) + List(30) { n -> IntArray(w * h) { val g = 60 + 4 * n; (0xFF shl 24) or (g shl 16) or (g shl 8) or g }.also { write(it, 260, 90, lineA) } } + empty(6)
            val t = LetterTrack(w, h, 440_000L, f); t.blendOn = on
            val out = ArrayList<LetterTrack.Line>()
            for ((n, px) in frames.withIndex()) out += t.push(n * f, px, ClassicViews.engineLetters(px, w, h))
            return out + t.finish(frames.size * f)
        }
        val l = lines(true).single(); val plain = lines(false).single()
        assertTrue(plain.blend == null)
        assertEquals(plain.startUs to plain.endUs, l.startUs to l.endUs)
        assertTrue(plain.argb.contentEquals(l.argb))
        val b = l.blend!!
        assertEquals("a letter's own colour", 0xFFE8D8D8.toInt(), b[80 * w + 261])
        assertEquals("its outline", 0xFF101010.toInt(), b[80 * w + 258])
        // the mean of the frames taken, one in 125 ms: near the middle of what the scene went through
        assertTrue("the scene: ${b[20 * w + 100] and 255}", (b[20 * w + 100] and 255) in 108..128)
        val q = l.inks.single()
        assertEquals(listOf(0xE8, 0xD8, 0xD8, 30), q.take(4))
        assertEquals(listOf(260, 60, 260 + 12 * 9 + 3, 89), q.drop(4))
    }

    /** 3.0.51: a line too short to lay its frames over one another has none; how it is drawn is known all the same. */
    @Test
    fun a_short_line_has_no_blend() {
        val t = LetterTrack(w, h, 440_000L, f); t.blendOn = true
        val out = ArrayList<LetterTrack.Line>()
        val frames = empty(3) + List(6) { frame(0, lineA) } + empty(8)
        for ((n, px) in frames.withIndex()) out += t.push(n * f, px, ClassicViews.engineLetters(px, w, h))
        val l = (out + t.finish(frames.size * f)).single()
        assertTrue(l.blend == null)
        assertEquals(1, l.inks.size)
    }

    /**
     * A further region ([LetterTrack.fewLines]): bright leaves closed in by the dark between them stand there before the
     * first word comes, and others in their place after a cut: the word is one line, from its first frame to its last.
     */
    @Test
    fun in_a_further_region_leaves_neither_cut_a_word_nor_make_a_picture() {
        val leaves = intArrayOf(rgb(196, 214, 92), rgb(118, 188, 104), rgb(232, 226, 158), rgb(86, 150, 78))
        fun forest(seed: Int): IntArray = IntArray(w * h) { rgb(22, 34, 20) }.also { px ->
            val r = java.util.Random(seed.toLong())
            for (k in 0 until 26) {
                val x0 = 8 + k * 24 + r.nextInt(6); val y0 = 4 + r.nextInt(60); val wide = 6 + r.nextInt(7); val high = 14 + r.nextInt(18)
                for (y in y0 until minOf(h, y0 + high)) for (x in x0 until minOf(w, x0 + wide)) px[y * w + x] = leaves[(k + seed) % 4]
            }
        }
        fun lines(further: Boolean): List<LetterTrack.Line> {
            val word = listOf(30, 14, 22, 30, 14)
            val frames = List(8) { forest(1) } + List(12) { forest(1).also { write(it, 292, 100, word) } } +
                List(12) { forest(2).also { write(it, 292, 100, word) } } + List(10) { forest(2) }
            val t = LetterTrack(w, h, 440_000L, f).also { it.fewLines = further }
            val out = ArrayList<LetterTrack.Line>()
            for ((n, px) in frames.withIndex()) out += t.push(n * f, px, ClassicViews.engineLetters(px, w, h))
            return out + t.finish(frames.size * f)
        }
        val got = lines(true)
        assertEquals(listOf(8 * f to 32 * f), got.map { it.startUs to it.endUs })
        // in the first region, where most of a video's lines are, nothing is left out before the subtitles' look is known
        assertTrue(lines(false).size > 1)
    }
    private fun rgb(r: Int, g: Int, b: Int) = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    /**
     * 3.0.63: in a poor picture the scene tinges the letters, and a line of a few tones more or less began a look of its own; when the two
     * had come to nearly one colour, the letters of one line went to the one and to the other, and it was seen in halves or not at all.
     */
    @Test
    fun letters_tinged_by_the_scene_are_of_one_look() {
        fun tone(r: Int) = (0xFF shl 24) or (r shl 16) or (0xCA shl 8) or 0xDE
        val frames = ArrayList<IntArray>()
        for ((k, r) in listOf(0xEA, 0xEA, 0xEA, 0xEA, 0xF6, 0xF6, 0xF6, 0xF1, 0xF1, 0xF1, 0xF1, 0xF1, 0xEA, 0xEA).withIndex()) { val n = 6 + k * 5 % 11; repeat(16) { frames += scene(0).also { px -> say(px, n, colour = tone(r)) } }; frames += empty(4) }
        val t0 = frames.size * f; val n = 12; val hs = List(n) { k -> intArrayOf(30, 14, 22)[k % 3] }; val x0 = 320 - (n * 12 - 8) / 2
        // every other letter of this one is a tone further
        repeat(20) { frames += scene(0).also { px -> for ((k, h0) in hs.withIndex()) write(px, x0 + 12 * k, 90, listOf(h0), tone(if (k % 2 == 0) 0xEA else 0xF6)) } }
        val l = run(frames).single { it.startUs >= t0 }
        assertEquals(t0 to frames.size * f, l.startUs to l.endUs); assertEquals(1, l.inks.size); assertEquals(n, l.letters.sumOf { it.size }); assertTrue(l.own)
    }

    /** 3.0.63: a short word whose outline the film's coding hides for a few frames, right after it came, is a line from its first frame on. */
    @Test
    fun a_word_read_late_begins_where_it_came() {
        val frames = spoken + empty(6) + List(30) { scene(0).also { say(it, 3) } } + empty(6); val t0 = spoken.size
        val t = LetterTrack(w, h, 440_000L, f); val out = ArrayList<LetterTrack.Line>()
        for ((n, px) in frames.withIndex()) out += t.push(n * f, px, ClassicViews.engineLetters(if (n - t0 in 8 until 12) scene(0) else px, w, h))
        out += t.finish(frames.size * f)
        assertEquals(listOf(6L to 36L), out.filter { it.startUs >= t0 * f }.map { it.startUs / f - t0 to it.endUs / f - t0 })
    }

    /** 3.0.63: the first line of a song, in letters of another look that are not even, waits for the next ones: they tell that it is a line as they are. */
    @Test
    fun the_first_line_of_another_look_is_told_by_the_next() {
        val rose = rgb(0xE0, 0x88, 0xB8)
        fun uneven(n: Int) = List(20) { scene(0).also { px -> say(px, n, colour = rose); for (i in px.indices) if (px[i] == rose) { val d = i / w % 4 * 18; px[i] = rgb(0xE0 - d, 0x88 - d, 0xB8 - d) } } } + empty(4)
        val many = spoken + spoken + spoken; val t0 = many.size
        fun lines(frames: List<IntArray>) = run(many + frames).filter { it.startUs >= t0 * f }.map { it.startUs / f - t0 to it.endUs / f - t0 }
        assertEquals(listOf(4L to 24L, 28L to 48L, 52L to 72L), lines(empty(4) + uneven(9) + uneven(7) + uneven(11)))
        // by itself it may be anything
        assertEquals(emptyList<Pair<Long, Long>>(), lines(empty(4) + uneven(9)))
    }
}
