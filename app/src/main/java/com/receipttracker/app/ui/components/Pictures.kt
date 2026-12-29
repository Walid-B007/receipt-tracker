package com.receipttracker.app.ui.components

import android.annotation.SuppressLint
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.receipttracker.app.R
import com.receipttracker.app.data.model.GroceryCategory
import com.receipttracker.app.data.model.Product
import com.receipttracker.app.data.model.ProductKind
import com.receipttracker.app.ui.theme.appColors

/** Receipts have no photos of the goods, so every kind of item has a picture that comes with the app. */
@get:DrawableRes
val Product.picture: Int get() = pictureOf(comparisonName ?: name, kind, category)

@DrawableRes
fun pictureOf(name: String, kind: ProductKind?, category: GroceryCategory): Int {
    if (kind == null) return category.picture
    val text = name.lowercase()
    fun firstOf(pictures: List<Pair<String, Int>>, otherwise: Int) =
        pictures.firstOrNull { (word, _) -> word in text }?.second ?: otherwise
    return when (kind) {
        ProductKind.FRUIT -> firstOf(fruit, R.drawable.pic_apple)
        ProductKind.VEGETABLES -> firstOf(vegetables, R.drawable.pic_lettuce)
        ProductKind.FRESH_HERBS -> R.drawable.pic_herbs
        ProductKind.TOFU -> R.drawable.pic_tofu
        ProductKind.CHICKEN -> firstOf(sausages, R.drawable.pic_chicken)
        ProductKind.BEEF -> firstOf(sausages, R.drawable.pic_beef)
        ProductKind.LAMB -> firstOf(sausages, R.drawable.pic_lamb)
        ProductKind.PORK, ProductKind.DELI -> firstOf(sausages, R.drawable.pic_ham)
        ProductKind.SEAFOOD -> if ("prawn" in text || "shrimp" in text) R.drawable.pic_prawns else R.drawable.pic_salmon
        ProductKind.MILK, ProductKind.CREAM -> R.drawable.pic_milk
        ProductKind.PLANT_MILK -> R.drawable.pic_plant_milk
        ProductKind.YOGURT -> if ("pouch" in text) R.drawable.pic_yogurt_pouch else R.drawable.pic_yogurt
        ProductKind.CHEESE -> firstOf(cheeses, R.drawable.pic_cheddar)
        ProductKind.BUTTER -> R.drawable.pic_butter
        ProductKind.EGGS -> R.drawable.pic_eggs
        ProductKind.BREAD -> firstOf(breads, R.drawable.pic_bread)
        ProductKind.ROLLS -> R.drawable.pic_buns
        ProductKind.FLATBREAD -> R.drawable.pic_flatbread
        ProductKind.CAKES -> firstOf(pastries, R.drawable.pic_cake)
        ProductKind.PASTA -> R.drawable.pic_pasta
        ProductKind.NOODLES -> R.drawable.pic_noodles
        ProductKind.RICE -> R.drawable.pic_rice
        ProductKind.GRAINS -> R.drawable.pic_lentils
        ProductKind.CEREAL -> R.drawable.pic_cereal
        ProductKind.BAKING -> R.drawable.pic_flour
        ProductKind.SPICES -> R.drawable.pic_spice
        ProductKind.SAUCES -> firstOf(darkSauces, R.drawable.pic_sauce)
        ProductKind.OIL_VINEGAR -> R.drawable.pic_olive_oil
        ProductKind.OLIVES -> R.drawable.pic_olives
        ProductKind.TINNED_FISH -> R.drawable.pic_tuna
        ProductKind.TINNED_FOOD -> R.drawable.pic_tin
        ProductKind.SPREADS -> firstOf(nutSpreads, R.drawable.pic_honey)
        ProductKind.BABY_FOOD -> R.drawable.pic_baby_food
        ProductKind.DUMPLINGS -> if ("spring roll" in text) R.drawable.pic_spring_rolls else R.drawable.pic_dumplings
        ProductKind.FROZEN_CHIPS -> R.drawable.pic_frozen_chips
        ProductKind.FROZEN_VEG -> if ("berr" in text) R.drawable.pic_blueberries else R.drawable.pic_frozen_peas
        ProductKind.ICE_CREAM -> R.drawable.pic_ice_cream
        ProductKind.FROZEN_BREAD -> if ("pastry" in text) R.drawable.pic_croissant else R.drawable.pic_flatbread
        ProductKind.FROZEN_MEALS -> if ("pizza" in text) R.drawable.pic_pizza else R.drawable.pic_ready_meal
        ProductKind.WATER -> R.drawable.pic_water
        ProductKind.COCONUT_WATER -> R.drawable.pic_coconut_water
        ProductKind.SOFT_DRINKS -> R.drawable.pic_soft_drink
        ProductKind.JUICE -> R.drawable.pic_juice
        ProductKind.COFFEE -> R.drawable.pic_coffee
        ProductKind.TEA -> R.drawable.pic_tea
        ProductKind.CHOCOLATE -> R.drawable.pic_chocolate
        ProductKind.BISCUITS -> R.drawable.pic_cookies
        ProductKind.CRISPS -> R.drawable.pic_crisps
        ProductKind.LOLLIES -> R.drawable.pic_lollies
        ProductKind.NUTS -> R.drawable.pic_nuts
        ProductKind.SEAWEED -> R.drawable.pic_seaweed
        ProductKind.SNACK_BARS -> R.drawable.pic_snack_bar
        ProductKind.CLEANING -> R.drawable.pic_cleaning
        ProductKind.DISHWASHING -> R.drawable.pic_dishwashing
        ProductKind.LAUNDRY -> R.drawable.pic_laundry
        ProductKind.PAPER -> R.drawable.pic_toilet_paper
        ProductKind.BAGS_WRAPS -> if ("bag" in text) R.drawable.pic_bin_bags else R.drawable.pic_foil
        ProductKind.PARTY -> R.drawable.pic_party
        ProductKind.PEST_CONTROL -> R.drawable.pic_insect_spray
        ProductKind.PETS -> R.drawable.pic_pet_food
        ProductKind.BATTERIES -> R.drawable.pic_batteries
        ProductKind.SOAP -> firstOf(liquidSoaps, R.drawable.pic_soap)
        ProductKind.DEODORANT -> R.drawable.pic_deodorant
        ProductKind.HAIR_CARE -> R.drawable.pic_shampoo
        ProductKind.ORAL_CARE -> R.drawable.pic_toothbrush
        ProductKind.SKIN_CARE -> if ("razor" in text || "shav" in text) R.drawable.pic_razor else R.drawable.pic_skin_cream
        ProductKind.HEALTH -> R.drawable.pic_vitamins
        ProductKind.WINE -> R.drawable.pic_wine
        ProductKind.BEER -> R.drawable.pic_beer
        ProductKind.SPIRITS -> R.drawable.pic_spirits
        ProductKind.HOMEWARE -> firstOf(cookware, R.drawable.pic_plate_mug)
        ProductKind.TOYS -> R.drawable.pic_teddy_bear
        ProductKind.CLOTHING -> R.drawable.pic_t_shirt
        ProductKind.GARDEN -> R.drawable.pic_plant
    }
}

@get:DrawableRes
val GroceryCategory.picture: Int
    get() = when (this) {
        GroceryCategory.PRODUCE -> R.drawable.pic_carrot
        GroceryCategory.MEAT_SEAFOOD -> R.drawable.pic_beef
        GroceryCategory.DAIRY_EGGS -> R.drawable.pic_milk
        GroceryCategory.BAKERY -> R.drawable.pic_bread
        GroceryCategory.PANTRY_STAPLES -> R.drawable.pic_pasta
        GroceryCategory.FROZEN -> R.drawable.pic_frozen_peas
        GroceryCategory.BEVERAGES -> R.drawable.pic_juice
        GroceryCategory.SNACKS_SWEETS -> R.drawable.pic_chocolate
        GroceryCategory.HOUSEHOLD -> R.drawable.pic_cleaning
        GroceryCategory.PERSONAL_CARE -> R.drawable.pic_shampoo
        GroceryCategory.ALCOHOL -> R.drawable.pic_wine
        GroceryCategory.HOME_LEISURE -> R.drawable.pic_plant
        GroceryCategory.OTHER -> R.drawable.pic_box
    }

// The first word found in the name counts: "pineapple" has to come before "apple".
private val fruit = listOf(
    "pineapple" to R.drawable.pic_pineapple, "apple" to R.drawable.pic_apple, "avocado" to R.drawable.pic_avocado, "banana" to R.drawable.pic_banana,
    "strawberr" to R.drawable.pic_strawberry, "raspberr" to R.drawable.pic_strawberry, "berr" to R.drawable.pic_blueberries, "cherr" to R.drawable.pic_cherries,
    "grapefruit" to R.drawable.pic_orange, "grape" to R.drawable.pic_grapes, "kiwi" to R.drawable.pic_kiwi, "lemon" to R.drawable.pic_lemon, "lime" to R.drawable.pic_lemon,
    "mandarin" to R.drawable.pic_orange, "orange" to R.drawable.pic_orange, "mango" to R.drawable.pic_mango, "papaya" to R.drawable.pic_mango,
    "watermelon" to R.drawable.pic_watermelon, "melon" to R.drawable.pic_rockmelon, "pear" to R.drawable.pic_pear, "peach" to R.drawable.pic_peach,
    "nectarine" to R.drawable.pic_peach, "apricot" to R.drawable.pic_peach, "plum" to R.drawable.pic_plum, "date" to R.drawable.pic_dates
)

private val vegetables = listOf(
    "sweet potato" to R.drawable.pic_sweet_potato, "potato" to R.drawable.pic_potato, "tomato" to R.drawable.pic_tomato, "carrot" to R.drawable.pic_carrot,
    "parsnip" to R.drawable.pic_carrot, "pumpkin" to R.drawable.pic_pumpkin, "eggplant" to R.drawable.pic_eggplant, "egg fruit" to R.drawable.pic_eggplant,
    "broccol" to R.drawable.pic_broccoli, "cauliflower" to R.drawable.pic_broccoli, "cucumber" to R.drawable.pic_cucumber, "zucchini" to R.drawable.pic_cucumber,
    "capsicum" to R.drawable.pic_capsicum, "chilli" to R.drawable.pic_chilli, "corn" to R.drawable.pic_corn, "garlic" to R.drawable.pic_garlic, "ginger" to R.drawable.pic_ginger,
    "onion" to R.drawable.pic_onion, "shallot" to R.drawable.pic_onion, "mushroom" to R.drawable.pic_mushroom, "fennel" to R.drawable.pic_fennel, "celery" to R.drawable.pic_celery,
    "bean" to R.drawable.pic_peas, "pea" to R.drawable.pic_peas, "spinach" to R.drawable.pic_spinach, "kale" to R.drawable.pic_spinach, "rocket" to R.drawable.pic_spinach
)

private val sausages = listOf(
    "sausage" to R.drawable.pic_sausages, "salami" to R.drawable.pic_sausages, "chorizo" to R.drawable.pic_sausages,
    "kransky" to R.drawable.pic_sausages, "frankfurt" to R.drawable.pic_sausages, "cabanossi" to R.drawable.pic_sausages
)

private val cheeses = listOf(
    "parmesan" to R.drawable.pic_parmesan, "pecorino" to R.drawable.pic_parmesan, "grana" to R.drawable.pic_parmesan,
    "romano" to R.drawable.pic_parmesan, "padano" to R.drawable.pic_parmesan, "reggiano" to R.drawable.pic_parmesan,
    "feta" to R.drawable.pic_feta, "mozzarella" to R.drawable.pic_feta, "stracciatella" to R.drawable.pic_feta, "burrata" to R.drawable.pic_feta,
    "bocconcini" to R.drawable.pic_feta, "ricotta" to R.drawable.pic_feta, "halloumi" to R.drawable.pic_feta, "goat" to R.drawable.pic_feta
)

private val breads = listOf(
    "ciabatta" to R.drawable.pic_ciabatta, "baguette" to R.drawable.pic_ciabatta, "sourdough" to R.drawable.pic_ciabatta
)

private val pastries = listOf(
    "croissant" to R.drawable.pic_croissant, "donut" to R.drawable.pic_doughnut, "doughnut" to R.drawable.pic_doughnut
)

private val darkSauces = listOf(
    "soy" to R.drawable.pic_soy_sauce, "oyster" to R.drawable.pic_soy_sauce, "fish sauce" to R.drawable.pic_soy_sauce,
    "teriyaki" to R.drawable.pic_soy_sauce, "worcester" to R.drawable.pic_soy_sauce, "balsamic" to R.drawable.pic_soy_sauce
)

private val nutSpreads = listOf(
    "peanut" to R.drawable.pic_peanut_butter, "almond" to R.drawable.pic_peanut_butter, "hazelnut" to R.drawable.pic_peanut_butter,
    "nutella" to R.drawable.pic_peanut_butter, "tahini" to R.drawable.pic_peanut_butter
)

private val liquidSoaps = listOf(
    "wash" to R.drawable.pic_liquid_soap, "liquid" to R.drawable.pic_liquid_soap, "gel" to R.drawable.pic_liquid_soap, "foam" to R.drawable.pic_liquid_soap
)

private val cookware = listOf(
    "frypan" to R.drawable.pic_frying_pan, "frying" to R.drawable.pic_frying_pan, "wok" to R.drawable.pic_frying_pan, "saucepan" to R.drawable.pic_frying_pan
)

@Composable
fun ItemPicture(product: Product, modifier: Modifier = Modifier, size: Dp = 44.dp, isPlain: Boolean = false) =
    PictureTile(product.picture, product.category, modifier, size, isPlain)

@Composable
fun CategoryPicture(category: GroceryCategory, modifier: Modifier = Modifier, size: Dp = 44.dp) =
    PictureTile(category.picture, category, modifier, size)

/** For the leading icon of an [AppChip]. */
@Composable
fun ChipPicture(category: GroceryCategory) = PictureTile(category.picture, category, size = 22.dp, isPlain = true)

/** Decorative: the name always appears as text next to it. [isPlain] leaves out the coloured tile. */
@Composable
fun PictureTile(
    @DrawableRes picture: Int,
    category: GroceryCategory,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    isPlain: Boolean = false
) {
    val tile = if (isPlain) Color.Transparent else category.tint().copy(alpha = 0.1f)
    Box(
        modifier = modifier
            .size(size)
            .background(tile, RoundedCornerShape(size * 0.28f)),
        contentAlignment = Alignment.Center
    ) {
        // Loaded by Coil, which keeps decoded pictures: lists repeat the same few.
        AsyncImage(model = picture, contentDescription = null, modifier = Modifier.size(if (isPlain) size else size * 0.8f))
    }
}

private class KnownStore(val start: String, val color: Long)

private val knownStores = listOf(
    KnownStore("aldi", 0xFF2B4C9B),
    KnownStore("coles", 0xFFD42128),
    KnownStore("spudshed", 0xFF5E9A2B),
    KnownStore("woolworths", 0xFF178841)
)
private val otherStoreColors = listOf(0xFF0F766E, 0xFF7A4A00, 0xFF6A45B8, 0xFF9B2C5E, 0xFF2B62B8, 0xFF4B5F73)

private fun knownStore(storeName: String): KnownStore? =
    storeName.trim().lowercase().let { name -> knownStores.firstOrNull { name.startsWith(it.start) } }

/**
 * The picture `store_<start>`, or null if this build has none. The pictures show trademarks and are not in the
 * repository, so they are looked up by name: the app also builds without them.
 */
@SuppressLint("DiscouragedApi")
@Composable
private fun storePicture(store: KnownStore?): Int? {
    val context = LocalContext.current
    return remember(store, context) {
        store?.let { context.resources.getIdentifier("store_${it.start}", "drawable", context.packageName) }
            ?.takeIf { it != 0 }
    }
}

/** Of all stores, so that the text next to them lines up. */
private const val STORE_WIDTH = 1.45f

/** The store itself, or for stores without a picture a shop front with its first letter. Decorative, like all pictures. */
@Composable
fun StoreBadge(storeName: String, modifier: Modifier = Modifier, size: Dp = 48.dp) {
    val picture = storePicture(knownStore(storeName))
    Box(modifier.size(width = size * STORE_WIDTH, height = size), contentAlignment = Alignment.Center) {
        if (picture != null) AsyncImage(picture, contentDescription = null, modifier = Modifier.fillMaxSize())
        else ShopFront(storeName, size * 0.92f)
    }
}

/** A [StoreBadge] on a tile in a light shade of the store's colour. */
@Composable
fun StoreTile(storeName: String, modifier: Modifier = Modifier, size: Dp = 48.dp) {
    val tint = shopColor(storeName)
    val alpha = if (MaterialTheme.appColors.isDark) 0.18f else 0.1f
    Box(
        modifier
            .background(tint.copy(alpha = alpha), RoundedCornerShape(size * 0.3f))
            .padding(horizontal = size * 0.12f, vertical = size * 0.1f)
    ) { StoreBadge(storeName, size = size) }
}

private fun shopColor(storeName: String) = Color(
    knownStore(storeName)?.color
        ?: otherStoreColors[Math.floorMod(storeName.trim().lowercase().hashCode(), otherStoreColors.size)]
)

@Composable
private fun ShopFront(storeName: String, size: Dp) {
    val color = shopColor(storeName)
    val letter = storeName.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.24f))
            .background(color)
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val stripes = 5
            val stripe = this.size.width / stripes
            val awning = this.size.height * 0.26f
            repeat(stripes) { index ->
                val shade = if (index % 2 == 0) Color.White else lerp(color, Color.White, 0.4f)
                drawRect(shade, Offset(index * stripe, 0f), Size(stripe, awning))
                drawArc(
                    shade, startAngle = 0f, sweepAngle = 180f, useCenter = true,
                    topLeft = Offset(index * stripe, awning - stripe / 2), size = Size(stripe, stripe)
                )
            }
        }
        val fontSize = with(LocalDensity.current) { (size * 0.44f).toSp() }
        Text(
            letter,
            style = TextStyle(color = Color.White, fontSize = fontSize, lineHeight = fontSize, fontWeight = FontWeight.Bold),
            modifier = Modifier.offset(y = size * 0.17f)
        )
    }
}
