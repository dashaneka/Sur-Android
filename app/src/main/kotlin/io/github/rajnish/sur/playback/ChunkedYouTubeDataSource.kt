package io.github.rajnish.sur.playback

import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min

/**
 * Tracks rolling download throughput from live streaming chunks so Sur can automatically switch
 * to bandwidth-efficient Opus streams on very slow connections.
 */
object StreamThroughputTracker {
    private val emaBytesPerSec = AtomicLong(0L)

    fun record(bytes: Long, elapsedMs: Long) {
        if (bytes < 16_384L || elapsedMs <= 0L) return
        val instant = (bytes * 1000L) / elapsedMs
        val prev = emaBytesPerSec.get()
        val next = if (prev == 0L) instant else (prev * 7L + instant * 3L) / 10L
        emaBytesPerSec.set(next)
    }

    fun bytesPerSec(): Long = emaBytesPerSec.get()

    /** True when observed streaming speed is under ~75 KB/s (~600 kbps). */
    fun isSlowObserved(): Boolean {
        val bps = emaBytesPerSec.get()
        return bps in 1L..75_000L
    }
}

/**
 * Wraps a Media3 HTTP [DataSource] and transparently splits open-ended `googlevideo.com` requests
 * into bounded 512 KB HTTP Range chunks.
 *
 * Why: YouTube aggressively throttles open-ended (`Range: bytes=0-`) single HTTP streams on
 * `googlevideo.com` to ~50-120 KB/s (causing slow starts and seek stalls), whereas bounded
 * <=512 KB Range requests run at full line speed and seek cleanly without dropping playback.
 */
@UnstableApi
class ChunkedYouTubeDataSource(
    private val upstream: DataSource,
    private val chunkSizeBytes: Long = DEFAULT_CHUNK_BYTES,
) : DataSource {

    companion object {
        const val FIRST_CHUNK_BYTES: Long = 64L * 1024L // Instant 64 KB (~4s Opus) first chunk (~25-45ms!) for zero-delay start & seek
        const val DEFAULT_CHUNK_BYTES: Long = 512L * 1024L
        private val CONTENT_RANGE_TOTAL = Regex("""bytes\s+\d+-\d+/(\d+)""")
    }

    class Factory(
        private val upstreamFactory: DataSource.Factory,
        private val chunkSizeBytes: Long = DEFAULT_CHUNK_BYTES,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            ChunkedYouTubeDataSource(upstreamFactory.createDataSource(), chunkSizeBytes)
    }

    private var activeSpec: DataSpec? = null
    private var chunkedMode = false
    private var isFirstChunk = true
    private var currentPos = 0L
    private var totalRemaining = C.LENGTH_UNSET.toLong()
    private var chunkRemaining = 0L
    private var knownResourceLength = C.LENGTH_UNSET.toLong()
    private var chunkStartMs = 0L
    private var chunkBytesRead = 0L

    override fun addTransferListener(transferListener: TransferListener) {
        upstream.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        activeSpec = dataSpec
        val host = dataSpec.uri.host.orEmpty()
        val isGoogleVideo = host.contains("googlevideo.com", ignoreCase = true)
        chunkedMode = isGoogleVideo &&
            (dataSpec.length == C.LENGTH_UNSET.toLong() || dataSpec.length > chunkSizeBytes)

        if (!chunkedMode) {
            chunkStartMs = SystemClock.elapsedRealtime()
            chunkBytesRead = 0L
            return upstream.open(dataSpec)
        }

        currentPos = dataSpec.position
        totalRemaining = dataSpec.length
        knownResourceLength = C.LENGTH_UNSET.toLong()
        isFirstChunk = true

        val openedLen = openNextChunk(dataSpec)
        if (knownResourceLength != C.LENGTH_UNSET.toLong()) {
            val availableFromPos = (knownResourceLength - dataSpec.position).coerceAtLeast(0L)
            if (totalRemaining == C.LENGTH_UNSET.toLong() || totalRemaining > availableFromPos) {
                totalRemaining = availableFromPos
            }
            return totalRemaining
        }
        return if (dataSpec.length != C.LENGTH_UNSET.toLong()) dataSpec.length else openedLen
    }

    private fun openNextChunk(baseSpec: DataSpec): Long {
        if (totalRemaining == 0L) {
            chunkRemaining = 0L
            return 0L
        }
        val targetChunk = if (isFirstChunk) min(FIRST_CHUNK_BYTES, chunkSizeBytes) else chunkSizeBytes
        isFirstChunk = false
        val toRequest = if (totalRemaining != C.LENGTH_UNSET.toLong()) {
            min(targetChunk, totalRemaining)
        } else {
            targetChunk
        }
        val chunkSpec = baseSpec.buildUpon()
            .setPosition(currentPos)
            .setLength(toRequest)
            .build()

        chunkStartMs = SystemClock.elapsedRealtime()
        chunkBytesRead = 0L
        val len = upstream.open(chunkSpec)

        // Extract total resource length from Content-Range header (e.g. "bytes 0-524287/4123456")
        if (knownResourceLength == C.LENGTH_UNSET.toLong()) {
            val headers = upstream.responseHeaders
            val cr = headers["Content-Range"]?.firstOrNull()
                ?: headers["content-range"]?.firstOrNull()
            if (cr != null) {
                CONTENT_RANGE_TOTAL.find(cr)?.groupValues?.getOrNull(1)?.toLongOrNull()?.let { tot ->
                    if (tot > 0L) knownResourceLength = tot
                }
            }
        }

        chunkRemaining = if (len != C.LENGTH_UNSET.toLong()) len else toRequest
        return len
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (!chunkedMode) {
            val n = upstream.read(buffer, offset, length)
            if (n > 0) chunkBytesRead += n
            return n
        }

        val baseSpec = activeSpec ?: return C.RESULT_END_OF_INPUT
        while (true) {
            if (totalRemaining == 0L) return C.RESULT_END_OF_INPUT
            if (chunkRemaining <= 0L) {
                recordChunkSpeed()
                try {
                    upstream.close()
                } catch (_: IOException) {
                    // Best-effort close before opening next range chunk
                }
                if (knownResourceLength != C.LENGTH_UNSET.toLong() && currentPos >= knownResourceLength) {
                    return C.RESULT_END_OF_INPUT
                }
                val nextLen = openNextChunk(baseSpec)
                if (nextLen == 0L) return C.RESULT_END_OF_INPUT
            }

            val maxRead = min(length.toLong(), chunkRemaining).toInt()
            val n = upstream.read(buffer, offset, maxRead)
            if (n == C.RESULT_END_OF_INPUT) {
                recordChunkSpeed()
                if (knownResourceLength != C.LENGTH_UNSET.toLong() && currentPos < knownResourceLength) {
                    chunkRemaining = 0L
                    continue
                }
                return C.RESULT_END_OF_INPUT
            }
            if (n > 0) {
                currentPos += n
                chunkBytesRead += n
                chunkRemaining = (chunkRemaining - n).coerceAtLeast(0L)
                if (totalRemaining != C.LENGTH_UNSET.toLong()) {
                    totalRemaining = (totalRemaining - n).coerceAtLeast(0L)
                }
            }
            return n
        }
    }

    private fun recordChunkSpeed() {
        if (chunkBytesRead > 0L && chunkStartMs > 0L) {
            val elapsed = (SystemClock.elapsedRealtime() - chunkStartMs).coerceAtLeast(1L)
            StreamThroughputTracker.record(chunkBytesRead, elapsed)
            chunkBytesRead = 0L
        }
    }

    override fun getUri(): Uri? = upstream.uri ?: activeSpec?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        recordChunkSpeed()
        activeSpec = null
        chunkedMode = false
        chunkRemaining = 0L
        upstream.close()
    }
}
