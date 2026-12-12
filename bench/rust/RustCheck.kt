// 3.0.34: the Rust letters engine (native/rust, libhsocr_letters) against the app's own Kotlin code —
// YuvArgb.argb + ClassicViews.engineLetters, compiled from app/src/main/java/.../core — on real video frames
// (the frames.sh folder: film frames with burnt-in subtitles, full frames, a 4K area read every 2 pixels, areas
// of odd sizes) and on generated pictures. Every int of the picture and of the letters must be equal; then both
// are timed on one core and on all of them, and the line tracker (LetterTrack.push, one thread in the app) too.
//
//   kotlinc ... app/src/main/java/com/abdulrahman/hardsubocr/core/*.kt bench/rust/RustCheck.kt -d out
//   java -Djava.library.path=native/rust/target/release -cp out:... RustCheckKt <frames dir>
import com.abdulrahman.hardsubocr.core.ClassicViews
import com.abdulrahman.hardsubocr.core.LetterTrack
import com.abdulrahman.hardsubocr.core.RustLetters
import com.abdulrahman.hardsubocr.core.YuvArgb
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlin.system.exitProcess

class Planes(val name: String, val y: ByteArray, val u: ByteArray, val v: ByteArray, val w: Int, val h: Int) {
    /** the scanner's step: composites at most 1920 px wide */
    val step get() = maxOf(1, (w + 1919) / 1920)
}

/** NAME_WxH.yuv: raw yuv420p frames one after the other (even sizes: chroma w/2 × h/2, as RoiFrame keeps it). */
fun readFrames(f: File): List<Planes> {
    val m = Regex("""_(\d+)x(\d+)\.yuv$""").find(f.name) ?: return emptyList()
    val w = m.groupValues[1].toInt(); val h = m.groupValues[2].toInt()
    val cw = w / 2; val ch = h / 2
    val size = w * h + 2 * cw * ch
    val out = ArrayList<Planes>()
    f.inputStream().buffered(1 shl 20).use { s ->
        var k = 0
        while (true) {
            val b = s.readNBytes(size)
            if (b.size < size) break
            out.add(Planes("${f.name}#${k++}", b.copyOfRange(0, w * h), b.copyOfRange(w * h, w * h + cw * ch), b.copyOfRange(w * h + cw * ch, size), w, h))
        }
    }
    return out
}

/** A window of a frame at even offsets, of any (odd) size: chroma floor(w/2) × floor(h/2) as RoiFrame copies it. */
fun window(p: Planes, x0: Int, y0: Int, w: Int, h: Int): Planes {
    val cw = maxOf(1, w / 2); val ch = maxOf(1, h / 2); val pcw = p.w / 2
    val y = ByteArray(w * h) { val r = it / w; val c = it % w; p.y[(y0 + r) * p.w + x0 + c] }
    val u = ByteArray(cw * ch) { val r = it / cw; val c = it % cw; p.u[(y0 / 2 + r) * pcw + x0 / 2 + c] }
    val v = ByteArray(cw * ch) { val r = it / cw; val c = it % cw; p.v[(y0 / 2 + r) * pcw + x0 / 2 + c] }
    return Planes("${p.name}[${x0},${y0} ${w}x$h]", y, u, v, w, h)
}

/** Light shapes in dark outlines on lines, over noise, bars, grey lines; any size, any chroma. */
fun generated(r: Random, k: Int): Planes {
    val w = r.nextInt(16, 700); val h = r.nextInt(16, 160)
    val cw = maxOf(1, w / 2); val ch = maxOf(1, h / 2)
    val y = ByteArray(w * h); val u = ByteArray(cw * ch) { (128 + r.nextInt(-50, 50)).toByte() }; val v = ByteArray(cw * ch) { (128 + r.nextInt(-50, 50)).toByte() }
    val kind = r.nextInt(4)
    for (i in 0 until w * h) y[i] = when (kind) { 0 -> 40 + (i % w) * 160 / w + r.nextInt(20); 1 -> r.nextInt(256); 2 -> if ((i % w / 7 + i / w / 5) % 2 == 0) 200 else 60; else -> 120 + r.nextInt(60) }.toByte()
    fun rect(x0: Int, y0: Int, x1: Int, y1: Int, c: Int) {
        for (yy in maxOf(0, y0)..minOf(h - 1, y1)) for (xx in maxOf(0, x0)..minOf(w - 1, x1)) y[yy * w + xx] = c.toByte()
    }
    val lineH = maxOf(6, h / 4)
    repeat(1 + r.nextInt(2)) { l ->
        val base = h / 3 + l * (lineH + 4)
        var x = r.nextInt(2, 20)
        while (x < w - 8) {
            val lw = r.nextInt(3, 15); val tall = if (r.nextInt(3) == 0) lineH else r.nextInt(lineH / 3, lineH + 1)
            val th = r.nextInt(1, 3); val ring = if (r.nextInt(4) == 0) r.nextInt(95, 151) else r.nextInt(0, 71)
            rect(x - th, base + lineH - tall - th, x + lw + th, base + lineH + th, ring)
            rect(x, base + lineH - tall, x + lw, base + lineH, r.nextInt(150, 256))
            x += lw + 2 * th + r.nextInt(0, 5)
        }
    }
    repeat(r.nextInt(6)) { val yy = r.nextInt(h); rect(0, yy, w - 1, yy, r.nextInt(80, 176)) }
    return Planes("generated#$k ${w}x$h", y, u, v, w, h)
}

class Result(val argb: IntArray, val letters: IntArray?)

fun viaKotlin(p: Planes, step: Int): Result {
    val a = YuvArgb.argb(p.y, p.u, p.v, p.w, p.h, step)
    return Result(a, ClassicViews.engineLetters(a, maxOf(1, p.w / step), maxOf(1, p.h / step)))
}

fun viaRust(p: Planes, step: Int): Result {
    val r = RustLetters.letters(p.y, p.u, p.v, p.w, p.h, step) ?: error("Rust gave no result for ${p.name}")
    return Result(r.argb, r.letters)
}

var mismatches = 0
var compared = 0
var withLetters = 0
var letterPixels = 0L

/** Returns whether Kotlin found letters. */
fun compare(p: Planes, step: Int): Boolean {
    val k = viaKotlin(p, step); val r = viaRust(p, step)
    compared++
    val sameArgb = k.argb.contentEquals(r.argb)
    val sameLetters = (k.letters == null && r.letters == null) || (k.letters != null && r.letters != null && k.letters.contentEquals(r.letters))
    if (k.letters != null) { withLetters++; letterPixels += k.letters.count { it != -1 } }
    if (!sameArgb || !sameLetters) {
        mismatches++
        if (mismatches <= 10) {
            val firstArgb = k.argb.indices.firstOrNull { k.argb[it] != r.argb.getOrNull(it) }
            println("✖ ${p.name} step $step: picture ${if (sameArgb) "same" else "differs at $firstArgb"}, letters ${if (sameLetters) "same" else "differ (Kotlin ${k.letters?.count { it != -1 }}, Rust ${r.letters?.count { it != -1 }})"}")
        }
    }
    return k.letters != null
}

fun ms(ns: Long, n: Int) = ns / 1e6 / maxOf(1, n)

/** The tracker alone, many times over the subtitle frames (for a sampling profile of where its time goes). */
fun trackerOnly(dir: File) {
    val f = dir.listFiles { x -> x.name.startsWith("sintel_subs_") || x.name.startsWith("bbb_subs_") }!!.first()
    val frames = readFrames(f)
    val p0 = frames.first()
    val outs = frames.map { viaKotlin(it, it.step) }
    val (w, h) = maxOf(1, p0.w / p0.step) to maxOf(1, p0.h / p0.step)
    // its parts that are plain loops over every pixel, timed alone
    val lum = ByteArray(w * h)
    var lumNs = 0L; var fillNs = 0L
    val placeAt = IntArray(w * h)
    repeat(5) { for (o in outs) {
        val a = System.nanoTime()
        for (i in 0 until w * h) { val c = o.argb[i]; lum[i] = ((((c shr 16) and 255) * 3 + ((c shr 8) and 255) * 6 + (c and 255)) / 10).toByte() }
        val b = System.nanoTime()
        java.util.Arrays.fill(placeAt, -1)
        val c = System.nanoTime()
        lumNs += b - a; fillNs += c - b
    } }
    var ns = 0L
    repeat(20) {
        val t = LetterTrack(w, h, 440_000L, 125_000L)
        val s = System.nanoTime()
        for ((i, o) in outs.withIndex()) t.push(i * 125_000L, o.argb, o.letters)
        t.finish(outs.size * 125_000L)
        if (it >= 5) ns += System.nanoTime() - s
    }
    println("tracker ${w}x$h: push %.2f ms per frame; of which its luminance loop %.2f, Arrays.fill %.2f".format(ns / 1e6 / (15 * outs.size), lumNs / 1e6 / (5 * outs.size), fillNs / 1e6 / (5 * outs.size)))
}

fun main(args: Array<String>) {
    if (args.getOrNull(1) == "tracker") { trackerOnly(File(args[0])); return }
    val info = RustLetters.info ?: run { println("✖ libhsocr_letters not loaded (java.library.path=${System.getProperty("java.library.path")})"); exitProcess(2) }
    val report = StringBuilder()
    fun out(s: String) { println(s); report.append(s).append('\n') }
    out("## Rust letters engine vs the app's Kotlin code")
    out("")
    out("- library: `$info`; JVM ${System.getProperty("java.vm.name")} ${System.getProperty("java.version")}, ${System.getProperty("os.arch")}, ${Runtime.getRuntime().availableProcessors()} cores")

    val dir = File(args.getOrElse(0) { "frames" })
    val sets = dir.listFiles { f -> f.name.endsWith(".yuv") }?.sortedBy { it.name }.orEmpty().associate { it.name to readFrames(it) }
    val real = sets.values.flatten()
    if (real.isEmpty()) { out("✖ no real frames in $dir"); exitProcess(2) }

    // 1) equality: every real frame at the scanner's step (4K areas: 2) and at step 1; windows of odd sizes;
    //    generated pictures
    val t0 = System.nanoTime()
    val lettered = HashMap<String, Int>()
    for ((name, fr) in sets) for (p in fr) {
        if (compare(p, p.step)) lettered[name] = (lettered[name] ?: 0) + 1
        if (p.step != 1) compare(p, 1)
    }
    val rnd = Random(334)
    for ((i, p) in real.withIndex()) if (i % 7 == 0 && p.w > 40 && p.h > 40) {
        val w = (p.w - 2 * rnd.nextInt(0, 10)).let { if (it % 2 == 0) it - 1 else it }
        val h = (p.h - 2 * rnd.nextInt(0, 10)).let { if (it % 2 == 0) it - 1 else it }
        val x0 = 2 * rnd.nextInt(0, (p.w - w) / 2 + 1).coerceAtMost((p.w - w) / 2)
        val y0 = 2 * rnd.nextInt(0, (p.h - h) / 2 + 1).coerceAtMost((p.h - h) / 2)
        val wp = window(p, x0, y0, w, h)
        compare(wp, 1); compare(wp, 3)
    }
    repeat(800) { compare(generated(rnd, it), if (it % 5 == 0) 2 else 1) }
    out("- equality: $compared pictures (${real.size} real frames from ${sets.keys.joinToString()}, windows of odd sizes, 800 generated), " +
        "$withLetters with letters ($letterPixels letter pixels): **$mismatches different** (%.0f s)".format((System.nanoTime() - t0) / 1e9))
    for ((name, fr) in sets) out("  - $name: ${fr.size} frames ${fr.first().w}×${fr.first().h} (step ${fr.first().step}), ${lettered[name] ?: 0} with letters")

    // 2) speed: the subtitle frames, after Kotlin's code is compiled (two passes first)
    val timed = sets.entries.maxByOrNull { e -> lettered[e.key] ?: 0 }!!.value
    repeat(2) { for (p in timed) { viaKotlin(p, p.step); viaRust(p, p.step) } }
    var kNs = 0L; var rNs = 0L
    repeat(3) {
        for (p in timed) {
            val a = System.nanoTime(); viaKotlin(p, p.step); val b = System.nanoTime(); viaRust(p, p.step); val c = System.nanoTime()
            kNs += b - a; rNs += c - b
        }
    }
    val n1 = timed.size * 3
    out("")
    out("| ${timed.first().w}×${timed.first().h}, one core | Kotlin | Rust | × |")
    out("|---|---|---|---|")
    out("| ms per frame | %.2f | %.2f | %.1f |".format(ms(kNs, n1), ms(rNs, n1), kNs.toDouble() / rNs))
    val threads = Runtime.getRuntime().availableProcessors()
    fun allCores(f: (Planes) -> Unit): Double {
        val pool = Executors.newFixedThreadPool(threads)
        val next = AtomicInteger(0)
        val total = timed.size * 4
        val s = System.nanoTime()
        val jobs = (0 until threads).map { pool.submit { while (true) { val i = next.getAndIncrement(); if (i >= total) break; f(timed[i % timed.size]) } } }
        jobs.forEach { it.get() }
        pool.shutdown()
        return total / ((System.nanoTime() - s) / 1e9)
    }
    allCores { viaKotlin(it, it.step) }; allCores { viaRust(it, it.step) }
    val kf = allCores { viaKotlin(it, it.step) }; val rf = allCores { viaRust(it, it.step) }
    out("| frames/s on $threads cores (measured) | %.0f | %.0f | %.1f |".format(kf, rf, rf / kf))

    // 3) the tracker, which runs on the decoding thread alone, in order (its time bounds the whole scan)
    val p0 = timed.first()
    val outs = timed.map { viaKotlin(it, it.step) }
    var trackNs = 0L
    repeat(2) { pass ->
        val t = LetterTrack(maxOf(1, p0.w / p0.step), maxOf(1, p0.h / p0.step), 440_000L, 125_000L)
        val s = System.nanoTime()
        for ((i, o) in outs.withIndex()) t.push(i * 125_000L, o.argb, o.letters)
        t.finish(outs.size * 125_000L)
        if (pass == 1) trackNs = System.nanoTime() - s
    }
    out("| LetterTrack.push, one thread (ms per frame) | %.2f | — | |".format(ms(trackNs, outs.size)))
    // 3.0.34: the tracker fed what the workers prepare (LetterTrack.prepare): the same lines, less work on its thread
    val (tw, th) = maxOf(1, p0.w / p0.step) to maxOf(1, p0.h / p0.step)
    val preps = outs.map { LetterTrack.prepare(it.argb, it.letters, tw, th) }
    fun lines(prep: Boolean): Pair<List<LetterTrack.Line>, Long> {
        val t = LetterTrack(tw, th, 440_000L, 125_000L)
        val got = ArrayList<LetterTrack.Line>()
        val s = System.nanoTime()
        for ((i, o) in outs.withIndex()) got += t.push(i * 125_000L, o.argb, o.letters, if (prep) preps[i] else null)
        got += t.finish(outs.size * 125_000L)
        return got to System.nanoTime() - s
    }
    lines(true); lines(false)
    val (plain, plainNs) = lines(false)
    val (fed, fedNs) = lines(true)
    val sameLines = plain.size == fed.size && plain.indices.all { k ->
        val a = plain[k]; val b = fed[k]
        a.startUs == b.startUs && a.endUs == b.endUs && a.ink == b.ink && a.box.contentEquals(b.box) && a.argb.contentEquals(b.argb)
    }
    if (!sameLines) mismatches++
    out("| LetterTrack.push fed by the workers (ms per frame) | %.2f (was %.2f) | | |".format(ms(fedNs, outs.size), ms(plainNs, outs.size)))
    out("- tracker: ${plain.size} lines without, ${fed.size} with the workers' preparation: " + if (sameLines) "**the same lines, times and pictures**" else "**✖ DIFFERENT**")
    out("")
    out(if (mismatches == 0) "✓ Rust = Kotlin on every picture" else "✖ $mismatches pictures differ")
    System.getenv("GITHUB_STEP_SUMMARY")?.let { File(it).appendText(report.toString()) }
    exitProcess(if (mismatches == 0) 0 else 1)
}
