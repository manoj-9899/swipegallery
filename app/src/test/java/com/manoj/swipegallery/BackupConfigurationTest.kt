package com.manoj.swipegallery

import android.app.Application
import android.content.pm.ApplicationInfo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupConfigurationTest {

    @Test
    fun `manifest disables allowBackup flag`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val allowBackupEnabled = (app.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP) != 0
        assertEquals(false, allowBackupEnabled)
    }

    @Test
    fun `backup_rules xml explicitly excludes DataStore files`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val parser = app.resources.getXml(R.xml.backup_rules)
        val excludes = mutableListOf<Pair<String?, String?>>()

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            if (eventType == XmlPullParser.START_TAG && parser.name == "exclude") {
                val domain = parser.getAttributeValue(null, "domain")
                val path = parser.getAttributeValue(null, "path")
                excludes.add(domain to path)
            }
            eventType = parser.next()
        }

        assertTrue(excludes.contains("file" to "datastore"))
        assertTrue(excludes.contains("file" to "datastore/swipe_gallery_session.preferences_pb"))
    }

    @Test
    fun `data_extraction_rules xml excludes DataStore in both cloud-backup and device-transfer`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val parser = app.resources.getXml(R.xml.data_extraction_rules)
        val cloudExcludes = mutableListOf<Pair<String?, String?>>()
        val transferExcludes = mutableListOf<Pair<String?, String?>>()
        var currentSection: String? = null

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "cloud-backup" -> currentSection = "cloud-backup"
                    "device-transfer" -> currentSection = "device-transfer"
                    "exclude" -> {
                        val pair = parser.getAttributeValue(null, "domain") to
                            parser.getAttributeValue(null, "path")
                        when (currentSection) {
                            "cloud-backup" -> cloudExcludes.add(pair)
                            "device-transfer" -> transferExcludes.add(pair)
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "cloud-backup" || parser.name == "device-transfer") {
                        currentSection = null
                    }
                }
            }
            eventType = parser.next()
        }

        assertTrue(cloudExcludes.contains("file" to "datastore"))
        assertTrue(cloudExcludes.contains("file" to "datastore/swipe_gallery_session.preferences_pb"))
        assertTrue(transferExcludes.contains("file" to "datastore"))
        assertTrue(transferExcludes.contains("file" to "datastore/swipe_gallery_session.preferences_pb"))
    }
}
