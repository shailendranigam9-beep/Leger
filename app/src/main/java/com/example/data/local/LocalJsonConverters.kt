package com.example.data.local

import com.example.data.BillLineItem
import com.example.data.PurchaseLineItem
import com.google.firebase.Timestamp
import org.json.JSONArray
import org.json.JSONObject
import java.util.Date

internal fun Long?.toTimestampOrNull(): Timestamp? =
    this?.let { Timestamp(Date(it)) }

internal fun encodeBillLineItems(items: List<BillLineItem>): String {
    val array = JSONArray()
    items.forEach { item ->
        array.put(
            JSONObject().apply {
                put("itemId", item.itemId)
                put("name", item.name)
                put("quantity", item.quantity)
                put("unitPrice", item.unitPrice)
            }
        )
    }
    return array.toString()
}

internal fun decodeBillLineItems(raw: String): List<BillLineItem> {
    if (raw.isBlank()) return emptyList()
    return try {
        val array = JSONArray(raw)
        buildList(array.length()) {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                add(
                    BillLineItem(
                        itemId = obj.optString("itemId", ""),
                        name = obj.optString("name", ""),
                        quantity = obj.optLong("quantity", 1L),
                        unitPrice = obj.optDouble("unitPrice", 0.0).takeIf(Double::isFinite) ?: 0.0
                    )
                )
            }
        }
    } catch (_: Exception) {
        emptyList()
    }
}

internal fun encodePurchaseLineItems(items: List<PurchaseLineItem>): String {
    val array = JSONArray()
    items.forEach { item ->
        array.put(
            JSONObject().apply {
                put("itemId", item.itemId)
                put("name", item.name)
                put("quantity", item.quantity)
                put("unitCost", item.unitCost)
            }
        )
    }
    return array.toString()
}

internal fun decodePurchaseLineItems(raw: String): List<PurchaseLineItem> {
    if (raw.isBlank()) return emptyList()
    return try {
        val array = JSONArray(raw)
        buildList(array.length()) {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                add(
                    PurchaseLineItem(
                        itemId = obj.optString("itemId", ""),
                        name = obj.optString("name", ""),
                        quantity = obj.optLong("quantity", 1L),
                        unitCost = obj.optDouble("unitCost", 0.0).takeIf(Double::isFinite) ?: 0.0
                    )
                )
            }
        }
    } catch (_: Exception) {
        emptyList()
    }
}
