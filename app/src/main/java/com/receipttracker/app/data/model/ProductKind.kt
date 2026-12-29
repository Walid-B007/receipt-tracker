package com.receipttracker.app.data.model

import com.receipttracker.app.data.model.GroceryCategory.ALCOHOL
import com.receipttracker.app.data.model.GroceryCategory.BAKERY
import com.receipttracker.app.data.model.GroceryCategory.BEVERAGES
import com.receipttracker.app.data.model.GroceryCategory.DAIRY_EGGS
import com.receipttracker.app.data.model.GroceryCategory.HOME_LEISURE
import com.receipttracker.app.data.model.GroceryCategory.HOUSEHOLD
import com.receipttracker.app.data.model.GroceryCategory.MEAT_SEAFOOD
import com.receipttracker.app.data.model.GroceryCategory.PANTRY_STAPLES
import com.receipttracker.app.data.model.GroceryCategory.PERSONAL_CARE
import com.receipttracker.app.data.model.GroceryCategory.PRODUCE
import com.receipttracker.app.data.model.GroceryCategory.SNACKS_SWEETS
import java.util.Locale

/**
 * The level below a category, such as Cheese within Dairy & Eggs.
 *
 * [sure] words settle the kind whatever the scan said. [fits] words count when the scan points at the
 * same category or gives no usable answer, so "Vegie Rings" stays a snack. Names are stored in
 * product labels: rename a [displayName] freely, but not an entry.
 *
 * [varieties] are what shops can be compared on when the kind as a whole is too mixed: Grana Padano
 * with Grana Padano, not with Cheddar. Each is a name with other words for it after a slash; all words
 * of one spelling must occur, and the first variety that fits counts.
 */
enum class ProductKind(
    val displayName: String,
    val category: GroceryCategory,
    private val sure: String = "",
    private val fits: String = "",
    /** Different brands are close enough to compare by weight, volume or piece. */
    val comparesAcrossBrands: Boolean = false,
    varieties: String = ""
) {
    FRUIT(
        "Fruit", PRODUCE, comparesAcrossBrands = true,
        fits = "apples, apricots, avocados, bananas, blackberries, blueberries, cherries, dates, figs, grapefruits, " +
            "grapes, kiwi fruits, kiwis, lemons, limes, lychees, mandarins, mangoes, nectarines, oranges, papayas, " +
            "passionfruits, peaches, pears, persimmons, pineapples, plums, pomegranates, raspberries, rockmelons, " +
            "strawberries, watermelons, fruits, berries"
    ),
    VEGETABLES(
        "Vegetables", PRODUCE, comparesAcrossBrands = true,
        fits = "artichokes, asparagus, beetroots, bok choy, broccoli, broccolini, cabbages, capsicums, carrots, " +
            "cauliflowers, celery, chillies, corn, sweet corn, cucumbers, eggplants, egg fruit, fennel, garlic, ginger, " +
            "green beans, kale, leeks, lettuces, mushrooms, onions, paprika, parsnips, peas, potatoes, pumpkins, " +
            "radishes, rocket, salad, shallots, silverbeet, snow peas, spinach, spring onions, sprouts, " +
            "sweet potatoes, tomatoes, turnips, zucchinis, vegetables, veggies, vegies"
    ),
    FRESH_HERBS("Fresh herbs", PRODUCE, fits = "basil, chives, coriander, dill, mint, parsley, rosemary, sage, thyme, herbs"),
    TOFU("Tofu", PRODUCE, sure = "tofu, tempeh"),

    CHICKEN("Chicken & poultry", MEAT_SEAFOOD, fits = "chicken, turkey, duck, poultry, chicken mince, turkey mince",
        varieties = "chicken schnitzel, chicken breast, chicken thighs, chicken wings, chicken drumsticks, chicken mince, chicken tenderloins, whole chicken"
    ),
    BEEF("Beef & veal", MEAT_SEAFOOD, fits = "beef, steaks, mince, veal, brisket, scotch fillet, porterhouse",
        varieties = "beef mince, rump steak/rump, scotch fillet/scotch, porterhouse steak/porterhouse/sirloin, beef brisket/brisket, diced beef/chuck/gravy beef"
    ),
    LAMB(
        "Lamb", MEAT_SEAFOOD, fits = "lamb, lamb mince",
        varieties = "lamb cutlets/cutlet, lamb chops/chop, lamb leg/leg, lamb shoulder/shoulder, lamb mince/mince"
    ),
    PORK(
        "Pork & bacon", MEAT_SEAFOOD, fits = "pork, bacon, ham, pork mince",
        varieties = "bacon, ham, pork belly/belly, pork mince/mince, pork chops/chop, pork ribs/rib, pork shoulder/shoulder"
    ),
    SEAFOOD(
        "Fish & seafood", MEAT_SEAFOOD,
        fits = "fish, salmon, tuna, prawns, shrimps, barramundi, snapper, squid, calamari, basa, seafood, oysters, mussels, crab",
        varieties = "smoked salmon, salmon, prawns/shrimp, barramundi, basa, snapper, squid/calamari, mussels"
    ),
    DELI("Sausages & deli", MEAT_SEAFOOD, fits = "sausages, salami, prosciutto, mortadella, chorizo, kransky, pastrami, deli",
        varieties = "salami, prosciutto, chorizo, mortadella, pastrami, kransky, sausages"
    ),

    MILK("Milk", DAIRY_EGGS, fits = "milk, full cream, uht", comparesAcrossBrands = true),
    PLANT_MILK(
        "Plant milk", DAIRY_EGGS, sure = "almond milk, oat milk, soy milk, rice milk",
        varieties = "almond milk/almond, oat milk/oat, soy milk/soy, rice milk/rice"
    ),
    YOGURT("Yogurt", DAIRY_EGGS, sure = "yakult, kefir", fits = "yogurt, petit miam, yoplait, chobani",
        varieties = "yogurt pouches/pouch, greek yogurt/greek, protein yogurt/protein, natural yogurt/natural/plain"
    ),
    CHEESE(
        "Cheese", DAIRY_EGGS,
        fits = "cheese, cream cheese, cottage cheese, cheddar, mozzarella, parmesan, parmigiano, grana padano, feta, " +
            "fetta, brie, camembert, haloumi, halloumi, ricotta, stracciatella, burrata, gouda, bocconcini, mascarpone, " +
            "pecorino, provolone, gruyere, havarti, edam, gorgonzola, padano, reggiano, tasty",
        varieties = "cream cheese, cottage cheese, goat cheese/goat, blue cheese/blue/gorgonzola, Grana Padano/padano, " +
            "parmesan/parmigiano/reggiano, cheddar/tasty, mozzarella, bocconcini, feta/fetta, brie, camembert, " +
            "haloumi/halloumi, ricotta, mascarpone, stracciatella, burrata, gouda, edam, swiss cheese/swiss, pecorino, " +
            "provolone, gruyere, havarti"
    ),
    BUTTER("Butter", DAIRY_EGGS, fits = "butter, margarine, ghee", comparesAcrossBrands = true, varieties = "margarine, ghee"),
    EGGS("Eggs", DAIRY_EGGS, fits = "eggs", varieties = "free range eggs/free range, barn laid eggs/barn/cage free"),
    CREAM(
        "Cream & custard", DAIRY_EGGS, fits = "cream, sour cream, custard",
        varieties = "sour cream, thickened cream/whipping cream, custard"
    ),

    BREAD(
        "Bread", BAKERY, fits = "bread, loaf, sourdough, ciabatta, baguettes, toast, rye",
        varieties = "lebanese bread/lebanese, sourdough, ciabatta, multigrain bread/multigrain, rye bread/rye, " +
            "wholemeal bread/wholemeal, white bread/white"
    ),
    ROLLS("Rolls & buns", BAKERY, fits = "rolls, buns, bagels, brioche"),
    FLATBREAD("Flatbread & wraps", BAKERY, fits = "flat bread, flatbread, roti bread, roti, naan, pita, wraps, tortillas, lebanese bread",
        varieties = "lebanese bread/lebanese, roti, naan, pita bread/pita, wraps/tortilla"
    ),
    CAKES(
        "Cakes & pastries", BAKERY,
        fits = "cakes, muffins, croissants, pastries, donuts, doughnuts, panettone, danish, tarts, pies, scones, brownies, hot cross buns, banana bread"
    ),

    PASTA(
        "Pasta", PANTRY_STAPLES, comparesAcrossBrands = true,
        fits = "pasta, spaghetti, penne, fusilli, macaroni, maccaroni, lasagne, linguine, risoni, gnocchi"
    ),
    NOODLES("Noodles", PANTRY_STAPLES, fits = "noodles, ramen, udon, vermicelli"),
    RICE("Rice", PANTRY_STAPLES, fits = "rice, basmati, jasmine rice", comparesAcrossBrands = true),
    GRAINS("Grains & legumes", PANTRY_STAPLES, fits = "quinoa, couscous, lentils, chickpeas, beans, barley, burghul"),
    CEREAL("Breakfast cereal", PANTRY_STAPLES, fits = "cereal, muesli, granola, oats, corn flakes, weet bix"),
    BAKING(
        "Baking", PANTRY_STAPLES, fits = "flour, sugar, baking powder, yeast, breadcrumbs, cocoa, vanilla",
        varieties = "plain flour, self raising flour, caster sugar, brown sugar, icing sugar, white sugar"
    ),
    SPICES(
        "Herbs & spices", PANTRY_STAPLES,
        fits = "spices, seasoning, herbs, italian herbs, bay leaves, cardamom, chilli flakes, cinnamon, cloves, cumin, " +
            "curry powder, garlic powder, garlic ground, ground garlic, nutmeg, onion powder, oregano, paprika, " +
            "parsley, pepper, rosemary, saffron, salt, sumac, thyme, turmeric, ground"
    ),
    SAUCES(
        "Sauces & condiments", PANTRY_STAPLES,
        fits = "sauces, soy sauce, ketchup, mayonnaise, mayo, mustard, dressing, glaze, pesto, paste, curry, relish, " +
            "chutney, gravy, stock, salsa"
    ),
    OIL_VINEGAR("Oil & vinegar", PANTRY_STAPLES, fits = "oil, olive oil, vinegar",
        varieties = "extra virgin olive oil/extra virgin, olive oil, canola oil/canola, vegetable oil, sunflower oil/sunflower, balsamic vinegar/balsamic"
    ),
    OLIVES("Olives & antipasto", PANTRY_STAPLES, fits = "olives, pickles, capers, gherkins, antipasto"),
    TINNED_FISH("Tinned fish", PANTRY_STAPLES, fits = "tuna, tuna in oil, sardines, anchovies, mackerel",
        varieties = "tinned tuna/tuna, sardines, anchovies"
    ),
    TINNED_FOOD(
        "Tinned food & soup", PANTRY_STAPLES,
        fits = "soup, baked beans, tinned, canned, diced tomatoes, crushed tomatoes, passata, coconut milk, coconut cream",
        varieties = "baked beans, tinned tomatoes/diced tomato/crushed tomato, passata, coconut milk, coconut cream"
    ),
    SPREADS("Spreads & honey", PANTRY_STAPLES, sure = "peanut butter", fits = "jam, honey, nutella, vegemite, tahini, syrup",
        varieties = "peanut butter, honey, tahini"
    ),
    BABY_FOOD("Baby food", PANTRY_STAPLES, sure = "baby food, only organic, infant formula"),

    DUMPLINGS(
        "Dumplings & party food", GroceryCategory.FROZEN,
        fits = "gyoza, dumplings, spring rolls, dim sims, gozleme, samosas, wontons, arancini"
    ),
    FROZEN_CHIPS("Frozen chips", GroceryCategory.FROZEN, fits = "chips, fries, wedges, hash browns"),
    FROZEN_VEG("Frozen fruit & veg", GroceryCategory.FROZEN, fits = "vegetables, peas, corn, berries, spinach, edamame",
        varieties = "frozen peas/pea, frozen corn/corn, frozen berries/berry, frozen spinach/spinach, edamame"
    ),
    ICE_CREAM("Ice cream", GroceryCategory.FROZEN, sure = "ice cream, gelato, sorbet, icy poles"),
    FROZEN_BREAD("Frozen bread & pastry", GroceryCategory.FROZEN, fits = "roti, paratha, garlic bread, pastry, puff pastry"),
    FROZEN_MEALS("Frozen meals", GroceryCategory.FROZEN, fits = "pizza, lasagne, meals, nuggets, fish fingers, pies"),

    WATER("Water", BEVERAGES, fits = "water, sparkling water, mineral water"),
    COCONUT_WATER("Coconut water", BEVERAGES, sure = "coconut water", comparesAcrossBrands = true),
    SOFT_DRINKS(
        "Soft drinks", BEVERAGES,
        sure = "ginger beer",
        fits = "cola, coca cola, coke, pepsi, lemonade, soft drinks, soda, bundaberg, kombucha, fanta, sprite, tonic, energy drinks, red bull"
    ),
    JUICE("Juice & fruit drinks", BEVERAGES, fits = "juice, fruit drinks, cordial, nectar, smoothies, drinks"),
    COFFEE(
        "Coffee", BEVERAGES, fits = "coffee, espresso, nescafe",
        varieties = "coffee beans/bean, instant coffee/instant, coffee capsules/capsule/pod"
    ),
    TEA("Tea", BEVERAGES, fits = "tea, chai, matcha"),

    CHOCOLATE("Chocolate", SNACKS_SWEETS, fits = "chocolate, chocolates, lindt, cadbury, cocoa"),
    BISCUITS("Biscuits & crackers", SNACKS_SWEETS, fits = "biscuits, cookie, cookies, crackers, wafers, tim tam, shortbread"),
    CRISPS(
        "Chips & savoury snacks", SNACKS_SWEETS,
        fits = "chips, crisps, corn chips, popcorn, pretzels, straws, veg straws, rings, snaps, twisties, doritos"
    ),
    LOLLIES("Lollies", SNACKS_SWEETS, fits = "lollies, candy, gummies, gum, mints, marshmallows, snakes, liquorice"),
    NUTS("Nuts & dried fruit", SNACKS_SWEETS, fits = "nuts, almonds, cashews, peanuts, walnuts, pistachios, trail mix, raisins, sultanas",
        varieties = "mixed nuts/trail mix, almonds, cashews, peanuts, walnuts, pistachios, sultanas/raisin"
    ),
    SEAWEED("Seaweed snacks", SNACKS_SWEETS, fits = "seaweed, nori"),
    SNACK_BARS("Snack bars", SNACKS_SWEETS, fits = "bars, muesli bars, protein bars"),

    CLEANING("Cleaning", HOUSEHOLD, fits = "cleaner, bleach, disinfectant, sponges, wipes, detergent, mop, scourers"),
    DISHWASHING("Dishwashing", HOUSEHOLD, sure = "rinse aid, dishwasher", fits = "dishwashing, dish"),
    LAUNDRY("Laundry", HOUSEHOLD, fits = "laundry, fabric softener, washing powder, stain remover"),
    PAPER("Paper goods", HOUSEHOLD, sure = "toilet paper, paper towels, tissues", fits = "napkins, serviettes", comparesAcrossBrands = true),
    BAGS_WRAPS(
        "Bags & wraps", HOUSEHOLD,
        fits = "bags, cling wrap, foil, baking paper, zip lock, easy lock, tie ups, kitchen tidy, resealable, bin liners"
    ),
    PARTY("Party & disposables", HOUSEHOLD, fits = "partyware, plates, cups, trays, candles"),
    PEST_CONTROL("Pest control", HOUSEHOLD, sure = "fly trap, insect spray, fly spray, ant sand, mosquito"),
    PETS("Pets", HOUSEHOLD, sure = "dog food, cat food, cat litter"),
    BATTERIES("Batteries & bulbs", HOUSEHOLD, sure = "batteries", fits = "bulbs"),

    SOAP("Soap & bath", PERSONAL_CARE, sure = "body wash, hand wash, shower gel, bath soak", fits = "soap, bath"),
    DEODORANT("Deodorant", PERSONAL_CARE, sure = "deodorant, antiperspirant"),
    ORAL_CARE("Oral care", PERSONAL_CARE, sure = "toothpaste, toothbrush, mouthwash", fits = "floss"),
    HAIR_CARE("Hair care", PERSONAL_CARE, sure = "shampoo", fits = "conditioner, hair"),
    SKIN_CARE("Skin care & shaving", PERSONAL_CARE, sure = "sunscreen, moisturiser", fits = "lotion, lip balm, razors, shaving"),
    HEALTH("Health", PERSONAL_CARE, sure = "vitamins, paracetamol, ibuprofen", fits = "tablets, bandages, medicine"),

    WINE("Wine", ALCOHOL, fits = "wine, shiraz, chardonnay, pinot, prosecco, sauvignon, merlot, champagne"),
    BEER("Beer & cider", ALCOHOL, fits = "beer, lager, ale, cider"),
    SPIRITS("Spirits", ALCOHOL, fits = "vodka, gin, whisky, rum, tequila, liqueur"),

    HOMEWARE(
        "Homeware", HOME_LEISURE,
        fits = "side table, table, chair, lamp, pillows, towels, bowls, glasses, frying pan, dinner plates, mugs, key rings, " +
            "trolley tokens, cutlery, cushions, blankets, vase"
    ),
    TOYS("Toys & games", HOME_LEISURE, sure = "lego", fits = "toys, car set, puzzles, games, dolls, zuru, licensed assortment, hot wheels"),
    CLOTHING("Clothing", HOME_LEISURE, fits = "socks, shirts, shoes, pants, underwear, slippers"),
    GARDEN("Garden & flowers", HOME_LEISURE, fits = "seeds, potting mix, flowers, bouquet, roses, tulips, orchid");

    // Lazy: the companion object does not exist yet while the entries are being created.
    private val varietyList by lazy {
        varieties.split(',').map { it.trim() }.filter { it.isNotEmpty() }.map { variety ->
            val spellings = variety.split('/')
            Variety(spellings.first().replaceFirstChar { it.titlecase(Locale.ROOT) }, spellings.map { words(it) })
        }
    }

    data class Label(val category: GroceryCategory, val kind: ProductKind?, /** The word that decided. */ val term: String? = null)

    private class Match(val term: Term, val start: Int) {
        val kind get() = term.kind
        val end get() = start + term.normalized.length
    }

    /** [spelling] is how the term is listed above; [normalized] is singular and padded for matching. */
    private class Term(val kind: ProductKind, val spelling: String, val normalized: String, val isSure: Boolean, val position: Int)

    private class Variety(val name: String, val spellings: List<Set<String>>)

    companion object {
        /** Words for a whole group of products, which are too different to compare. */
        private val groupWords = setOf("fruits", "berries", "salad", "vegetables", "veggies", "vegies", "paprika", "corn")

        private val notInWords = Regex("[^\\p{L}\\p{N}]+")

        private val spellings = mapOf(
            "yoghurt" to "yogurt", "ygt" to "yogurt", "yog" to "yogurt", "chs" to "cheese", "brd" to "bread",
            "bisc" to "biscuit", "choc" to "chocolate", "sce" to "sauce", "crm" to "cream", "chkn" to "chicken", "fzn" to "frozen"
        )

        fun of(category: GroceryCategory): List<ProductKind> = entries.filter { it.category == category }

        fun fromStored(name: String?): ProductKind? = entries.firstOrNull { it.name == name }

        /** [scanned] lists the categories the reader gave, best first; empty when they cannot be trusted. */
        fun classify(name: String, scanned: List<GroceryCategory>): Label {
            val text = normalize(name)
            val candidates = text.trim().split(' ').distinct().flatMap { termsByFirstWord[it].orEmpty() }
            val matches = candidates.sortedBy { it.position }.mapNotNull { term ->
                text.lastIndexOf(term.normalized).takeIf { it >= 0 }?.let { Match(term, it) }
            }.let { all ->
                // "Spring rolls" must not also count as "rolls".
                all.filterNot { inner ->
                    all.any { it.start <= inner.start && it.end >= inner.end && it.term.normalized.length > inner.term.normalized.length }
                }
            }
            // The last word names the thing itself: butter biscuits are biscuits, apple juice is juice.
            fun last(from: List<Match>) = from.maxByOrNull { it.start }?.let { Label(it.kind.category, it.kind, it.term.spelling) }

            last(matches.filter { it.term.isSure })?.let { return it }
            val usable = scanned.filter { it != GroceryCategory.OTHER }
            if (usable.isEmpty()) return last(matches) ?: Label(scanned.firstOrNull() ?: GroceryCategory.OTHER, null)
            // The reader has no category of its own for homeware and files it under Household.
            val allowed = if (HOUSEHOLD in usable) usable + HOME_LEISURE else usable
            return last(matches.filter { it.kind.category in allowed }) ?: Label(usable.first(), null)
        }

        /** The everyday name shared by brands and shops ("Avocados"), or null when comparing makes no sense. */
        fun comparisonName(name: String, label: Label): String? {
            val kind = label.kind ?: return null
            val words = words(name)
            kind.varietyList.firstOrNull { variety -> variety.spellings.any(words::containsAll) }?.let { return it.name }
            return when {
                !kind.comparesAcrossBrands || label.term in groupWords -> null
                kind.category == PRODUCE || kind == PAPER -> label.term?.replaceFirstChar { it.titlecase(Locale.ROOT) }
                kind == MILK && "uht" in words -> "UHT milk"
                else -> kind.displayName
            }
        }

        private fun words(text: String): Set<String> = normalize(text).trim().split(' ').toSet()

        /** An index, as comparing every name with all of the terms took seconds when the app had just started. */
        private val termsByFirstWord: Map<String, List<Term>> by lazy {
            var position = 0
            entries.flatMap { kind ->
                listOf(kind.sure to true, kind.fits to false).flatMap { (list, isSure) ->
                    list.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                        .map { Term(kind, it, normalize(it), isSure, position++) }
                }
            }.groupBy { it.normalized.trim().substringBefore(' ') }
        }

        /** Lower-case singular words with a space on both sides, so only whole words match. */
        internal fun normalize(text: String): String =
            text.lowercase(Locale.ROOT).replace("anti-perspirant", "antiperspirant")
                .split(notInWords).filter { it.isNotEmpty() }
                .joinToString(" ", prefix = " ", postfix = " ") { word ->
                    singular(
                        spellings[word] ?: when {
                            word.startsWith("chs") -> "cheese"
                            word.startsWith("yogur") -> "yogurt"
                            else -> word
                        }
                    )
                }

        private fun singular(word: String): String = when {
            word.length <= 3 || word.endsWith("ss") || word.endsWith("us") -> word
            word.endsWith("oes") -> word.dropLast(2)
            word.endsWith("ies") && word.length > 4 -> word.dropLast(3) + "y"
            word.endsWith("ches") || word.endsWith("shes") || word.endsWith("sses") -> word.dropLast(2)
            word.endsWith("s") -> word.dropLast(1)
            else -> word
        }
    }
}
