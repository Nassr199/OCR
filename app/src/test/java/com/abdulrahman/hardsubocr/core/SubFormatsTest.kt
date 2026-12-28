package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3.0.36: Subtitle Edit's own tests of its ASSA and WebVTT formats (tests/libse/SubtitleFormats:
 * AdvancedSubStationAlphaTest, Assa/AssaTimeCodes, Assa/AssaLineBreakToSrtTest, WebVttTest), on
 * the ports. The Apple TV sample file of Subtitle Edit's tests is not copied: its STYLE block is, with
 * lines of our own.
 */
class SubFormatsTest {
    private val nl = "\n"
    private val standardEventsFormatLine = "Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text"

    private fun headerWithEventsFormat(formatLine: String) = "[Script Info]\r\n" +
        "ScriptType: v4.00+\r\n" +
        "\r\n" +
        "[V4+ Styles]\r\n" +
        "Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding\r\n" +
        "Style: Default,Arial,20,&H00FFFFFF,&H0300FFFF,&H00000000,&H02000000,0,0,0,0,100,100,0,0,1,2,2,2,10,10,10,1\r\n" +
        "\r\n" +
        "[Events]\r\n" + formatLine

    private fun lines(s: String) = SeRegex.splitToLines(s)

    // ------------------------------------------------------------------ AdvancedSubStationAlphaTest

    @Test
    fun assa_header_with_standard_events_format_line_does_not_duplicate_it() {
        val text = Assa.toText(headerWithEventsFormat(standardEventsFormatLine), null, listOf(SubEntry(1000, 2000, "Hello")), "")
        assertEquals(1, lines(text).count { it.startsWith("Format: Layer") })
    }

    @Test
    fun assa_header_with_nonstandard_events_format_line_appends_standard_line_after_it() {
        val text = Assa.toText(headerWithEventsFormat("Format: Start, End, Style, Text"), null, listOf(SubEntry(1000, 2000, "Hello")), "")
        val l = lines(text)
        val nonStandardIndex = l.indexOf("Format: Start, End, Style, Text")
        val standardIndex = l.indexOf(standardEventsFormatLine)
        assertTrue(nonStandardIndex >= 0)
        assertTrue(standardIndex > nonStandardIndex)
        val reloaded = Assa.load(l)
        assertEquals(1, reloaded.entries.size)
        assertEquals("Hello", reloaded.entries[0].text)
    }

    @Test
    fun assa_styles_only_script_is_assa_with_no_lines() {
        val l = lines(headerWithEventsFormat(standardEventsFormatLine))
        assertTrue(Assa.isMine(l, "episode.ass"))
        val loaded = Assa.load(l)
        assertTrue(loaded.entries.isEmpty())
        assertTrue(loaded.header!!.contains("Style: Default,Arial,20"))
    }

    @Test
    fun assa_script_without_lines_or_v4plus_styles_is_not_assa() {
        for (section in listOf("[V4 Styles]", "[Styles]")) {
            val l = lines(headerWithEventsFormat(standardEventsFormatLine).replace("[V4+ Styles]", section))
            assertFalse(section, Assa.isMine(l, "episode.ssa"))
        }
    }

    @Test
    fun assa_effect_with_comma_does_not_spill_into_text() {
        val raw = Assa.toText(null, null, listOf(SubEntry(1000, 2000, "Hello", CueInfo(effect = "a=rgb(1,2,3)"))), "")
        val loaded = Assa.load(lines(raw))
        assertEquals(1, loaded.entries.size)
        assertEquals("Hello", loaded.entries[0].text)
        assertEquals("a=rgb(1;2;3)", loaded.entries[0].info?.effect)
    }

    // ------------------------------------------------------------------ Assa/AssaTimeCodes

    @Test
    fun assa_times_are_cut_to_the_hundredth() {
        // (Subtitle Edit's own expects 0:03:44.04,0:03:46.00: a line that begins on a frame came one late in the players)
        val res = Assa.toText(null, null, listOf(SubEntry(3 * 60_000 + 44_037L, 3 * 60_000 + 45_997L, "Text 1")), "")
        assertTrue(res, res.contains("0,0:03:44.03,0:03:45.99"))
    }

    // ------------------------------------------------------------------ Assa/AssaLineBreakToSrtTest

    private fun buildAssa(dialogueText: String) = "[Script Info]\r\n" +
        "ScriptType: v4.00+\r\n" +
        "\r\n" +
        "[V4+ Styles]\r\n" +
        "Format: Name, Fontname, Fontsize\r\n" +
        "Style: Default,Arial,20\r\n" +
        "\r\n" +
        "[Events]\r\n" +
        "Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\r\n" +
        "Dialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,," + dialogueText + "\r\n"

    @Test
    fun assa_line_break_becomes_single_multi_line_subtitle() {
        for (t in listOf("First line\\NSecond line", "First line\\nSecond line")) {
            val l = lines(buildAssa(t))
            assertTrue(Assa.isMine(l, ""))
            val loaded = Assa.load(l)
            assertEquals(1, loaded.entries.size)
            // (3.0.59: the soft one is a break only once the text leaves the script: SubFormats.convert)
            assertEquals("First line${nl}Second line", Assa.removeNativeFormatting(loaded.entries)[0].text)
        }
    }

    @Test
    fun convert_assa_to_subrip_keeps_line_break_within_one_cue() {
        val doc = SubFormats.load(buildAssa("First line\\NSecond line"), "x.ass")
        assertEquals(SubFormat.ASSA, doc.format)
        val srt = SubFormats.toText(SubFormats.convert(doc, SubFormat.SUBRIP), "test")
        assertTrue(srt, srt.contains("1\n00:00:01,000 --> 00:00:02,000\nFirst line\nSecond line"))
        assertFalse(srt.contains("\n2\n"))
    }

    // ------------------------------------------------------------------ the tags, both ways

    @Test
    fun assa_subrip_tags_become_override_tags_and_back() {
        assertEquals("{\\i1}Hello{\\i0}", Assa.formatText("<i>Hello</i>"))
        assertEquals("{\\c&H0000ff&}Red{\\c} text", Assa.formatText("<font color=\"#ff0000\">Red</font> text"))
        assertEquals("<font color=\"#ff0000\">Red</font> text", Assa.getFormattedText("{\\c&H0000ff&}Red{\\c} text"))
        assertEquals("<i>Hello</i>", Assa.getFormattedText("{\\i1}Hello{\\i0}"))
        // to SubRip: the alignment is kept, a position and the rest are not
        val out = Assa.removeNativeFormatting(listOf(SubEntry(0, 1, "{\\an8}{\\pos(10,20)}Up{\\b1}top{\\b0}")))
        assertEquals("{\\an8}Up<b>top</b>", out[0].text)
        // a comment is not a line of another format
        assertTrue(Assa.removeNativeFormatting(listOf(SubEntry(0, 1, "x", CueInfo(isComment = true)))).isEmpty())
    }

    @Test
    fun assa_round_trip_keeps_styles_actors_and_arabic_text() {
        val src = headerWithEventsFormat(standardEventsFormatLine) + "\r\n" +
            "Dialogue: 0,0:00:01.00,0:00:02.50,Default,سارة,0,0,0,,مرحبًا،\\Nكيف حالك؟\r\n" +
            "Comment: 0,0:00:03.00,0:00:04.00,Default,,0,0,0,,ملاحظة\r\n"
        val doc = SubFormats.load(src, "a.ass")
        assertEquals(2, doc.entries.size)
        assertEquals("مرحبًا،${nl}كيف حالك؟", doc.entries[0].text)
        assertEquals("سارة", doc.entries[0].info?.actor)
        val again = SubFormats.load(SubFormats.toText(doc, "a"), "a.ass")
        assertEquals(doc.entries.map { Triple(it.startMs, it.endMs, it.text) }, again.entries.map { Triple(it.startMs, it.endMs, it.text) })
        assertTrue(again.entries[1].info!!.isComment)
    }

    // ------------------------------------------------------------------ WebVttTest

    private fun vtt(s: String) = WebVtt.load(s.split("\r\n", "\n"))

    @Test
    fun webvtt_merges_cues_with_identical_time_codes() {
        val s = vtt("WEBVTT\r\n\r\n00:00:01.000 --> 00:00:04.000\r\nHello\r\n\r\n00:00:01.000 --> 00:00:04.000\r\nWorld")
        assertEquals(1, s.entries.size)
        assertEquals("Hello${nl}World", s.entries[0].text)
        val t = vtt("WEBVTT\r\n\r\n00:00:01.000 --> 00:00:04.000\r\nLine1\r\n\r\n00:00:01.000 --> 00:00:04.000\r\nLine2\r\n\r\n00:00:01.000 --> 00:00:04.000\r\nLine3")
        assertEquals("Line1${nl}Line2${nl}Line3", t.entries.single().text)
    }

    @Test
    fun webvtt_drops_duplicate_cue_with_identical_time_codes_and_text() {
        val v = "WEBVTT\r\nX-TIMESTAMP-MAP=MPEGTS:900000,LOCAL:00:00:00.000\r\n\r\nSTYLE\r\n::cue(.styledotebebeb) { color:#ebebeb }\r\n\r\n" +
            "14\r\n00:12:58.333 --> 00:13:00.125 align:middle line:85%,start position:50%,middle\r\n<c.styledotebebeb>Do not translate this.</c>\r\n\r\n" +
            "WEBVTT\r\nX-TIMESTAMP-MAP=MPEGTS:900000,LOCAL:00:00:00.000\r\n\r\nSTYLE\r\n::cue(.styledotebebeb) { color:#ebebeb }\r\n\r\n" +
            "14\r\n00:12:58.333 --> 00:13:00.125 align:middle line:85%,start position:50%,middle\r\n<c.styledotebebeb>Do not translate this.</c>"
        val s = vtt(v)
        assertEquals(1, s.entries.size)
        assertEquals("<c.styledotebebeb>Do not translate this.</c>", s.entries[0].text)
    }

    @Test
    fun webvtt_supports_hourless_timestamps() {
        val s = vtt("WEBVTT\r\n\r\n00:00:05.000 --> 00:10.000\r\nHello there\r\n\r\n00:11.000 --> 00:00:14.000\r\nSecond cue")
        assertEquals(2, s.entries.size)
        assertEquals(SubEntry(5000, 10000, "Hello there"), s.entries[0])
        assertEquals(SubEntry(11000, 14000, "Second cue"), s.entries[1])
    }

    @Test
    fun webvtt_does_not_merge_different_times_or_regions() {
        assertEquals(2, vtt("WEBVTT\r\n\r\n00:00:01.000 --> 00:00:04.000\r\nHello\r\n\r\n00:00:05.000 --> 00:00:08.000\r\nWorld").entries.size)
        val r = vtt("WEBVTT\r\n\r\n00:00:01.000 --> 00:00:04.000 region:top\r\nHello\r\n\r\n00:00:01.000 --> 00:00:04.000 region:bottom\r\nWorld")
        assertEquals(listOf("Hello", "World"), r.entries.map { it.text })
    }

    @Test
    fun webvtt_merges_cues_split_horizontally_on_the_same_row() {
        val s = vtt("WEBVTT\r\n\r\n" +
            "00:00:41.166 --> 00:00:44.461 position:36.67%,start align:start size:36.67% line:79.29%\r\nSo you've come\r\n\r\n" +
            "00:00:41.166 --> 00:00:44.461 position:23.33%,start align:start size:61.43% line:84.62%\r\nto the master for guidance?")
        assertEquals("So you've come$nl{\\an1}to the master for guidance?", s.entries.single().text)
    }

    @Test
    fun webvtt_does_not_merge_cues_placed_far_apart_vertically() {
        val s = vtt("WEBVTT\r\n\r\n" +
            "00:09:48.666 --> 00:09:50.600 position:50.00%,middle align:middle size:80.00% line:79.33%\r\nLook at Lori's Snapmatic.\r\n\r\n" +
            "00:09:48.666 --> 00:09:50.600 position:50.00%,middle align:middle size:80.00% line:10.00%\r\n[INTERACTION PROMPT: HOLD HANDS]")
        assertEquals(listOf("Look at Lori's Snapmatic.", "{\\an8}[INTERACTION PROMPT: HOLD HANDS]"), s.entries.map { it.text })
    }

    @Test
    fun webvtt_merges_all_rows_of_a_caption_spanning_three_rows() {
        val s = vtt("WEBVTT\r\n\r\n" +
            "00:00:01.000 --> 00:00:04.000 line:74.00%\r\nRow one\r\n\r\n" +
            "00:00:01.000 --> 00:00:04.000 line:79.33%\r\nRow two\r\n\r\n" +
            "00:00:01.000 --> 00:00:04.000 line:84.67%\r\nRow three")
        assertEquals("{\\an5}Row one${nl}Row two${nl}Row three", s.entries.single().text)
    }

    @Test
    fun webvtt_merges_only_cues_placed_close_together_vertically() {
        val cases = listOf(
            Triple("line:10.00%", "line:20.00%", 1), Triple("line:79.33%", "line:84.67%", 1), Triple("line:74.00%", "line:79.33%", 1),
            Triple("", "", 1), Triple("line:79.33%", "", 1), Triple("line:auto", "line:10.00%", 1), Triple("line:-2", "line:-1", 1),
            Triple("line:10.00%", "line:84.67%", 2), Triple("line:10.00%", "line:50.00%", 2), Triple("line:50.00%", "line:84.67%", 2),
            Triple("line:0", "line:16", 2), Triple("line:-16", "line:79.33%", 2), Triple("line:-2,start", "line:-1,start", 1),
            Triple("line:0,start", "line:-1,end", 2)
        )
        for ((a, b, n) in cases) {
            val s = vtt("WEBVTT\r\n\r\n00:00:01.000 --> 00:00:04.000 $a\r\nHello\r\n\r\n00:00:01.000 --> 00:00:04.000 $b\r\nWorld")
            assertEquals("$a / $b", n, s.entries.size)
        }
    }

    /** The STYLE block of Subtitle Edit's Apple TV sample (#10676), with lines of our own. */
    private val appleTv = "WEBVTT\nX-TIMESTAMP-MAP=MPEGTS:900000,LOCAL:00:00:00.000\n\nSTYLE\n" +
        "::cue(.styledotdefault) { font-weight:bold }\n" +
        "::cue(.styledotAB9216) { color:#AB9216;font-weight:bold }\n" +
        "::cue(.styledotAB9216dotitalic) { color:#AB9216;font-weight:bold;font-style:italic }\n\n" +
        "1\n00:00:30.030 --> 00:00:34.243 align:middle line:85%,start position:50%,middle\n<c.styledotAB9216>A HARBOUR TOWN</c>\n\n" +
        "2\n00:00:40.000 --> 00:00:42.000 align:middle line:85%,start position:50%,middle\n<c.styledotAB9216dotitalic>Somewhere far away.</c>\n"

    @Test
    fun webvtt_x_timestamp_map_shifts_cues() {
        // MPEGTS 900000 / 90000 = 10 s after LOCAL 00:00:00.000 (Subtitle Edit's default: the map is used)
        val s = vtt(appleTv)
        assertEquals(40_030L, s.entries[0].startMs)
        assertEquals(44_243L, s.entries[0].endMs)
    }

    @Test
    fun webvtt_remove_native_formatting_converts_style_classes_to_html_tags() {
        val s = vtt(appleTv)
        assertTrue(s.entries[0].text.contains("<c.styledotAB9216>"))
        val out = WebVtt.removeNativeFormatting(s.header, s.entries)
        val c1 = out[0].text
        val c2 = out[1].text
        assertFalse(c1.contains("<c."))
        assertFalse(c2.contains("<c."))
        assertTrue(c1, c1.contains("<b>") && c1.contains("</b>") && c1.contains("#AB9216"))
        assertTrue(c2, c2.contains("<i>") && c2.contains("</i>") && c2.contains("<b>") && c2.contains("#AB9216"))
    }

    @Test
    fun webvtt_bare_and_hex_color_classes_become_font_colors() {
        val a = vtt("WEBVTT\r\n\r\n00:00:01.000 --> 00:00:04.000\r\n<c.magenta>Hello</c> world")
        val ca = WebVtt.removeNativeFormatting(a.header, a.entries)[0].text
        assertFalse(ca.contains("<c."))
        assertTrue(ca, ca.contains("<font color=\"magenta\">") && ca.contains("</font>") && ca.contains("world"))
        val b = vtt("WEBVTT\r\n\r\n00:00:01.000 --> 00:00:04.000\r\n<c.color008000>Green</c>")
        val cb = WebVtt.removeNativeFormatting(b.header, b.entries)[0].text
        assertTrue(cb, cb.contains("<font color=\"#008000\">") && cb.contains("</font>"))
    }

    @Test
    fun webvtt_only_near_white_rgba_color_adds_no_font_tags() {
        val c = "<c.background-color_transparent.color_EBEBEB.font-family_default.font-style_normal.font-weight_normal.text-shadow_#101010-1px>"
        val v = "WEBVTT\r\n\r\nSTYLE\r\n" +
            "::cue(.background-color_transparent) {\r\n  background-color: rgba(255,255,255,0.0);\r\n}\r\n" +
            "::cue(.color_EBEBEB) {\r\n  color: rgba(235,235,235,1.000000);\r\n}\r\n" +
            "::cue(.font-style_normal) {\r\n  font-style: normal;\r\n}\r\n" +
            "::cue(.text-shadow_#101010-1px) {\r\n  text-shadow: #101010 1px;\r\n}\r\n" +
            "::cue(.font-style_italic) {\r\n  font-style: italic;\r\n}\r\n\r\n" +
            "00:00:06.975 --> 00:00:10.975 line:81.11% align:center\r\n" + c + "First line,\r\nsecond line.</c>\r\n\r\n" +
            "00:00:22.558 --> 00:00:23.600 line:85.56% align:center\r\n" + c + "<c.font-style_italic>Italic line.</c></c>\r\n"
        val s = vtt(v)
        val out = WebVtt.removeNativeFormatting(s.header, s.entries)
        assertEquals("First line,${nl}second line.", out[0].text)
        assertEquals("<i>Italic line.</i>", out[1].text)
    }

    @Test
    fun webvtt_only_near_white_named_color_adds_no_font_tags() {
        val v = "WEBVTT\r\n\r\nSTYLE\r\n::cue(.gainsboro) { color:gainsboro; }\r\n\r\n" +
            "00:00:06.590 --> 00:00:08.592 position:50%\r\n<c.gainsboro>Line one</c>\r\n<c.gainsboro>Line two</c>\r\n\r\n" +
            "00:00:08.675 --> 00:00:10.052 position:50%\r\n<c.gainsboro>Line three</c>\r\n"
        val s = vtt(v)
        val out = WebVtt.removeNativeFormatting(s.header, s.entries)
        assertEquals("Line one${nl}Line two", out[0].text)
        assertEquals("Line three", out[1].text)
    }

    @Test
    fun webvtt_near_white_among_other_colors_keeps_font_tags_as_hex() {
        val v = "WEBVTT\r\n\r\nSTYLE\r\n" +
            "::cue(.one) { color: rgba(235,235,235,1.000000); }\r\n" +
            "::cue(.two) { color: rgb(255, 255, 0); }\r\n" +
            "::cue(.hidden) { color: rgba(255,0,0,0.0); }\r\n\r\n" +
            "00:00:01.000 --> 00:00:02.000\r\n<c.one>First speaker</c>\r\n\r\n" +
            "00:00:03.000 --> 00:00:04.000\r\n<c.two>Second speaker</c>\r\n\r\n" +
            "00:00:05.000 --> 00:00:06.000\r\n<c.hidden>Transparent</c>\r\n"
        val s = vtt(v)
        val out = WebVtt.removeNativeFormatting(s.header, s.entries)
        assertEquals("<font color=\"#EBEBEB\">First speaker</font>", out[0].text)
        assertEquals("<font color=\"#FFFF00\">Second speaker</font>", out[1].text)
        assertEquals("Transparent", out[2].text)
    }

    private val youTubeAutoCaptions =
        "WEBVTT\r\nKind: captions\r\nLanguage: en\r\n\r\n" +
            "00:00:00.000 --> 00:00:01.510 align:start position:0%\r\n \r\n" +
            "Let<00:00:00.320><c> us</c><00:00:00.440><c> look</c><00:00:00.640><c> at</c><00:00:00.720><c> some</c><00:00:00.920><c> new</c><00:00:01.080><c> features</c><00:00:01.440><c> in</c>\r\n\r\n" +
            "00:00:01.510 --> 00:00:01.520 align:start position:0%\r\nLet us look at some new features in\r\n \r\n\r\n" +
            "00:00:01.520 --> 00:00:03.750 align:start position:0%\r\nLet us look at some new features in\r\n" +
            "Subtitle<00:00:02.120><c> Edit</c><00:00:02.560><c> that</c><00:00:02.720><c> I</c><00:00:02.800><c> feel</c><00:00:03.200><c> you</c><00:00:03.400><c> need</c><00:00:03.640><c> to</c>\r\n\r\n" +
            "00:00:03.750 --> 00:00:03.760 align:start position:0%\r\nSubtitle Edit that I feel you need to\r\n \r\n\r\n" +
            "00:00:03.760 --> 00:00:06.190 align:start position:0%\r\nSubtitle Edit that I feel you need to\r\n" +
            "know<00:00:03.880><c> about</c><00:00:04.400><c> now.</c>\r\n"

    @Test
    fun webvtt_cleans_up_youtube_auto_captions() {
        val s = vtt(youTubeAutoCaptions)
        assertEquals(
            listOf(
                Triple(0L, 1510L, "Let us look at some new features in"),
                Triple(1520L, 3750L, "Subtitle Edit that I feel you need to"),
                Triple(3760L, 6190L, "know about now.")
            ),
            s.entries.map { Triple(it.startMs, it.endMs, it.text) }
        )
        for (p in s.entries) assertFalse(p.text.contains("{\\an") || p.text.contains("<c") || p.text.contains("<00:"))
    }

    @Test
    fun webvtt_keeps_karaoke_style_word_time_codes() {
        val v = "WEBVTT\r\n\r\n" +
            "00:00:01.000 --> 00:00:04.000\r\nOne<00:00:02.000><c> two</c>\r\n\r\n" +
            "00:00:05.000 --> 00:00:08.000\r\nThree<00:00:06.000><c> four</c>\r\n\r\n" +
            "00:00:09.000 --> 00:00:12.000\r\nFive<00:00:10.000><c> six</c>\r\n\r\n" +
            "00:00:13.000 --> 00:00:16.000\r\nSeven<00:00:14.000><c> eight</c>\r\n"
        val s = vtt(v)
        assertEquals(4, s.entries.size)
        assertEquals("One<00:00:02.000><c> two</c>", s.entries[0].text)
    }

    @Test
    fun webvtt_to_text_keeps_exact_cue_position_settings() {
        for (cue in listOf("line:25% position:25%", "line:72.69% align:left position:44.90% size:10.21%", "line:90% position:50%")) {
            val s = vtt("WEBVTT\n\n00:00:01.000 --> 00:00:02.000 $cue\nHello")
            val out = WebVtt.toText(s.header, s.entries)
            assertTrue(out, out.contains(cue))
        }
    }

    @Test
    fun webvtt_to_text_writes_region_only_once() {
        for (cue in listOf("region:r1 line:10%", "line:10% region:r1", "line:10% region:r1 align:left", "region:r1")) {
            val s = vtt("WEBVTT\n\nREGION\nid:r1\n\n00:00:01.000 --> 00:00:02.000 $cue\nHello")
            val out = WebVtt.toText(s.header, s.entries)
            val cueLine = lines(out).first { it.contains("-->") }
            assertEquals(cue, 1, cueLine.split("region:").size - 1)
            assertTrue(cueLine.contains("region:r1"))
        }
        val s = vtt("WEBVTT\n\nREGION\nid:r1\n\n00:00:01.000 --> 00:00:02.000 line:72.69% region:r1 position:44.90%\nHello")
        val cueLine = lines(WebVtt.toText(s.header, s.entries)).first { it.contains("-->") }
        assertTrue(cueLine.contains("line:72.69%") && cueLine.contains("position:44.90%"))
        assertEquals(1, cueLine.split("region:").size - 1)
    }

    // ------------------------------------------------------------------ the editor's formats

    @Test
    fun formats_are_told_apart() {
        assertEquals(SubFormat.SUBRIP, SubFormats.load("1\n00:00:01,000 --> 00:00:02,000\nمرحبا\n", "a.srt").format)
        assertEquals(SubFormat.WEBVTT, SubFormats.load("WEBVTT\n\n00:00:01.000 --> 00:00:02.000\nمرحبا\n", "a.vtt").format)
        assertEquals(SubFormat.ASSA, SubFormats.load(buildAssa("مرحبا"), "a.txt").format)
        // a WebVTT named .srt is still WebVTT (SubRip never takes a file that begins with WEBVTT)
        assertEquals(SubFormat.WEBVTT, SubFormats.load("WEBVTT\n\n00:00:01.000 --> 00:00:02.000\nمرحبا\n", "a.srt").format)
    }

    @Test
    fun subrip_to_assa_and_webvtt_keeps_italic_and_colour() {
        val doc = SubFormats.load("1\n00:00:01,000 --> 00:00:02,000\n<i>مرحبا</i> <font color=\"#ff0000\">بك</font>\n", "a.srt")
        val ass = SubFormats.convert(doc, SubFormat.ASSA)
        assertEquals("{\\i1}مرحبا{\\i0} {\\c&H0000ff&}بك", ass.entries[0].text)
        val vtt = SubFormats.toText(SubFormats.convert(doc, SubFormat.WEBVTT), "a")
        assertTrue(vtt, vtt.contains("<i>مرحبا</i> <c.red>بك</c>"))
        // and back from ASSA to SubRip
        val back = SubFormats.convert(SubFormats.load(SubFormats.toText(ass, "a"), "a.ass"), SubFormat.SUBRIP)
        assertEquals("<i>مرحبا</i> <font color=\"#ff0000\">بك</font>", back.entries[0].text)
    }

    // ------------------------------------------------------------------ 3.0.59

    @Test
    fun a_script_is_written_as_it_was_read() {
        val h = headerWithEventsFormat(standardEventsFormatLine).replace("\r\n", "\n")
        val events = listOf(
            "Dialogue: 0,0:00:01.00,0:00:02.34,Default,,0,0,0,,one\\nand one\\Nand another",
            "Comment: 3,0:00:01.00,0:00:02.34,Default,note,0010,0,0,fx,{\\an8}{=1}two\\hwords{ a note }",
            "Dialogue: 0,1:02:03.04,1:02:03.05,Default,,0,0,0,,{\\t(0,200,\\frx20\\fscx120)\\clip(m 0 0 l 10 10 10 0)}three, with a comma"
        )
        val whole = h + "\n" + events.joinToString("\n") + "\n\n[Aegisub Extradata]\nData: 1,x,ey\n"
        val doc = SubFormats.load(whole, "a.ass")
        assertEquals(whole.trim(), SubFormats.toText(doc, "a").trim())
        // to SubRip both breaks are breaks, as Subtitle Edit has them
        assertEquals("one\nand one\nand another", SubFormats.convert(doc, SubFormat.SUBRIP).entries[0].text)
    }
}
