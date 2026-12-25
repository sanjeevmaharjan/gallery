package com.sanjeevmaharjan.gallery

import android.content.Context
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.util.Log
import java.io.File

/**
 * Disk-cached media index for instant first paint.
 *
 * Cold start used to block the first frame on a full MediaStore scan of
 * every image + video. Instead, the previous scan's metadata is kept in
 * filesDir (one tab-separated line per item) and painted immediately;
 * MediaStore is then re-queried in the background and the UI only updates
 * if the fresh scan actually differs (see [indexFingerprint]).
 *
 * The record/format/fingerprint code below is pure (uri kept as a String)
 * so it is unit-testable on the JVM without android.net.Uri. Only
 * [MediaIndexCache] and the MediaItem conversions touch Android.
 *
 * Privacy/permission note: the index holds the same metadata MediaStore
 * already exposes to this app (names, paths, dates) and never leaves the
 * device. Callers must only read/write it with full media permission —
 * under Android 14 "limited access" the cached full-library list would
 * show items the user did not select, so MainActivity skips the cache
 * entirely in that mode.
 */

/** Pure, serializable mirror of [MediaItem] (uri as String). */
data class MediaIndexRecord(
    val id: Long,
    val uriString: String,
    val name: String,
    val bucketId: Long,
    val bucketName: String,
    val dateTakenMillis: Long,
    val isVideo: Boolean,
    val durationMillis: Long = 0L,
    val sizeBytes: Long = 0L,
    val mimeType: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val relativePath: String? = null
)

fun MediaItem.toIndexRecord(): MediaIndexRecord = MediaIndexRecord(
    id = id,
    uriString = uri.toString(),
    name = name,
    bucketId = bucketId,
    bucketName = bucketName,
    dateTakenMillis = dateTakenMillis,
    isVideo = isVideo,
    durationMillis = durationMillis,
    sizeBytes = sizeBytes,
    mimeType = mimeType,
    width = width,
    height = height,
    relativePath = relativePath
)

fun MediaIndexRecord.toMediaItem(): MediaItem = MediaItem(
    id = id,
    uri = Uri.parse(uriString),
    name = name,
    bucketId = bucketId,
    bucketName = bucketName,
    dateTakenMillis = dateTakenMillis,
    isVideo = isVideo,
    durationMillis = durationMillis,
    sizeBytes = sizeBytes,
    mimeType = mimeType,
    width = width,
    height = height,
    relativePath = relativePath
)

/**
 * Versioned TSV format: header line, then one record per line.
 * String fields escape backslash/tab/newline/CR so names and paths
 * round-trip exactly. Parsing is tolerant: a bad header/version yields
 * an empty list, malformed lines are skipped, never a crash — a corrupt
 * cache just falls back to the MediaStore scan.
 */
object MediaIndexFormat {
    const val VERSION = 1

    /** Newest-first input, so capping keeps the most relevant items. */
    const val MAX_RECORDS = 60_000

    private const val MAGIC = "GALLERY-INDEX"
    private const val FIELD_COUNT = 13

    fun serialize(records: List<MediaIndexRecord>): String {
        val capped = records.take(MAX_RECORDS)
        val out = StringBuilder(capped.size * 128 + 32)
        out.append(MAGIC).append('\t').append(VERSION)
            .append('\t').append(capped.size).append('\n')
        for (r in capped) {
            out.append(r.id).append('\t')
                .append(escape(r.uriString)).append('\t')
                .append(escape(r.name)).append('\t')
                .append(r.bucketId).append('\t')
                .append(escape(r.bucketName)).append('\t')
                .append(r.dateTakenMillis).append('\t')
                .append(if (r.isVideo) '1' else '0').append('\t')
                .append(r.durationMillis).append('\t')
                .append(r.sizeBytes).append('\t')
                .append(escape(r.mimeType)).append('\t')
                .append(r.width).append('\t')
                .append(r.height).append('\t')
                .append(escape(r.relativePath ?: ""))
                .append('\n')
        }
        return out.toString()
    }

    fun parse(text: String): List<MediaIndexRecord> {
        if (text.isEmpty()) return emptyList()
        val lines = text.split('\n')
        val header = lines.firstOrNull()?.split('\t') ?: return emptyList()
        if (header.size < 2 || header[0] != MAGIC ||
            header[1].toIntOrNull() != VERSION
        ) return emptyList()
        val records = ArrayList<MediaIndexRecord>(
            minOf(lines.size - 1, MAX_RECORDS).coerceAtLeast(0)
        )
        for (i in 1 until lines.size) {
            if (records.size >= MAX_RECORDS) break
            val line = lines[i]
            if (line.isEmpty()) continue
            parseLine(line)?.let { records += it }
        }
        return records
    }

    private fun parseLine(line: String): MediaIndexRecord? {
        val f = line.split('\t')
        if (f.size != FIELD_COUNT) return null
        return runCatching {
            MediaIndexRecord(
                id = f[0].toLong(),
                uriString = unescape(f[1]),
                name = unescape(f[2]),
                bucketId = f[3].toLong(),
                bucketName = unescape(f[4]),
                dateTakenMillis = f[5].toLong(),
                isVideo = f[6] == "1",
                durationMillis = f[7].toLong(),
                sizeBytes = f[8].toLong(),
                mimeType = unescape(f[9]),
                width = f[10].toInt(),
                height = f[11].toInt(),
                relativePath = unescape(f[12]).ifEmpty { null }
            )
        }.getOrNull()
    }

    private fun escape(value: String): String {
        if (value.none { it == '\\' || it == '\t' || it == '\n' || it == '\r' }) {
            return value
        }
        val out = StringBuilder(value.length + 8)
        for (c in value) {
            when (c) {
                '\\' -> out.append("\\\\")
                '\t' -> out.append("\\t")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                else -> out.append(c)
            }
        }
        return out.toString()
    }

    private fun unescape(value: String): String {
        if ('\\' !in value) return value
        val out = StringBuilder(value.length)
        var i = 0
        while (i < value.length) {
            val c = value[i]
            if (c == '\\' && i + 1 < value.length) {
                when (value[i + 1]) {
                    '\\' -> out.append('\\')
                    't' -> out.append('\t')
                    'n' -> out.append('\n')
                    'r' -> out.append('\r')
                    else -> {
                        out.append(c)
                        out.append(value[i + 1])
                    }
                }
                i += 2
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }
}

/**
 * Cheap change detector for "did the library change since the cached
 * scan?" — count + newest date + an order-sensitive rolling hash over
 * the fields that affect display/thumbnail keys. Equal fingerprints mean
 * the cached paint is already correct, so the UI (and scroll position)
 * is left untouched after the background refresh.
 */
data class IndexFingerprint(
    val count: Int,
    val maxDateTakenMillis: Long,
    val hash: Long
)

fun indexFingerprint(records: List<MediaIndexRecord>): IndexFingerprint {
    var hash = 1125899906842597L // large prime seed
    var maxDate = 0L
    for (r in records) {
        if (r.dateTakenMillis > maxDate) maxDate = r.dateTakenMillis
        hash = hash * 31 + r.id
        hash = hash * 31 + r.dateTakenMillis
        hash = hash * 31 + r.sizeBytes
        hash = hash * 31 + r.uriString.hashCode()
        hash = hash * 31 + r.bucketId
        hash = hash * 31 + r.name.hashCode()
        hash = hash * 31 + (if (r.isVideo) 1 else 0)
    }
    return IndexFingerprint(records.size, maxDate, hash)
}

/** True when [fresh] differs from [cached] and the UI/cache need updating. */
fun indexChanged(
    cached: List<MediaIndexRecord>,
    fresh: List<MediaIndexRecord>
): Boolean = indexFingerprint(cached) != indexFingerprint(fresh)

/** File-backed index in filesDir. All calls do IO — keep off the main thread. */
object MediaIndexCache {
    private const val FILE_NAME = "media-index-v1.tsv"

    /** Refuse absurd files (corrupt/foreign) instead of OOM-ing on read. */
    private const val MAX_FILE_BYTES = 32L * 1024 * 1024

    private fun file(context: Context): File =
        File(context.applicationContext.filesDir, FILE_NAME)

    /** Cached items, newest first; empty when missing/corrupt/oversized. */
    fun load(context: Context): List<MediaItem> = runCatching {
        val file = file(context)
        if (!file.isFile || file.length() > MAX_FILE_BYTES) {
            return emptyList()
        }
        MediaIndexFormat.parse(file.readText(Charsets.UTF_8))
            .map { it.toMediaItem() }
    }.getOrDefault(emptyList())

    /** Atomic write (tmp + rename) so a kill mid-write keeps the old index. */
    fun save(context: Context, items: List<MediaItem>) {
        runCatching {
            val file = file(context)
            val tmp = File(file.parentFile, "$FILE_NAME.tmp")
            tmp.writeText(
                MediaIndexFormat.serialize(items.map { it.toIndexRecord() }),
                Charsets.UTF_8
            )
            if (!tmp.renameTo(file)) {
                // Some filesystems refuse rename-over; fall back to replace.
                file.delete()
                if (!tmp.renameTo(file)) tmp.delete()
            }
        }
    }

    fun clear(context: Context) {
        runCatching { file(context).delete() }
    }
}

/**
 * Sparse startup timing logs, tag "GalleryPerf", debug builds only.
 *
 * Gated on the debuggable flag rather than BuildConfig.DEBUG: AGP 8+
 * does not generate BuildConfig unless buildFeatures.buildConfig is
 * enabled in app/build.gradle.kts (it is not), so referencing it would
 * break the build.
 */
object GalleryPerf {
    @Volatile
    private var enabled: Boolean = false

    fun init(context: Context) {
        enabled = context.applicationContext.applicationInfo.flags and
            ApplicationInfo.FLAG_DEBUGGABLE != 0
    }

    /** Logs [label] with elapsed ms since [startNanos] (System.nanoTime). */
    fun log(label: String, startNanos: Long) {
        if (!enabled) return
        val ms = (System.nanoTime() - startNanos) / 1_000_000
        Log.d("GalleryPerf", "$label: ${ms}ms")
    }
}
