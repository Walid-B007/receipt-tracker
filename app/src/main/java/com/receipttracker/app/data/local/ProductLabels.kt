package com.receipttracker.app.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * What the user decided about a product. Receipts keep what was scanned; these rows are laid over it,
 * so one correction covers every past and future purchase. A null field means "decide automatically".
 */
@Entity(tableName = "product_labels")
data class ProductLabelEntity(
    /** One of the keys that [com.receipttracker.app.data.model.ProductCatalog] derives from a receipt line. */
    @PrimaryKey
    val productKey: String,
    val name: String? = null,
    val category: String? = null,
    val kind: String? = null,
    /** Key of another product that is really the same one, for example in a different shop. */
    val sameAs: String? = null,
    /** Such as "500 g", for shops that do not print it on the receipt. */
    val packSize: String? = null,
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)

@Dao
interface ProductLabelDao {
    @Query("SELECT * FROM product_labels")
    fun observeAll(): Flow<List<ProductLabelEntity>>

    @Query("SELECT * FROM product_labels ORDER BY productKey")
    suspend fun getAll(): List<ProductLabelEntity>

    @Query("SELECT * FROM product_labels WHERE productKey IN (:keys)")
    suspend fun find(keys: List<String>): List<ProductLabelEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(labels: List<ProductLabelEntity>)

    @Query("DELETE FROM product_labels WHERE productKey IN (:keys) OR sameAs IN (:keys)")
    suspend fun delete(keys: List<String>)
}
