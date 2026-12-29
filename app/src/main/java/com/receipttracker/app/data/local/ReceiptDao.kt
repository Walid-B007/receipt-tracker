package com.receipttracker.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ReceiptDao {

    @Transaction
    @Query("SELECT * FROM receipts ORDER BY purchaseDate DESC, createdAtEpochMs DESC")
    fun observeAllReceiptsWithItems(): Flow<List<ReceiptWithItems>>

    @Transaction
    @Query("SELECT * FROM receipts ORDER BY id")
    suspend fun getAllReceiptsWithItems(): List<ReceiptWithItems>

    @Transaction
    @Query("SELECT * FROM receipts WHERE id = :id")
    fun observeReceiptById(id: Long): Flow<ReceiptWithItems?>

    @Transaction
    @Query("SELECT * FROM receipts WHERE id = :id")
    suspend fun getReceiptByIdOnce(id: Long): ReceiptWithItems?

    @Query(
        """
        SELECT id FROM receipts
        WHERE storeName LIKE :pattern ESCAPE '\'
           OR storeAddress LIKE :pattern ESCAPE '\'
           OR notes LIKE :pattern ESCAPE '\'
           OR id IN (
               SELECT receiptId FROM line_items
               WHERE name LIKE :pattern ESCAPE '\'
                  OR rawText LIKE :pattern ESCAPE '\'
           )
        """
    )
    fun searchReceiptIds(pattern: String): Flow<List<Long>>

    @Query("SELECT imagePathsJson FROM receipts")
    suspend fun getAllImagePathsJson(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReceipt(receipt: ReceiptEntity): Long

    @Update
    suspend fun updateReceipt(receipt: ReceiptEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLineItems(items: List<LineItemEntity>)

    @Query("DELETE FROM line_items WHERE receiptId = :receiptId")
    suspend fun deleteLineItemsForReceipt(receiptId: Long)

    @Query("DELETE FROM receipts WHERE id = :receiptId")
    suspend fun deleteReceiptById(receiptId: Long)

    @Transaction
    suspend fun saveNewReceiptWithItems(
        receipt: ReceiptEntity,
        items: List<LineItemEntity>
    ): Long {
        val newId = insertReceipt(receipt.copy(id = 0L))
        if (items.isNotEmpty()) {
            insertLineItems(items.map { it.copy(id = 0L, receiptId = newId) })
        }
        return newId
    }

    @Transaction
    suspend fun replaceReceiptWithItems(
        receipt: ReceiptEntity,
        items: List<LineItemEntity>
    ) {
        updateReceipt(receipt)
        deleteLineItemsForReceipt(receipt.id)
        if (items.isNotEmpty()) {
            insertLineItems(items.map { it.copy(id = 0L, receiptId = receipt.id) })
        }
    }
}
