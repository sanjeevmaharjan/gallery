package com.sanjeevmaharjan.gallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM tests for the disk media index format + change detection.
 * Records keep the uri as a String precisely so these need no Android.
 */
class MediaIndexCacheTest {

    private fun record(
        id: Long = 1,
        name: String = "IMG_$id.jpg",
        bucketId: Long = 10,
        bucketName: String = "Camera",
        dateTakenMillis: Long = 1_700_000_000_000L + id,
        isVideo: Boolean = false,
        sizeBytes: Long = 1_000_000L + id,
        relativePath: String? = "DCIM/Camera/"
    ) = MediaIndexRecord(
        id = id,
        uriString = "content://media/external/images/media/$id",
        name = name,
        bucketId = bucketId,
        bucketName = bucketName,
        dateTakenMillis = dateTakenMillis,
        isVideo = isVideo,
        durationMillis = if (isVideo) 12_345L else 0L,
        sizeBytes = sizeBytes,
        mimeType = if (isVideo) "video/mp4" else "image/jpeg",
        width = 4032,
        height = 3024,
        relativePath = relativePath
    )

    @Test
    fun `serialize parse round-trips all fields`() {
        val records = listOf(
            record(1),
            record(2, isVideo = true, bucketName = "Movies"),
            record(3, relativePath = null, bucketName = "")
        )
        assertEquals(
            records,
            MediaIndexFormat.parse(MediaIndexFormat.serialize(records))
        )
    }

    @Test
    fun `round-trips tabs newlines and backslashes in names and paths`() {
        val weird = record(
            7,
            name = "a\tb\nc\\d\re.jpg",
            bucketName = "Fol\tder\\x",
            relativePath = "DCIM/Weird\tName/"
        )
        assertEquals(
            listOf(weird),
            MediaIndexFormat.parse(MediaIndexFormat.serialize(listOf(weird)))
        )
    }

    @Test
    fun `empty index round-trips`() {
        assertEquals(
            emptyList<MediaIndexRecord>(),
            MediaIndexFormat.parse(MediaIndexFormat.serialize(emptyList()))
        )
    }

    @Test
    fun `corrupt input parses to empty instead of crashing`() {
        assertEquals(emptyList<MediaIndexRecord>(), MediaIndexFormat.parse(""))
        assertEquals(
            emptyList<MediaIndexRecord>(),
            MediaIndexFormat.parse("not an index at all")
        )
        // Wrong version: a future format must not be misread by this build.
        assertEquals(
            emptyList<MediaIndexRecord>(),
            MediaIndexFormat.parse("GALLERY-INDEX\t99\t1\n1\t2\t3")
        )
        assertEquals(
            emptyList<MediaIndexRecord>(),
            MediaIndexFormat.parse("GALLERY-INDEX\tX\t1")
        )
    }

    @Test
    fun `malformed lines are skipped, good lines survive`() {
        val good = record(1)
        val text = MediaIndexFormat.serialize(listOf(good)) +
            "garbage line\n" +
            "1\t2\t3\n" + // too few fields
            "x\turi\tname\t1\tbucket\t2\t0\t0\t0\timage/jpeg\t1\t1\t\n" + // bad number
            "\n"
        assertEquals(listOf(good), MediaIndexFormat.parse(text))
    }

    @Test
    fun `serialize caps at max records keeping the newest first`() {
        val many = (1..MediaIndexFormat.MAX_RECORDS + 5).map { record(it.toLong()) }
        val parsed = MediaIndexFormat.parse(MediaIndexFormat.serialize(many))
        assertEquals(MediaIndexFormat.MAX_RECORDS, parsed.size)
        assertEquals(1L, parsed.first().id)
    }

    @Test
    fun `fingerprint is stable for identical lists`() {
        val records = listOf(record(1), record(2), record(3))
        assertEquals(indexFingerprint(records), indexFingerprint(records.toList()))
        assertFalse(indexChanged(records, records.toList()))
        assertEquals(3, indexFingerprint(records).count)
        assertEquals(
            records.maxOf { it.dateTakenMillis },
            indexFingerprint(records).maxDateTakenMillis
        )
    }

    @Test
    fun `diff detects added removed and edited items`() {
        val base = listOf(record(1), record(2))
        assertTrue(indexChanged(base, base + record(3))) // added
        assertTrue(indexChanged(base, listOf(record(1)))) // removed
        assertTrue(indexChanged(base, emptyList())) // library emptied
        // Same ids/count, but the file was edited (size changed).
        assertTrue(
            indexChanged(base, listOf(record(1), record(2, sizeBytes = 42L)))
        )
        // Renamed / moved to another folder.
        assertTrue(
            indexChanged(base, listOf(record(1), record(2, name = "new.jpg")))
        )
        assertTrue(
            indexChanged(base, listOf(record(1), record(2, bucketId = 99)))
        )
    }

    @Test
    fun `thumbnail buckets size to the cell and stay stable`() {
        assertEquals(128, thumbnailBucketPx(0))
        assertEquals(128, thumbnailBucketPx(128))
        assertEquals(192, thumbnailBucketPx(129)) // 72dp cover on ~2.6x density
        assertEquals(192, thumbnailBucketPx(189))
        assertEquals(256, thumbnailBucketPx(256))
        assertEquals(320, thumbnailBucketPx(300))
        assertEquals(384, thumbnailBucketPx(360)) // comfortable masonry cell
        assertEquals(512, thumbnailBucketPx(541)) // large density caps at 512
        assertEquals(512, thumbnailBucketPx(4000))
    }
}
