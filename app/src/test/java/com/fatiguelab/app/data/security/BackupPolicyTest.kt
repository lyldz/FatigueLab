package com.fatiguelab.app.data.security

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.res.XmlResourceParser
import androidx.test.core.app.ApplicationProvider
import com.fatiguelab.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupPolicyTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun allowBackupIsDisabledSoTokenDataStoreNeverEntersAndroidBackup() {
        val applicationInfo = context.packageManager.getApplicationInfo(context.packageName, 0)
        assertEquals(
            "android:allowBackup=\"false\" olmalı",
            0,
            applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP,
        )
    }

    @Test
    fun dataExtractionRulesExcludeDataStoreFromCloudBackupAndDeviceTransfer() {
        val excludedBySection = parseExcludes(R.xml.data_extraction_rules)
        assertTrue(excludedBySection.containsKey("cloud-backup"))
        assertTrue(excludedBySection.containsKey("device-transfer"))
        for (section in listOf("cloud-backup", "device-transfer")) {
            val excludes = excludedBySection.getValue(section)
            assertTrue(
                "$section token DataStore klasörünü (file:datastore/) dışlamalı",
                excludes.contains("file" to "datastore/"),
            )
            assertTrue(
                "$section sharedpref yedeklerini dışlamalı",
                excludes.contains("sharedpref" to "."),
            )
        }
    }

    @Test
    fun legacyFullBackupContentAlsoExcludesDataStore() {
        val excludedBySection = parseExcludes(R.xml.backup_rules)
        val excludes = excludedBySection["full-backup-content"]
        assertNotNull(excludes)
        assertTrue(excludes!!.contains("file" to "datastore/"))
        assertTrue(excludes.contains("sharedpref" to "."))
    }

    private fun parseExcludes(xmlRes: Int): Map<String, Set<Pair<String, String>>> {
        val result = LinkedHashMap<String, MutableSet<Pair<String, String>>>()
        val parser: XmlResourceParser = context.resources.getXml(xmlRes)
        try {
            var event = parser.eventType
            var section: String? = null
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val name = parser.name
                        if (name == "exclude") {
                            val domain = parser.getAttributeValue(null, "domain")
                            val path = parser.getAttributeValue(null, "path")
                            assertNotNull("exclude domain olmalı", domain)
                            assertNotNull("exclude path olmalı", path)
                            if (section != null) {
                                result.getOrPut(section) { LinkedHashSet() }
                                    .add(domain to path)
                            }
                        } else {
                            section = name
                        }
                    }

                    XmlPullParser.END_TAG -> {
                        if (parser.name != "exclude" && parser.name == section) {
                            section = null
                        }
                    }
                }
                event = parser.next()
            }
        } finally {
            parser.close()
        }
        return result
    }
}
