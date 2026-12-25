package com.sanjeevmaharjan.gallery

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Test
import org.mockito.Mockito.mock

/**
 * JVM unit tests for the pure folder-grouping logic.
 *
 * Note: MediaItem carries an android.net.Uri. In local unit tests the Android
 * stub jar returns nulls/defaults, so we pass a mock Uri — grouping never
 * touches it. If that ever becomes a problem, split Uri out of MediaItem.
 */
class GroupIntoFoldersTest {

    private fun item(
        id: Long,
        bucketId: Long,
        bucketName: String,
        dateTakenMillis: Long
    ) = MediaItem(
        id = id,
        uri = mock(Uri::class.java),
        name = "IMG_$id.jpg",
        bucketId = bucketId,
        bucketName = bucketName,
        dateTakenMillis = dateTakenMillis,
        isVideo = false
    )

    @Test
    fun `groups items by bucket and sorts newest first`() {
        val items = listOf(
            item(1, bucketId = 10, bucketName = "Camera", dateTakenMillis = 100),
            item(2, bucketId = 20, bucketName = "Screenshots", dateTakenMillis = 300),
            item(3, bucketId = 10, bucketName = "Camera", dateTakenMillis = 200)
        )

        val folders = groupIntoFolders(items)

        // Screenshots has the newest item (300), so it comes first.
        assertEquals(listOf("Screenshots", "Camera"), folders.map { it.name })
        // Inside Camera: newest first.
        assertEquals(listOf(3L, 1L), folders[1].items.map { it.id })
        assertEquals(2, folders[1].count)
        assertEquals(3L, folders[1].cover.id)
    }

    @Test
    fun `blank bucket name becomes Unknown`() {
        val folders = groupIntoFolders(
            listOf(item(1, bucketId = 99, bucketName = "", dateTakenMillis = 1))
        )
        assertEquals("Unknown", folders.single().name)
    }

    @Test
    fun `empty input gives no folders`() {
        assertEquals(emptyList<MediaFolder>(), groupIntoFolders(emptyList()))
    }
}
