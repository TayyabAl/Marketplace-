package com.tayyab.marketplace

import com.tayyab.marketplace.engine.CatalogReader
import com.tayyab.marketplace.engine.ModelCodes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntelTests {

    @Test fun modelCodesMatchAcrossStoreSpellings() {
        assertEquals(listOf("WF2542"), ModelCodes.extract("Westpoint Toaster WF - 2542"))
        assertEquals(listOf("WF2542"), ModelCodes.extract("Westpoint Toaster WF-2542"))
        assertTrue(ModelCodes.extract("Haier Microwave Oven (HMW - 20MPB)").contains("HMW20MPB"))
        assertTrue(ModelCodes.extract("Xiaomi LED 32\" 32A2025 (HD Android)").contains("32A2025"))
        val ac = ModelCodes.extract("Acson Split AC Inverter 1.5 Ton A5WMY20JR/A5LCY20CR")
        assertTrue(ac.contains("A5WMY20JR")); assertTrue(ac.contains("A5LCY20CR"))
    }

    @Test fun unitsAreNotModelCodes() {
        val c = ModelCodes.extract("Anex Kettle 1500W 1.7L 2 Year warranty 4K")
        assertFalse(c.contains("1500W")); assertFalse(c.contains("17L"))
        assertTrue(ModelCodes.extract("Philips Air Fryer").isEmpty())
    }

    @Test fun scoreSameModelHigh() {
        val a = "Westpoint Toaster WF - 2542"; val b = "Westpoint Toaster WF-2542"
        assertTrue(ModelCodes.score(a, ModelCodes.key(a), "Westpoint", b, ModelCodes.key(b), "Westpoint") >= 90)
        val c = "Westpoint Vacuum Cleaner WF-3469"
        assertTrue(ModelCodes.score(a, ModelCodes.key(a), "Westpoint", c, ModelCodes.key(c), "Westpoint") < 60)
    }

    @Test fun parsesShopifyProductsJson() {
        val json = """{"products":[{"id":1,"title":"Westpoint Toaster WF-2542","handle":"westpoint-toaster-wf-2542","vendor":"Westpoint","product_type":"Toaster",
            "variants":[{"price":"9000.00","compare_at_price":"11500.00","available":true}],"images":[{"src":"//cdn.shopify.com/a.jpg"}]},
            {"id":2,"title":"TCL LED 43S51K","handle":"tcl-43s51k","vendor":"TCL","variants":[{"price":"0.00","compare_at_price":null,"available":false}],"images":[]}]}"""
        val items = CatalogReader.parseShopify(json, "https://japanelectronics.com.pk")
        assertEquals(2, items.size)
        val t = items[0]
        assertEquals(900_000L, t.price)
        assertEquals(1_150_000L, t.oldPrice)
        assertEquals("https://japanelectronics.com.pk/products/westpoint-toaster-wf-2542", t.url)
        assertEquals("https:" + "//cdn.shopify.com/a.jpg", t.imageUrl)
        assertTrue(t.available)
        assertEquals(null, items[1].price)
        assertFalse(items[1].available)
    }

    @Test fun parsesWooStoreApi() {
        val json = """[{"id":55,"name":"Haier Fridge HRF-368","permalink":"https://umarelectronics.pk/product/haier-hrf-368/",
            "prices":{"price":"15999900","regular_price":"17000000","currency_minor_unit":2},"is_in_stock":true,"images":[{"src":"https://x/y.jpg"}]}]"""
        val items = CatalogReader.parseWoo(json)
        assertEquals(1, items.size)
        assertEquals(15_999_900L, items[0].price)
        assertEquals(17_000_000L, items[0].oldPrice)
        assertEquals("55", items[0].key)
    }

    @Test fun wooZeroDecimalCurrency() {
        val json = """[{"id":7,"name":"Kettle","permalink":"p","prices":{"price":"2500","regular_price":"2500","currency_minor_unit":0},"is_in_stock":false,"images":[]}]"""
        val i = CatalogReader.parseWoo(json)[0]
        assertEquals(250_000L, i.price)
        assertEquals(null, i.oldPrice)
        assertFalse(i.available)
    }

    @Test fun baseUrl() {
        assertEquals("https://japanelectronics.com.pk", CatalogReader.baseOf("japanelectronics.com.pk/collections/all"))
        assertEquals("https://www.umarelectronics.pk", CatalogReader.baseOf("https://www.umarelectronics.pk/"))
    }
}
