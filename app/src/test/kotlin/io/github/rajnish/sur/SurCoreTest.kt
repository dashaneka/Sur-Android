package io.github.rajnish.sur

import io.github.rajnish.sur.data.LyricsRepository
import io.github.rajnish.sur.data.Mp4Tagger
import io.github.rajnish.sur.data.SurQueue
import io.github.rajnish.sur.model.SurFormatters
import io.github.rajnish.sur.model.SurRepeatMode
import io.github.rajnish.sur.model.SurTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import kotlin.random.Random

class SurCoreTest {
    private fun sampleTracks(count: Int): List<SurTrack> = (1..count).map { i ->
        SurTrack(
            id = "t$i",
            title = "Track $i",
            artist = "Artist $i",
            uri = "content://audio/$i",
            codecBadge = "OPUS",
        )
    }

    @Test
    fun queueAdvanceAndRepeatModes() {
        val q = SurQueue(Random(42))
        q.setTracks(sampleTracks(3), startIndex = 0)
        assertEquals("t1", q.current()?.id)
        assertEquals("t2", q.advance(manual = false)?.id)
        assertEquals("t3", q.advance(manual = false)?.id)
        assertNull(q.advance(manual = false))
        assertEquals(SurRepeatMode.ALL, q.cycleRepeat())
        assertEquals("t1", q.advance(manual = false)?.id)
        assertEquals(SurRepeatMode.ONE, q.cycleRepeat())
        assertEquals("t1", q.advance(manual = false)?.id)
        assertEquals("t2", q.advance(manual = true)?.id)
    }

    @Test
    fun shufflePreservesCurrentTrack() {
        val q = SurQueue(Random(7))
        q.setTracks(sampleTracks(5), startIndex = 2)
        assertEquals("t3", q.current()?.id)
        assertTrue(q.toggleShuffle())
        assertEquals("t3", q.current()?.id)
        assertEquals(0, q.position)
        assertFalse(q.toggleShuffle())
        assertEquals("t3", q.current()?.id)
        assertEquals(2, q.position)
    }

    @Test
    fun formattersHandleEdgeCases() {
        assertEquals("0:00", SurFormatters.formatTime(0L))
        assertEquals("1:05", SurFormatters.formatTime(65_000L))
        assertEquals("1:01:01", SurFormatters.formatTime(3_661_000L))
        assertEquals("OPUS", SurFormatters.codecFromName("song.opus"))
        assertEquals("FLAC", SurFormatters.codecFromName("album/01.FLAC"))
        assertEquals("M4A", SurFormatters.codecFromName("track.m4a"))
        assertTrue(SurFormatters.looksLikeUrl("https://youtu.be/dQw4w9WgXcQ"))
        assertTrue(SurFormatters.looksLikeUrl("music.youtube.com/watch?v=abc"))
        assertFalse(SurFormatters.looksLikeUrl("lofi beats"))
        assertEquals("My Song Live", SurFormatters.sanitizeFileName("My/Song: Live?"))
    }

    @Test
    fun lyricsParserHandlesSyncedLrcAndNoiseCleaning() {
        val sample = """
            [00:12.50] First line here
            [01:02.05] Second line here
            [00:05.1] Earlier line
        """.trimIndent()
        val parsed = LyricsRepository.parseLrc(sample)
        assertEquals(3, parsed.size)
        assertEquals(5100L, parsed[0].timeMs)
        assertEquals("Earlier line", parsed[0].text)
        assertEquals(12500L, parsed[1].timeMs)
        assertEquals(62050L, parsed[2].timeMs)
        assertEquals("Song Name", LyricsRepository.cleanTrackForLyrics("Song Name (Official Music Video) | Channel"))
        assertEquals("Artist", LyricsRepository.cleanArtistForLyrics("Artist - Topic"))
    }

    @Test
    fun mp4TaggerEmbedsMetadataAndShiftsStcoOffsets() {
        // Minimal valid ftyp + moov(trak/mdia/minf/stbl/stco) + mdat container
        fun box(type: String, body: ByteArray): ByteArray {
            val out = ByteArrayOutputStream(8 + body.size)
            val dos = DataOutputStream(out)
            dos.writeInt(8 + body.size)
            out.write(type.toByteArray(StandardCharsets.ISO_8859_1), 0, 4)
            out.write(body)
            return out.toByteArray()
        }

        val ftyp = box("ftyp", "M4A \u0000\u0000\u0000\u0000M4A ".toByteArray(StandardCharsets.ISO_8859_1))
        val stcoPlaceholder = ByteArrayOutputStream().apply {
            val dos = DataOutputStream(this)
            dos.writeInt(0) // version+flags
            dos.writeInt(1) // 1 entry
            dos.writeInt(0) // patched below
        }.toByteArray()
        val stbl = box("stbl", box("stco", stcoPlaceholder))
        val moov0 = box("moov", box("trak", box("mdia", box("minf", stbl))))
        val mdatPayload = byteArrayOf(0x11, 0x22, 0x33, 0x44)
        val mdat = box("mdat", mdatPayload)

        val mdatDataOffset = ftyp.size + moov0.size + 8
        val stcoReal = ByteArrayOutputStream().apply {
            val dos = DataOutputStream(this)
            dos.writeInt(0)
            dos.writeInt(1)
            dos.writeInt(mdatDataOffset)
        }.toByteArray()
        val moov = box("moov", box("trak", box("mdia", box("minf", box("stbl", box("stco", stcoReal))))))
        val input = ftyp + moov + mdat

        val fakeJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte())
        val tagged = Mp4Tagger.embedMetadata(input, "Midnight Song", "Sur Artist", "Sur", fakeJpeg)

        assertTrue(tagged.size > input.size)
        val delta = tagged.size - input.size
        // Verify metadata strings & covr atom exist
        val taggedStr = String(tagged, StandardCharsets.ISO_8859_1)
        assertTrue(taggedStr.contains("Midnight Song"))
        assertTrue(taggedStr.contains("Sur Artist"))
        assertTrue(taggedStr.contains("covr"))
        // Verify stco chunk offset was shifted by exact delta and still points to mdat payload
        val stcoIdx = taggedStr.indexOf("stco")
        assertTrue(stcoIdx > 0)
        val newOffset = ByteBuffer.wrap(tagged, stcoIdx + 12, 4).order(ByteOrder.BIG_ENDIAN).int
        assertEquals(mdatDataOffset + delta, newOffset)
        assertEquals(0x11.toByte(), tagged[newOffset])
        assertEquals(0x44.toByte(), tagged[newOffset + 3])
    }
}
