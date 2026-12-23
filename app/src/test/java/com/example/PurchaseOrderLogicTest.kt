package com.example

import com.example.data.BusinessSettings
import com.example.data.InventoryItem
import com.example.data.Purchase
import com.example.data.PurchaseLineItem
import com.example.data.PurchaseOrder
import com.example.data.PurchaseOrderStatus
import com.example.ui.screens.computeSuggestedReorderQty
import com.example.ui.screens.countLowStockItemsNeedingPo
import com.example.ui.screens.formatPurchaseOrderShareText
import com.example.ui.screens.generateAutoPoDrafts
import com.example.ui.screens.nextPoNumber
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PurchaseOrderLogicTest {

    @Test
    fun suggestedReorderQty_restoresToTwoTimesThresholdMinusCurrentStock() {
        assertEquals(20L, computeSuggestedReorderQty(currentStock = 0L, lowStockThreshold = 10L))
        assertEquals(16L, computeSuggestedReorderQty(currentStock = 4L, lowStockThreshold = 10L))
        assertEquals(10L, computeSuggestedReorderQty(currentStock = 10L, lowStockThreshold = 10L))
        assertEquals(1L, computeSuggestedReorderQty(currentStock = 15L, lowStockThreshold = 5L))
        assertEquals(2L, computeSuggestedReorderQty(currentStock = 0L, lowStockThreshold = 0L))
    }

    @Test
    fun generateAutoPoDrafts_groupsByMostRecentSupplierWithIdThenNameFallback() {
        val inventory = listOf(
            InventoryItem(id = "i1", name = "Tea Pack", unit = "pkt", quantity = 3L, lowStockThreshold = 10L, costPrice = 45.0),
            InventoryItem(id = "i2", name = "Sugar 1kg", unit = "kg", quantity = 0L, lowStockThreshold = 8L, costPrice = 42.5),
            InventoryItem(id = "i3", name = "Green Cardamom", unit = "pkt", quantity = 2L, lowStockThreshold = 5L, costPrice = 120.0),
            InventoryItem(id = "i4", name = "Healthy Stock", unit = "pcs", quantity = 50L, lowStockThreshold = 10L, costPrice = 10.0)
        )

        val purchases = listOf(
            // Older purchase for Tea Pack from Old Supplier
            Purchase(
                id = "p_old",
                supplierName = "Old Supplier",
                supplierPhone = "1111111111",
                items = listOf(PurchaseLineItem(itemId = "i1", name = "Tea Pack", quantity = 10L, unitCost = 40.0)),
                createdAt = Timestamp(100L, 0)
            ),
            // Newer purchase for Tea Pack from Apex Wholesale (itemId match)
            Purchase(
                id = "p_new",
                supplierName = "Apex Wholesale",
                supplierPhone = "9876543210",
                items = listOf(PurchaseLineItem(itemId = "i1", name = "Tea Pack", quantity = 20L, unitCost = 45.0)),
                createdAt = Timestamp(200L, 0)
            ),
            // Name-only fallback match for Sugar 1kg (empty itemId, different casing)
            Purchase(
                id = "p_sugar",
                supplierName = "Apex Wholesale",
                supplierPhone = "9876543210",
                items = listOf(PurchaseLineItem(itemId = "", name = "sugar 1kg", quantity = 15L, unitCost = 42.5)),
                createdAt = Timestamp(150L, 0)
            )
        )

        val result = generateAutoPoDrafts(
            inventory = inventory,
            purchases = purchases,
            existingOrders = emptyList(),
            defaultTaxPercent = 10.0
        )

        assertEquals(3, result.totalLowStockCount)
        assertEquals(0, result.skippedOnOrderCount)
        assertEquals(2, result.groups.size)

        val apexGroup = result.groups[0]
        assertFalse(apexGroup.isUnassigned)
        assertEquals("Apex Wholesale", apexGroup.supplierName)
        assertEquals(2, apexGroup.lines.size)
        // Sorted by quantity ascending -> Sugar (0) first, Tea (3) second
        assertEquals("Sugar 1kg", apexGroup.lines[0].name)
        assertEquals(16L, apexGroup.lines[0].suggestedQuantity) // 2*8 - 0
        assertEquals("Tea Pack", apexGroup.lines[1].name)
        assertEquals(17L, apexGroup.lines[1].suggestedQuantity) // 2*10 - 3
        // Subtotal: 16 * 42.5 (680.00) + 17 * 45.0 (765.00) = 1445.00; Tax 10% = 144.50; Total = 1589.50
        assertEquals(1445.0, apexGroup.subtotal, 0.001)
        assertEquals(144.5, apexGroup.taxAmount, 0.001)
        assertEquals(1589.5, apexGroup.total, 0.001)
        assertTrue(apexGroup.isReadyToCreate)

        val unassignedGroup = result.groups[1]
        assertTrue(unassignedGroup.isUnassigned)
        assertEquals(1, unassignedGroup.lines.size)
        assertEquals("Green Cardamom", unassignedGroup.lines[0].name)
        assertEquals(8L, unassignedGroup.lines[0].suggestedQuantity) // 2*5 - 2
        assertFalse(unassignedGroup.isReadyToCreate) // missing supplier name
    }

    @Test
    fun generateAutoPoDrafts_skipsItemsAlreadyOnActiveDraftOrSentOrders() {
        val inventory = listOf(
            InventoryItem(id = "i1", name = "Milk", quantity = 1L, lowStockThreshold = 10L, costPrice = 30.0),
            InventoryItem(id = "i2", name = "Bread", quantity = 2L, lowStockThreshold = 10L, costPrice = 25.0),
            InventoryItem(id = "i3", name = "Butter", quantity = 0L, lowStockThreshold = 5L, costPrice = 55.0)
        )
        val existingOrders = listOf(
            PurchaseOrder(
                id = "po1",
                poNumber = "PO-1001",
                status = PurchaseOrderStatus.DRAFT.name,
                items = listOf(PurchaseLineItem(itemId = "i1", name = "Milk", quantity = 19L, unitCost = 30.0))
            ),
            PurchaseOrder(
                id = "po2",
                poNumber = "PO-1002",
                status = PurchaseOrderStatus.SENT.name,
                items = listOf(PurchaseLineItem(itemId = "i2", name = "Bread", quantity = 18L, unitCost = 25.0))
            ),
            PurchaseOrder(
                id = "po3",
                poNumber = "PO-1003",
                status = PurchaseOrderStatus.RECEIVED.name,
                items = listOf(PurchaseLineItem(itemId = "i3", name = "Butter", quantity = 10L, unitCost = 55.0))
            )
        )

        val result = generateAutoPoDrafts(
            inventory = inventory,
            purchases = emptyList(),
            existingOrders = existingOrders,
            defaultTaxPercent = 0.0
        )

        assertEquals(3, result.totalLowStockCount)
        assertEquals(2, result.skippedOnOrderCount)
        assertEquals(1, result.draftableItemCount)
        assertEquals("Butter", result.groups.single().lines.single().name)
        assertEquals(1, countLowStockItemsNeedingPo(inventory, existingOrders))
    }

    @Test
    fun nextPoNumber_incrementsSequentiallyFromHighestExisting() {
        assertEquals("PO-1001", nextPoNumber(emptyList()))
        assertEquals("PO-1002", nextPoNumber(emptyList(), offset = 1))

        val existing = listOf(
            PurchaseOrder(poNumber = "PO-1005"),
            PurchaseOrder(poNumber = "po-1012"),
            PurchaseOrder(poNumber = "CUSTOM-99")
        )
        assertEquals("PO-1013", nextPoNumber(existing))
        assertEquals("PO-1015", nextPoNumber(existing, offset = 2))
    }

    @Test
    fun formatPurchaseOrderShareText_includesKeyOrderFields() {
        val po = PurchaseOrder(
            poNumber = "PO-1007",
            supplierName = "Metro Wholesale",
            supplierPhone = "9988776655",
            status = PurchaseOrderStatus.DRAFT.name,
            items = listOf(
                PurchaseLineItem(itemId = "i1", name = "Basmati Rice 5kg", quantity = 12L, unitCost = 450.0)
            ),
            subtotal = 5400.0,
            taxPercent = 5.0,
            taxAmount = 270.0,
            total = 5670.0,
            notes = "Morning delivery preferred",
            createdAt = Timestamp(1_700_000_000L, 0)
        )
        val settings = BusinessSettings(businessName = "Ledgerly Mart", currencySymbol = "₹")
        val text = formatPurchaseOrderShareText(po, settings)

        assertTrue(text.contains("PO-1007"))
        assertTrue(text.contains("Ledgerly Mart"))
        assertTrue(text.contains("Metro Wholesale"))
        assertTrue(text.contains("9988776655"))
        assertTrue(text.contains("Basmati Rice 5kg"))
        assertTrue(text.contains("Qty: 12"))
        assertTrue(text.contains("Tax (5.0%)"))
        assertTrue(text.contains("Morning delivery preferred"))
    }
}
