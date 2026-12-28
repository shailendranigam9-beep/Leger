package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        InventoryEntity::class,
        BillEntity::class,
        KhataAccountEntity::class,
        KhataEntryEntity::class,
        BusinessSettingsEntity::class,
        PurchaseEntity::class,
        PurchaseReturnEntity::class,
        VoiceShortcutEntity::class,
        PurchaseOrderEntity::class,
        CashEntryEntity::class,
        ItemDemandEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class LedgerDatabase : RoomDatabase() {
    abstract fun ledgerDao(): LedgerDao

    companion object {
        @Volatile
        private var INSTANCE: LedgerDatabase? = null

        fun getInstance(context: Context): LedgerDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    LedgerDatabase::class.java,
                    "ledgerly_local.db"
                ).build().also { INSTANCE = it }
            }
    }
}
