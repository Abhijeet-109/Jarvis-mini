package com.jarvis.assistant.calls

import java.util.Locale
import kotlin.math.min

data class FavoriteAlias(
    val alias: String,
    val contactId: String,
    val normalizedNumber: String,
    val label: String,
)

/**
 * Enhanced v4.1.0 contact ranker obeying:
 *  - Pinned alias > exact name > starred > fuzzy.
 *  - Names of 4 letters or fewer REQUIRE an exact match ("mom" must NEVER match "Tom").
 *  - Phone numbers are normalized and deduplicated.
 */
object FavoritesMatcher {

    fun normalizeNumber(raw: String): String =
        raw.filter { it.isDigit() || it == '+' }.removePrefix("+91").takeLast(10)

    fun rankMatches(
        query: String,
        contacts: List<LocalContact>,
        aliases: List<FavoriteAlias> = emptyList(),
    ): List<LocalContact> {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return emptyList()

        // 1. Pinned alias always wins first.
        aliases.firstOrNull { it.alias.trim().lowercase(Locale.ROOT) == q }?.let { pinned ->
            contacts.firstOrNull { normalizeNumber(it.phoneNumber) == normalizeNumber(pinned.normalizedNumber) }
                ?.let { return listOf(it) }
            return listOf(LocalContact(pinned.contactId, pinned.label, pinned.normalizedNumber, isFavorite = true))
        }

        // Deduplicate by normalized number (prefer starred entry when colliding).
        val unique = contacts
            .groupBy { normalizeNumber(it.phoneNumber) }
            .values
            .map { group -> group.firstOrNull { it.isFavorite } ?: group.first() }

        val shortName = q.length <= 4

        val exact = unique.filter {
            val full = it.displayName.trim().lowercase(Locale.ROOT)
            val first = full.substringBefore(' ')
            full == q || first == q
        }.sortedByDescending { it.isFavorite }

        if (exact.isNotEmpty()) return exact
        if (shortName) {
            // Hard rule: short names (<= 4 chars, e.g. "mom") never fuzzy-match ("Tom").
            return unique.filter { it.displayName.lowercase(Locale.ROOT).startsWith("$q ") }
                .sortedByDescending { it.isFavorite }
        }

        val prefix = unique.filter {
            it.displayName.trim().lowercase(Locale.ROOT).startsWith(q)
        }.sortedByDescending { it.isFavorite }
        if (prefix.isNotEmpty()) return prefix

        return unique.mapNotNull { c ->
            val d = min(
                levenshtein(q, c.displayName.trim().lowercase(Locale.ROOT)),
                levenshtein(q, c.displayName.trim().lowercase(Locale.ROOT).substringBefore(' ')),
            )
            if (d <= 2) c to d else null
        }.sortedWith(compareBy<Pair<LocalContact, Int>> { it.second }.thenByDescending { it.first.isFavorite })
            .map { it.first }
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in a.indices) {
            curr[0] = i + 1
            for (j in b.indices) {
                val cost = if (a[i] == b[j]) 0 else 1
                curr[j + 1] = min(min(curr[j] + 1, prev[j + 1] + 1), prev[j] + cost)
            }
            curr.copyInto(prev)
        }
        return prev[b.length]
    }
}
