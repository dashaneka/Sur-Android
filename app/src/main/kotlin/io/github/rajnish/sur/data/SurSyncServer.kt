package io.github.rajnish.sur.data

import android.content.Context
import android.os.Build
import io.github.rajnish.sur.model.SurCollectionsData
import io.github.rajnish.sur.model.SurHistoryItem
import io.github.rajnish.sur.model.SurSavedTrack
import io.github.rajnish.sur.model.toSavedTrack
import io.github.rajnish.sur.playback.SurPlaybackHub
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import kotlin.random.Random

@Serializable
data class SurNowPlayingHandoff(
    val title: String,
    val artist: String = "",
    val pageUrl: String? = null,
    val artworkUri: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isPlaying: Boolean = false,
)

@Serializable
data class SurSyncPayload(
    val device: String = Build.MODEL,
    val nowPlaying: SurNowPlayingHandoff? = null,
    val history: List<SurHistoryItem> = emptyList(),
    val collections: SurCollectionsData = SurCollectionsData(),
)

data class SurSyncServerState(
    val running: Boolean = false,
    val url: String = "",
    val pin: String = "",
    val lastSyncMessage: String? = null,
)

/**
 * Lightweight zero-dependency local Wi-Fi HTTP server for two-way sync & live playback handoff
 * between Sur for Android (Galaxy S24) and Sur for Linux Desktop.
 *
 * Protected by an ephemeral 4-digit PIN and runs ONLY while explicitly enabled by the user.
 */
class SurSyncServer(
    private val context: Context,
    private val libraryRepo: LibraryRepository,
    private val collectionStore: SurCollectionStore,
    private val onDataMerged: () -> Unit,
    private val onHandoffPlay: (SurNowPlayingHandoff) -> Unit,
    private val onSyncEvent: (String) -> Unit,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var currentPin: String = ""

    fun start(scope: CoroutineScope): SurSyncServerState {
        stop()
        val pin = Random.nextInt(1000, 10000).toString()
        currentPin = pin
        val socket = try {
            ServerSocket(DEFAULT_PORT)
        } catch (_: Exception) {
            ServerSocket(0)
        }
        serverSocket = socket
        val ip = detectLanIpv4() ?: "127.0.0.1"
        val url = "http://$ip:${socket.localPort}"

        acceptJob = scope.launch(Dispatchers.IO) {
            while (isActive && !socket.isClosed) {
                try {
                    val client = socket.accept()
                    launch(Dispatchers.IO) { handleClient(client) }
                } catch (_: Exception) {
                    if (socket.isClosed) break
                }
            }
        }
        return SurSyncServerState(running = true, url = url, pin = pin)
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        currentPin = ""
    }

    private suspend fun handleClient(client: Socket) {
        client.use { sock ->
            sock.soTimeout = 10_000
            val input = BufferedInputStream(sock.getInputStream())
            val reqLine = readLineAscii(input) ?: return
            val parts = reqLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val rawTarget = parts[1]
            val path = rawTarget.substringBefore('?')
            val queryParams = parseQuery(rawTarget.substringAfter('?', ""))

            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = readLineAscii(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] =
                        line.substring(colon + 1).trim()
                }
            }

            val suppliedPin = headers["x-sur-pin"] ?: queryParams["pin"] ?: ""
            if (suppliedPin != currentPin) {
                writeJson(sock, 401, """{"error":"Invalid PIN"}""")
                return
            }

            val contentLength = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 4 * 1024 * 1024) ?: 0
            val bodyBytes = if (contentLength > 0) readExact(input, contentLength) else ByteArray(0)
            val bodyStr = bodyBytes.toString(Charsets.UTF_8)

            when {
                method == "GET" && path == "/api/export" -> {
                    val payload = buildExportPayload()
                    writeJson(sock, 200, json.encodeToString(payload))
                    onSyncEvent("Synced library to Desktop Sur")
                }

                method == "POST" && path == "/api/import" -> {
                    val incoming = try {
                        json.decodeFromString<SurSyncPayload>(bodyStr)
                    } catch (e: Exception) {
                        writeJson(sock, 400, """{"error":"Invalid sync JSON"}""")
                        return
                    }
                    mergeIncomingPayload(incoming)
                    val merged = buildExportPayload()
                    writeJson(sock, 200, json.encodeToString(merged))
                    onDataMerged()
                    onSyncEvent("Two-way sync complete with ${incoming.device}")
                }

                method == "POST" && path == "/api/play" -> {
                    val handoff = try {
                        json.decodeFromString<SurNowPlayingHandoff>(bodyStr)
                    } catch (_: Exception) {
                        writeJson(sock, 400, """{"error":"Invalid handoff JSON"}""")
                        return
                    }
                    onHandoffPlay(handoff)
                    writeJson(sock, 200, """{"ok":true}""")
                    onSyncEvent("Handoff from Desktop: ${handoff.title}")
                }

                else -> {
                    writeJson(sock, 404, """{"error":"Not found"}""")
                }
            }
        }
    }

    private suspend fun buildExportPayload(): SurSyncPayload {
        val snap = SurPlaybackHub.state.value
        val cur = snap.currentTrack
        val nowPlaying = cur?.let {
            SurNowPlayingHandoff(
                title = it.title,
                artist = it.artist,
                pageUrl = it.pageUrl,
                artworkUri = it.artworkUri,
                positionMs = snap.positionMs,
                durationMs = snap.durationMs,
                isPlaying = snap.isPlaying,
            )
        }
        return SurSyncPayload(
            device = Build.MODEL,
            nowPlaying = nowPlaying,
            history = libraryRepo.loadHistory(),
            collections = collectionStore.load(),
        )
    }

    private suspend fun mergeIncomingPayload(incoming: SurSyncPayload) {
        if (incoming.collections.favorites.isNotEmpty() ||
            incoming.collections.playlists.isNotEmpty() ||
            incoming.collections.playStats.isNotEmpty()
        ) {
            collectionStore.mergeIncoming(incoming.collections)
        }
        // Merge incoming online history items gently without duplicating existing entries
        for (item in incoming.history.take(40).reversed()) {
            if (item.isOnline && !item.pageUrl.isNullOrBlank()) {
                libraryRepo.recordPlayed(
                    SurSavedTrack(
                        key = "url:${item.pageUrl.lowercase()}",
                        id = item.id,
                        title = item.title,
                        artist = item.artist,
                        uri = "",
                        isOnline = true,
                        pageUrl = item.pageUrl,
                        artworkUri = item.artworkUri,
                        durationMs = item.durationMs,
                        codecBadge = item.codecBadge,
                    ).toTrack(),
                )
            }
        }
        // If Desktop sent a handoff track that has a pageUrl and requested playback, play it
        val np = incoming.nowPlaying
        if (np != null && np.isPlaying && !np.pageUrl.isNullOrBlank()) {
            onHandoffPlay(np)
        }
    }

    private fun readLineAscii(input: BufferedInputStream): String? {
        val out = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1) return if (out.size() == 0) null else out.toString("UTF-8").trimEnd('\r')
            if (b == '\n'.code) return out.toString("UTF-8").trimEnd('\r')
            if (out.size() < 8192) out.write(b)
        }
    }

    private fun readExact(input: BufferedInputStream, len: Int): ByteArray {
        val buf = ByteArray(len)
        var off = 0
        while (off < len) {
            val n = input.read(buf, off, len - off)
            if (n <= 0) break
            off += n
        }
        return if (off == len) buf else buf.copyOf(off)
    }

    private fun parseQuery(qs: String): Map<String, String> {
        if (qs.isBlank()) return emptyMap()
        return qs.split('&').mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) null
            else {
                val k = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                val v = URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                k to v
            }
        }.toMap()
    }

    private fun writeJson(sock: Socket, status: Int, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val statusText = when (status) {
            200 -> "OK"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            else -> "Not Found"
        }
        val header = buildString {
            append("HTTP/1.1 $status $statusText\r\n")
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.UTF_8)
        val out = sock.getOutputStream()
        out.write(header)
        out.write(bytes)
        out.flush()
    }

    private fun detectLanIpv4(): String? {
        return try {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return null
            var fallback: String? = null
            while (ifaces.hasMoreElements()) {
                val iface = ifaces.nextElement()
                if (!iface.isUp || iface.isLoopback) continue
                val addrs = iface.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val host = addr.hostAddress ?: continue
                        if (iface.name.startsWith("wlan") || host.startsWith("192.168.") || host.startsWith("10.")) {
                            return host
                        }
                        fallback = host
                    }
                }
            }
            fallback
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        const val DEFAULT_PORT = 8765
    }
}
