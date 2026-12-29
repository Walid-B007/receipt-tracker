package com.receipttracker.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [ReceiptEntity::class, LineItemEntity::class, ProductLabelEntity::class],
    version = 3,
    exportSchema = false
)
abstract class ReceiptDatabase : RoomDatabase() {
    abstract fun receiptDao(): ReceiptDao
    abstract fun productLabelDao(): ProductLabelDao

    companion object {
        /** Only adds a table, so receipts are left untouched. */
        private val ADD_PRODUCT_LABELS = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `product_labels` (`productKey` TEXT NOT NULL, `name` TEXT, " +
                        "`category` TEXT, `kind` TEXT, `sameAs` TEXT, `updatedAtEpochMs` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`productKey`))"
                )
            }
        }

        private val ADD_PACK_SIZE = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `product_labels` ADD COLUMN `packSize` TEXT")
            }
        }

        @Volatile
        private var instance: ReceiptDatabase? = null

        fun getInstance(context: Context): ReceiptDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    ReceiptDatabase::class.java,
                    "receipt_tracker.db"
                ).addMigrations(ADD_PRODUCT_LABELS, ADD_PACK_SIZE).build().also { instance = it }
            }
        }
    }
}
