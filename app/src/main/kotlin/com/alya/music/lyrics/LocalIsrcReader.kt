/**
 * Reads an embedded ISRC from a local audio file before falling back to
 * title/artist search. Supports the common ID3 and Vorbis-comment containers.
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
        val tagSize = synchsafe(header, 6)
        if (tagSize <= 0 || tagSize > file.length() - 10) return ""
        var pos = 10L
        val end = pos + tagSize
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
            if (frameId == if (major == 2) "TRC" else "TSRC") {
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
