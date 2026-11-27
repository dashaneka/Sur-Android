package io.github.rajnish.sur.data

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

/**
 * Pure-Kotlin ISO-BMFF (MP4 / M4A) metadata & cover-art tagger.
 * Injects iTunes-style moov/udta/meta/ilst atoms (©nam, ©ART, ©alb, covr) and safely shifts
 * stco/co64 chunk offsets when moov precedes mdat.
 */
object Mp4Tagger {
    private data class Box(val type: String, val start: Int, val size: Int, val headerSize: Int)

    fun embedMetadata(
        mp4Bytes: ByteArray,
        title: String?,
        artist: String?,
        album: String?,
        coverJpeg: ByteArray?,
    ): ByteArray {
        if (mp4Bytes.size < 16) return mp4Bytes
        val topBoxes = parseBoxes(mp4Bytes, 0, mp4Bytes.size)
        val moov = topBoxes.firstOrNull { it.type == "moov" } ?: return mp4Bytes
        val mdat = topBoxes.firstOrNull { it.type == "mdat" }

        val udtaAtom = buildUdtaAtom(title, artist, album, coverJpeg)
        val moovChildren = parseBoxes(mp4Bytes, moov.start + moov.headerSize, moov.start + moov.size)

        // Rebuild moov payload replacing any existing udta with our new udta
        val newMoovBody = ByteArrayOutputStream(moov.size + udtaAtom.size)
        for (child in moovChildren) {
            if (child.type != "udta") {
                newMoovBody.write(mp4Bytes, child.start, child.size)
            }
        }
        newMoovBody.write(udtaAtom)

        val newMoovPayload = newMoovBody.toByteArray()
        val newMoovSize = 8 + newMoovPayload.size
        val delta = newMoovSize - moov.size

        // If moov comes before mdat, shift all stco / co64 chunk offsets inside newMoovPayload by delta
        val moovBeforeMdat = mdat != null && moov.start < mdat.start
        if (moovBeforeMdat && delta != 0) {
            shiftChunkOffsets(newMoovPayload, 0, newMoovPayload.size, delta.toLong())
        }

        val out = ByteArrayOutputStream(mp4Bytes.size + delta)
        out.write(mp4Bytes, 0, moov.start)
        writeBoxHeader(out, "moov", newMoovSize)
        out.write(newMoovPayload)
        val afterMoov = moov.start + moov.size
        if (afterMoov < mp4Bytes.size) {
            out.write(mp4Bytes, afterMoov, mp4Bytes.size - afterMoov)
        }
        return out.toByteArray()
    }

    private fun parseBoxes(data: ByteArray, from: Int, to: Int): List<Box> {
        val boxes = mutableListOf<Box>()
        var pos = from
        val buf = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
        while (pos + 8 <= to) {
            val rawSize = buf.getInt(pos).toLong() and 0xFFFFFFFFL
            val type = String(data, pos + 4, 4, StandardCharsets.ISO_8859_1)
            val (size, headerSize) = when {
                rawSize == 0L -> (to - pos).toLong() to 8
                rawSize == 1L && pos + 16 <= to -> buf.getLong(pos + 8) to 16
                else -> rawSize to 8
            }
            if (size < headerSize || pos + size > to) break
            boxes.add(Box(type, pos, size.toInt(), headerSize))
            pos += size.toInt()
        }
        return boxes
    }

    private fun shiftChunkOffsets(data: ByteArray, from: Int, to: Int, delta: Long) {
        val buf = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
        for (box in parseBoxes(data, from, to)) {
            val payloadStart = box.start + box.headerSize
            val payloadEnd = box.start + box.size
            when (box.type) {
                "trak", "mdia", "minf", "stbl" -> {
                    shiftChunkOffsets(data, payloadStart, payloadEnd, delta)
                }

                "stco" -> {
                    if (payloadStart + 8 <= payloadEnd) {
                        val count = buf.getInt(payloadStart + 4)
                        var off = payloadStart + 8
                        for (i in 0 until count) {
                            if (off + 4 > payloadEnd) break
                            val cur = buf.getInt(off).toLong() and 0xFFFFFFFFL
                            buf.putInt(off, (cur + delta).toInt())
                            off += 4
                        }
                    }
                }

                "co64" -> {
                    if (payloadStart + 8 <= payloadEnd) {
                        val count = buf.getInt(payloadStart + 4)
                        var off = payloadStart + 8
                        for (i in 0 until count) {
                            if (off + 8 > payloadEnd) break
                            val cur = buf.getLong(off)
                            buf.putLong(off, cur + delta)
                            off += 8
                        }
                    }
                }
            }
        }
    }

    private fun buildUdtaAtom(
        title: String?,
        artist: String?,
        album: String?,
        coverJpeg: ByteArray?,
    ): ByteArray {
        val ilstItems = ByteArrayOutputStream()
        if (!title.isNullOrBlank()) ilstItems.write(buildTextItem("\u00A9nam", title))
        if (!artist.isNullOrBlank()) ilstItems.write(buildTextItem("\u00A9ART", artist))
        if (!album.isNullOrBlank()) ilstItems.write(buildTextItem("\u00A9alb", album))
        if (coverJpeg != null && coverJpeg.isNotEmpty()) {
            ilstItems.write(buildCoverItem(coverJpeg))
        }
        val ilst = wrapBox("ilst", ilstItems.toByteArray())

        // Standard mdir/appl hdlr box required inside meta
        val hdlrBody = ByteArrayOutputStream().apply {
            val dos = DataOutputStream(this)
            dos.writeInt(0) // version + flags
            dos.writeInt(0) // pre_defined
            write("mdir".toByteArray(StandardCharsets.ISO_8859_1))
            write("appl".toByteArray(StandardCharsets.ISO_8859_1))
            dos.writeInt(0)
            dos.writeInt(0)
            dos.writeInt(0)
            dos.writeByte(0)
        }.toByteArray()
        val hdlr = wrapBox("hdlr", hdlrBody)

        val metaBody = ByteArrayOutputStream().apply {
            write(byteArrayOf(0, 0, 0, 0)) // FullBox version + flags
            write(hdlr)
            write(ilst)
        }.toByteArray()
        val meta = wrapBox("meta", metaBody)
        return wrapBox("udta", meta)
    }

    private fun buildTextItem(atomType: String, text: String): ByteArray {
        val textBytes = text.toByteArray(StandardCharsets.UTF_8)
        val dataBody = ByteArrayOutputStream(8 + textBytes.size).apply {
            val dos = DataOutputStream(this)
            dos.writeInt(1) // type = 1 (UTF-8)
            dos.writeInt(0) // locale
            write(textBytes)
        }.toByteArray()
        return wrapBox(atomType, wrapBox("data", dataBody))
    }

    private fun buildCoverItem(jpegBytes: ByteArray): ByteArray {
        val isPng = jpegBytes.size >= 4 &&
            jpegBytes[0] == 0x89.toByte() &&
            jpegBytes[1] == 0x50.toByte()
        val dataBody = ByteArrayOutputStream(8 + jpegBytes.size).apply {
            val dos = DataOutputStream(this)
            dos.writeInt(if (isPng) 14 else 13) // 13 = JPEG, 14 = PNG
            dos.writeInt(0)
            write(jpegBytes)
        }.toByteArray()
        return wrapBox("covr", wrapBox("data", dataBody))
    }

    private fun wrapBox(type: String, payload: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(8 + payload.size)
        writeBoxHeader(out, type, 8 + payload.size)
        out.write(payload)
        return out.toByteArray()
    }

    private fun writeBoxHeader(out: ByteArrayOutputStream, type: String, size: Int) {
        val dos = DataOutputStream(out)
        dos.writeInt(size)
        out.write(type.toByteArray(StandardCharsets.ISO_8859_1), 0, 4)
    }
}
