package com.fatiguelab.app.domain.aliases

import com.fatiguelab.app.domain.engine.TrainingSessionInput
import com.fatiguelab.app.domain.engine.TrainingSetInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExerciseAliasesTest {

    @Test
    fun nfcAndSpellingNormalization_equatesComposedAndDecomposedText() {
        val composed = "Café"
        val decomposed = "Cafe\u0301"
        assertFalse(composed == decomposed)
        assertEquals(ExerciseAliases.nfc(composed), ExerciseAliases.nfc(decomposed))
        assertEquals(ExerciseAliases.spellingKey(composed), ExerciseAliases.spellingKey(decomposed))
        assertEquals("café", ExerciseAliases.spellingKey(decomposed))
    }

    @Test
    fun spellingKey_ignoresCasePunctuationAndWhitespace() {
        assertEquals("pullup", ExerciseAliases.spellingKey("Pull-Up"))
        assertEquals("pullup", ExerciseAliases.spellingKey("  pull up "))
        assertEquals("benchpress", ExerciseAliases.spellingKey("BENCH_PRESS"))
        assertEquals("", ExerciseAliases.spellingKey("  - _  "))
    }

    @Test
    fun suggestAliases_suggestsVariantsSharingSpellingKey() {
        val suggestions = ExerciseAliases.suggestAliases(
            choices = listOf("Squat", "Pull Up", "Bench Press", "Pull-Up"),
        )
        assertEquals(1, suggestions.size)
        assertEquals("Pull-Up", suggestions.single().aliasName)
        assertEquals("Pull Up", suggestions.single().canonicalName)

        // Özgün adlar korunur; NFC eşdeğeri olan kopya tekrar önerilmez.
        val nfcSuggestions = ExerciseAliases.suggestAliases(
            choices = listOf("Café", "Cafe\u0301"),
        )
        assertTrue(nfcSuggestions.isEmpty())
    }

    @Test
    fun suggestAliases_respectsMaxLimitAndLinkedState() {
        val names = mutableListOf<String>()
        for (index in 0 until 12) {
            names.add("Exercise ${index}A")
            names.add("exercise-${index}a")
        }
        assertEquals(
            ExerciseAliases.MAX_SUGGESTIONS,
            ExerciseAliases.suggestAliases(names).size,
        )
        assertEquals(3, ExerciseAliases.suggestAliases(names, max = 3).size)
        assertTrue(ExerciseAliases.suggestAliases(names, max = 0).isEmpty())

        val existing = listOf(ExerciseAlias(aliasName = "Pull-Up", canonicalName = "Pull Up"))
        assertTrue(
            "Zaten bağlı takma ad yeniden önerilmemeli",
            ExerciseAliases.suggestAliases(listOf("Pull Up", "Pull-Up"), existing).isEmpty(),
        )
    }

    @Test
    fun suggestAliases_skipsAliasThatIsAlreadyACanonicalTarget() {
        val existing = listOf(ExerciseAlias(aliasName = "Other", canonicalName = "Pull-Up"))
        val suggestions = ExerciseAliases.suggestAliases(
            choices = listOf("Pull Up", "Pull-Up"),
            existing = existing,
        )
        assertTrue(suggestions.isEmpty())
    }

    @Test
    fun validateLink_rejectsInvalidLinksWithTypedErrors() {
        val existing = listOf(ExerciseAlias(aliasName = "Pull-Up", canonicalName = "Pull Up"))
        assertEquals(
            AliasLinkError.EMPTY_NAME,
            ExerciseAliases.validateLink("  ", "Pull Up", existing),
        )
        assertEquals(
            AliasLinkError.EMPTY_NAME,
            ExerciseAliases.validateLink("Pull-Up", "", existing),
        )
        assertEquals(
            AliasLinkError.SAME_NAME,
            ExerciseAliases.validateLink("Café", "Cafe\u0301", emptyList()),
        )
        assertEquals(
            AliasLinkError.ALIAS_ALREADY_LINKED,
            ExerciseAliases.validateLink("Pull-Up", "Other", existing),
        )
        assertEquals(
            AliasLinkError.ALIAS_IS_CANONICAL,
            ExerciseAliases.validateLink("Pull Up", "Other", existing),
        )
        assertEquals(
            AliasLinkError.CANONICAL_ALREADY_LINKED,
            ExerciseAliases.validateLink("Other", "Pull-Up", existing),
        )
        assertNull(ExerciseAliases.validateLink("Bench-Press", "Bench Press", existing))
        assertTrue(ExerciseAliases.canMerge("Bench-Press", "Bench Press", existing))
        assertFalse(ExerciseAliases.canMerge("Pull-Up", "Other", existing))
    }

    @Test
    fun linkAlias_appendsOriginalNamesAndMultipleAliasesCanShareCanonical() {
        val first = ExerciseAliases.linkAlias(emptyList(), " Pull-Up ", "Pull Up")
        assertTrue(first is AliasLinkResult.Success)
        val links = (first as AliasLinkResult.Success).aliases
        assertEquals(listOf(ExerciseAlias("Pull-Up", "Pull Up")), links)

        val second = ExerciseAliases.linkAlias(links, "Pullup", "Pull Up")
        assertTrue(second is AliasLinkResult.Success)
        assertEquals(2, (second as AliasLinkResult.Success).aliases.size)

        val duplicate = ExerciseAliases.linkAlias((second).aliases, "Pull-Up", "Pull Up")
        assertTrue(duplicate is AliasLinkResult.Failure)
        assertEquals(AliasLinkError.ALIAS_ALREADY_LINKED, (duplicate as AliasLinkResult.Failure).error)
    }

    @Test
    fun undoAlias_removesMatchingLinkUsingNfcIdentity() {
        val links = listOf(
            ExerciseAlias("Café", "Bench Press"),
            ExerciseAlias("Squat", "Back Squat"),
        )
        val undone = ExerciseAliases.undoAlias(links, "Cafe\u0301")
        assertEquals(listOf(ExerciseAlias("Squat", "Back Squat")), undone)
        assertEquals(2, ExerciseAliases.undoAlias(links, "yok").size)
    }

    @Test
    fun resolveForAnalysis_neverChangesOriginalNamesOrSessionInputs() {
        val aliases = listOf(
            ExerciseAlias(aliasName = "Café", canonicalName = "Bench Press"),
            ExerciseAlias(aliasName = "Pull-Up", canonicalName = "Pull Up"),
        )
        assertEquals("Bench Press", ExerciseAliases.resolveForAnalysis("Cafe\u0301", aliases))
        assertEquals("Squat", ExerciseAliases.resolveForAnalysis("Squat", aliases))
        assertEquals(
            ExerciseAliases.analysisKey("Pull Up", aliases),
            ExerciseAliases.analysisKey("Pull-Up", aliases),
        )

        val original = TrainingSessionInput(
            sessionId = 1L,
            dateEpochMillis = 100L,
            sets = listOf(
                TrainingSetInput(exerciseName = "Pull-Up", weightKg = 20.0, reps = 5),
                TrainingSetInput(exerciseName = "Squat", weightKg = 100.0, reps = 5),
            ),
        )
        val transformed = ExerciseAliases.applyToSessions(listOf(original), aliases)
        assertEquals("Pull-Up", original.sets[0].exerciseName)
        assertEquals("Squat", original.sets[1].exerciseName)
        assertEquals("Pull Up", transformed.single().sets[0].exerciseName)
        assertEquals("Squat", transformed.single().sets[1].exerciseName)
        assertNotNull(ExerciseAliases.findAlias(aliases, "Cafe\u0301"))
        assertNull(ExerciseAliases.findAlias(aliases, "Unknown"))
    }
}
