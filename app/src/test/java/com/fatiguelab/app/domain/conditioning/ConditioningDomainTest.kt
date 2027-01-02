package com.fatiguelab.app.domain.conditioning

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConditioningDomainTest {

    private fun epoch(date: String, hour: Int = 0): Long {
        val day = ConditioningDate.parseToEpochMillis(date)
        assertNotNull("Tarih ayrıştırılmalı: $date", day)
        return day!! + hour * 3_600_000L
    }

    // --- Tarih ---

    @Test
    fun conditioningDate_parsesTurkishAndIsoFormatsStrictly() {
        val expected = ConditioningDate.parseToEpochMillis("2026-05-15")
        assertNotNull(expected)
        assertEquals(expected, ConditioningDate.parseToEpochMillis("15.05.2026"))
        assertEquals("15.05.2026", ConditioningDate.formatInput(expected!!))
        assertEquals("15.05.2026", ConditioningDate.formatDisplay(expected))

        // Artık yıl 29 Şubat geçerli, 31 Şubat geçersiz.
        assertNotNull(ConditioningDate.parseToEpochMillis("29.02.2024"))
        assertNull(ConditioningDate.parseToEpochMillis("31.02.2026"))
        assertNull(ConditioningDate.parseToEpochMillis("2026-13-01"))
        assertNull(ConditioningDate.parseToEpochMillis(""))
        assertNull(ConditioningDate.parseToEpochMillis("tarih"))
        assertNull(ConditioningDate.parseToEpochMillis("01.01.1800"))
        assertNull(ConditioningDate.parseToEpochMillis("01.01.2300"))
        assertEquals("", ConditioningDate.formatInput(0L))
    }

    @Test
    fun todayEpochMillis_normalizesToUtcDayStart() {
        val now = epoch("2026-06-15", 15)
        assertEquals(epoch("2026-06-15"), ConditioningDate.todayEpochMillis(now))
    }

    // --- Enum eşlemeleri ---

    @Test
    fun raceCategoryAndHiitProtocol_resolveStoredLabelsNamesAndCorruptValues() {
        assertTrue(
            RaceCategory.entries.map { it.labelTr }.containsAll(
                listOf("Powerlifting", "Koşu", "CrossFit", "Triatlon", "Diğer"),
            ),
        )
        assertEquals(RaceCategory.POWERLIFTING, RaceCategory.fromStorage("Powerlifting"))
        assertEquals(RaceCategory.RUNNING, RaceCategory.fromStorage(" koşu "))
        assertEquals(RaceCategory.CROSSFIT, RaceCategory.fromStorage("crossfit"))
        assertEquals(RaceCategory.TRIATHLON, RaceCategory.fromStorage("TRIATHLON"))
        assertEquals(RaceCategory.OTHER, RaceCategory.fromStorage("Diğer"))
        assertEquals(RaceCategory.OTHER, RaceCategory.fromStorage("bilinmeyen"))
        assertEquals(RaceCategory.OTHER, RaceCategory.fromStorage(null))

        assertTrue(
            HiitProtocol.entries.map { it.labelTr }.containsAll(
                listOf("Tabata", "EMOM", "AMRAP", "İnterval", "Diğer"),
            ),
        )
        assertEquals(HiitProtocol.TABATA, HiitProtocol.fromStorage("Tabata"))
        assertEquals(HiitProtocol.EMOM, HiitProtocol.fromStorage("emom"))
        assertEquals(HiitProtocol.AMRAP, HiitProtocol.fromStorage("AMRAP"))
        assertEquals(HiitProtocol.INTERVAL, HiitProtocol.fromStorage("İnterval"))
        assertEquals(HiitProtocol.OTHER, HiitProtocol.fromStorage("bozuk"))
        assertEquals(HiitProtocol.OTHER, HiitProtocol.fromStorage(null))
    }

    // --- Yarışlar ---

    @Test
    fun racesPresenter_summarizesAndFiltersWithStableOrdering() {
        val records = listOf(
            RaceRecord(id = 1, title = "Eski", category = RaceCategory.RUNNING, dateEpochMillis = 100L, isCompleted = true),
            RaceRecord(id = 2, title = "Yaklaşan A", category = RaceCategory.OTHER, dateEpochMillis = 300L),
            RaceRecord(id = 3, title = "Yaklaşan B", category = RaceCategory.CROSSFIT, dateEpochMillis = 300L),
            RaceRecord(id = 4, title = "Yaklaşan Eski", category = RaceCategory.TRIATHLON, dateEpochMillis = 200L),
        )
        val summary = RacesPresenter.summarize(records)
        assertEquals(RacesSummary(total = 4, upcoming = 3, completed = 1), summary)

        assertEquals(
            listOf(3L, 2L, 4L, 1L),
            RacesPresenter.applyFilter(records, RaceFilter.ALL).map { it.id },
        )
        assertEquals(
            listOf(3L, 2L, 4L),
            RacesPresenter.applyFilter(records, RaceFilter.UPCOMING).map { it.id },
        )
        assertEquals(
            listOf(1L),
            RacesPresenter.applyFilter(records, RaceFilter.COMPLETED).map { it.id },
        )
        assertEquals(RacesSummary(), RacesPresenter.summarize(emptyList()))
    }

    @Test
    fun raceFormValidator_rejectsBlankTitleAndInvalidDateAndTrimsValidInput() {
        val base = RaceFormInput(
            title = "  Bölgesel Powerlifting  ",
            category = RaceCategory.POWERLIFTING,
            dateText = "15.05.2026",
            location = "  Ankara ",
            resultText = "  ",
            notes = " not ",
            isCompleted = true,
        )
        val valid = RaceFormValidator.validate(base)
        assertTrue(valid is RaceValidation.Valid)
        val form = (valid as RaceValidation.Valid).form
        assertEquals("Bölgesel Powerlifting", form.title)
        assertEquals(RaceCategory.POWERLIFTING, form.category)
        assertEquals(epoch("2026-05-15"), form.dateEpochMillis)
        assertEquals("Ankara", form.location)
        assertNull(form.resultText)
        assertEquals("not", form.notes)
        assertTrue(form.isCompleted)

        val blankTitle = RaceFormValidator.validate(base.copy(title = "   "))
        assertTrue(blankTitle is RaceValidation.Invalid)
        assertTrue((blankTitle as RaceValidation.Invalid).messageTr.contains("başlı", ignoreCase = true))

        val badDate = RaceFormValidator.validate(base.copy(dateText = "31.02.2026"))
        assertTrue(badDate is RaceValidation.Invalid)
        assertTrue((badDate as RaceValidation.Invalid).messageTr.contains("tarih", ignoreCase = true))

        val emptyDate = RaceFormValidator.validate(base.copy(dateText = ""))
        assertTrue(emptyDate is RaceValidation.Invalid)
    }

    // --- HIIT ---

    @Test
    fun hiitFormValidator_validatesDurationRoundsRpeAndOptionalFields() {
        val base = HiitFormInput(
            title = "  Tabata Sprint ",
            protocol = HiitProtocol.TABATA,
            dateText = "15.05.2026",
            durationMinutesText = "20",
            roundsText = "8",
            workSecondsText = "20",
            restSecondsText = "10",
            rpeText = "9",
            notes = " not ",
        )
        val valid = HiitFormValidator.validate(base)
        assertTrue(valid is HiitValidation.Valid)
        val form = (valid as HiitValidation.Valid).form
        assertEquals("Tabata Sprint", form.title)
        assertEquals(HiitProtocol.TABATA, form.protocol)
        assertEquals(epoch("2026-05-15"), form.dateEpochMillis)
        assertEquals(1200, form.durationSeconds)
        assertEquals(8, form.rounds)
        assertEquals(20, form.workSeconds)
        assertEquals(10, form.restSeconds)
        assertEquals(9, form.rpe)
        assertEquals("not", form.notes)

        // Ondalıklı süre (virgül de kabul edilir), boş RPE ve boş çalışma/dinlenme.
        val decimal = HiitFormValidator.validate(
            base.copy(
                durationMinutesText = "1,5",
                roundsText = "1",
                workSecondsText = "",
                restSecondsText = "",
                rpeText = "  ",
                notes = "",
            ),
        )
        assertTrue(decimal is HiitValidation.Valid)
        val decimalForm = (decimal as HiitValidation.Valid).form
        assertEquals(90, decimalForm.durationSeconds)
        assertNull(decimalForm.rpe)
        assertEquals(0, decimalForm.workSeconds)
        assertEquals(0, decimalForm.restSeconds)
        assertNull(decimalForm.notes)

        assertTrue(HiitFormValidator.validate(base.copy(title = "")) is HiitValidation.Invalid)
        assertTrue(HiitFormValidator.validate(base.copy(dateText = "bozuk")) is HiitValidation.Invalid)
        assertTrue(HiitFormValidator.validate(base.copy(durationMinutesText = "0")) is HiitValidation.Invalid)
        assertTrue(HiitFormValidator.validate(base.copy(durationMinutesText = "-5")) is HiitValidation.Invalid)
        assertTrue(HiitFormValidator.validate(base.copy(durationMinutesText = "abc")) is HiitValidation.Invalid)
        assertTrue(HiitFormValidator.validate(base.copy(durationMinutesText = "1441")) is HiitValidation.Invalid)
        assertTrue(HiitFormValidator.validate(base.copy(durationMinutesText = "NaN")) is HiitValidation.Invalid)
        assertTrue(HiitFormValidator.validate(base.copy(durationMinutesText = "Infinity")) is HiitValidation.Invalid)
        assertTrue(HiitFormValidator.validate(base.copy(roundsText = "0")) is HiitValidation.Invalid)
        assertTrue(HiitFormValidator.validate(base.copy(roundsText = "1000")) is HiitValidation.Invalid)
        assertTrue(HiitFormValidator.validate(base.copy(roundsText = "1.5")) is HiitValidation.Invalid)
        assertTrue(HiitFormValidator.validate(base.copy(workSecondsText = "-1")) is HiitValidation.Invalid)
        assertTrue(HiitFormValidator.validate(base.copy(restSecondsText = "90000")) is HiitValidation.Invalid)
        assertTrue(HiitFormValidator.validate(base.copy(rpeText = "0")) is HiitValidation.Invalid)
        assertTrue(HiitFormValidator.validate(base.copy(rpeText = "11")) is HiitValidation.Invalid)
        assertTrue(HiitFormValidator.validate(base.copy(rpeText = "8.5")) is HiitValidation.Invalid)
    }

    @Test
    fun hiitWeeklyCalculator_summarizesRollingSevenDaysWithFiniteSafeSeries() {
        val now = epoch("2026-06-15", 12)
        val weekStart = epoch("2026-06-09")
        val sessions = listOf(
            // Pencere dışı (8 gün önce)
            HiitSession(
                id = 1,
                title = "Eski",
                protocol = HiitProtocol.EMOM,
                dateEpochMillis = epoch("2026-06-08"),
                durationSeconds = 600,
                rounds = 5,
                workSeconds = 30,
                restSeconds = 30,
                rpe = 5,
            ),
            // Pencere başlangıcı dahil
            HiitSession(
                id = 2,
                title = "Tabata",
                protocol = HiitProtocol.TABATA,
                dateEpochMillis = epoch("2026-06-09"),
                durationSeconds = 600,
                rounds = 8,
                workSeconds = 20,
                restSeconds = 10,
                rpe = 8,
            ),
            HiitSession(
                id = 3,
                title = "RPE'siz",
                protocol = HiitProtocol.AMRAP,
                dateEpochMillis = epoch("2026-06-13"),
                durationSeconds = 1500,
                rounds = 5,
                workSeconds = 45,
                restSeconds = 15,
                rpe = null,
            ),
            HiitSession(
                id = 4,
                title = "Son gün",
                protocol = HiitProtocol.INTERVAL,
                dateEpochMillis = epoch("2026-06-15", 1),
                durationSeconds = 1200,
                rounds = 6,
                workSeconds = 60,
                restSeconds = 30,
                rpe = 10,
                notes = "iyi",
            ),
            // Gelecek kayıt pencere dışı
            HiitSession(
                id = 5,
                title = "Gelecek",
                protocol = HiitProtocol.EMOM,
                dateEpochMillis = now + 86_400_000L,
                durationSeconds = 300,
                rounds = 2,
                workSeconds = 30,
                restSeconds = 30,
                rpe = 9,
            ),
        )

        val summary = HiitWeeklyCalculator.build(sessions, now)
        assertEquals(weekStart, summary.weekStartEpochMillis)
        assertEquals(3, summary.sessionCount)
        assertEquals(55.0, summary.totalMinutes, 1e-6)
        assertEquals(9.0, summary.averageRpe!!, 1e-6)
        assertEquals(listOf(2L, 3L, 4L), summary.chart.map { it.sessionId })
        assertEquals(listOf(10.0, 25.0, 20.0), summary.chart.map { it.durationMinutes })
        assertEquals(listOf(8.0, null, 10.0), summary.chart.map { it.rpe })

        val empty = HiitWeeklyCalculator.build(emptyList(), now)
        assertEquals(0, empty.sessionCount)
        assertEquals(0.0, empty.totalMinutes, 0.0)
        assertNull(empty.averageRpe)
        assertTrue(empty.chart.isEmpty())
        assertEquals(weekStart, empty.weekStartEpochMillis)
    }

    @Test
    fun hiitWeeklyCalculator_handlesSingleSessionAndNonFiniteUnsafeValues() {
        val now = epoch("2026-06-15", 12)
        val single = HiitWeeklyCalculator.build(
            listOf(
                HiitSession(
                    id = 9,
                    title = "Tek",
                    protocol = HiitProtocol.OTHER,
                    dateEpochMillis = now,
                    durationSeconds = 900,
                    rounds = 3,
                    workSeconds = 30,
                    restSeconds = 30,
                    rpe = 7,
                ),
            ),
            now,
        )
        assertEquals(1, single.sessionCount)
        assertEquals(15.0, single.totalMinutes, 1e-6)
        assertEquals(7.0, single.averageRpe!!, 1e-6)
        assertEquals(1, single.chart.size)
        assertEquals(15.0, single.chart.first().durationMinutes)
        assertEquals(7.0, single.chart.first().rpe)

        // Negatif/geçersiz süre seriden ayıklanır, toplam ve grafik NaN/sıfıra bölme üretmez.
        val unsafe = listOf(
            HiitSession(
                id = 10,
                title = "Bozuk",
                protocol = HiitProtocol.OTHER,
                dateEpochMillis = now,
                durationSeconds = -120,
                rounds = 1,
                workSeconds = 0,
                restSeconds = 0,
                rpe = 0,
            ),
        )
        val unsafeSummary = HiitWeeklyCalculator.build(unsafe, now)
        assertEquals(0.0, unsafeSummary.totalMinutes, 0.0)
        assertNull(unsafeSummary.averageRpe)
        assertEquals(listOf<Double?>(null), unsafeSummary.chart.map { it.durationMinutes })
        assertEquals(listOf<Double?>(0.0), unsafeSummary.chart.map { it.rpe })

        assertEquals(
            listOf(10.0, null, null, null, null, 0.0),
            HiitWeeklyCalculator.sanitizeSeries(
                listOf(10.0, Double.NaN, Double.POSITIVE_INFINITY, -1.0, null, 0.0),
            ),
        )
        assertTrue(HiitWeeklyCalculator.sanitizeSeries(emptyList()).isEmpty())
        assertFalse(HiitWeeklyCalculator.sanitizeSeries(listOf(Double.NaN)).any { it != null })
    }
}
