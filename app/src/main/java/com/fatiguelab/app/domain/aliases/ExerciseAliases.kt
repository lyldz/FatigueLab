package com.fatiguelab.app.domain.aliases

import com.fatiguelab.app.domain.engine.TrainingSessionInput
import kotlinx.serialization.Serializable
import java.text.Normalizer
import java.util.Locale

/**
 * Analiz için iki egzersiz adını birbirine bağlayan takma ad kaydı.
 *
 * [aliasName] kullanıcının antrenman kaydında geçen **özgün** addır (ör.
 * `"Pull-Up"`), [canonicalName] ise analizde birlikte sayılacak hedef addır
 * (ör. `"Pull Up"`). Hiçbir antrenman kaydı/set adı değiştirilmez; eşleme
 * yalnızca analiz kopyalarında ve önceki oturum karşılaştırmasında uygulanır.
 */
@Serializable
data class ExerciseAlias(
    val aliasName: String,
    val canonicalName: String,
)

/** NFC normalize edilmiş benzerlik önerisi. */
data class AliasSuggestion(
    val aliasName: String,
    val canonicalName: String,
)

enum class AliasLinkError(val messageTr: String) {
    EMPTY_NAME("Egzersiz adı boş olamaz."),
    SAME_NAME("Bir egzersiz kendisiyle eşleştirilemez."),
    ALIAS_ALREADY_LINKED("Bu ad zaten başka bir ada bağlı."),
    ALIAS_IS_CANONICAL("Bu ad başka bir adın hedefi; önce o bağlantıyı geri alın."),
    CANONICAL_ALREADY_LINKED("Hedef ad başka bir ada bağlı; farklı bir hedef seçin."),
}

sealed interface AliasLinkResult {
    data class Success(val aliases: List<ExerciseAlias>) : AliasLinkResult
    data class Failure(val error: AliasLinkError) : AliasLinkResult
}

/**
 * Barbellistics `js/local-exercise-aliases.js` (MIT, v0.2.18) mantığının
 * FatigueLab'a saf Kotlin uyarlaması.
 *
 * Referans davranış:
 * - Benzerlik anahtarı: NFC normalizasyonu → küçük harf → yalnızca Unicode
 *   harf/rakamlar ([spellingKey]). Böylece `"Pull Up"` ve `"Pull-Up"` aynı
 *   kovaya düşer ve öneri olarak sunulur.
 * - Bağlama (`linkAlias`): ad zaten kaynak/hedef olarak bağlıysa veya
 *   kendisiyle eşleşiyorsa reddedilir; hedef birden çok takma adı toplayabilir.
 * - Geri alma (`undoAlias`): ilgili kaynak bağlantısını listeden çıkarır.
 * - Çözümleme (`resolveForAnalysis`): özgün antrenman adı **değişmez**;
 *   analiz çağrılarında hedef ad döndürülür.
 */
object ExerciseAliases {
    private val NON_ALPHANUMERIC = Regex("[^\\p{L}\\p{N}]+")
    private val WHITESPACE = Regex("\\s+")

    const val MAX_SUGGESTIONS: Int = 8

    /** Unicode NFC normalizasyonu (birleşik/ayrık aksanları eşitler). */
    fun nfc(raw: String): String = Normalizer.normalize(raw, Normalizer.Form.NFC)

    /** Kimlik karşılaştırması için NFC + kırpma; özgün metin saklanırken kullanılmaz. */
    fun identity(raw: String): String = nfc(raw).trim()

    /**
     * Referanstaki `spelling`: NFC → küçük harf → Unicode harf/rakam dışını at.
     * Örn. `"Pull-Up"` ve `"pull up"` → `"pullup"`.
     */
    fun spellingKey(raw: String): String =
        nfc(raw)
            .lowercase(Locale.ROOT)
            .replace(NON_ALPHANUMERIC, "")

    /** Analiz karşılaştırması için normalize ad (NFC, kırpık, küçük harf, tek boşluk). */
    fun normalizedKey(raw: String): String =
        nfc(raw)
            .trim()
            .lowercase(Locale.ROOT)
            .replace(WHITESPACE, " ")

    /**
     * [aliasName] → [canonicalName] bağlantısının geçerli olup olmadığını
     * kontrol eder (referanstaki `canMerge` kuralları + NFC eşitliği).
     */
    fun validateLink(
        aliasName: String,
        canonicalName: String,
        existing: List<ExerciseAlias>,
    ): AliasLinkError? {
        val alias = identity(aliasName)
        val canonical = identity(canonicalName)
        if (alias.isEmpty() || canonical.isEmpty()) return AliasLinkError.EMPTY_NAME
        if (alias == canonical) return AliasLinkError.SAME_NAME

        val aliasAlreadySource = existing.any { identity(it.aliasName) == alias }
        if (aliasAlreadySource) return AliasLinkError.ALIAS_ALREADY_LINKED

        val aliasIsTarget = existing.any { identity(it.canonicalName) == alias }
        if (aliasIsTarget) return AliasLinkError.ALIAS_IS_CANONICAL

        val canonicalAlreadySource = existing.any { identity(it.aliasName) == canonical }
        if (canonicalAlreadySource) return AliasLinkError.CANONICAL_ALREADY_LINKED

        return null
    }

    fun canMerge(
        aliasName: String,
        canonicalName: String,
        existing: List<ExerciseAlias>,
    ): Boolean = validateLink(aliasName, canonicalName, existing) == null

    /** Yeni takma ad bağlar; özgün ad metinleri kırpılarak korunur. */
    fun linkAlias(
        existing: List<ExerciseAlias>,
        aliasName: String,
        canonicalName: String,
    ): AliasLinkResult {
        val error = validateLink(aliasName, canonicalName, existing)
        if (error != null) return AliasLinkResult.Failure(error)
        val newLink = ExerciseAlias(
            aliasName = aliasName.trim(),
            canonicalName = canonicalName.trim(),
        )
        return AliasLinkResult.Success(existing + newLink)
    }

    /** Bir kaynak adın bağlantısını geri alır (undo). */
    fun undoAlias(
        existing: List<ExerciseAlias>,
        aliasName: String,
    ): List<ExerciseAlias> {
        val target = identity(aliasName)
        return existing.filterNot { identity(it.aliasName) == target }
    }

    /** Verilen özgün ad için tanımlı takma ad kaydını bulur. */
    fun findAlias(
        aliases: List<ExerciseAlias>,
        originalName: String,
    ): ExerciseAlias? {
        val target = identity(originalName)
        return aliases.firstOrNull { identity(it.aliasName) == target }
    }

    /**
     * Analiz için hedef adı döndürür. Kayıt yoksa [originalName] aynen döner.
     * Bu fonksiyon antrenman kaydını asla değiştirmez; yalnızca okuma anında
     * analiz anahtarı üretir.
     */
    fun resolveForAnalysis(
        originalName: String,
        aliases: List<ExerciseAlias>,
    ): String = findAlias(aliases, originalName)?.canonicalName ?: originalName

    /** Alias farkındalıklı analiz anahtarı (ör. önceki oturum eşleştirmesi). */
    fun analysisKey(
        originalName: String,
        aliases: List<ExerciseAlias>,
    ): String = normalizedKey(resolveForAnalysis(originalName, aliases))

    /**
     * Motor girdilerinin **analiz kopyasını** üretir: set adları takma ad
     * hedefine çevrilir, özgün [sessions] listesi değişmez.
     */
    fun applyToSessions(
        sessions: List<TrainingSessionInput>,
        aliases: List<ExerciseAlias>,
    ): List<TrainingSessionInput> {
        if (aliases.isEmpty()) return sessions
        return sessions.map { session ->
            session.copy(
                sets = session.sets.map { set ->
                    val resolved = resolveForAnalysis(set.exerciseName, aliases)
                    if (resolved == set.exerciseName) set else set.copy(exerciseName = resolved)
                },
            )
        }
    }

    /**
     * Referanstaki `suggestions` mantığı: aynı yazım anahtarına düşen farklı
     * adları (ör. `"Pull Up"` / `"Pull-Up"`) önerir. Öneriler deterministik
     * sıradadır ve en fazla [max] tanedir.
     *
     * Çakışan adlar (zaten kaynak olarak bağlı, hedef ad başka bir kaynağa
     * bağlı veya hedef olan adlar) referanstaki `canMerge` gibi elenir.
     */
    fun suggestAliases(
        choices: List<String>,
        existing: List<ExerciseAlias> = emptyList(),
        max: Int = MAX_SUGGESTIONS,
    ): List<AliasSuggestion> {
        if (max <= 0) return emptyList()
        val sorted = choices
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinctBy { identity(it) }
            .sortedBy { it.lowercase(Locale.ROOT) }

        val buckets = LinkedHashMap<String, MutableList<String>>()
        for (name in sorted) {
            val key = spellingKey(name)
            if (key.isEmpty()) continue
            buckets.getOrPut(key) { ArrayList() }.add(name)
        }

        val linkedSourceKeys = existing.map { identity(it.aliasName) }.toSet()
        val suggestions = ArrayList<AliasSuggestion>(max)
        for (names in buckets.values) {
            if (names.size < 2) continue
            val canonical = names.firstOrNull { identity(it) !in linkedSourceKeys } ?: continue
            for (alias in names) {
                if (identity(alias) == identity(canonical)) continue
                if (!canMerge(alias, canonical, existing)) continue
                suggestions.add(AliasSuggestion(aliasName = alias, canonicalName = canonical))
                if (suggestions.size >= max) return suggestions
            }
        }
        return suggestions
    }
}
