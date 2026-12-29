package com.receipttracker.app

import com.receipttracker.app.data.model.GroceryCategory
import com.receipttracker.app.data.model.ProductKind
import com.receipttracker.app.ui.components.pictureOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PicturesTest {

    private fun picture(name: String, kind: ProductKind?) = pictureOf(name, kind, GroceryCategory.OTHER)

    @Test
    fun `a name that contains another name gets its own picture`() {
        assertEquals(R.drawable.pic_pineapple, picture("Pineapple", ProductKind.FRUIT))
        assertEquals(R.drawable.pic_apple, picture("Pink Lady Apples", ProductKind.FRUIT))
        assertEquals(R.drawable.pic_orange, picture("Ruby Grapefruit", ProductKind.FRUIT))
        assertEquals(R.drawable.pic_grapes, picture("Red Grapes", ProductKind.FRUIT))
        assertEquals(R.drawable.pic_watermelon, picture("Watermelon", ProductKind.FRUIT))
        assertEquals(R.drawable.pic_rockmelon, picture("Rockmelon", ProductKind.FRUIT))
        assertEquals(R.drawable.pic_sweet_potato, picture("Sweet Potato Gold", ProductKind.VEGETABLES))
        assertEquals(R.drawable.pic_potato, picture("Potatoes Washed", ProductKind.VEGETABLES))
    }

    @Test
    fun `cheese, bread and deli meat are told apart`() {
        assertEquals(R.drawable.pic_parmesan, picture("Cheese Grana Padano", ProductKind.CHEESE))
        assertEquals(R.drawable.pic_feta, picture("Danish Feta", ProductKind.CHEESE))
        assertEquals(R.drawable.pic_cheddar, picture("Mainland Block Cheese", ProductKind.CHEESE))
        assertEquals(R.drawable.pic_ciabatta, picture("Il Granino Ciabatta", ProductKind.BREAD))
        assertEquals(R.drawable.pic_sausages, picture("Beef Sausages", ProductKind.BEEF))
        assertEquals(R.drawable.pic_ham, picture("Shaved Leg Ham", ProductKind.DELI))
    }

    @Test
    fun `every kind and every category has a picture`() {
        ProductKind.entries.forEach { assertNotEquals(0, picture("Something new", it)) }
        GroceryCategory.entries.forEach { assertNotEquals(0, pictureOf("Something new", null, it)) }
    }
}
