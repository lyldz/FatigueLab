package com.fatiguelab.app.domain.musclemap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MuscleMapPathsTest {

    private val paths = MuscleMapTestFixtures.muscleMapPaths()

    @Test
    fun assetMetadata_declaresJspliceMuscleMapMitAttribution() {
        val meta = paths.meta
        assertEquals("Jsplice/MuscleMap", meta.source)
        assertEquals("https://github.com/Jsplice/MuscleMap", meta.sourceUrl)
        assertTrue(meta.adaptedVia.contains("barbellistics"))
        assertTrue(meta.adaptedVia.contains("v0.2.18"))
        assertEquals("170cfacda79376dd59ac0cf2f7dfab8ff9f4443a", meta.muscleMapRevision)
        assertEquals("MIT", meta.license)
        assertEquals("Copyright (c) 2026 Jsplice / MuscleMap contributors", meta.copyright)
        assertTrue(meta.notice.contains("Jsplice/MuscleMap"))
        assertEquals("scripts/build_muscle_map_assets.py", meta.generatedBy)
        assertEquals(4, meta.viewCount)
        assertEquals(114, meta.pathCount)
        assertEquals(19, meta.uniqueMuscleCount)
    }

    @Test
    fun fourViews_arePresentWithExpectedMuscleAndPathCounts() {
        assertEquals(MuscleMapViewKey.ALL.toSet(), paths.views.keys)
        assertEquals(4, paths.views.size)
        assertEquals(4, paths.totalOutlines)

        val expected = mapOf(
            "male-front" to (26 to 13),
            "male-back" to (30 to 14),
            "female-front" to (28 to 13),
            "female-back" to (30 to 14),
        )
        for (key in MuscleMapViewKey.ALL) {
            val view = paths.viewFor(key)
            assertNotNull("Görünüm eksik: ${key.assetKey}", view)
            val expectedCounts = expected.getValue(key.assetKey)
            assertEquals("${key.assetKey} path sayısı", expectedCounts.first, view!!.muscles.size)
            assertEquals("${key.assetKey} benzersiz kas sayısı", expectedCounts.second, view.regions.size)
            assertTrue("${key.assetKey} outline boş olamaz", view.outline.data.isNotBlank())
            assertTrue("${key.assetKey} viewBox geçerli olmalı", view.viewBox.isValid)
            assertTrue("${key.assetKey} kas listesi boş olamaz", view.muscles.isNotEmpty())
        }
        assertEquals(114, paths.totalMusclePaths)
        assertEquals(MuscleRegion.entries.toSet(), paths.uniqueRegions)
    }

    @Test
    fun everyOutlineAndMusclePath_isNonEmptyValidSvgInsideViewBox() {
        val allowedCommands = setOf(
            'M', 'm', 'L', 'l', 'H', 'h', 'V', 'v', 'C', 'c', 'S', 's',
            'Q', 'q', 'T', 't', 'A', 'a', 'Z', 'z',
        )
        for ((key, view) in paths.views) {
            val outline = view.outline
            assertTrue("${key.assetKey} outline M komutuyla başlamalı", outline.commands.first() is SvgPathCommand.MoveTo)
            assertTrue("${key.assetKey} outline sınırları geçerli", outline.bounds.isValid)
            assertTrue("${key.assetKey} outline viewBox içinde olmalı", outline.bounds.minX >= view.viewBox.left - 0.5f)
            assertTrue("${key.assetKey} outline viewBox içinde olmalı", outline.bounds.maxX <= view.viewBox.right + 0.5f)
            assertTrue("${key.assetKey} outline viewBox içinde olmalı", outline.bounds.minY >= view.viewBox.top - 0.5f)
            assertTrue("${key.assetKey} outline viewBox içinde olmalı", outline.bounds.maxY <= view.viewBox.bottom + 0.5f)

            for (muscle in view.muscles) {
                assertTrue("${key.assetKey}/${muscle.svgId} path boş olamaz", muscle.sourcePath.isNotBlank())
                assertTrue(
                    "${key.assetKey}/${muscle.svgId} geçersiz SVG komutu içermemeli",
                    muscle.sourcePath.all { it.isDigit() || it.isWhitespace() || it == '.' || it == ',' || it == '-' || it == '+' || it in allowedCommands },
                )
                assertTrue(
                    "${key.assetKey}/${muscle.svgId} path ayrıştırılabilmeli",
                    muscle.svgPath.commands.first() is SvgPathCommand.MoveTo,
                )
                assertTrue(
                    "${key.assetKey}/${muscle.svgId} komutları desteklenen türlerde olmalı",
                    muscle.svgPath.commands.all {
                        it is SvgPathCommand.MoveTo || it is SvgPathCommand.LineTo ||
                            it is SvgPathCommand.CubicTo || it is SvgPathCommand.Close
                    },
                )
                val bounds = muscle.svgPath.bounds
                assertTrue("${key.assetKey}/${muscle.svgId} geçerli sınırlar", bounds.isValid && bounds.area > 0f)
                assertTrue("${key.assetKey}/${muscle.svgId} viewBox içinde", bounds.minX >= view.viewBox.left - 0.5f)
                assertTrue("${key.assetKey}/${muscle.svgId} viewBox içinde", bounds.maxX <= view.viewBox.right + 0.5f)
                assertTrue("${key.assetKey}/${muscle.svgId} viewBox içinde", bounds.minY >= view.viewBox.top - 0.5f)
                assertTrue("${key.assetKey}/${muscle.svgId} viewBox içinde", bounds.maxY <= view.viewBox.bottom + 0.5f)
                assertTrue(
                    "${key.assetKey}/${muscle.svgId} SVG verisinde 'z' kapanışı bulunmalı",
                    muscle.sourcePath.contains('Z') || muscle.sourcePath.contains('z'),
                )
            }
        }
    }

    @Test
    fun everyMuscleIdInAsset_mapsToOneAnatomicalRegion() {
        for ((key, view) in paths.views) {
            for (muscle in view.muscles) {
                assertEquals(
                    "${key.assetKey}/${muscle.svgId}",
                    MuscleRegion.fromSvgId(muscle.svgId),
                    muscle.region,
                )
            }
        }
    }

    @Test
    fun parser_rejectsUnknownMuscleIdAndMalformedAssets() {
        val json = MuscleMapTestFixtures.muscleMapJson()
        val unknown = json.replaceFirst("\"id\":\"CHEST\"", "\"id\":\"UNKNOWN_MUSCLE\"")
        assertTrue("Test yer değiştirmesi uygulanmalı", unknown != json)
        assertIllegalArgument { MuscleMapPathsParser.parse(unknown) }

        assertIllegalArgument { MuscleMapPathsParser.parse("{}") }
        assertIllegalArgument {
            MuscleMapPathsParser.parse(
                """{"meta":{},"views":[{"key":"male-front","viewBox":[0,0,10],"outline":"M0 0 L1 1 Z","muscles":[{"id":"CHEST","path":"M0 0 L1 1 Z"}]}]}""",
            )
        }
        assertIllegalArgument {
            MuscleMapPathsParser.parse(
                """{"meta":{},"views":[{"key":"male-front","viewBox":[0,0,10,10],"outline":"M0 0 L1 1 Z","muscles":[]}]}""",
            )
        }
        assertFalse(MuscleMapViewKey.fromAssetKey("other-view") != null)
    }

    private fun assertIllegalArgument(block: () -> Unit) {
        try {
            block()
        } catch (_: IllegalArgumentException) {
            return
        }
        throw AssertionError("IllegalArgumentException bekleniyordu")
    }
}
