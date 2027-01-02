package com.fatiguelab.app.data.importer

import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiftosaurJsonSecurityTest {

    @Test
    fun openDocumentMimeTypesPreferJsonAndIncludeWildcardFallback() {
        val mimeTypes = LiftosaurJsonPicker.MIME_TYPES.toList()
        assertTrue("application/json öncelikli olmalı", mimeTypes.first() == "application/json")
        assertTrue("application/json desteklenmeli", "application/json" in mimeTypes)
        assertTrue("text/plain sağlayıcı fallback'i olmalı", "text/plain" in mimeTypes)
        assertTrue("joker MIME fallback'i olmalı", "*/*" in mimeTypes)
    }

    @Test
    @Suppress("DEPRECATION")
    fun manifestDoesNotRequestExternalStoragePermissions() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val info = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS,
        )
        val requested = info.requestedPermissions?.toSet().orEmpty()
        assertFalse(
            "SAF OpenDocument kullanılmalı; depolama izni eklenmemeli: $requested",
            requested.any { it.contains("EXTERNAL_STORAGE", ignoreCase = true) },
        )
        assertTrue("Yalnızca ağ izni bekleniyor", requested.contains("android.permission.INTERNET"))
    }
}
