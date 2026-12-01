package com.tayyab.marketplace

import com.tayyab.marketplace.data.ItemPrice
import com.tayyab.marketplace.data.ItemRow
import com.tayyab.marketplace.data.Platforms
import com.tayyab.marketplace.engine.TrendLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrendTests {
    private fun row(id: Long, store: Long, title: String, price: Long, role: String = "BOTH") = ItemRow(
        id, store, "S$store", role, title, "Westpoint", "Toaster", com.tayyab.marketplace.engine.ModelCodes.key(title), "u$id", "", price, null, null, true, 0, null, "SKU$id")

    @Test fun groupsSameModelAcrossStores() {
        val groups = TrendLibrary.build(listOf(row(1, 1, "Westpoint Toaster WF - 2542", 900_000), row(2, 2, "Westpoint Toaster WF-2542", 950_000), row(3, 1, "Anex Kettle AG-4040", 400_000)), emptyList(), emptyList())
        assertEquals(2, groups.size)
        val g = groups.first { it.key == "WF2542" }
        assertEquals(2, g.stores)
        assertEquals(900_000L, g.low?.price)
        assertEquals(950_000L, g.high?.price)
    }

    @Test fun keywordDropsModelCodes() {
        assertEquals("westpoint toaster", TrendLibrary.keywordOf("Westpoint Toaster WF-2542", "Westpoint"))
    }

    @Test fun priceTrendHighLow() {
        val day = 86_400_000L
        val t = TrendLibrary.trend(listOf(ItemPrice(1, 1, 1000, 0), ItemPrice(2, 2, 1200, day), ItemPrice(3, 1, 900, 2 * day), ItemPrice(4, 2, 950, 2 * day)))
        assertEquals(1200L, t.high?.price)
        assertEquals(900L, t.low?.price)
        assertEquals(3, t.points.size)
    }

    @Test fun platformsRoundTrip() {
        val m = mapOf(Platforms.WHATSAPP to (5L to ""), Platforms.ETSY to (7L to "https://etsy.com/x"))
        val back = Platforms.parse(Platforms.format(m))
        assertEquals(m, back)
        assertTrue(Platforms.parse("").isEmpty())
    }
}
