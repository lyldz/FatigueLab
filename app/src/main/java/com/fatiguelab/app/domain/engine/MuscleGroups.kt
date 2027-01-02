package com.fatiguelab.app.domain.engine

import java.util.Locale

/** Kas grubu çözümlemesi sonucu (ana grup + ikincil gruplar). */
data class MuscleAssignment(
    val primary: String,
    val secondary: List<String> = emptyList(),
)

/** İtiş / çekiş / bacak dengesi kategorileri. */
enum class PplCategory {
    PUSH,
    PULL,
    LEGS,
    CORE,
    OTHER,
}

/**
 * openGym kas adlarını ve serbest egzersiz adlarını yedi ana kas grubuna
 * indirger, ayrıca itiş/çekiş/bacak (PPL) kategorisini belirler.
 *
 * Ad tabanlı kurallar Barbellistics `app.js` içindeki `guessGroup`,
 * `armsPPLCategory`, `shouldersPPLCategory` ve `pplCatForGroup` mantığının
 * Kotlin uyarlamasıdır (MIT — bkz. `NOTICE`).
 */
object MuscleGroups {
    const val CHEST = "Chest"
    const val BACK = "Back"
    const val SHOULDERS = "Shoulders"
    const val ARMS = "Arms"
    const val LEGS = "Legs"
    const val CORE = "Core"
    const val OTHER = "Other"

    val ALL: List<String> = listOf(CHEST, BACK, SHOULDERS, ARMS, LEGS, CORE, OTHER)

    /** İkincil kasların hacim/set katkısı (Barbellistics `SECONDARY_WEIGHT`). */
    const val SECONDARY_FACTOR: Double = 0.5

    private val LEGS_REGEX = Regex(
        """squat|lunge|leg |calf|hip thrust|glute|step.?up|pistol|split squat|leg press|hack squat|bulgarian|nordic|hip abduct|hip adduct|sled|box jump|wall sit|thigh|hamstring|quad|goblet|zercher|sissy|leg extension|leg curl|knee extension|donkey kick|fire hydrant|clam|frog pump|wall ball|burpee|deadlift|rdl|\bgood morning\b|kettlebell swing|clean|snatch|thruster|power clean|hang clean|\bjerk\b|split jerk""",
        RegexOption.IGNORE_CASE,
    )
    private val SHOULDERS_REGEX = Regex(
        """overhead|delt|shoulder|military|ohp|lateral raise|lat raise|face pull|upright row|front raise|rear fly|arnold|landmine press|pike push|handstand|y raise|scarecrow|band pull.?apart|cuban""",
        RegexOption.IGNORE_CASE,
    )
    private val BACK_REGEX = Regex(
        """row(?!ing)|pull.?up|chin.?up|pulldown|lat |back ext|pullover|shrug|muscle.?up|inverted|hyperextension|reverse hyper|superman|rack pull|seal row|meadow|cobra|i\.?y\.?t""",
        RegexOption.IGNORE_CASE,
    )
    private val CHEST_REGEX = Regex(
        """bench press|chest|fly|pec|push.?up|svend|floor press|chest dip|crossover|incline press|decline press""",
        RegexOption.IGNORE_CASE,
    )
    private val GENERIC_PRESS_REGEX = Regex("""press""", RegexOption.IGNORE_CASE)
    private val DIP_REGEX = Regex("""\bdips?\b""", RegexOption.IGNORE_CASE)
    private val ARMS_REGEX = Regex(
        """tricep|bicep|skull|pushdown|kickback|hammer curl|cable curl|preacher|concentration|ez.?bar curl|barbell curl|dumbbell curl|wrist curl|reverse curl|tricep dip|close.?grip|french press|bayesian|\bcurl\b""",
        RegexOption.IGNORE_CASE,
    )
    private val CORE_REGEX = Regex(
        """\babs?\b|core|plank|crunch|twist|sit.?up|leg raise|v.?up|wood.?chop|pallof|dead.?bug|hollow|bird.?dog|dragon.?flag|ab.?wheel|toes.?to.?bar|windshield|l.?sit|hanging knee|farmer.?walk|farmer.?carry|turkish|mountain.?climber|bear.?crawl|battle.?rope""",
        RegexOption.IGNORE_CASE,
    )
    private val ARMS_PUSH_REGEX = Regex(
        """tricep|pushdown|skull|close.grip|kickback|french.press|jm.press|overhead.ext|dip""",
        RegexOption.IGNORE_CASE,
    )
    private val ARMS_PULL_REGEX = Regex(
        """bicep|curl|preacher|concentration|hammer""",
        RegexOption.IGNORE_CASE,
    )
    private val SHOULDERS_PULL_REGEX = Regex(
        """face.?pull|reverse fly|rear.?delt|rear.?fly|band pull.?apart|pull.?apart|cuban|scarecrow|y raise|upright row""",
        RegexOption.IGNORE_CASE,
    )

    private val CHEST_KEYS = setOf("chest", "pectorals", "upper chest", "pecs")
    private val BACK_KEYS = setOf(
        "lats", "latissimus dorsi", "upper back", "lower back", "traps", "trapezius",
        "spine", "erector spinae", "rhomboids", "middle back", "teres major",
    )
    private val SHOULDER_KEYS = setOf(
        "shoulders", "shoulder", "delts", "delt", "front delts", "side delts", "rear delts",
        "rotator cuff", "levator scapulae", "neck", "sternocleidomastoid",
    )
    private val ARM_KEYS = setOf(
        "biceps", "triceps", "forearms", "brachialis", "wrists", "wrist flexors",
        "wrist extensors", "grip muscles",
    )
    private val LEG_KEYS = setOf(
        "quads", "quadriceps", "hamstrings", "glutes", "calves", "soleus",
        "adductors", "abductors", "hip flexors", "inner thighs", "groin", "shins",
        "tibialis anterior", "ankle stabilizers",
    )
    private val CORE_KEYS = setOf(
        "abdominals", "abs", "core", "obliques", "serratus anterior", "lower abs",
    )

    /** Serbest egzersiz adından ana kas grubunu tahmin eder (ikincil grup yok). */
    fun classifyName(exerciseName: String): MuscleAssignment =
        MuscleAssignment(primary = guessGroup(exerciseName), secondary = emptyList())

    /** openGym katalog kas listelerinden ana + ikincil grupları çıkarır. */
    fun fromCatalogMuscles(
        primaryMuscles: List<String>,
        secondaryMuscles: List<String> = emptyList(),
        fallbackExerciseName: String = "",
    ): MuscleAssignment {
        val primaryGroups = primaryMuscles
            .map { fromCatalogMuscle(it) }
            .filter { it != OTHER }
            .distinct()
        val guessed = guessGroup(fallbackExerciseName)
        val primary = primaryGroups.firstOrNull() ?: guessed

        val secondary = LinkedHashSet<String>()
        primaryGroups.drop(1).forEach { if (it != primary) secondary.add(it) }
        secondaryMuscles.forEach { raw ->
            val group = fromCatalogMuscle(raw)
            if (group != OTHER && group != primary) secondary.add(group)
        }
        return MuscleAssignment(primary = primary, secondary = secondary.toList())
    }

    fun fromCatalogMuscle(rawMuscle: String): String {
        val key = rawMuscle.trim().lowercase(Locale.ROOT)
        return when {
            key in CHEST_KEYS -> CHEST
            key in BACK_KEYS -> BACK
            key in SHOULDER_KEYS -> SHOULDERS
            key in ARM_KEYS -> ARMS
            key in LEG_KEYS -> LEGS
            key in CORE_KEYS -> CORE
            else -> OTHER
        }
    }

    fun guessGroup(exerciseName: String): String {
        val name = exerciseName.lowercase(Locale.ROOT)
        if (name.isBlank()) return OTHER
        return when {
            LEGS_REGEX.containsMatchIn(name) -> LEGS
            SHOULDERS_REGEX.containsMatchIn(name) -> SHOULDERS
            BACK_REGEX.containsMatchIn(name) -> BACK
            CHEST_REGEX.containsMatchIn(name) -> CHEST
            GENERIC_PRESS_REGEX.containsMatchIn(name) -> SHOULDERS
            DIP_REGEX.containsMatchIn(name) -> ARMS
            ARMS_REGEX.containsMatchIn(name) -> ARMS
            CORE_REGEX.containsMatchIn(name) -> CORE
            else -> OTHER
        }
    }

    fun pplCategoryFor(muscleGroup: String, exerciseName: String): PplCategory = when (muscleGroup) {
        ARMS -> armsPplCategory(exerciseName)
        SHOULDERS -> shouldersPplCategory(exerciseName)
        CHEST -> PplCategory.PUSH
        BACK -> PplCategory.PULL
        LEGS -> PplCategory.LEGS
        CORE -> PplCategory.CORE
        else -> PplCategory.OTHER
    }

    fun armsPplCategory(exerciseName: String): PplCategory = when {
        ARMS_PUSH_REGEX.containsMatchIn(exerciseName) -> PplCategory.PUSH
        ARMS_PULL_REGEX.containsMatchIn(exerciseName) -> PplCategory.PULL
        else -> PplCategory.PULL
    }

    fun shouldersPplCategory(exerciseName: String): PplCategory =
        if (SHOULDERS_PULL_REGEX.containsMatchIn(exerciseName)) PplCategory.PULL else PplCategory.PUSH
}
