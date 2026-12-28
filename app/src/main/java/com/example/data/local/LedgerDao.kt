package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface LedgerDao {

    // ---- Inventory ----
    @Query("SELECT * FROM inventory_items ORDER BY LOWER(name) ASC")
    fun observeInventory(): Flow<List<InventoryEntity>>

    @Query("SELECT * FROM inventory_items WHERE id = :id LIMIT 1")
    suspend fun getInventoryById(id: String): InventoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertInventory(item: InventoryEntity)

    @Query("UPDATE inventory_items SET quantity = :quantity, updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun updateInventoryQty(id: String, quantity: Long, updatedAtMs: Long)

    @Query("UPDATE inventory_items SET quantity = :quantity, costPrice = :costPrice, updatedAtMs = :updatedAtMs WHERE id = :id")
    suspend fun updateInventoryQtyAndCost(id: String, quantity: Long, costPrice: Double, updatedAtMs: Long)

    @Query("DELETE FROM inventory_items WHERE id = :id")
    suspend fun deleteInventory(id: String)

    // ---- Bills ----
    @Query("SELECT * FROM bills ORDER BY createdAtMs DESC")
    fun observeBills(): Flow<List<BillEntity>>

    @Query("SELECT * FROM bills WHERE id = :id LIMIT 1")
    suspend fun getBillById(id: String): BillEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBill(bill: BillEntity)

    @Update
    suspend fun updateBill(bill: BillEntity)

    @Query("DELETE FROM bills WHERE id = :id")
    suspend fun deleteBill(id: String)

    // ---- Settings ----
    @Query("SELECT * FROM business_settings WHERE id = 'profile' LIMIT 1")
    fun observeSettings(): Flow<BusinessSettingsEntity?>

    @Query("SELECT * FROM business_settings WHERE id = 'profile' LIMIT 1")
    suspend fun getSettings(): BusinessSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSettings(settings: BusinessSettingsEntity)

    // ---- Khata ----
    @Query("SELECT * FROM khata_accounts ORDER BY currentBalance DESC, lastActivityAtMs DESC")
    fun observeKhataAccounts(): Flow<List<KhataAccountEntity>>

    @Query("SELECT * FROM khata_accounts WHERE id = :id LIMIT 1")
    suspend fun getKhataAccountById(id: String): KhataAccountEntity?

    @Query("SELECT * FROM khata_accounts WHERE normalizedKey = :key LIMIT 1")
    suspend fun getKhataAccountByKey(key: String): KhataAccountEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertKhataAccount(account: KhataAccountEntity)

    @Query("DELETE FROM khata_accounts WHERE id = :id")
    suspend fun deleteKhataAccount(id: String)

    @Query("SELECT * FROM khata_entries WHERE customerId = :customerId ORDER BY createdAtMs DESC")
    fun observeKhataEntries(customerId: String): Flow<List<KhataEntryEntity>>

    @Query("SELECT * FROM khata_entries WHERE createdAtMs >= :minCreatedMs ORDER BY createdAtMs DESC")
    suspend fun getKhataEntriesSince(minCreatedMs: Long): List<KhataEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertKhataEntry(entry: KhataEntryEntity)

    @Query("DELETE FROM khata_entries WHERE customerId = :customerId")
    suspend fun deleteKhataEntriesForCustomer(customerId: String)

    // ---- Purchases ----
    @Query("SELECT * FROM purchases ORDER BY createdAtMs DESC")
    fun observePurchases(): Flow<List<PurchaseEntity>>

    @Query("SELECT * FROM purchases WHERE id = :id LIMIT 1")
    suspend fun getPurchaseById(id: String): PurchaseEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPurchase(purchase: PurchaseEntity)

    @Query("DELETE FROM purchases WHERE id = :id")
    suspend fun deletePurchase(id: String)

    // ---- Purchase Returns ----
    @Query("SELECT * FROM purchase_returns ORDER BY createdAtMs DESC")
    fun observePurchaseReturns(): Flow<List<PurchaseReturnEntity>>

    @Query("SELECT * FROM purchase_returns WHERE id = :id LIMIT 1")
    suspend fun getPurchaseReturnById(id: String): PurchaseReturnEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPurchaseReturn(item: PurchaseReturnEntity)

    @Query("DELETE FROM purchase_returns WHERE id = :id")
    suspend fun deletePurchaseReturn(id: String)

    // ---- Voice Shortcuts ----
    @Query("SELECT * FROM voice_shortcuts ORDER BY createdAtMs ASC")
    fun observeVoiceShortcuts(): Flow<List<VoiceShortcutEntity>>

    @Query("SELECT * FROM voice_shortcuts WHERE id = :id LIMIT 1")
    suspend fun getVoiceShortcutById(id: String): VoiceShortcutEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVoiceShortcut(shortcut: VoiceShortcutEntity)

    @Query("DELETE FROM voice_shortcuts WHERE id = :id")
    suspend fun deleteVoiceShortcut(id: String)

    // ---- Purchase Orders ----
    @Query("SELECT * FROM purchase_orders ORDER BY createdAtMs DESC")
    fun observePurchaseOrders(): Flow<List<PurchaseOrderEntity>>

    @Query("SELECT * FROM purchase_orders WHERE id = :id LIMIT 1")
    suspend fun getPurchaseOrderById(id: String): PurchaseOrderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPurchaseOrder(order: PurchaseOrderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPurchaseOrders(orders: List<PurchaseOrderEntity>)

    @Query("DELETE FROM purchase_orders WHERE id = :id")
    suspend fun deletePurchaseOrder(id: String)

    // ---- Cash Entries (Day Book) ----
    @Query("SELECT * FROM cash_entries ORDER BY entryDateKey DESC, createdAtMs DESC")
    fun observeCashEntries(): Flow<List<CashEntryEntity>>

    @Query("SELECT * FROM cash_entries WHERE id = :id LIMIT 1")
    suspend fun getCashEntryById(id: String): CashEntryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCashEntry(entry: CashEntryEntity)

    @Query("DELETE FROM cash_entries WHERE id = :id")
    suspend fun deleteCashEntry(id: String)

    // ---- Item Demands ----
    @Query("SELECT * FROM item_demands ORDER BY CASE WHEN priority = 'HIGH' THEN 0 ELSE 1 END ASC, createdAtMs DESC")
    fun observeItemDemands(): Flow<List<ItemDemandEntity>>

    @Query("SELECT * FROM item_demands WHERE id = :id LIMIT 1")
    suspend fun getItemDemandById(id: String): ItemDemandEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItemDemand(demand: ItemDemandEntity)

    @Query("DELETE FROM item_demands WHERE id = :id")
    suspend fun deleteItemDemand(id: String)
}
