package com.abdulrahman.hardsubocr.core

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 3.0.54: automatic synchronization — a subtitle put in step with another subtitle of the same work, in whatever language, or
 * with what is said in the film. The work is done by the native engine ([RustSync]); here is what it is given and what is made
 * of its answer, as plain functions over the editor's lines.
 *
 * The method stands on two open projects, re-engineered: alass (K. Kaegi, GPL-3.0) — every line may have an offset of its own,
 * and changing it has a price — and ffsubsync (S. Macke, MIT) — frame rates tried one by one, the film's sound as a reference;
 * taking the film's own subtitle as the reference and marking an unsure result follow AutoSubSync (GPL-3.0).
 */
object AutoSync {
    /** What an answer is worth. [NOTHING]: the two have nothing to do with one another as far as can be seen. */
    enum class Trust { NOTHING, LOOK, SURE }

    /**
     * Lines [from] until [to], in the order of their starts, moved by one offset ([shiftMs], after the speed). [found]: how many
     * of its [counted] lines found their line in the reference (or speech in the sound); [lacking]: those of stretches that have
     * nothing there at all.
     */
    class Part(val from: Int, val to: Int, val shiftMs: Long, val counted: Int, val found: Int, val lacking: Int)

    class Result(
        val trust: Trust,
        /** Every time is multiplied by this before it is moved. */
        val rate: Double,
        val counted: Int,
        val found: Int,
        val lacking: Int,
        /** How far found lines are from their lines in the reference once moved: the middle one. */
        val offMs: Int,
        /** No offset holds for long: every line was moved as its neighbours are. */
        val bent: Boolean,
        val parts: List<Part>,
        /** For every line: the line of the reference it goes with, or -1. By the sound: 0 when somebody speaks there. */
        val partner: IntArray,
        private val times: IntArray,
        private val exact: IntArray,
        val bySound: Boolean
    ) {
        val size: Int get() = partner.size
        fun start(i: Int, onPartner: Boolean = false): Long = (if (onPartner) exact else times)[2 * i].toLong()
        fun end(i: Int, onPartner: Boolean = false): Long = (if (onPartner) exact else times)[2 * i + 1].toLong()

        /** Lines of the subtitle that found nothing in the reference: not told where they belong but by their neighbours. */
        val alone: Int by lazy { partner.count { it < 0 } }

        /** The subtitle with its new times; [onPartner]: a line whose partner is known begins and ends exactly as it does. */
        fun applied(list: List<SubEntry>, onPartner: Boolean): List<SubEntry> =
            if (list.size != size) list else list.mapIndexed { i, e -> e.copy(startMs = start(i, onPartner), endMs = maxOf(end(i, onPartner), start(i, onPartner) + 1)) }
    }

    /** The lines as the engine takes them. A styled file's comments are never shown: without their text they do not count. */
    fun lines(list: List<SubEntry>): RustSync.Lines {
        val texts = list.map { (if (it.info?.isComment == true) "" else it.text).toByteArray(Charsets.UTF_8) }
        val all = ByteArray(texts.sumOf { it.size })
        var at = 0
        for (t in texts) { t.copyInto(all, at); at += t.size }
        fun ms(v: Long) = v.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
        return RustSync.Lines(IntArray(list.size) { ms(list[it].startMs) }, IntArray(list.size) { ms(list[it].endMs) }, all, IntArray(list.size) { texts[it].size })
    }

    /** The engine's numbers (native/rust: jni.rs, numbers) for [n] lines; null when they are not that. */
    fun read(v: IntArray?, n: Int, bySound: Boolean): Result? {
        if (v == null || v.size < 9) return null
        val k = v[8]
        if (k < 1 || v.size != 9 + 6 * k + 5 * n) return null
        val rate = Double.fromBits((v[1].toLong() shl 32) or (v[2].toLong() and 0xFFFFFFFFL))
        if (!(rate > 0.5 && rate < 2.0)) return null
        var at = 9
        val parts = List(k) { Part(v[at], v[at + 1], v[at + 2].toLong(), v[at + 3], v[at + 4], v[at + 5]).also { at += 6 } }
        val partner = v.copyOfRange(at, at + n); at += n
        val times = v.copyOfRange(at, at + 2 * n); at += 2 * n
        return Result(Trust.entries.getOrElse(v[0]) { Trust.NOTHING }, rate, v[3], v[4], v[5], v[6], v[7] != 0, parts, partner, times, v.copyOfRange(at, at + 2 * n), bySound)
    }

    private const val HOW = RustSync.RATES or RustSync.PARTS

    /** [subtitle] in step with [reference]; null: stopped, or too little to go by. */
    fun sync(reference: List<SubEntry>, subtitle: List<SubEntry>, told: RustSync.Told, how: Int = HOW): Result? =
        read(RustSync.sync(lines(reference), lines(subtitle), how, 0, told), subtitle.size, false)

    /** [subtitle] in step with a film's speech ([RustSync.Ear.heard]). */
    fun syncSound(said: ByteArray, subtitle: List<SubEntry>, told: RustSync.Told, how: Int = HOW): Result? =
        read(RustSync.syncSound(said, lines(subtitle), how, 0, told), subtitle.size, true)

    /** The lines' places in the order of their starts, as [Part] counts them. */
    fun order(list: List<SubEntry>): List<Int> = list.indices.sortedWith(compareBy({ list[it].startMs }, { list[it].endMs }))

    private val FRAME_RATES = listOf(23.976 to 24000.0 / 1001.0, 24.0 to 24.0, 25.0 to 25.0, 29.97 to 30000.0 / 1001.0, 30.0 to 30.0)

    /**
     * The frame rates a [rate] stands for: the subtitle was timed for the first, the reference runs at the second (25 → 23.976
     * makes every time 1.0427 times as long); null when it is none of the usual pairs. Null as well when it is 1: see [sameSpeed].
     */
    fun frameRates(rate: Double): Pair<Double, Double>? {
        if (sameSpeed(rate)) return null
        var best: Pair<Double, Double>? = null
        var least = 0.00012
        for ((a, x) in FRAME_RATES) for ((b, y) in FRAME_RATES) {
            val d = abs(x / y - rate)
            // 24 → 23.976 and 30 → 29.97 are one speed: the first, as films are
            if (a != b && d < least - 1e-7) { least = d; best = a to b }
        }
        return best
    }

    /** No line would move by a tenth of a second for it in two hours. */
    fun sameSpeed(rate: Double): Boolean = abs(rate - 1.0) < 0.000014

    /** The speed as a percentage of the subtitle's own: 104.27 for 25 → 23.976. */
    fun percent(rate: Double): Double = (rate * 10000).roundToInt() / 100.0

    /** How much of the subtitle found its place, of 100: the stretches the reference has nothing for left out. */
    fun share(r: Result): Int {
        val n = r.counted - r.lacking
        return if (n <= 0) 0 else (100.0 * r.found / n).roundToInt().coerceIn(0, 100)
    }
}
