package com.danilkinkin.buckwheat.util

import com.danilkinkin.buckwheat.data.categories.SpendCategory
import java.text.Normalizer
import java.util.Locale
import kotlin.math.max

// Shared casing / duplicate handling for free-form tags (transaction comments) and
// custom categories. New names are Title Cased, while an existing spelling always wins
// when the case/whitespace-insensitive key matches, so "milk" reuses "Milk" instead of
// creating a second tag.
object NameNormalizer {
    const val FUZZY_THRESHOLD = 0.80

    fun normalizeWhitespace(raw: String): String =
        Normalizer.normalize(raw, Normalizer.Form.NFKC)
            .trim()
            .replace(Regex("\\s+"), " ")

    fun normalizeKey(raw: String): String =
        normalizeWhitespace(raw).lowercase(Locale.ROOT)

    // Title Case each word: first letter upper, rest lower. Preserves digits and inner
    // punctuation, and starts a new word after whitespace, hyphen, slash, or opening bracket.
    fun titleCaseName(raw: String): String {
        val text = normalizeWhitespace(raw)
        if (text.isEmpty()) return text
        val out = StringBuilder(text.length)
        var last = 0
        WORD_REGEX.findAll(text).forEach { match ->
            out.append(text, last, match.range.first)
            out.append(titleWord(match.value))
            last = match.range.last + 1
        }
        out.append(text, last, text.length)
        return out.toString()
    }

    private fun titleWord(word: String): String {
        val first = word.codePointAt(0)
        val firstCount = Character.charCount(first)
        val sb = StringBuilder(word.length)
        sb.appendCodePoint(Character.toTitleCase(first))
        var index = firstCount
        while (index < word.length) {
            val cp = word.codePointAt(index)
            sb.appendCodePoint(Character.toLowerCase(cp))
            index += Character.charCount(cp)
        }
        return sb.toString()
    }

    fun canonicalizeName(raw: String, existing: Collection<String>): String {
        val normalized = normalizeWhitespace(raw)
        if (normalized.isEmpty()) return ""
        val key = normalizeKey(normalized)
        return existing.firstOrNull { it.isNotBlank() && normalizeKey(it) == key }
            ?: titleCaseName(normalized)
    }

    fun canonicalizeTagName(raw: String, existing: Collection<String>): String =
        canonicalizeName(raw, existing)

    fun canonicalizeCategory(raw: String, existing: Collection<String>): String {
        val normalized = normalizeWhitespace(raw)
        if (normalized.isEmpty()) return ""
        SpendCategory.fromStored(normalized)?.let { return it.name }
        return canonicalizeName(normalized, existing)
    }

    // Splits a stored comment into its tag part and optional note part using the same
    // "tag - note" separator as SpendText. Only the tag part is name-normalized.
    fun tagPartOf(comment: String): String {
        val match = NOTE_SEPARATOR.find(comment) ?: return comment
        return comment.substring(0, match.range.first)
    }

    fun withTagPart(comment: String, newTag: String): String {
        val match = NOTE_SEPARATOR.find(comment) ?: return newTag
        return newTag + comment.substring(match.range.first)
    }

    fun canonicalizeComment(
        comment: String,
        existingTags: Collection<String>,
        note: String? = null,
        splitNotes: Boolean = true,
    ): String {
        if (comment.isBlank()) return ""
        if (note == null && splitNotes && NOTE_SEPARATOR.containsMatchIn(comment)) {
            val tag = tagPartOf(comment)
            val canonical = canonicalizeName(tag, existingTags)
            return withTagPart(comment, canonical)
        }
        return canonicalizeName(comment, existingTags)
    }

    fun storedTag(comment: String, note: String?, splitNotes: Boolean): String =
        if (note == null && splitNotes) tagPartOf(comment) else comment

    fun replaceStoredTag(
        comment: String,
        note: String?,
        splitNotes: Boolean,
        replacements: Map<String, String>,
    ): String {
        val tag = storedTag(comment, note, splitNotes)
        val target = replacements[tag] ?: return comment
        return if (note == null && splitNotes) withTagPart(comment, target) else target
    }

    // 0..1 similarity over whitespace-collapsed lower-case keys (normalized Levenshtein).
    fun similarity(a: String, b: String): Double {
        val left = normalizeKey(a)
        val right = normalizeKey(b)
        if (left.isEmpty() && right.isEmpty()) return 1.0
        if (left.isEmpty() || right.isEmpty()) return 0.0
        if (left == right) return 1.0
        val longest = max(left.length, right.length)
        return 1.0 - levenshtein(left, right).toDouble() / longest.toDouble()
    }

    fun isNearDuplicate(a: String, b: String, threshold: Double = FUZZY_THRESHOLD): Boolean =
        similarity(a, b) >= threshold

    private fun levenshtein(a: String, b: String): Int {
        if (a.length < b.length) return levenshtein(b, a)
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
            }
            val tmp = prev
            prev = cur
            cur = tmp
        }
        return prev[b.length]
    }

    private val NOTE_SEPARATOR = Regex("\\s+[-–—]\\s+")
    private val WORD_REGEX = Regex("[\\p{L}\\p{N}]+")
}

data class NameUsage(
    val name: String,
    val count: Int = 1,
    val isSaved: Boolean = false,
)

data class NormalizationGroup(
    val key: String,
    val variants: List<NameUsage>,
    val suggested: String,
    val exactCaseOnly: Boolean,
    val similarity: Double,
)

// Groups usages by exact-key duplicates first, then clusters keys whose normalized
// similarity is at least [threshold]. Single names with inconsistent casing can also
// be reviewed, without silently rewriting old data.
fun buildNormalizationGroups(
    usages: List<NameUsage>,
    threshold: Double = NameNormalizer.FUZZY_THRESHOLD,
    categories: Boolean = false,
): List<NormalizationGroup> {
    val merged = LinkedHashMap<String, NameUsage>()
    usages.forEach { usage ->
        if (NameNormalizer.normalizeWhitespace(usage.name).isEmpty()) return@forEach
        // Keep the exact stored spelling so each selected variant can be updated.
        val identity = usage.name
        val existing = merged[identity]
        merged[identity] = if (existing == null) {
            usage
        } else {
            existing.copy(
                count = existing.count + usage.count,
                // A saved spelling is the strongest hint for the canonical name.
                isSaved = existing.isSaved || usage.isSaved,
            )
        }
    }
    val entries = merged.values.toList()
    val keys = entries.map { NameNormalizer.normalizeKey(it.name) }.distinct()

    // Avoid transitive chains where the first and last names are not similar.
    val clusters = mutableListOf<MutableList<String>>()
    keys.forEach { key ->
        val cluster = clusters.firstOrNull { members ->
            members.all { NameNormalizer.isNearDuplicate(key, it, threshold) }
        }
        if (cluster == null) clusters.add(mutableListOf(key)) else cluster.add(key)
    }
    val keyToCluster = mutableMapOf<String, Int>()
    clusters.forEachIndexed { clusterIndex, clusterKeys ->
        clusterKeys.forEach { keyToCluster[it] = clusterIndex }
    }

    val grouped = linkedMapOf<Int, MutableList<NameUsage>>()
    entries.forEach { entry ->
        val clusterIndex = keyToCluster[NameNormalizer.normalizeKey(entry.name)] ?: return@forEach
        grouped.getOrPut(clusterIndex) { mutableListOf() }.add(entry)
    }

    return grouped.values.mapNotNull { groupVariants ->
        val distinctKeys = groupVariants.map { NameNormalizer.normalizeKey(it.name) }.distinct()
        val sorted = groupVariants.sortedWith(
            compareByDescending<NameUsage> { it.isSaved }
                .thenByDescending { it.count }
                .thenBy { it.name },
        )
        val preferred = sorted.first().name
        val preferredTitle = if (categories) {
            SpendCategory.fromStored(NameNormalizer.normalizeWhitespace(preferred))?.name
                ?: NameNormalizer.titleCaseName(preferred)
        } else NameNormalizer.titleCaseName(preferred)
        if (groupVariants.size == 1 && preferred == preferredTitle) return@mapNotNull null
        // Prefer an existing variant that already matches the canonical Title Case.
        val suggested = sorted.firstOrNull { it.name == preferredTitle }?.name ?: preferredTitle
        val exact = distinctKeys.size == 1
        var minSim = 1.0
        for (i in distinctKeys.indices) {
            for (j in i + 1 until distinctKeys.size) {
                minSim = minOf(minSim, NameNormalizer.similarity(distinctKeys[i], distinctKeys[j]))
            }
        }
        val key = distinctKeys.sorted().joinToString("|")
        NormalizationGroup(
            key = key,
            variants = sorted,
            suggested = suggested,
            exactCaseOnly = exact,
            similarity = if (exact) 1.0 else minSim,
        )
    }.sortedWith(compareByDescending<NormalizationGroup> { it.exactCaseOnly }.thenBy { it.key })
}
