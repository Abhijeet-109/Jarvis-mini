package com.jarvis.assistant.calls

import java.util.Locale
import kotlin.math.min

data class LocalContact(
    val id: String,
    val displayName: String,
    val phoneNumber: String,
    val isFavorite: Boolean = false,
)

sealed interface ContactMatchResult {
    data class Single(val contact: LocalContact) : ContactMatchResult
    data class Ambiguous(val candidates: List<LocalContact>) : ContactMatchResult
    data object NotFound : ContactMatchResult
}

/**
 * Pure-Kotlin fuzzy contact matcher that runs EXCLUSIVELY on-device.
 * Contact names and numbers must NEVER leave the device or reach n8n/LLM/Cartesia/logs.
 */
object LocalContactMatcher {

    fun match(
        query: String,
        contacts: List<LocalContact>,
        aliases: Map<String, String> = emptyMap(),
    ): ContactMatchResult {
        val raw = query.trim().lowercase(Locale.ROOT)
        if (raw.isEmpty() || contacts.isEmpty()) return ContactMatchResult.NotFound

        val resolved = aliases[raw]?.trim()?.lowercase(Locale.ROOT) ?: raw

        val exact = contacts.filter {
            it.displayName.trim().lowercase(Locale.ROOT) == resolved ||
                firstName(it.displayName) == resolved
        }
        if (exact.size == 1) return ContactMatchResult.Single(exact.first())
        if (exact.size > 1) return ContactMatchResult.Ambiguous(exact.take(5))

        val prefix = contacts.filter {
            it.displayName.trim().lowercase(Locale.ROOT).startsWith(resolved)
        }
        if (prefix.size == 1) return ContactMatchResult.Single(prefix.first())
        if (prefix.size > 1) return ContactMatchResult.Ambiguous(prefix.take(5))

        val fuzzy = contacts.mapNotNull { contact ->
            val dFull = levenshtein(resolved, contact.displayName.trim().lowercase(Locale.ROOT))
            val dFirst = levenshtein(resolved, firstName(contact.displayName))
            val best = min(dFull, dFirst)
            if (best <= 2) contact to best else null
        }.sortedBy { it.second }.map { it.first }

        return when {
            fuzzy.size == 1 -> ContactMatchResult.Single(fuzzy.first())
            fuzzy.size > 1 -> ContactMatchResult.Ambiguous(fuzzy.take(5))
            else -> ContactMatchResult.NotFound
        }
    }

    private fun firstName(name: String): String =
        name.trim().lowercase(Locale.ROOT).substringBefore(' ')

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

enum class LockScreenCallPolicy(val label: String) {
    OFF("Off"),
    FAVORITES("Favourites only"),
    ALL_CONTACTS("All contacts"),
}

/**
 * Pure policy check determining whether a confirmed voice call is permitted while locked.
 * Voice confirmation ("Shall I call <Name>?") ALWAYS applies regardless of policy.
 */
object CallLockPolicyGate {
    fun isAllowed(
        policy: LockScreenCallPolicy,
        isDeviceLocked: Boolean,
        isFavorite: Boolean,
    ): Boolean {
        if (!isDeviceLocked) return true
        return when (policy) {
            LockScreenCallPolicy.OFF -> false
            LockScreenCallPolicy.FAVORITES -> isFavorite
            LockScreenCallPolicy.ALL_CONTACTS -> true
        }
    }
}
