package com.abdulrahman.hardsubocr.data

import android.content.Context
import com.abdulrahman.hardsubocr.core.DiagLog
import com.abdulrahman.hardsubocr.core.RangeDownloader
import com.abdulrahman.hardsubocr.job.ModelDownloadService
import com.abdulrahman.hardsubocr.net.OkRangeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * 3.0.48: the local models' downloads, made by the app itself ([RangeDownloader], several connections at once) in
 * place of Android's download manager. They run in the app's process, kept alive by [ModelDownloadService] (a
 * foreground service with the progress in the notifications) while the app is in the background. A download the
 * process lost (the system ended the app) continues from its last complete piece the next time it is asked about.
 */
object ModelDownloads {
    /**
     * Connections per file at the start; 3.0.49: more are added while they bring speed, up to [MAX_CONNECTIONS]
     * (measured from the workspace on Nuqta's 560 MB file: 6 fixed 56 MB/s, 12 fixed 76 MB/s, 6 growing to 10: 58–72 MB/s).
     */
    const val CONNECTIONS = 8
    const val MAX_CONNECTIONS = 16

    class Active(val id: String, val name: String, val downloaders: List<RangeDownloader>, val progress: List<RangeDownloader.Progress>, val sizes: List<Long>) {
        lateinit var job: Job
        @Volatile var error: String? = null
        @Volatile var finished = false
        val startedAt = System.currentTimeMillis()

        val done: Long get() = progress.sumOf { it.done.get() }
        /** Each file's size as the server gave it, else the size known beforehand (a model from the list). */
        val total: Long get() = progress.indices.sumOf { i -> progress[i].total.takeIf { it > 0 } ?: sizes.getOrElse(i) { 0L } }
        val running: Boolean get() = !finished && error == null && !job.isCompleted
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val active = ConcurrentHashMap<String, Active>()

    fun get(id: String): Active? = active[id]

    fun running(): List<Active> = active.values.filter { it.running }

    /** Starts (or continues, from the pieces on disk) the download [id]: its files one after the other. */
    @Synchronized
    fun start(context: Context, id: String, name: String, urls: List<String>, dests: List<File>, sizes: List<Long>): Active {
        active[id]?.let { if (it.running || it.finished) return it }
        val app = context.applicationContext
        val a = Active(id, name, urls.map { RangeDownloader(OkRangeSource(), connections = CONNECTIONS, maxConnections = MAX_CONNECTIONS) }, urls.map { RangeDownloader.Progress() }, sizes)
        a.job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                for (i in urls.indices) a.downloaders[i].download(urls[i], dests[i], a.progress[i])
                a.finished = true
                val sec = (System.currentTimeMillis() - a.startedAt) / 1000.0
                DiagLog.i("Download", "%s: %d MB in %.1f s (%.1f MB/s, %d connections per file)".format(
                    java.util.Locale.US, name, a.done shr 20, sec, a.done / 1048576.0 / sec.coerceAtLeast(0.001), CONNECTIONS))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                a.error = e.message ?: e.javaClass.simpleName
                DiagLog.w("Download", "$name: ${a.error}")
            }
        }
        active[id] = a
        a.job.start()
        ModelDownloadService.start(app)
        return a
    }

    /** Stops [id] at once (its files are deleted by the caller). */
    fun cancel(id: String) {
        active.remove(id)?.let { a -> a.downloaders.forEach { it.abort() }; a.job.cancel() }
    }

    /** A finished or failed download leaves the list once the app has taken its files. */
    fun forget(id: String) { active.remove(id) }
}
