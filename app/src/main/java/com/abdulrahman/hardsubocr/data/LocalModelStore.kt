package com.abdulrahman.hardsubocr.data

import android.app.ActivityManager
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import com.abdulrahman.hardsubocr.core.RangeDownloader
import com.abdulrahman.hardsubocr.core.Gguf
import com.abdulrahman.hardsubocr.core.LocalModel
import com.abdulrahman.hardsubocr.core.LocalPresets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/**
 * 3.0.46: where local models live and how they come in. Each model is a folder of its own (its id) in the app's
 * models folder — app-specific storage, gone with the app, no permission needed — holding its two GGUF files.
 *
 * They come in two ways: copied from the phone (the system's file picker; each file's header is read first, so a
 * file that is not a GGUF model or vision file is refused before anything is copied), or downloaded. 3.0.48: the
 * app downloads them itself over several connections at once ([ModelDownloads]: it keeps going in the background,
 * continues after a dropped connection or a stopped app, and shows its progress in the notifications); Android's
 * download manager read a file over one connection, whose speed the CDN caps and each phone's own download manager
 * decides. Every file is hashed (SHA-256); a known model's download must match its hash or it is thrown away.
 */
class LocalModelStore(private val context: Context) {

    val root: File
        get() = (context.getExternalFilesDir("models") ?: File(context.filesDir, "models")).apply { mkdirs() }

    private fun folderOf(id: String) = File(root, id)

    /** The model's two files, when both are there and whole. */
    fun filesOf(m: LocalModel): Pair<File, File>? {
        val a = File(folderOf(m.id), m.modelFile)
        val b = File(folderOf(m.id), m.mmprojFile)
        return if (a.isFile && b.isFile && a.length() == m.modelBytes && b.length() == m.mmprojBytes) a to b else null
    }

    fun delete(m: LocalModel) {
        val dir = folderOf(m.id)
        dir.listFiles()?.forEach { it.delete() }
        dir.delete()
    }

    /** Free space where models are kept. */
    fun freeBytes(): Long = runCatching { StatFs(root.path).availableBytes }.getOrDefault(Long.MAX_VALUE)

    /** The phone's memory, all of it. */
    fun totalMemory(): Long = runCatching {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }.totalMem
    }.getOrDefault(0L)

    // ------------------------------------------------------------------ from the phone

    /** One file picked on the phone: its name, size and GGUF header (or why it is not one). */
    class Picked(val uri: Uri, val name: String, val size: Long, val header: Gguf.Header?, val error: String?)

    suspend fun inspect(uri: Uri): Picked = withContext(Dispatchers.IO) {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "model.gguf"
        var size = -1L
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getString(0)?.let { name = it }
                    if (!c.isNull(1)) size = c.getLong(1)
                }
            }
        }
        try {
            val h = context.contentResolver.openInputStream(uri)?.use { Gguf.read(BufferedInputStream(it, 1 shl 20)) }
                ?: return@withContext Picked(uri, name, size, null, "تعذّر فتح الملف")
            Picked(uri, name, size, h, null)
        } catch (e: Gguf.NotGguf) {
            Picked(uri, name, size, null, e.message)
        } catch (e: IOException) {
            Picked(uri, name, size, null, "ليس ملف GGUF كاملًا (${e.message ?: "انتهى الملف قبل ترويسته"})")
        }
    }

    /**
     * Copies a model and its vision file into a folder of their own, hashing both on the way. [progress] gets
     * the share done (0..1). The model's id comes from its hash: the same file brought in twice is one model.
     */
    suspend fun importPair(model: Picked, mmproj: Picked, progress: (Float) -> Unit): LocalModel = withContext(Dispatchers.IO) {
        val mh = model.header ?: throw IOException("ملف النموذج غير صالح")
        val total = maxOf(0L, model.size) + maxOf(0L, mmproj.size)
        if (total > 0 && freeBytes() < total + 256L * 1024 * 1024) throw IOException("المساحة الفارغة لا تكفي: يحتاج ${gb(total)} وفي الجوال ${gb(freeBytes())}")
        val tmp = File(root, ".in-" + System.currentTimeMillis()).apply { mkdirs() }
        try {
            val modelName = safeName(model.name, "model.gguf")
            var mmName = safeName(mmproj.name, "mmproj.gguf")
            if (mmName == modelName) mmName = "mmproj-$mmName"
            var done = 0L
            val step: (Long) -> Unit = { n -> done += n; if (total > 0) progress((done.toDouble() / total).toFloat().coerceIn(0f, 1f)) }
            val a = File(tmp, modelName)
            val b = File(tmp, mmName)
            val shaA = copyHashing(model.uri, a, step)
            copyHashing(mmproj.uri, b, step)
            val preset = LocalPresets.ALL.firstOrNull { it.model.sha256 == shaA }
            val id = preset?.id ?: ("m-" + shaA.take(12))
            val dest = folderOf(id)
            if (dest.exists()) {
                dest.listFiles()?.forEach { it.delete() }
                dest.delete()
            }
            if (!tmp.renameTo(dest)) throw IOException("تعذّر نقل الملفين إلى مجلد النماذج")
            LocalModel(
                id = id,
                // the file's name says more than general.name (often a training run's name)
                name = preset?.name ?: modelName.removeSuffix(".gguf"),
                modelFile = modelName, mmprojFile = mmName,
                modelBytes = File(dest, modelName).length(), mmprojBytes = File(dest, mmName).length(),
                arch = mh.architecture.orEmpty(), quant = mh.quantization.orEmpty(), sha256 = shaA,
                preset = preset?.id, thinks = mh.thinks
            )
        } finally {
            if (tmp.exists()) { tmp.listFiles()?.forEach { it.delete() }; tmp.delete() }
        }
    }

    private suspend fun copyHashing(uri: Uri, to: File, step: (Long) -> Unit): String {
        val md = MessageDigest.getInstance("SHA-256")
        val input: InputStream = context.contentResolver.openInputStream(uri) ?: throw IOException("تعذّر فتح الملف")
        input.use { inp ->
            to.outputStream().use { out ->
                val buf = ByteArray(1 shl 20)
                while (true) {
                    coroutineContext.ensureActive()
                    val n = inp.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                    out.write(buf, 0, n)
                    step(n.toLong())
                }
            }
        }
        return hex(md.digest())
    }

    // ------------------------------------------------------------------ downloads

    /**
     * A download in progress: the model it becomes and its files. [ids]: the system download manager's ids of a
     * download 3.0.47 started (still followed there); 3.0.48's own downloads have none ([inApp]).
     */
    class Download(val id: String, val name: String, val preset: String?, val files: List<String>, val urls: List<String>, val ids: List<Long>, val sha: List<String>) {
        fun ser(): String = listOf(id, name, preset.orEmpty(), files.joinToString("\u001E"), urls.joinToString("\u001E"), ids.joinToString("\u001E"), sha.joinToString("\u001E"), sizes.joinToString("\u001E"), if (paused) "1" else "").joinToString("\u001F")

        val inApp: Boolean get() = ids.isEmpty()

        /** The files' sizes known beforehand (a model from the list), 0 when unknown. */
        var sizes: List<Long> = emptyList()

        /** 3.0.49: paused by the user; it continues from its complete pieces when resumed. */
        var paused: Boolean = false

        companion object {
            fun parse(s: String?): Download? = runCatching {
                val p = s!!.split('\u001F')
                fun list(i: Int) = p[i].split('\u001E').filter { it.isNotEmpty() }
                Download(p[0], p[1], p[2].ifEmpty { null }, list(3), list(4), list(5).map { it.toLong() }, p[6].split('\u001E')).also { d ->
                    d.sizes = p.getOrNull(7)?.split('\u001E')?.mapNotNull { it.toLongOrNull() }.orEmpty()
                    d.paused = p.getOrNull(8) == "1"
                }
            }.getOrNull()
        }
    }

    /**
     * [connections]: open now (3.0.49, the app's own downloads); [paused] / [cancelled]: as the saved download says now,
     * which the notification's buttons change too (the saved download is the one record both sides read).
     */
    class DownloadState(val done: Long, val total: Long, val finished: Boolean, val failed: String?, val connections: Int = 0,
                        val paused: Boolean = false, val cancelled: Boolean = false)

    private val dm: DownloadManager get() = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    private fun dlFolder(id: String) = File(root, ".dl/$id")

    /**
     * Starts the files' download in the app ([ModelDownloads]). [sha]: the files' known hashes ("" when unknown).
     * The download goes on in the background; [state] tells how far it is.
     */
    fun startDownload(id: String, name: String, preset: String?, urls: List<String>, files: List<String>, sha: List<String>, sizes: List<Long>): Download {
        if (context.getExternalFilesDir("models") == null) throw IOException("تخزين الجوال غير متاح الآن")
        val need = sizes.sum()
        if (need > 0 && freeBytes() < need + 256L * 1024 * 1024) throw IOException("المساحة الفارغة لا تكفي: يحتاج ${gb(need)} وفي الجوال ${gb(freeBytes())}")
        val dir = dlFolder(id)
        ModelDownloads.cancel(id)
        dir.listFiles()?.forEach { it.delete() }
        dir.mkdirs()
        val d = Download(id, name, preset, files, urls, emptyList(), sha).also { it.sizes = sizes }
        ModelDownloads.start(context, id, name, urls, files.map { File(dir, it) }, sizes)
        return d
    }

    fun state(d: Download): DownloadState {
        if (d.inApp) {
            val saved = Download.parse(Settings(context).localDownload)
            if (saved == null || saved.id != d.id) return DownloadState(0, 0, false, null, cancelled = true)
            if (saved.paused) return DownloadState(doneOnDisk(saved), saved.sizes.sum(), false, null, paused = true)
            // a download the process lost (the app was closed) continues from its last complete piece
            val a = ModelDownloads.get(d.id) ?: ModelDownloads.start(context, d.id, d.name, d.urls, d.files.map { File(dlFolder(d.id), it) }, d.sizes)
            return DownloadState(a.done, a.total, a.finished, a.error, a.progress.sumOf { it.connections.get() })
        }
        var done = 0L
        var total = 0L
        var allOk = true
        var failed: String? = null
        val q = DownloadManager.Query().setFilterById(*d.ids.toLongArray())
        var seen = 0
        dm.query(q)?.use { c ->
            val iDone = c.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
            val iTotal = c.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
            val iStatus = c.getColumnIndex(DownloadManager.COLUMN_STATUS)
            val iReason = c.getColumnIndex(DownloadManager.COLUMN_REASON)
            while (c.moveToNext()) {
                seen++
                done += c.getLong(iDone).coerceAtLeast(0)
                total += c.getLong(iTotal).coerceAtLeast(0)
                when (c.getInt(iStatus)) {
                    DownloadManager.STATUS_SUCCESSFUL -> Unit
                    DownloadManager.STATUS_FAILED -> { allOk = false; failed = reason(c.getInt(iReason)) }
                    else -> allOk = false
                }
            }
        }
        if (seen < d.ids.size) return DownloadState(done, total, false, "أُلغي التنزيل")
        return DownloadState(done, total, allOk, failed)
    }

    /**
     * 3.0.49: stops the download and keeps its complete pieces ([resume] continues from them). The saved download
     * records it, so the app's screen and the notification agree whichever of them paused it.
     */
    fun pause(d: Download) {
        ModelDownloads.cancel(d.id)
        d.paused = true
        val st = Settings(context)
        if (Download.parse(st.localDownload)?.id == d.id) st.localDownload = d.ser()
    }

    fun resume(d: Download) {
        androidx.core.app.NotificationManagerCompat.from(context).cancel(com.abdulrahman.hardsubocr.job.Notifications.ID_DOWNLOAD_PAUSED)
        d.paused = false
        val st = Settings(context)
        if (Download.parse(st.localDownload)?.id == d.id) st.localDownload = d.ser()
        ModelDownloads.start(context, d.id, d.name, d.urls, d.files.map { File(dlFolder(d.id), it) }, d.sizes)
    }

    /** The saved download (the one in progress or paused), as both the app's screen and the notification read it. */
    fun saved(): Download? = Download.parse(Settings(context).localDownload)

    /** Cancels the saved download from outside the app's screen (the notification): its files go, the record too. */
    fun cancelSaved() {
        val d = saved() ?: return
        cancel(d)
        Settings(context).localDownload = null
    }

    /** The bytes a stopped download already has on disk: each file's complete pieces, or the whole file once it is done. */
    fun doneOnDisk(d: Download): Long = d.files.sumOf { name ->
        val f = File(dlFolder(d.id), name)
        RangeDownloader.doneOnDisk(f) ?: if (f.isFile) f.length() else 0L
    }

    fun cancel(d: Download) {
        androidx.core.app.NotificationManagerCompat.from(context).cancel(com.abdulrahman.hardsubocr.job.Notifications.ID_DOWNLOAD_PAUSED)
        ModelDownloads.cancel(d.id)
        if (!d.inApp) runCatching { dm.remove(*d.ids.toLongArray()) }
        dlFolder(d.id).let { dir -> dir.listFiles()?.forEach { it.delete() }; dir.delete() }
    }

    /**
     * Both files are down: their headers are read and their hashes checked (a known model must match), then they
     * move into the model's folder. [progress]: the share hashed.
     */
    suspend fun finishDownload(d: Download, progress: (Float) -> Unit): LocalModel = withContext(Dispatchers.IO) {
        val dir = dlFolder(d.id)
        val files = d.files.map { File(dir, it) }
        try {
            if (files.any { !it.isFile }) throw IOException("لم يكتمل تنزيل الملفين")
            val headers = files.map { f -> f.inputStream().use { Gguf.read(BufferedInputStream(it, 1 shl 20)) } }
            val modelAt = headers.indexOfFirst { !it.isVisionProjector }
            val mmAt = headers.indexOfFirst { it.isVisionProjector }
            if (modelAt < 0 || mmAt < 0) throw IOException("يلزم ملف نموذج وملف رؤية (mmproj): " + headers.joinToString("، ") { it.architecture ?: "?" })
            val total = files.sumOf { it.length() }
            var done = 0L
            val shas = files.mapIndexed { i, f ->
                val md = MessageDigest.getInstance("SHA-256")
                f.inputStream().use { inp ->
                    val buf = ByteArray(1 shl 20)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = inp.read(buf)
                        if (n < 0) break
                        md.update(buf, 0, n)
                        done += n
                        progress((done.toDouble() / total).toFloat())
                    }
                }
                hex(md.digest()).also { got ->
                    val want = d.sha.getOrNull(i).orEmpty()
                    if (want.isNotEmpty() && !want.equals(got, ignoreCase = true)) throw IOException("الملف «${d.files[i]}» وصل تالفًا (لا يطابق بصمته SHA-256) — أعد التنزيل")
                }
            }
            val preset = LocalPresets.find(d.preset) ?: LocalPresets.ALL.firstOrNull { it.model.sha256 == shas[modelAt] }
            val id = preset?.id ?: d.id
            val dest = folderOf(id)
            if (dest.exists()) { dest.listFiles()?.forEach { it.delete() }; dest.delete() }
            dest.mkdirs()
            for (f in files) if (!f.renameTo(File(dest, f.name))) throw IOException("تعذّر نقل «${f.name}» إلى مجلد النماذج")
            val mh = headers[modelAt]
            LocalModel(
                id = id,
                name = preset?.name ?: d.name,
                modelFile = d.files[modelAt], mmprojFile = d.files[mmAt],
                modelBytes = File(dest, d.files[modelAt]).length(), mmprojBytes = File(dest, d.files[mmAt]).length(),
                arch = mh.architecture.orEmpty(), quant = mh.quantization.orEmpty(), sha256 = shas[modelAt],
                preset = preset?.id, thinks = mh.thinks
            )
        } finally {
            ModelDownloads.forget(d.id)
            if (!d.inApp) runCatching { dm.remove(*d.ids.toLongArray()) }
            dir.listFiles()?.forEach { it.delete() }
            dir.delete()
        }
    }

    private fun reason(code: Int): String = when (code) {
        DownloadManager.ERROR_INSUFFICIENT_SPACE -> "المساحة الفارغة لا تكفي"
        DownloadManager.ERROR_DEVICE_NOT_FOUND -> "تخزين الجوال غير متاح"
        DownloadManager.ERROR_CANNOT_RESUME -> "تعذّر استئناف التنزيل — أعده من جديد"
        DownloadManager.ERROR_HTTP_DATA_ERROR -> "انقطع الاتصال أثناء التنزيل"
        DownloadManager.ERROR_TOO_MANY_REDIRECTS -> "الرابط يحوّل إلى روابط كثيرة"
        DownloadManager.ERROR_UNHANDLED_HTTP_CODE -> "الخادم رفض الطلب"
        in 400..599 -> "الخادم أعاد $code"
        else -> "تعذّر التنزيل ($code)"
    }

    companion object {
        fun hex(b: ByteArray): String = b.joinToString("") { "%02x".format(it) }

        /** Sizes as the phone's own Files app writes them (1 MB = 1000 × 1000 bytes). */
        fun gb(bytes: Long): String =
            if (bytes >= 1_000_000_000L) "%.1f غ.ب".format(java.util.Locale.US, bytes / 1e9)
            else "%d م.ب".format(java.util.Locale.US, (bytes + 500_000) / 1_000_000)

        /** A file name kept to letters, digits and . _ - (the picker's name can hold anything). */
        fun safeName(name: String, fallback: String): String {
            val n = name.substringAfterLast('/').map { c -> if (c.isLetterOrDigit() || c == '.' || c == '_' || c == '-') c else '_' }.joinToString("").trim('.', '_')
            return if (n.isEmpty()) fallback else if (n.endsWith(".gguf", ignoreCase = true)) n else "$n.gguf"
        }

        /** A Hugging Face page link (…/blob/…) → the file itself (…/resolve/…). */
        fun fileLink(url: String): String {
            val u = url.trim()
            return if (u.startsWith("https://huggingface.co/") && "/blob/" in u) u.replaceFirst("/blob/", "/resolve/") else u
        }

        /**
         * Threads for the phone's model: its fast cores (those within 60 % of the fastest one's top clock), at least
         * 2, at most 8; a phone that does not tell its clocks gets half its cores.
         */
        fun threads(): Int {
            val n = Runtime.getRuntime().availableProcessors()
            val freqs = (0 until n).mapNotNull { i ->
                runCatching { File("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq").readText().trim().toLong() }.getOrNull()
            }
            if (freqs.size < n || freqs.isEmpty()) return (n / 2).coerceIn(2, 4)
            val top = freqs.max()
            return freqs.count { it * 10 >= top * 6 }.coerceIn(2, 8)
        }
    }
}
