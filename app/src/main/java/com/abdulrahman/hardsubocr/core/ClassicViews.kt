package com.abdulrahman.hardsubocr.core

/**
 * Multi-view reading for classic OCR (Google Lens), Arabic first.
 *
 * Measured live on subtitle crops shaped like the real ones (bench/, GitHub Actions): Lens reads full
 * sentences perfectly, but a SHORT subtitle in a small box over crew credits is often missed or
 * clipped — «أبي» read as nothing or «بي», «أمي» as «ي», «حسنًا» as nothing — and the credit
 * letters hidden by the box come back as phantom letters («- لماذا؟ و»). One look at the picture
 * cannot fix that; a few looks can: the same picture enlarged, the subtitle's surroundings alone,
 * its band across the width. Each look fails on different pictures, so the reading most looks agree
 * on is kept (a reading that only adds the letters the others lost at a word's edge wins over them).
 *
 * Only pictures whose first reading is suspicious get the extra looks; every look is the original
 * pixels (cropped and/or scaled), never altered.
 */
object ClassicViews {

    /** A rectangle of the picture (its own pixels) read at [scale]. */
    class View(val name: String, val x0: Int, val y0: Int, val x1: Int, val y1: Int, val scale: Float)

    fun isArabicLetter(c: Char): Boolean {
        val x = c.code
        if (x == 0x0640) return false // tatweel
        return (x in 0x0621..0x064A) || x == 0x0671 || (x in 0x066E..0x06D3) || (x in 0x06FA..0x06FF) ||
            (x in 0x0750..0x077F) || ((x in 0xFB50..0xFDFF || x in 0xFE70..0xFEFC) && c.isLetter())
    }

    fun arabicLetters(s: String): Int = s.count { isArabicLetter(it) }

    /**
     * First reading worth a second look: no Arabic at all, a short subtitle (≤ 4 letters — the kind
     * Lens drops or clips), or background fragments removed next to it.
     */
    fun suspicious(text: String, strays: Int): Boolean {
        val n = arabicLetters(text)
        return n <= 4 || strays > 0
    }

    /** The extra looks for a [w]×[h] picture, given where the first reading found Arabic. */
    fun plan(w: Int, h: Int, arabic: List<IntArray>, maxDimension: Int = 2600): List<View> {
        val views = ArrayList<View>(3)
        if (maxOf(w, h) * 2 <= maxDimension) views.add(View("×2", 0, 0, w, h, 2f))
        if (arabic.isNotEmpty()) {
            val x0 = arabic.minOf { it[0] }; val y0 = arabic.minOf { it[1] }
            val x1 = arabic.maxOf { it[2] }; val y1 = arabic.maxOf { it[3] }
            val th = (y1 - y0).coerceAtLeast(8)
            // the subtitle with twice its height on each side, full height: credits beside it mostly cut
            val ax0 = (x0 - 2 * th).coerceAtLeast(0); val ax1 = (x1 + 2 * th).coerceAtMost(w)
            if (ax1 - ax0 < w * 9 / 10) views.add(View("حول الترجمة", ax0, 0, ax1, h, 1f))
            // its rows across the whole width: the lines above and below (other credits) cut
            val by0 = (y0 - th / 4).coerceAtLeast(0); val by1 = (y1 + th / 4).coerceAtMost(h)
            if (by1 - by0 < h * 9 / 10) views.add(View("شريط الترجمة", 0, by0, w, by1, 1f))
        } else {
            // nothing Arabic found: subtitles are centred — the middle as it is, and (3.0.13) enlarged
            views.add(View("الوسط", w / 4, 0, w - w / 4, h, 1f))
            if (maxOf(w - w / 2, h) * 2 <= maxDimension) views.add(View("الوسط ×2", w / 4, 0, w - w / 4, h, 2f))
        }
        return views
    }

    /** What the vote compares: Arabic letters and the spaces between words (no tashkeel, punctuation). */
    fun key(text: String): String {
        val sb = StringBuilder(text.length)
        var space = false
        for (c in Cleaner.clean(text, CleanMode.PRO)) {
            if (isArabicLetter(c)) {
                if (space && sb.isNotEmpty()) sb.append(' ')
                sb.append(c); space = false
            } else if (c.isWhitespace()) space = true
        }
        return sb.toString()
    }

    /**
     * [longer] is [shorter] with 1–2 letters more glued to its first or last word (a letter the other
     * looks lost at the edge: «أبي» / «بي», «حبيبي …» / «بيبي …»), not a separate word.
     */
    fun extends(longer: String, shorter: String): Boolean {
        if (shorter.isEmpty()) return false
        val d = longer.length - shorter.length
        if (d !in 1..2) return false
        if (longer.endsWith(shorter)) {
            val added = longer.substring(0, d)
            return ' ' !in added && longer[d - 1] != ' '
        }
        if (longer.startsWith(shorter)) {
            val added = longer.substring(shorter.length)
            return ' ' !in added
        }
        return false
    }

    /** A reading this short (Arabic letters) is what Lens drops or clips — or invents from a texture. */
    const val SHORT = 4

    /**
     * Common short words of Arabic subtitles (spelt as [plain] writes them: ا for أ إ آ, ي for ى, ه for ة).
     * A short reading made of these is a subtitle even when one look alone read it — «حسنًا» over a
     * credit name is read by the enlarged look only (bench 07_short_3). Letters Lens makes out of a
     * texture or of foreign text («شي», «ني», «عارة») are no such word.
     */
    private val COMMON: Set<String> = (
        // answers, calls, interjections
        "لا نعم اجل بلي كلا ايوه اي حسنا حقا طبعا تماما ايضا فقط جدا ابدا اكيد صحيح خطا شكرا عفوا اسف اسفه " +
            "مرحبا اهلا سلام وداعا هيا يلا مهلا توقف قف اصمت اهدا اسرع تعال تعالي اذهب ارحل انظر انظري اسمع " +
            "اسمعي اركض ساعد ساعدني النجده انتظر انتظري لحظه اه اوه واو هاه ها هه اها اوي ايه يا ويحي تبا كفي " +
            "يكفي مستحيل رائع جميل ممتاز لطيف غريب عجيب هيه هاي " +
            // questions
            "ماذا لماذا من ما متي اين كيف كم هل ايش شنو وين ليش اذن اذا " +
            // pronouns, demonstratives, with a preposition
            "انا انت انتي انتم نحن هو هي هم هن هما هذا هذه ذلك تلك هنا هناك هكذا لي لك له لها لنا لكم معي معك " +
            "معه معها عندي عندك " +
            // family, address, God
            "ابي امي اخي اختي ابني بني ابنتي جدي جدتي عمي عمتي خالي خالتي سيدي سيدتي ربي رب الله والله بالله " +
            "حبيبي عزيزي صديقي اخوي " +
            // time
            "الان غدا امس اليوم لاحقا قريبا بعد قبل دائما مساء صباحا ليلا " +
            // short verbs said alone
            "كان قال قالت ليس لست كنت كانت افعل اعرف اعلم اظن اري اريد ارجوك اهرب احذر انهض قم اجلس اخرج ادخل " +
            "افتح اغلق خذ هات اعطني دعني دعنا انه انها اني فهمت وجدته وجدت انتهي مات فعلا " +
            // particles
            "في الي علي عن مع ان لن لم لو او ام قد بل ثم حتي الا لكن لان كي " +
            // short nouns, numbers
            "شيء ماء نار باب بيت حب قلب روح دم موت يوم وقت ليل اب اخ اخت ولد بنت رجل امراه " +
            "واحد اثنان ثلاثه اربعه خمسه سته سبعه ثمانيه تسعه عشره مئه الف"
        ).split(' ').filter { it.isNotEmpty() }.toSet()

    /** One spelling for the vote's key: ا for أ إ آ ٱ, ي for ى ئ, ه for ة, و for ؤ. */
    fun plain(word: String): String = buildString(word.length) {
        for (c in word) append(
            when (c) {
                'أ', 'إ', 'آ', 'ٱ' -> 'ا'
                'ى', 'ئ' -> 'ي'
                'ة' -> 'ه'
                'ؤ' -> 'و'
                else -> c
            }
        )
    }

    /** Every word of [key] is a [COMMON] one (or one with و/ف before it: «ولا», «وانت»). */
    fun common(key: String): Boolean = key.isNotEmpty() && key.split(' ').all { w ->
        val p = plain(w)
        p in COMMON || (p.length >= 3 && (p[0] == 'و' || p[0] == 'ف') && p.substring(1) in COMMON)
    }

    /**
     * How many readings back [readings][i]: the same words, or the same with 1–2 letters lost or added
     * at a word's edge (what the vote already treats as one reading: «بي» backs «أبي»).
     */
    fun support(readings: List<String>, i: Int): Int {
        val k = key(readings[i])
        if (k.isEmpty()) return 0
        return readings.count { r -> key(r).let { o -> o.isNotEmpty() && (o == k || extends(k, o) || extends(o, k)) } }
    }

    /** What to do with the reading the vote chose. */
    enum class Verdict { KEEP, CONFIRM }

    /**
     * 3.0.13 (3.0.12 dropped every short reading one look alone made — and with it «حسنًا», «حقًا»
     * that Lens reads only enlarged): a long reading, a [common] short one, or a short one two looks
     * read ([support]) is kept; any other short reading is read once more, closer ([focus]), and kept
     * only if that look [confirms] it.
     */
    fun verdict(readings: List<String>, i: Int): Verdict {
        val k = key(readings[i])
        val n = arabicLetters(k)
        if (n > SHORT || common(k)) return Verdict.KEEP
        if (n >= 3 && support(readings, i) >= 2) return Verdict.KEEP
        return Verdict.CONFIRM
    }

    /**
     * The closer look at a short reading: its words ([box] = x0, y0, x1, y1 on the whole picture) with
     * room around them, enlarged so the letters are about 64 px high (at most ×3).
     */
    fun focus(w: Int, h: Int, box: IntArray, maxDimension: Int = 2600): View? {
        val th = (box[3] - box[1]).coerceAtLeast(8)
        val x0 = (box[0] - th * 3 / 2).coerceAtLeast(0); val x1 = (box[2] + th * 3 / 2).coerceAtMost(w)
        val y0 = (box[1] - th * 3 / 4).coerceAtLeast(0); val y1 = (box[3] + th * 3 / 4).coerceAtMost(h)
        if (x1 - x0 < 8 || y1 - y0 < 8) return null
        var scale = (64f / th).coerceIn(1f, 3f)
        val big = maxOf(x1 - x0, y1 - y0) * scale
        if (big > maxDimension) scale = maxDimension.toFloat() / maxOf(x1 - x0, y1 - y0)
        return View("مقرّبة", x0, y0, x1, y1, scale.coerceAtLeast(1f))
    }

    /**
     * Does the closer look ([focused]) back the short reading ([candidate])? Three or four letters: the
     * same words, with 1–2 letters lost or added at an edge, or among its words. Two letters that are no
     * [common] word («ني», «شي»): only when the closer look reads them as a longer word («بي» → «أبي»).
     */
    fun confirms(candidate: String, focused: String): Boolean {
        val k = key(candidate); val f = key(focused)
        if (k.isEmpty() || f.isEmpty()) return false
        if (arabicLetters(k) < 3) return extends(f, k) && arabicLetters(f) >= 3
        return f == k || extends(f, k) || extends(k, f) || " $f ".contains(" $k ")
    }

    /**
     * 3.0.13: the subtitle's letters alone, black on white — Lens's last look when no look read a subtitle
     * (a short line over a light, busy scene: «وجدته» on a hand). An outlined subtitle's letter is a light
     * patch closed in all round by its dark outline; the light scene runs on past the subtitle to the
     * picture's edge. So a light patch that the dark closes in, no taller than a line of text, is a letter.
     * [byColour]: of those, only the letters' own colour (the most common hue among them, whatever its
     * shade: a fill that darkens downwards is one colour) — light bits of the scene that dark lines close in
     * (line art) mostly have another. Null when the picture has no such letters.
     */
    fun isolate(argb: IntArray, w: Int, h: Int, byColour: Boolean = true, outline: Int = OUTLINE, speck: Int = SPECK): IntArray? {
        val n = w * h
        if (w < 16 || h < 16 || argb.size < n) return null
        val lum = ByteArray(n)
        for (i in 0 until n) {
            val c = argb[i]
            lum[i] = ((299 * ((c shr 16) and 255) + 587 * ((c shr 8) and 255) + 114 * (c and 255)) / 1000).toByte()
        }
        fun l(i: Int) = lum[i].toInt() and 255
        // a subtitle area (wide) holds a line or two; in a whole frame a line is about an eighth of its height
        val tallest = if (w >= 3 * h) h * 45 / 100 else h / 8
        val largest = tallest * tallest * 4
        val letter = BooleanArray(n)
        val seen = BooleanArray(n)
        var queue = IntArray(4096)
        var count = 0
        for (s0 in 0 until n) {
            if (seen[s0] || l(s0) <= outline) continue
            var qh = 0; var qt = 0
            queue[qt++] = s0; seen[s0] = true
            var edge = false; var top = h; var bottom = -1; var sum = 0L
            while (qh < qt) {
                val i = queue[qh++]; val x = i % w; val y = i / w
                sum += l(i)
                if (y < top) top = y
                if (y > bottom) bottom = y
                if (x == 0 || y == 0 || x == w - 1 || y == h - 1) edge = true
                for (d in 0 until 4) {
                    val j = when (d) { 0 -> if (x > 0) i - 1 else -1; 1 -> if (x < w - 1) i + 1 else -1; 2 -> if (y > 0) i - w else -1; else -> if (y < h - 1) i + w else -1 }
                    if (j < 0 || seen[j] || l(j) <= outline) continue
                    seen[j] = true
                    if (qt == queue.size) queue = queue.copyOf(queue.size * 2)
                    queue[qt++] = j
                }
            }
            if (edge || qt < speck || qt > largest || bottom - top + 1 > tallest || sum / qt < FILL) continue
            for (q in 0 until qt) letter[queue[q]] = true
            count += qt
        }
        if (count < MIN_INK) return null
        if (byColour) {
            // hue as two differences (r − g, g − b), in steps of 8: the same for a shade and its tint
            val bins = IntArray(64 * 64)
            fun hue(c: Int): Int {
                val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255
                return ((r - g + 256) / 8).coerceIn(0, 63) * 64 + ((g - b + 256) / 8).coerceIn(0, 63)
            }
            // the letters' own colour: the light middle of each patch, not its blended rim
            for (i in 0 until n) if (letter[i] && l(i) >= FILL) bins[hue(argb[i])]++
            var best = 0
            for (b in 1 until bins.size) if (bins[b] > bins[best]) best = b
            val rg0 = (best / 64) * 8 - 256 + 4; val gb0 = (best % 64) * 8 - 256 + 4
            // a patch is kept or left out whole: most of its light pixels must have the letters' colour
            seen.fill(false)
            count = 0
            for (s0 in 0 until n) {
                if (!letter[s0] || seen[s0]) continue
                var qh = 0; var qt = 0; var light = 0; var same = 0
                queue[qt++] = s0; seen[s0] = true
                while (qh < qt) {
                    val i = queue[qh++]; val x = i % w; val y = i / w
                    if (l(i) >= FILL) {
                        light++
                        val c = argb[i]
                        val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255
                        if (Math.abs(r - g - rg0) + Math.abs(g - b - gb0) <= HUE) same++
                    }
                    for (d in 0 until 4) {
                        val j = when (d) { 0 -> if (x > 0) i - 1 else -1; 1 -> if (x < w - 1) i + 1 else -1; 2 -> if (y > 0) i - w else -1; else -> if (y < h - 1) i + w else -1 }
                        if (j < 0 || seen[j] || !letter[j]) continue
                        seen[j] = true
                        if (qt == queue.size) queue = queue.copyOf(queue.size * 2)
                        queue[qt++] = j
                    }
                }
                if (same * 2 < light) for (q in 0 until qt) letter[queue[q]] = false else count += qt
            }
            if (count < MIN_INK) return null
        }
        return IntArray(n) { if (letter[it]) 0xFF000000.toInt() else -1 }
    }

    /**
     * The last look's black-on-white letters sometimes make Lens write Persian forms (bench: «بخیر»,
     * «ابتعدی», «۸»): back to the Arabic ones, ي ك and Arabic-Indic digits.
     */
    fun arabicForms(text: String): String {
        val sb = StringBuilder(text.length)
        for (c in text) sb.append(
            when (c) {
                '\u06CC' -> '\u064A'
                '\u06A9' -> '\u0643'
                in '\u06F0'..'\u06F9' -> '\u0660' + (c - '\u06F0')
                else -> c
            }
        )
        return sb.toString()
    }

    /**
     * 3.0.14: which reading to keep, the picture's ([normal], after the extra looks) or the letters alone
     * ([alone], [isolate] read by Lens). On an outlined subtitle over a cartoon scene Lens reads the
     * picture's strokes into the letters («رون» → «ارون»), takes a glued «!» for «ا», and its language
     * guesses a word the letters do not show («أهاذا» → «ألماذا»); on the letters alone none of that is
     * there. But the letters alone can lose what is not a light letter in a dark outline — a dark
     * coloured name, tiny dots — so they are kept only when they say the same line with other letters:
     * - no Arabic alone → the picture; no reading of the picture → the letters, if a real word;
     * - the same lines, each much like the picture's (a line read elsewhere is another picture);
     * - not much shorter (a word the letters alone lost: the picture);
     * - not only dots or hamzas apart (the picture shows the dots as drawn).
     * The picture's dialogue dashes stay. Returns the text and why, for the log.
     */
    fun preferLetters(normal: String, alone: String): Pair<String, String> {
        val kn = key(normal)
        val ka = key(alone)
        val la = arabicLetters(ka)
        val ln = arabicLetters(kn)
        if (la == 0) return normal to "الصورة (لا عربية في الحروف وحدها)"
        if (ln == 0) return if (rescued(alone)) alone to "الحروف وحدها (لم تقرأها الصورة)" else normal to "لا ترجمة"
        if (ka == kn) return normal to "متطابقتان"
        val linesN = lines(normal)
        val linesA = lines(alone)
        if (linesN.size != linesA.size) return normal to "الصورة (عدد الأسطر مختلف)"
        for (j in linesN.indices) {
            if (SequenceMatcher.ratio(key(linesN[j]), key(linesA[j])) < 0.6) return normal to "الصورة (سطر مختلف)"
        }
        if (la * 100 < ln * 85) return normal to "الصورة (الحروف وحدها ناقصة)"
        if (skeleton(kn) == skeleton(ka)) return normal to "الصورة (الفرق في النقاط فقط)"
        return withDashes(linesA, linesN) to "الحروف وحدها"
    }

    private fun lines(t: String): List<String> = t.split('\n').map { it.trim() }.filter { it.isNotEmpty() }

    private fun dashed(l: String): Boolean = l.firstOrNull()?.let { it == '-' || it == '–' || it == '—' } == true

    /** The letters' lines, with the dialogue dash the picture read at the start of a line. */
    private fun withDashes(alone: List<String>, normal: List<String>): String =
        alone.indices.joinToString("\n") { j -> if (dashed(normal[j]) && !dashed(alone[j])) "- " + alone[j] else alone[j] }

    /**
     * The letters without their dots and hamzas (rasm): ب ت ث ن ي ى ئ one shape, ج ح خ one, د ذ, ر ز,
     * س ش, ص ض, ط ظ, ع غ, ف ق, ه ة, the alefs, و ؤ. Spaces stay: a word cut in two is no dot.
     */
    fun skeleton(text: String): String = buildString(text.length) {
        for (c in text) append(
            when (c) {
                'ب', 'ت', 'ث', 'ن', 'ي', 'ى', 'ئ', 'ٮ' -> 'ٮ'
                'ج', 'خ' -> 'ح'
                'ذ' -> 'د'
                'ز' -> 'ر'
                'ش' -> 'س'
                'ض' -> 'ص'
                'ظ' -> 'ط'
                'غ' -> 'ع'
                'ق' -> 'ف'
                'ة' -> 'ه'
                'أ', 'إ', 'آ', 'ٱ' -> 'ا'
                'ؤ' -> 'و'
                else -> c
            }
        )
    }

    /** The last look's size: twice when it fits Lens's comfortable size (as «×2»), else as it is. */
    fun isolateScale(w: Int, h: Int, maxDimension: Int = 2600): Float = if (maxOf(w, h) * 2 <= maxDimension) 2f else 1f

    /**
     * Is what the last look ([isolate]) read a subtitle? Only a real word: three letters or more, and a
     * common word or longer than a short one — the few strokes a picture with no subtitle may leave
     * (line art, a sparkle) make no such word.
     */
    fun rescued(reading: String): Boolean {
        val k = key(reading)
        val n = arabicLetters(k)
        return n >= 3 && (n > SHORT || common(k))
    }

    /**
     * An outline is at most this bright (luma); a letter's patch at least [FILL] on average (the report's
     * shaded fill: 118–210; its outline: 0–25; the pink anime fill: 207 on 22).
     */
    private const val OUTLINE = 70
    private const val FILL = 110
    /** Most a letter's hue may stray from the letters' own (r − g and g − b differences, summed). */
    private const val HUE = 40
    private const val SPECK = 8
    private const val MIN_INK = 60

    /**
     * Index of the reading to keep, or -1 when no reading has a real Arabic text (2+ letters — no
     * subtitle is a single letter). The most frequent reading wins (ties: the earlier look, the whole
     * picture first); a reading that [extends] the winner — the letters the others lost at a word's
     * edge — wins over it.
     */
    fun vote(readings: List<String>): Int {
        val keys = readings.map { k -> key(k).let { if (arabicLetters(it) < 2) "" else it } }
        val nonEmpty = keys.indices.filter { keys[it].isNotEmpty() }
        if (nonEmpty.isEmpty()) return -1
        val groups = nonEmpty.groupBy { keys[it] }
        val top = groups.values.maxOf { it.size }
        val winner = groups.entries.filter { it.value.size == top }.minBy { it.value.first() }
        val longer = groups.entries.filter { extends(it.key, winner.key) }
            .sortedWith(compareByDescending<Map.Entry<String, List<Int>>> { it.value.size }.thenBy { it.value.first() })
            .firstOrNull()
        return (longer ?: winner).value.first()
    }
}
