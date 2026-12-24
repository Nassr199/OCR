// RowsOf @LIST… : each picture as the reader is shown it — the picture, its two pages, how high its letters are —, made by the app's own code
// (PageReader.sheets) and written one after another to the standard output, for native/rust/examples/rowcli.rs. INKS: a file of the colours known of
// the lines (name TAB r,g,b,tall,x0,y0,x1,y1;…), as the video engine knows them. FINDER, CLOSER: the networks. THREADS.
import com.abdulrahman.hardsubocr.core.*
import java.awt.image.BufferedImage
import java.io.*
import java.nio.*
import java.util.concurrent.*
import javax.imageio.ImageIO
fun main(args: Array<String>) {
    val files = args.flatMap { if (it.startsWith("@")) File(it.drop(1)).readLines().filter { l -> l.isNotBlank() } else listOf(it) }
    val inks = System.getenv("INKS")?.let { f -> File(f).readLines().associate { l -> l.substringBefore('\t') to l.substringAfter('\t').split(';').filter { it.isNotBlank() }.map { q -> q.split(',').map { it.toInt() }.toIntArray() } } } ?: emptyMap()
    fun net(v: String) = File(System.getenv(v)).readBytes()
    val made = ThreadLocal.withInitial { LetterEyes(RustNet.loadShares(net("FINDER")), RustNet.loadShares(net("CLOSER"))) }
    val pool = Executors.newFixedThreadPool(System.getenv("THREADS")?.toInt() ?: 2); val out = BufferedOutputStream(FileOutputStream(FileDescriptor.out), 1 shl 20); val room = Semaphore(8)
    val jobs = files.map { f -> room.acquire(); pool.submit(Callable { try {
        val k = File(f).name.substringBeforeLast('.'); val b = ImageIO.read(File(f)); val i = BufferedImage(b.width, b.height, BufferedImage.TYPE_INT_ARGB).also { o -> val g = o.createGraphics(); g.drawImage(b, 0, 0, null); g.dispose() }
        val own = Pixels(i.getRGB(0, 0, i.width, i.height, null, 0, i.width), i.width, i.height); val (sheets, _) = PageReader.sheets(own, inks[k] ?: emptyList(), made.get())
        val n = sheets.firstOrNull { it.byEyes }; val c = sheets.firstOrNull { !it.byEyes }; val m = n ?: c; val p = m?.picture ?: own
        val a = k.toByteArray(); val q = ByteBuffer.allocate(40 + a.size + 4 * p.w * p.h + (n?.let { it.page.w * it.page.h } ?: 0) + (c?.let { it.page.w * it.page.h } ?: 0)).order(ByteOrder.LITTLE_ENDIAN)
        q.putInt(a.size); q.put(a); q.putInt(p.w); q.putInt(p.h); for (v in p.argb) q.putInt(v)
        for (s in listOf(n, c)) { q.putInt(s?.page?.w ?: 0); q.putInt(s?.page?.h ?: 0); s?.page?.let { g -> for (v in g.argb) q.put((v and 255).toByte()) } }
        q.putFloat((m?.page?.tall ?: 0).toFloat()); synchronized(out) { out.write(q.array(), 0, q.position()) }
    } catch (e: Throwable) { System.err.println("$f $e") } finally { room.release() } }) }
    jobs.forEach { it.get() }; out.flush(); pool.shutdown()
}
