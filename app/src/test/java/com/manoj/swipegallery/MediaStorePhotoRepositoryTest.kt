package com.manoj.swipegallery

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import com.manoj.swipegallery.data.MediaStorePhotoRepository
import com.manoj.swipegallery.data.MediaStoreQueryException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MediaStorePhotoRepositoryTest {

    private lateinit var application: Application
    private lateinit var provider: ConfigurableMediaProvider

    @Before
    fun setUp() {
        application = ApplicationProvider.getApplicationContext()
        provider = ConfigurableMediaProvider()
        ShadowContentResolver.registerProviderInternal(MediaStore.AUTHORITY, provider)
    }

    @Test
    fun `loadPhotos returns empty list for a valid empty cursor`() = runBlocking {
        provider.queryHandler = { projection ->
            MatrixCursor(projection ?: emptyArray())
        }
        val repository = MediaStorePhotoRepository(application)

        val photos = repository.loadPhotos()

        assertTrue(photos.isEmpty())
    }

    @Test
    fun `loadPhotos throws MediaStoreQueryException when query returns null cursor`() = runBlocking {
        provider.queryHandler = { null }
        val repository = MediaStorePhotoRepository(application)

        try {
            repository.loadPhotos()
            fail("Expected MediaStoreQueryException when ContentResolver.query returns null")
        } catch (e: MediaStoreQueryException) {
            assertEquals("MediaStore query returned a null cursor.", e.message)
        }
    }

    private class ConfigurableMediaProvider : ContentProvider() {
        var queryHandler: (Array<out String>?) -> Cursor? = { null }

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?
        ): Cursor? = queryHandler(projection)

        override fun getType(uri: Uri): String? = null

        override fun insert(uri: Uri, values: ContentValues?): Uri? = null

        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

        override fun update(
            uri: Uri,
            values: ContentValues?,
            selection: String?,
            selectionArgs: Array<out String>?
        ): Int = 0
    }
}
