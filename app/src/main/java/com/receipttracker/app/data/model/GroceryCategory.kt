package com.receipttracker.app.data.model

import java.util.Locale

enum class GroceryCategory(val displayName: String) {
    PRODUCE("Produce"),
    MEAT_SEAFOOD("Meat & Seafood"),
    DAIRY_EGGS("Dairy & Eggs"),
    BAKERY("Bakery"),
    PANTRY_STAPLES("Pantry Staples"),
    FROZEN("Frozen"),
    BEVERAGES("Beverages"),
    SNACKS_SWEETS("Snacks & Sweets"),
    HOUSEHOLD("Household"),
    PERSONAL_CARE("Personal Care"),
    ALCOHOL("Alcohol"),
    HOME_LEISURE("Home & Leisure"),
    OTHER("Other");

    companion object {
        /** What the receipt readers choose from. Home & Leisure is assigned afterwards by [ProductKind]. */
        val readerChoices: List<GroceryCategory> get() = entries - HOME_LEISURE

        private val nonWord = Regex("[^A-Z0-9]+")

        fun fromWireName(name: String?): GroceryCategory {
            if (name.isNullOrBlank()) return OTHER
            val normalized = normalize(name)
            entries.firstOrNull { it.name == normalized || normalize(it.displayName) == normalized }?.let { return it }
            // Small models invent near misses such as "FRUIT" or "DAIRY".
            return normalized.split('_').firstNotNullOfOrNull { word -> aliases[word] ?: aliases[word.removeSuffix("S")] } ?: OTHER
        }

        private val aliases: Map<String, GroceryCategory> = mapOf(
            PRODUCE to "PRODUCE FRUIT VEGETABLE VEGGIE",
            MEAT_SEAFOOD to "MEAT SEAFOOD FISH POULTRY DELI",
            DAIRY_EGGS to "DAIRY EGG CHEESE MILK",
            BAKERY to "BAKERY BREAD",
            PANTRY_STAPLES to "PANTRY STAPLE GRAIN PASTA CANNED CONDIMENT SPICE",
            FROZEN to "FROZEN",
            BEVERAGES to "BEVERAGE DRINK COFFEE TEA",
            SNACKS_SWEETS to "SNACK SWEET CANDY DESSERT CHOCOLATE",
            HOUSEHOLD to "HOUSEHOLD CLEANING PAPER",
            PERSONAL_CARE to "PERSONAL HYGIENE BEAUTY COSMETIC",
            ALCOHOL to "ALCOHOL WINE BEER LIQUOR SPIRIT"
        ).flatMap { (category, words) -> words.split(' ').map { it to category } }.toMap()

        /** Categories whose visible name contains [query], so "Dairy & Eggs" finds DAIRY_EGGS. */
        fun matching(query: String): List<GroceryCategory> {
            val needle = query.trim()
            if (needle.isEmpty()) return emptyList()
            return entries.filter { it.displayName.contains(needle, ignoreCase = true) }
        }

        private fun normalize(text: String): String =
            text.trim().uppercase(Locale.US).replace(nonWord, "_").trim('_')
    }
}
