package com.fatiguelab.app.widget

import com.fatiguelab.app.data.cache.FatigueWidgetMuscle
import com.fatiguelab.app.data.cache.FatigueWidgetSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import java.util.TimeZone

class FatigueWidgetPresentationTest {

    private val utc = TimeZone.getTimeZone("UTC")
    private val tr = Locale.forLanguageTag("tr-TR")

    private fun sampleSnapshot() = FatigueWidgetSnapshot(
        updatedAtEpochMillis = 1_800_000_000_000L,
        muscles = listOf(
            FatigueWidgetMuscle("Chest", 34.4f),
            FatigueWidgetMuscle("Back", 12f),
            FatigueWidgetMuscle("Shoulders", 81f),
            FatigueWidgetMuscle("Arms", 55f),
            FatigueWidgetMuscle("Legs", 70f),
            FatigueWidgetMuscle("Core", 5f),
            FatigueWidgetMuscle("Other", 0f),
        ),
    )

    @Test
    fun emptySnapshot_showsExactTurkishEmptyMessage() {
        val presentation = FatigueWidgetPresenter.present(null, compact = true, timeZone = utc, locale = tr)
        assertTrue(presentation.isEmpty)
        assertEquals("Henüz veri yok — uygulamayı açın", presentation.emptyMessage)
        assertEquals("Henüz veri yok — uygulamayı açın", FatigueWidgetPresenter.EMPTY_MESSAGE)
        assertTrue(presentation.muscles.isEmpty())
        assertEquals("Son güncelleme: —", presentation.updatedText)
    }

    @Test
    fun snapshotWithoutMuscles_isAlsoEmpty() {
        val presentation = FatigueWidgetPresenter.present(
            FatigueWidgetSnapshot(updatedAtEpochMillis = 1_800_000_000_000L),
            compact = false,
            timeZone = utc,
            locale = tr,
        )
        assertTrue(presentation.isEmpty)
        assertEquals(FatigueWidgetPresenter.EMPTY_MESSAGE, presentation.emptyMessage)
        assertEquals("Son güncelleme: 08:00", presentation.updatedText)
    }

    @Test
    fun compactPresentation_showsTopTwoMusclesAndReadinessScore() {
        val presentation = FatigueWidgetPresenter.present(sampleSnapshot(), compact = true, timeZone = utc, locale = tr)
        assertFalse(presentation.isEmpty)
        assertTrue(presentation.compact)
        assertEquals(FatigueWidgetPresenter.COMPACT_TITLE, presentation.title)
        assertEquals(2, presentation.muscles.size)
        // En yorgun iki kas: Shoulders %81, Legs %70
        assertEquals(listOf("Omuz", "Bacaklar"), presentation.muscles.map { it.labelTr })
        assertEquals(listOf("%81", "%70"), presentation.muscles.map { it.percentText })
        assertEquals(0.81f, presentation.muscles[0].barFraction, 1e-6f)
        assertEquals(0.70f, presentation.muscles[1].barFraction, 1e-6f)
        // Ortalama yorgunluk = (34.4+12+81+55+70+5+0)/7 = 36.7714 → hazırlık %63
        assertEquals("%63", presentation.scoreText)
        assertEquals("Genel hazırlık %63", presentation.summaryText)
        assertEquals("Son güncelleme: 08:00", presentation.updatedText)
    }

    @Test
    fun widePresentation_showsTopFiveMusclesWithBars() {
        val presentation = FatigueWidgetPresenter.present(sampleSnapshot(), compact = false, timeZone = utc, locale = tr)
        assertFalse(presentation.isEmpty)
        assertFalse(presentation.compact)
        assertEquals(FatigueWidgetPresenter.WIDE_TITLE, presentation.title)
        assertEquals(5, presentation.muscles.size)
        assertEquals(
            listOf("Omuz", "Bacaklar", "Kollar", "Göğüs", "Sırt"),
            presentation.muscles.map { it.labelTr },
        )
        assertEquals(listOf("%81", "%70", "%55", "%34", "%12"), presentation.muscles.map { it.percentText })
        assertEquals(
            listOf(0.81f, 0.70f, 0.55f, 0.344f, 0.12f),
            presentation.muscles.map { it.barFraction },
        )
        // Çubuk genişliği oranla ölçeklenir ve minimum genişliğin altına düşmez.
        assertEquals(96f * 0.81f, presentation.muscles[0].barWidthDp, 1e-3f)
        assertEquals(96f * 0.12f, presentation.muscles[4].barWidthDp, 1e-3f)
        assertEquals("Son güncelleme: 08:00", presentation.updatedText)
    }

    @Test
    fun ties_areSortedByMuscleGroupForStableOutput() {
        val snapshot = FatigueWidgetSnapshot(
            updatedAtEpochMillis = 1L,
            muscles = listOf(
                FatigueWidgetMuscle("Legs", 50f),
                FatigueWidgetMuscle("Chest", 50f),
                FatigueWidgetMuscle("Back", 50f),
            ),
        )
        val presentation = FatigueWidgetPresenter.present(snapshot, compact = false, timeZone = utc, locale = tr)
        assertEquals(listOf("Sırt", "Göğüs", "Bacaklar"), presentation.muscles.map { it.labelTr })
    }

    @Test
    fun unknownMuscleGroup_fallsBackToRawNameAndLabelsAreTurkish() {
        val presentation = FatigueWidgetPresenter.present(
            FatigueWidgetSnapshot(
                updatedAtEpochMillis = 1L,
                muscles = listOf(FatigueWidgetMuscle("Calves", 25f)),
            ),
            compact = true,
            timeZone = utc,
            locale = tr,
        )
        assertEquals("Calves", presentation.muscles.single().labelTr)
        assertEquals("Göğüs", FatigueWidgetPresenter.labelFor("Chest"))
        assertEquals("Sırt", FatigueWidgetPresenter.labelFor("Back"))
        assertEquals("Omuz", FatigueWidgetPresenter.labelFor("Shoulders"))
        assertEquals("Kollar", FatigueWidgetPresenter.labelFor("Arms"))
        assertEquals("Bacaklar", FatigueWidgetPresenter.labelFor("Legs"))
        assertEquals("Karın", FatigueWidgetPresenter.labelFor("Core"))
        assertEquals("Diğer", FatigueWidgetPresenter.labelFor("Other"))
    }

    @Test
    fun outOfRangeAndNanPercentages_areClampedSafely() {
        val presentation = FatigueWidgetPresenter.present(
            FatigueWidgetSnapshot(
                updatedAtEpochMillis = 1L,
                muscles = listOf(
                    FatigueWidgetMuscle("Chest", 250f),
                    FatigueWidgetMuscle("Back", Float.NaN),
                    FatigueWidgetMuscle("Legs", -20f),
                ),
            ),
            compact = false,
            timeZone = utc,
            locale = tr,
        )
        assertEquals(listOf("%100", "%0", "%0"), presentation.muscles.map { it.percentText })
        assertEquals(1f, presentation.muscles[0].barFraction, 0f)
        assertEquals(0f, presentation.muscles[1].barFraction, 0f)
        // (100 + 0 + 0) / 3 = 33.33 → hazırlık %67
        assertEquals("%67", presentation.scoreText)
        assertEquals(0f, presentation.muscles[1].barWidthDp, 0f)
    }

    @Test
    fun allRecoveredMuscles_showFullReadiness() {
        val presentation = FatigueWidgetPresenter.present(
            FatigueWidgetSnapshot(
                updatedAtEpochMillis = 1L,
                muscles = listOf(
                    FatigueWidgetMuscle("Chest", 0f),
                    FatigueWidgetMuscle("Legs", 0f),
                ),
            ),
            compact = true,
            timeZone = utc,
            locale = tr,
        )
        assertEquals("%100", presentation.scoreText)
        assertEquals(0f, presentation.muscles[0].barWidthDp, 0f)
    }

    @Test
    fun formatUpdatedAt_formatsLocalClockInTurkishLocale() {
        // 1_800_000_000_000 ms = 2027-01-15T08:00:00Z → UTC+3'te 11:00
        val updated = FatigueWidgetPresenter.formatUpdatedAt(
            epochMillis = 1_800_000_000_000L,
            timeZone = TimeZone.getTimeZone("GMT+03:00"),
            locale = tr,
        )
        assertEquals("Son güncelleme: 11:00", updated)
        assertEquals("Son güncelleme: —", FatigueWidgetPresenter.formatUpdatedAt(0L, utc, tr))
        assertEquals("Son güncelleme: —", FatigueWidgetPresenter.formatUpdatedAt(-5L, utc, tr))
    }

    @Test
    fun wideThreshold_isBetweenCompactAndWideWidths() {
        val compactWidth = FatigueWidget.COMPACT_SIZE.width.value
        val wideWidth = FatigueWidget.WIDE_SIZE.width.value
        assertTrue(compactWidth < FatigueWidgetPresenter.WIDE_LAYOUT_THRESHOLD_DP)
        assertTrue(wideWidth >= FatigueWidgetPresenter.WIDE_LAYOUT_THRESHOLD_DP)
    }
}
