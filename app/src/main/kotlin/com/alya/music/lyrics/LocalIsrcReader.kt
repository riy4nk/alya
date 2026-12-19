/**
 * Reads an embedded ISRC from a local audio file before falling back to
 * title/artist search. Supports ID3v2, FLAC Vorbis comments, OGG/Opus comments, and MP4/M4A metadata.
 */
package com.alya.music.lyrics

import android.content.Context
import android.provider.MediaStore
import com.alya.music.utils.LocalMusic
import java.io.File
import java.io.RandomAccessFile
import java.nio.charset.Charset
import java.util.concurrent.ConcurrentHashMap

internal object LocalIsrcReader {
    private val cache = ConcurrentHashMap<String, String>()
    private val pattern = Regex("^[A-Z]{2}[A-Z0-9]{3}[0-9]{7}$")

    fun read(context: Context, mediaId: String): String {
        if (!mediaId.startsWith(LocalMusic.SONG_PREFIX)) return ""
        return cache.getOrPut(mediaId) {
            runCatching {
                val id = mediaId.removePrefix(LocalMusic.SONG_PREFIX).toLongOrNull() ?: return@runCatching ""
                val uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                val path = context.contentResolver.query(
                    uri,
                    arrayOf(MediaStore.Audio.Media.DATA),
                    "${MediaStore.Audio.Media._ID} = ?",
                    arrayOf(id.toString()),
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                } ?: return@runCatching ""
                val file = File(path)
                if (!file.isFile || !file.canRead()) return@runCatching ""
                RandomAccessFile(file, "r").use { raf ->
                    when {
                        file.length() >= 10 && ascii(raf, 0, 3) == "ID3" -> readId3(raf)
                        file.length() >= 4 && ascii(raf, 0, 4) == "fLaC" -> readFlac(raf)
                        file.length() >= 4 && ascii(raf, 0, 4) == "OggS" -> readOgg(raf)
                        file.length() >= 8 && isMp4(raf) -> readMp4(raf)
                        else -> ""
                    }
                }
            }.getOrDefault("").let(::normalize)
        }
    }

    private fun normalize(value: String): String {
        val cleaned = value.trim().uppercase().replace(Regex("[^A-Z0-9]"), "")
        return cleaned.takeIf(pattern::matches).orEmpty()
    }

    private fun ascii(file: RandomAccessFile, offset: Long, length: Int): String {
        val bytes = ByteArray(length)
        file.seek(offset)
        file.readFully(bytes)
        return bytes.toString(Charsets.US_ASCII)
    }

    private fun readId3(file: RandomAccessFile): String {
        val header = ByteArray(10)
        file.seek(0)
        file.readFully(header)
        val major = header[3].toInt() and 0xff
        if (major !in 2..4) return ""
        val flags = header[5].toInt() and 0xff
        val tagSize = synchsafe(header, 6)
        if (tagSize <= 0 || tagSize > file.length() - 10) return ""
        var pos = 10L
        val end = pos + tagSize
        // ID3v2.3/v2.4 may prepend an extended header before the frames.
        if ((flags and 0x40) != 0) {
            if (major == 2 || pos + 4 > end) return ""
            val ext = ByteArray(4)
            file.seek(pos)
            file.readFully(ext)
            if (major == 3) {
                val extSize = int32(ext, 0)
                if (extSize < 0 || extSize > end - pos - 4) return ""
                pos += 4L + extSize
            } else {
                val extSize = synchsafe(ext, 0)
                if (extSize < 4 || extSize > end - pos) return ""
                pos += extSize
            }
        }
        var frames = 0
        val frameHeaderSize = if (major == 2) 6 else 10
        while (pos + frameHeaderSize <= end && frames++ < 4096) {
            file.seek(pos)
            val frameHeader = ByteArray(if (major == 2) 6 else 10)
            file.readFully(frameHeader)
            if (frameHeader[0] == 0.toByte()) break
            val idLength = if (major == 2) 3 else 4
            val frameId = frameHeader.copyOfRange(0, idLength).toString(Charsets.US_ASCII)
            val size = when (major) {
                2 -> ((frameHeader[3].toInt() and 255) shl 16) or
                    ((frameHeader[4].toInt() and 255) shl 8) or (frameHeader[5].toInt() and 255)
                3 -> int32(frameHeader, 4)
                else -> synchsafe(frameHeader, 4)
            }
            val headerSize = if (major == 2) 6 else 10
            if (size <= 0 || size > end - pos - headerSize) break
            if (frameId == (if (major == 2) "TRC" else "TSRC")) {
                val payload = ByteArray(minOf(size, 4096))
                file.seek(pos + headerSize)
                file.readFully(payload)
                return decodeId3(payload)
            }
            pos += headerSize + size
        }
        return ""
    }

    private fun readFlac(file: RandomAccessFile): String {
        var pos = 4L
        var blocks = 0
        while (pos + 4 <= file.length() && blocks++ < 1024) {
            file.seek(pos)
            val header = ByteArray(4)
            file.readFully(header)
            val last = (header[0].toInt() and 0x80) != 0
            val type = header[0].toInt() and 0x7f
            val size = ((header[1].toInt() and 255) shl 16) or
                ((header[2].toInt() and 255) shl 8) or (header[3].toInt() and 255)
            if (size < 0 || pos + 4 + size > file.length()) return ""
            if (type == 4 && size <= 2 * 1024 * 1024) {
                val data = ByteArray(size)
                file.readFully(data)
                val value = parseVorbisComments(data)
                if (value.isNotEmpty()) return value
            }
            pos += 4L + size
            if (last) break
        }
        return ""
    }

    private fun parseVorbisComments(data: ByteArray): String {
        var p = 0
        fun uint32le(): Long {
            if (p + 4 > data.size) return -1
            val n = (data[p].toLong() and 255) or
                ((data[p + 1].toLong() and 255) shl 8) or
                ((data[p + 2].toLong() and 255) shl 16) or
                ((data[p + 3].toLong() and 255) shl 24)
            p += 4
            return n
        }
        val vendor = uint32le()
        if (vendor < 0 || vendor > data.size - p) return ""
        p += vendor.toInt()
        val count = uint32le()
        if (count !in 0..10000) return ""
        repeat(count.toInt()) {
            val length = uint32le()
            if (length < 0 || length > data.size - p) return ""
            val entry = data.copyOfRange(p, p + length.toInt()).toString(Charsets.UTF_8)
            p += length.toInt()
            val split = entry.indexOf('=')
            if (split > 0 && entry.substring(0, split).equals("ISRC", true)) {
                return entry.substring(split + 1)
            }
        }
        return ""
    }


    private fun readOgg(file: RandomAccessFile): String {
        var pos = 0L
        var pages = 0
        var packetIndex = 0
        var totalBodyBytes = 0
        val packet = java.io.ByteArrayOutputStream()
        while (pos + 27 <= file.length() && pages++ < 512) {
            file.seek(pos)
            val header = ByteArray(27)
            file.readFully(header)
            if (header.copyOfRange(0, 4).toString(Charsets.US_ASCII) != "OggS" || header[4].toInt() != 0) break
            val segmentCount = header[26].toInt() and 255
            val lacing = ByteArray(segmentCount)
            file.readFully(lacing)
            val bodyLength = lacing.sumOf { it.toInt() and 255 }
            if (bodyLength > file.length() - pos - 27 - segmentCount || totalBodyBytes + bodyLength > 4 * 1024 * 1024) break
            totalBodyBytes += bodyLength
            val body = ByteArray(bodyLength)
            file.readFully(body)
            var bodyPos = 0
            for (segment in lacing) {
                val length = segment.toInt() and 255
                if (packet.size() + length > 4 * 1024 * 1024) return ""
                if (length > 0) packet.write(body, bodyPos, length)
                bodyPos += length
                if (length < 255) {
                    val completed = packet.toByteArray()
                    if (packetIndex == 1) {
                        if (completed.size >= 7 && completed[0] == 3.toByte() && completed.copyOfRange(1, 7).toString(Charsets.US_ASCII) == "vorbis") return parseVorbisComments(completed.copyOfRange(7, completed.size))
                        if (completed.size >= 8 && completed.copyOfRange(0, 8).toString(Charsets.US_ASCII) == "OpusTags") return parseVorbisComments(completed.copyOfRange(8, completed.size))
                        return ""
                    }
                    packetIndex++
                    packet.reset()
                }
            }
            pos += 27L + segmentCount + bodyLength
        }
        return ""
    }

    private data class Mp4Box(val type: String, val dataStart: Long, val end: Long)

    private fun isMp4(file: RandomAccessFile): Boolean = runCatching {
        file.seek(4)
        val type = ByteArray(4)
        file.readFully(type)
        type.toString(Charsets.US_ASCII) in setOf("ftyp", "moov", "mdat", "free", "wide", "skip", "styp", "moof")
    }.getOrDefault(false)

    private fun readMp4(file: RandomAccessFile): String {
        var pos = 0L
        var count = 0
        while (pos + 8 <= file.length() && count++ < 4096) {
            val box = readMp4Box(file, pos, file.length()) ?: break
            if (box.type == "moov") {
                val value = searchMp4Containers(file, box.dataStart, box.end, 0)
                if (value.isNotEmpty()) return value
            }
            pos = box.end
        }
        return ""
    }

    private fun searchMp4Containers(file: RandomAccessFile, start: Long, end: Long, depth: Int): String {
        if (depth > 6) return ""
        var pos = start
        var count = 0
        while (pos + 8 <= end && count++ < 4096) {
            val box = readMp4Box(file, pos, end) ?: break
            val found = when (box.type) {
                "ilst" -> readMp4Ilst(file, box)
                "udta" -> searchMp4Containers(file, box.dataStart, box.end, depth + 1)
                "meta" -> if (box.end - box.dataStart > 4) searchMp4Containers(file, box.dataStart + 4, box.end, depth + 1) else ""
                else -> ""
            }
            if (found.isNotEmpty()) return found
            pos = box.end
        }
        return ""
    }

    private fun readMp4Ilst(file: RandomAccessFile, ilst: Mp4Box): String {
        var pos = ilst.dataStart
        var count = 0
        while (pos + 8 <= ilst.end && count++ < 4096) {
            val item = readMp4Box(file, pos, ilst.end) ?: break
            if (item.type == "----") {
                var name = ""
                val values = mutableListOf<String>()
                var childPos = item.dataStart
                while (childPos + 8 <= item.end) {
                    val child = readMp4Box(file, childPos, item.end) ?: break
                    val length = (child.end - child.dataStart).toInt().coerceAtMost(64 * 1024)
                    if (child.type == "name" && length > 4) name = readMp4Bytes(file, child.dataStart + 4, length - 4).toString(Charsets.UTF_8)
                    if (child.type == "data" && length > 8) values += readMp4Bytes(file, child.dataStart + 8, length - 8).toString(Charsets.UTF_8)
                    childPos = child.end
                }
                if (name.trim().equals("ISRC", true)) values.firstNotNullOfOrNull { normalize(it).takeIf(String::isNotEmpty) }?.let { return it }
            } else if (item.type == "isrc" || item.type == "©isr") {
                var childPos = item.dataStart
                while (childPos + 8 <= item.end) {
                    val child = readMp4Box(file, childPos, item.end) ?: break
                    if (child.type == "data" && child.end - child.dataStart > 8) {
                        val length = (child.end - child.dataStart - 8).toInt().coerceAtMost(4096)
                        normalize(readMp4Bytes(file, child.dataStart + 8, length).toString(Charsets.UTF_8)).takeIf(String::isNotEmpty)?.let { return it }
                    }
                    childPos = child.end
                }
            }
            pos = item.end
        }
        return ""
    }

    private fun readMp4Box(file: RandomAccessFile, offset: Long, parentEnd: Long): Mp4Box? {
        if (offset < 0 || parentEnd - offset < 8) return null
        val header = readMp4Bytes(file, offset, 8)
        val size32 = int32(header, 0).toLong() and 0xffffffffL
        val type = header.copyOfRange(4, 8).toString(Charsets.ISO_8859_1)
        var size = size32
        var headerSize = 8L
        if (size32 == 1L) {
            if (parentEnd - offset < 16) return null
            size = 0L
            for (b in readMp4Bytes(file, offset + 8, 8)) size = (size shl 8) or (b.toLong() and 255)
            headerSize = 16L
        } else if (size32 == 0L) size = parentEnd - offset
        if (size < headerSize || size > parentEnd - offset) return null
        return Mp4Box(type, offset + headerSize, offset + size)
    }

    private fun readMp4Bytes(file: RandomAccessFile, offset: Long, length: Int): ByteArray {
        val bytes = ByteArray(length)
        file.seek(offset)
        file.readFully(bytes)
        return bytes
    }

    private fun decodeId3(payload: ByteArray): String {
        if (payload.isEmpty()) return ""
        val bytes = payload.copyOfRange(1, payload.size)
        return when (payload[0].toInt() and 255) {
            0 -> bytes.toString(Charsets.ISO_8859_1).substringBefore('\u0000')
            1 -> runCatching { Charset.forName("UTF-16").decode(java.nio.ByteBuffer.wrap(bytes)).toString().substringBefore('\u0000') }.getOrDefault("")
            2 -> runCatching { Charset.forName("UTF-16BE").decode(java.nio.ByteBuffer.wrap(bytes)).toString().substringBefore('\u0000') }.getOrDefault("")
            3 -> bytes.toString(Charsets.UTF_8).substringBefore('\u0000')
            else -> ""
        }
    }

    private fun synchsafe(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0x7f) shl 21) or
            ((bytes[offset + 1].toInt() and 0x7f) shl 14) or
            ((bytes[offset + 2].toInt() and 0x7f) shl 7) or
            (bytes[offset + 3].toInt() and 0x7f)

    private fun int32(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 255) shl 24) or
            ((bytes[offset + 1].toInt() and 255) shl 16) or
            ((bytes[offset + 2].toInt() and 255) shl 8) or
            (bytes[offset + 3].toInt() and 255)
}
