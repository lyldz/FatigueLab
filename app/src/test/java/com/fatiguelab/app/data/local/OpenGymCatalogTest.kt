package com.fatiguelab.app.data.local

import com.fatiguelab.app.data.repository.ExerciseMapParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OpenGymCatalogTest {

    private fun assetFile(name: String): File {
        val candidates = listOf(
            File("src/main/assets/$name"),
            File("app/src/main/assets/$name"),
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Test asset'i bulunamadı: $name (çalışma dizini: ${File(".").absolutePath})")
    }

    @Test
    fun catalog_containsMoreThanThousandExercises() {
        val catalog = OpenGymCatalogParser.parseCatalog(assetFile("opengym_exercises.json").readText())

        assertTrue(
            "Katalog 1000'den fazla egzersiz içermeli, bulunan: ${catalog.exercises.size}",
            catalog.exercises.size >= 1000,
        )
        val meta = catalog.meta
        assertNotNull("Katalog meta verisi olmalı", meta)
        assertEquals(catalog.exercises.size, meta!!.exerciseCount)
        assertTrue("Meta kaynak openGym olmalı", meta.source.contains("openGym"))
        assertTrue("Meta kaynak URL içermeli", meta.sourceUrl.contains("DuarteSantos8/openGym"))
        assertTrue("Meta lisans AGPLv3 olmalı", meta.license.contains("AGPL", ignoreCase = true))
        assertTrue("Meta bildirim lisans notu içermeli", meta.notice.contains("AGPL", ignoreCase = true))
    }

    @Test
    fun everyExercise_hasRequiredFieldsAndTurkishName() {
        val catalog = OpenGymCatalogParser.parseCatalog(assetFile("opengym_exercises.json").readText())

        var translatedNameCount = 0
        var translatedInstructionCount = 0
        val ids = HashSet<String>()

        for (exercise in catalog.exercises) {
            assertTrue("Egzersiz id boş olamaz", exercise.id.isNotBlank())
            assertTrue("Kopya egzersiz id: ${exercise.id}", ids.add(exercise.id))
            assertTrue("nameEn boş: ${exercise.id}", exercise.nameEn.isNotBlank())
            assertTrue("nameTr boş: ${exercise.id}", exercise.nameTr.isNotBlank())
            assertTrue("bodyPart boş: ${exercise.id}", exercise.bodyPart.isNotBlank())
            assertTrue("equipment boş: ${exercise.id}", exercise.equipment.isNotBlank())
            assertTrue("category boş: ${exercise.id}", exercise.category.isNotBlank())
            assertTrue("primaryMuscles boş: ${exercise.id}", exercise.primaryMuscles.isNotEmpty())
            assertTrue("primaryMuscles boş değer içeriyor: ${exercise.id}", exercise.primaryMuscles.all { it.isNotBlank() })
            assertTrue("secondaryMuscles boş değer içeriyor: ${exercise.id}", exercise.secondaryMuscles.all { it.isNotBlank() })
            assertTrue("instructionsTr boş: ${exercise.id}", exercise.instructionsTr.isNotEmpty())
            assertTrue("instructionsTr boş adım içeriyor: ${exercise.id}", exercise.instructionsTr.all { it.isNotBlank() })

            if (exercise.nameTr != exercise.nameEn) translatedNameCount++
            if (exercise.instructionsTr.any { step -> TURKISH_CHARS.containsMatchIn(step) }) {
                translatedInstructionCount++
            }
        }

        assertTrue(
            "Türkçe ad (nameTr != nameEn) sayısı yetersiz: $translatedNameCount",
            translatedNameCount >= 1000,
        )
        assertTrue(
            "Türkçe adım içeren egzersiz sayısı yetersiz: $translatedInstructionCount",
            translatedInstructionCount >= 1000,
        )
    }

    @Test
    fun catalogIds_areDeterministicallySorted() {
        val exercises = OpenGymCatalogParser.parseExercises(assetFile("opengym_exercises.json").readText())
        val expected = exercises.map { it.id }.sortedWith(compareBy({ it.toIntOrNull() ?: Int.MAX_VALUE }, { it }))
        assertEquals("Katalog deterministik id sırasında olmalı", expected, exercises.map { it.id })
    }

    @Test
    fun exerciseMap_idsAllExistInCatalog_andCoverCommonLiftosaurNames() {
        val catalog = OpenGymCatalogParser.parseCatalog(assetFile("opengym_exercises.json").readText())
        val byId = catalog.exercises.associateBy { it.id }
        val mappings = ExerciseMapParser.parse(assetFile("exercise_map.json").readText())

        assertTrue("exercise_map.json en az 40 eşleşme içermeli, bulunan: ${mappings.size}", mappings.size >= 40)

        for ((liftosaurName, openGymId) in mappings) {
            assertTrue("Liftosaur adı boş olamaz", liftosaurName.isNotBlank())
            val target = byId[openGymId]
            assertNotNull(
                "'$liftosaurName' → '$openGymId' eşleşmesi opengym_exercises.json içinde bulunamadı",
                target,
            )
            assertTrue("Eşleşen egzersiz adı boş: $openGymId", !target!!.nameEn.isBlank())
        }

        val requiredNames = listOf(
            "Squat", "Pause Squat", "Tempo Squat", "Front Squat", "Deadlift", "Sumo Deadlift",
            "Romanian Deadlift", "Rack Pull", "Good Morning", "Hip Thrust", "Bench Press",
            "Pause Bench Press", "Close Grip Bench Press", "Incline Bench Press", "Overhead Press",
            "Barbell Row", "Bent Over Row", "Lat Pulldown", "Pull Up", "Chin Up",
            "Triceps Pushdown", "Skullcrusher", "Bicep Curl", "Hammer Curl", "Lateral Raise",
            "Face Pull", "Leg Press", "Leg Extension", "Leg Curl", "Calf Raise", "Shrug",
            "Hanging Knee Raise", "Plank", "Cable Crunch",
        )
        for (name in requiredNames) {
            assertTrue("Zorunlu Liftosaur adı haritada yok: $name", mappings.containsKey(name))
        }
    }

    @Test
    fun openGymLicenseAndNotice_areDocumented() {
        val script = File("scripts/build_opengym_catalog.py").takeIf { it.exists() }
            ?: File("../scripts/build_opengym_catalog.py")
        assertTrue("scripts/build_opengym_catalog.py bulunmalı", script.exists())
        val scriptText = script.readText()
        assertTrue("Script başlığında openGym kaynağı olmalı", scriptText.contains("DuarteSantos8/openGym"))
        assertTrue("Script başlığında GNU AGPLv3 lisansı olmalı", scriptText.contains("AGPLv3"))

        val notice = File("NOTICE").takeIf { it.exists() } ?: File("../NOTICE")
        assertTrue("Kök dizinde NOTICE dosyası olmalı", notice.exists())
        val noticeText = notice.readText()
        assertTrue("NOTICE openGym atfı içermeli", noticeText.contains("openGym"))
        assertTrue("NOTICE AGPLv3 lisansı içermeli", noticeText.contains("AGPLv3"))
        assertTrue("NOTICE parseLiftosaurJSON atfı içermeli", noticeText.contains("parseLiftosaurJSON"))
        assertTrue("NOTICE LiftosaurJsonParser.kt atfı içermeli", noticeText.contains("LiftosaurJsonParser.kt"))
        assertFalse("NOTICE boş olmamalı", noticeText.isBlank())
    }

    companion object {
        private val TURKISH_CHARS = Regex("[çğıöşüÇĞİÖŞÜ]")
    }
}
