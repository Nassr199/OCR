package com.abdulrahman.hardsubocr.net

import com.abdulrahman.hardsubocr.core.RangeBody
import com.abdulrahman.hardsubocr.core.RangeSource
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * 3.0.48: the model downloader's connections ([com.abdulrahman.hardsubocr.core.RangeDownloader]). HTTP/1.1 on
 * purpose: over HTTP/2 OkHttp would put every part on ONE connection to the CDN, and a single connection is
 * exactly the limit the parts are there to pass. Redirects are followed (Hugging Face sends each request to its
 * CDN with a fresh signed link) and the Range header goes with them.
 */
class OkRangeSource(base: OkHttpClient = Net.client) : RangeSource {
    private val client = base.newBuilder()
        .protocols(listOf(Protocol.HTTP_1_1))
        .connectionPool(okhttp3.ConnectionPool(12, 1, TimeUnit.MINUTES))
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    override fun open(url: String, from: Long, to: Long): RangeBody {
        val req = Request.Builder().url(url)
            .header("Range", "bytes=$from-" + (if (to >= 0) "$to" else ""))
            .header("Accept-Encoding", "identity")
            .get().build()
        val resp = client.newCall(req).execute()
        val body = resp.body
        val stream = body?.byteStream()
        return object : RangeBody {
            override val status = resp.code
            override val contentRange: String? = resp.header("Content-Range")
            override val contentLength = body?.contentLength() ?: -1L
            override fun read(buf: ByteArray): Int = stream?.read(buf) ?: -1
            override fun close() = resp.close()
        }
    }
}
