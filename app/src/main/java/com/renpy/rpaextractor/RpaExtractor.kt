package com.renpy.rpaextractor

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.ByteArrayInputStream
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.zip.InflaterInputStream

class RpaEntry(val name: String, val offset: Long, val length: Long, val prefix: ByteArray)

object RpaExtractor {
    /** Semua file teks yang bisa diterjemahkan (script Ren'Py + data teks lain). Gambar, audio, video, font tidak ikut. */
    val TRANSLATABLE = setOf(
        // script Ren'Py (dialog, menu, screen, UI)
        "rpy", "rpyc", "rpym", "rpymc",
        // kode Python game (data quest, journal, dll sering ada di sini)
        "py", "pyc", "pyo",
        // teks / data
        "txt", "json", "csv", "tsv", "xml", "yaml", "yml", "ini", "cfg",
        "html", "htm", "md", "srt",
        // file terjemahan
        "po", "pot"
    )

    /** Dipakai di mode "semua file": semua diekstrak kecuali media/biner ini. */
    val MEDIA = setOf(
        "png", "jpg", "jpeg", "webp", "gif", "bmp", "avif", "svg", "ico",
        "ogg", "mp3", "wav", "opus", "flac", "m4a", "mid", "mp4", "webm", "ogv", "avi", "mkv", "mov", "mpg", "mpeg",
        "ttf", "otf", "woff", "woff2", "ttc"
    )

    private fun str(o: Any?) = when (o) {
        is ByteArray -> String(o, Charsets.UTF_8)
        is String -> o
        else -> o.toString()
    }

    private fun bin(o: Any?) = when (o) {
        is ByteArray -> o
        is String -> o.toByteArray(Charsets.ISO_8859_1)
        else -> ByteArray(0)
    }

    fun readIndex(ch: FileChannel): List<RpaEntry> {
        val head = ByteBuffer.allocate(256)
        ch.position(0); ch.read(head)
        val hb = head.array()
        val nl = hb.indexOf('\n'.code.toByte())
        if (nl < 0) error("Header RPA tidak valid")
        val parts = String(hb, 0, nl, Charsets.ISO_8859_1).trim().split(Regex("\\s+"))
        val ver = parts[0]
        val offset = parts[1].toLong(16)
        var key = 0L
        when {
            ver.startsWith("RPA-3.2") -> for (i in 3 until parts.size) key = key xor parts[i].toLong(16)
            ver.startsWith("RPA-3.0") -> key = parts[2].toLong(16)
            ver.startsWith("RPA-2.0") -> key = 0L
            else -> error("Format tidak didukung: $ver")
        }

        val buf = ByteBuffer.allocate((ch.size() - offset).toInt())
        ch.position(offset)
        while (buf.hasRemaining()) if (ch.read(buf) < 0) break
        val raw = InflaterInputStream(ByteArrayInputStream(buf.array())).readBytes()
        val root = MiniUnpickler(raw).load() as? Map<*, *> ?: error("Index RPA tidak valid")

        val out = ArrayList<RpaEntry>()
        for ((k, v) in root) {
            val first = (v as? List<*>)?.firstOrNull() as? List<*> ?: continue
            if (first.size < 2) continue
            val off = (first[0] as Long) xor key
            val len = (first[1] as Long) xor key
            val prefix = if (first.size > 2) bin(first[2]) else ByteArray(0)
            out.add(RpaEntry(str(k), off, len, prefix))
        }
        return out
    }

    fun extract(
        ctx: Context, rpaUri: Uri, outTree: Uri,
        allFiles: Boolean,
        onLog: (String) -> Unit, onProgress: (Int, Int) -> Unit
    ): Int {
        val cr = ctx.contentResolver
        val root = DocumentFile.fromTreeUri(ctx, outTree) ?: error("Folder tujuan tidak valid")
        val dirCache = HashMap<String, DocumentFile>()
        var done = 0

        cr.openFileDescriptor(rpaUri, "r")!!.use { pfd ->
            FileInputStream(pfd.fileDescriptor).use { fis ->
                val ch = fis.channel
                val all = readIndex(ch)
                val targets = all.filter {
                    val ext = it.name.substringAfterLast('.', "").lowercase()
                    if (allFiles) ext !in MEDIA else ext in TRANSLATABLE
                }
                onLog("Total di arsip: ${all.size} file, akan diekstrak: ${targets.size} file")

                for ((i, e) in targets.withIndex()) {
                    val segs = e.name.replace('\\', '/').split('/').filter { it.isNotEmpty() && it != "." && it != ".." }
                    if (segs.isEmpty()) continue
                    var dir = root
                    var path = ""
                    for (s in segs.dropLast(1)) {
                        path += "/$s"
                        dir = dirCache.getOrPut(path) { dir.findFile(s) ?: dir.createDirectory(s)!! }
                    }
                    val fname = segs.last()
                    dir.findFile(fname)?.delete()
                    val file = dir.createFile("application/octet-stream", fname) ?: error("Gagal membuat $fname")
                    cr.openOutputStream(file.uri, "wt")!!.use { os ->
                        os.write(e.prefix)
                        var remaining = e.length - e.prefix.size
                        ch.position(e.offset)
                        val bb = ByteBuffer.allocate(65536)
                        while (remaining > 0) {
                            bb.clear()
                            if (remaining < bb.capacity()) bb.limit(remaining.toInt())
                            val n = ch.read(bb)
                            if (n < 0) break
                            os.write(bb.array(), 0, n)
                            remaining -= n
                        }
                    }
                    done++
                    onLog(e.name)
                    onProgress(i + 1, targets.size)
                }
            }
        }
        return done
    }
}
