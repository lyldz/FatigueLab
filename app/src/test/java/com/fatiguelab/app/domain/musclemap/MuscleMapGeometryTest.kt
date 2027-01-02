package com.fatiguelab.app.domain.musclemap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MuscleMapGeometryTest {

    private val paths = MuscleMapTestFixtures.muscleMapPaths()

    @Test
    fun viewport_fitsAndCentersPreservingAspectRatio() {
        val viewBox = SvgRect(0f, 0f, 100f, 200f)
        val viewport = MuscleMapViewport.fit(viewBox, canvasWidth = 400f, canvasHeight = 400f)
        assertEquals(2f, viewport.scale, 1e-6f)
        assertEquals(100f, viewport.offsetX, 1e-4f)
        assertEquals(0f, viewport.offsetY, 1e-4f)
        assertEquals(100f, viewport.toScreenX(0f), 1e-4f)
        assertEquals(300f, viewport.toScreenX(100f), 1e-4f)
        assertEquals(400f, viewport.toScreenY(200f), 1e-4f)
        val back = viewport.toViewBox(300f, 400f)
        assertEquals(100f, back.x, 1e-4f)
        assertEquals(200f, back.y, 1e-4f)

        val withOffset = MuscleMapViewport.fit(
            SvgRect(200f, 50f, 100f, 200f),
            canvasWidth = 300f,
            canvasHeight = 500f,
            paddingPx = 10f,
        )
        val mapped = withOffset.toViewBox(withOffset.toScreenX(250f), withOffset.toScreenY(150f))
        assertEquals(250f, mapped.x, 1e-3f)
        assertEquals(150f, mapped.y, 1e-3f)
    }

    @Test
    fun hitTest_insidePathSelectsThatMuscle_viaViewportCoordinates() {
        val view = paths.viewFor(MuscleMapGender.MALE, MuscleMapSide.FRONT)!!
        val viewport = MuscleMapViewport.fit(view.viewBox, canvasWidth = 720f, canvasHeight = 1400f)
        val chestPaths = view.pathsFor(MuscleRegion.CHEST)
        assertTrue(chestPaths.isNotEmpty())
        val point = MuscleMapTestFixtures.interiorPoint(chestPaths.first().svgPath)
        val hit = MuscleMapHitTester.hitTest(
            view = view,
            viewport = viewport,
            touchX = viewport.toScreenX(point.x),
            touchY = viewport.toScreenY(point.y),
            tolerancePx = 12f,
        )
        assertNotNull(hit)
        assertTrue("Dokunulan noktayı içeren bir path seçilmeli", view.pathsFor(hit!!).any {
            it.svgPath.contains(point.x, point.y)
        })
        // Boş alan (viewBox dışı köşe) hiçbir kas seçmemeli.
        assertNull(
            MuscleMapHitTester.hitTest(
                view = view,
                viewport = viewport,
                touchX = viewport.toScreenX(view.viewBox.left + 1f),
                touchY = viewport.toScreenY(view.viewBox.top + 1f),
                tolerancePx = 0f,
            ),
        )
    }

    @Test
    fun overlappingPaths_chooseSmallestContainingMuscle() {
        val large = SvgPath.parse("M0 0 L100 0 L100 100 L0 100 Z")
        val small = SvgPath.parse("M40 40 L60 40 L60 60 L40 60 Z")
        val view = MuscleViewGeometry(
            key = MuscleMapViewKey(MuscleMapGender.MALE, MuscleMapSide.FRONT),
            viewBox = SvgRect(0f, 0f, 100f, 100f),
            outline = SvgPath.parse("M0 0 L100 0 L100 100 L0 100 Z"),
            muscles = listOf(
                MusclePathGeometry("CHEST", MuscleRegion.CHEST, large.data, large),
                MusclePathGeometry("BICEPS", MuscleRegion.BICEPS, small.data, small),
            ),
        )
        assertEquals(MuscleRegion.BICEPS, MuscleMapHitTester.hitTestInViewBox(view, 50f, 50f))
        assertEquals(MuscleRegion.CHEST, MuscleMapHitTester.hitTestInViewBox(view, 10f, 10f))
        assertNull(MuscleMapHitTester.hitTestInViewBox(view, 150f, 150f))
    }

    @Test
    fun toleranceFallback_makesSmallAndThinMusclesReachable() {
        val square = SvgPath.parse("M10 10 L20 10 L20 20 L10 20 Z")
        val view = MuscleViewGeometry(
            key = MuscleMapViewKey(MuscleMapGender.MALE, MuscleMapSide.FRONT),
            viewBox = SvgRect(0f, 0f, 50f, 50f),
            outline = SvgPath.parse("M0 0 L50 0 L50 50 L0 50 Z"),
            muscles = listOf(
                MusclePathGeometry("ABDUCTORS", MuscleRegion.ABDUCTORS, square.data, square),
            ),
        )
        assertNull(MuscleMapHitTester.hitTestInViewBox(view, 5f, 10f, toleranceUnits = 0f))
        assertEquals(MuscleRegion.ABDUCTORS, MuscleMapHitTester.hitTestInViewBox(view, 5f, 10f, toleranceUnits = 5.5f))
        assertNull(MuscleMapHitTester.hitTestInViewBox(view, 1f, 10f, toleranceUnits = 5.5f))
    }

    @Test
    fun maleBackOverlappingSubpaths_remainSelectableWithNonzeroFill() {
        val view = paths.viewFor(MuscleMapGender.MALE, MuscleMapSide.BACK)!!
        val viewport = MuscleMapViewport.fit(view.viewBox, canvasWidth = 720f, canvasHeight = 1400f)
        val overlapping = listOf(
            MuscleRegion.RHOMBOIDS,
            MuscleRegion.TRAPEZIUS,
            MuscleRegion.GLUTES,
            MuscleRegion.ABDUCTORS,
        )
        for (region in overlapping) {
            val geometry = view.pathsFor(region).firstOrNull { candidate ->
                overlappingInteriorPointOrNull(candidate.svgPath) != null
            }
            assertTrue("${region.name} için örtüşen alt yollar bulunmalı", geometry != null)
            val point = overlappingInteriorPoint(geometry!!.svgPath)
            assertTrue(
                "${region.name} örtüşen alt yol noktası dolu kabul edilmeli",
                geometry.svgPath.contains(point.x, point.y),
            )
            val hit = MuscleMapHitTester.hitTest(
                view = view,
                viewport = viewport,
                touchX = viewport.toScreenX(point.x),
                touchY = viewport.toScreenY(point.y),
                tolerancePx = 0f,
            )
            assertEquals("${region.name} örtüşme noktası seçilmeli", region, hit)
        }
    }

    @Test
    fun everyRegionInEveryView_hasReachableInteriorPoint() {
        for ((key, view) in paths.views) {
            val viewport = MuscleMapViewport.fit(view.viewBox, 600f, 1300f)
            for (region in view.regions) {
                val geometry = view.pathsFor(region).first()
                val point = MuscleMapTestFixtures.interiorPoint(geometry.svgPath)
                val hit = MuscleMapHitTester.hitTest(
                    view = view,
                    viewport = viewport,
                    touchX = viewport.toScreenX(point.x),
                    touchY = viewport.toScreenY(point.y),
                    tolerancePx = 12f,
                )
                assertNotNull("${key.assetKey}/${region.name} dokunulabilir olmalı", hit)
                assertTrue(
                    "${key.assetKey}/${region.name} seçimi noktayı içeren bir kas döndürmeli",
                    view.pathsFor(hit!!).any { it.svgPath.contains(point.x, point.y) },
                )
            }
        }
    }

    @Test
    fun nonFiniteInputs_areRejectedSafely() {
        val view = paths.viewFor(MuscleMapGender.MALE, MuscleMapSide.FRONT)!!
        val viewport = MuscleMapViewport.fit(view.viewBox, 600f, 1300f)
        assertNull(MuscleMapHitTester.hitTest(view, viewport, Float.NaN, 10f))
        assertNull(MuscleMapHitTester.hitTest(view, viewport, 10f, Float.POSITIVE_INFINITY))
        assertNull(MuscleMapHitTester.hitTestInViewBox(view, Float.NaN, Float.NaN))
        assertNull(MuscleMapHitTester.hitTestInViewBox(view, Float.POSITIVE_INFINITY, 10f))
    }

    private fun overlappingInteriorPoint(path: SvgPath): SvgPoint =
        overlappingInteriorPointOrNull(path)
            ?: error("Örtüşen alt yol noktası bulunamadı: bounds=${path.bounds}")

    private fun overlappingInteriorPointOrNull(path: SvgPath): SvgPoint? {
        val bounds = path.bounds
        for (yFraction in listOf(0.5f, 0.35f, 0.65f, 0.2f, 0.8f)) {
            val y = bounds.minY + bounds.height * yFraction
            val steps = 120
            for (i in 1 until steps) {
                val x = bounds.minX + bounds.width * i / steps
                val containing = path.flattenedSubpaths.count { polygon ->
                    polygonContains(polygon, x, y)
                }
                if (containing >= 2 && path.contains(x, y)) {
                    return SvgPoint(x, y)
                }
            }
        }
        return null
    }

    private fun polygonContains(polygon: List<SvgPoint>, x: Float, y: Float): Boolean {
        if (polygon.size < 2) return false
        var inside = false
        var j = polygon.lastIndex
        for (i in polygon.indices) {
            val a = polygon[j]
            val b = polygon[i]
            val intersects = (a.y > y) != (b.y > y)
            if (intersects) {
                val crossX = (b.x - a.x) * (y - a.y) / (b.y - a.y) + a.x
                if (x < crossX) inside = !inside
            }
            j = i
        }
        return inside
    }
}
