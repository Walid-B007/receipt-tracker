package com.receipttracker.app.data.model

import java.util.Locale

/**
 * One shop prints several names ("ALDI", "ALDI STORES"), which would split its totals. Names are
 * compared without company words, and a name that only adds words to another one, such as a suburb,
 * counts as the same shop.
 */
class StoreNames(names: Collection<String>) {
    private data class Shop(val key: String, val display: String)

    private val shops: Map<String, Shop>

    init {
        val variants = names.groupBy(::baseKey)
        // Shortest first, so "COLES" is known before "COLES MANDURAH" is looked at.
        val roots = mutableListOf<String>()
        val rootOf = variants.keys.sortedBy { it.length }.associateWith { key ->
            roots.firstOrNull { extends(key, it) } ?: key.also { roots += it }
        }
        shops = rootOf.entries.groupBy({ it.value }, { it.key }).map { (root, keys) ->
            Shop(root, displayName(root, keys.flatMap { variants.getValue(it) }))
        }.associateBy { it.key }
    }

    fun keyOf(name: String): String {
        val key = baseKey(name)
        return if (key in shops) key else shops.keys.firstOrNull { extends(key, it) } ?: key
    }

    fun displayOf(name: String): String = keyOf(name).let { shops[it]?.display ?: displayName(it, listOf(name)) }

    private companion object {
        val companyWords = setOf(
            "STORE", "STORES", "SUPERMARKET", "SUPERMARKETS", "PTY", "LTD", "LIMITED", "INC", "LLC", "GMBH"
        )
        val companyPhrases = listOf(listOf("FRESH", "FOOD", "MARKET"), listOf("FRESH", "FOOD", "MARKETS"))

        /** Too common to identify a shop on their own. */
        val vagueWords = setOf("THE", "FRESH", "SUPER", "MARKET", "FOOD", "FOODS", "NEW", "MY", "CITY", "LOCAL", "UNTITLED")

        fun words(name: String): List<String> = name.uppercase(Locale.ROOT)
            .replace("'", "").replace("\u2019", "")
            .split(Regex("[^\\p{L}\\p{N}&]+")).filter { it.isNotEmpty() }

        fun baseKey(name: String): String {
            var words = words(name)
            if (words.firstOrNull() == "UNTITLED") return words.joinToString(" ")
            while (words.size > 1) {
                val phrase = companyPhrases.firstOrNull { words.size > it.size && words.takeLast(it.size) == it }
                words = when {
                    phrase != null -> words.dropLast(phrase.size)
                    words.last() in companyWords -> words.dropLast(1)
                    words.last().length >= 3 && words.last().all { it.isDigit() } -> words.dropLast(1)
                    else -> break
                }
            }
            return words.joinToString(" ")
        }

        fun extends(key: String, root: String): Boolean =
            root.length >= 3 && root !in vagueWords && key.startsWith("$root ")

        /** The most common spelling. Long names in capitals are toned down; "ALDI" and "IGA" stay. */
        fun displayName(key: String, names: List<String>): String {
            val wordCount = key.split(' ').size
            val spelling = names
                .map { name -> name.trim().split(Regex("\\s+")).take(wordCount).joinToString(" ") }
                .groupingBy { it }.eachCount().entries
                .maxWithOrNull(compareBy<Map.Entry<String, Int>> { it.value }.thenBy { it.key.any(Char::isLowerCase) })
                ?.key.orEmpty()
            if (spelling.length <= 4 || spelling.any { it.isLowerCase() }) return spelling
            return spelling.split(' ').joinToString(" ") { word ->
                word.lowercase(Locale.ROOT).replaceFirstChar { it.titlecase(Locale.ROOT) }
            }
        }
    }
}
