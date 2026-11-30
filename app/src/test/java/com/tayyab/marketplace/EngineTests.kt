package com.tayyab.marketplace

import com.tayyab.marketplace.data.AppSettings
import com.tayyab.marketplace.data.Listing
import com.tayyab.marketplace.data.Repo
import com.tayyab.marketplace.engine.CostModel
import com.tayyab.marketplace.engine.Goal
import com.tayyab.marketplace.engine.GoogleSuggest
import com.tayyab.marketplace.engine.GoogleTrends
import com.tayyab.marketplace.engine.Pricing
import com.tayyab.marketplace.engine.Readiness
import com.tayyab.marketplace.engine.matchesKeyword
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineTests {
    private val s = AppSettings()

    @Test fun profitMathsIsConsistent() {
        val c = CostModel.of(2_000_000, s) // Rs 20,000 cost
        val p = Pricing.priceForProfit(s.minProfit, c)
        assertTrue(Pricing.profitAt(p, c) >= s.minProfit)
        assertTrue(Pricing.profitAt(p - 200, c) < s.minProfit)
    }

    @Test fun planBeatsMarketWhenProfitable() {
        val plan = Pricing.plan(2_000_000, s, 2_600_000) // cost 20k, cheapest competitor 26k
        assertTrue(plan.cheapest)
        assertTrue(plan.recommended.price < 2_600_000)
        assertTrue(plan.recommended.profit >= s.minProfit)
    }

    @Test fun planWarnsWhenMarketTooCheap() {
        val plan = Pricing.plan(2_000_000, s, 2_000_000)
        assertFalse(plan.cheapest)
        assertTrue(plan.recommended.profit >= s.minProfit)
    }

    @Test fun prettyPrices() {
        assertEquals(2_489_900L, Pricing.prettyUp(2_481_234, 10_000))
        assertEquals(2_479_900L, Pricing.prettyDown(2_481_234, 10_000))
    }

    @Test fun goalSales() {
        val target = AppSettings(targetUsd = 700, usdRate = 280).targetPkrPaisa
        assertEquals(19_600_000L, target)
        assertEquals(98, Goal.salesNeeded(target, 200_000))
    }

    @Test fun trendsRss() {
        val xml = """<rss><channel><item><title>air fryer</title><ht:approx_traffic>20K+</ht:approx_traffic>
            <ht:news_item><ht:news_item_title><![CDATA[Best air fryers &amp; deals]]></ht:news_item_title></ht:news_item></item>
            <item><title>PSL final</title><ht:approx_traffic>500K+</ht:approx_traffic></item></channel></rss>"""
        val t = GoogleTrends.parse(xml)
        assertEquals(2, t.size)
        assertEquals("air fryer", t[0].title)
        assertEquals(20_000, t[0].trafficNum)
        assertEquals("Best air fryers & deals", t[0].news[0])
    }

    @Test fun suggestParse() {
        val list = GoogleSuggest.parse("""["air fryer",["air fryer price in pakistan","air fryer daraz","air fryer recipes"]]""")
        assertEquals(3, list.size)
        assertTrue(GoogleSuggest.intentScore("air fryer", list) > 40)
    }

    @Test fun keywordMatch() {
        assertTrue(matchesKeyword("Westpoint Room Heater WF-5254", "room heater"))
        assertFalse(matchesKeyword("Westpoint Toaster", "room heater"))
    }

    @Test fun adDates() {
        assertNotNull(Repo.parseStarted("12 Nov 2026"))
        assertNotNull(Repo.parseStarted("Nov 12, 2026"))
    }

    @Test fun readinessRewardsCompleteListing() {
        val now = System.currentTimeMillis()
        val bare = Listing(code = "M1", title = "Heater")
        val full = Listing(code = "M2", title = "Westpoint Room Heater WF-5254 2000W", brand = "Westpoint", images = "a\nb\nc", price = 1_500_000, cost = 1_100_000,
            marketLow = 1_600_000, description = "x".repeat(300), videoFile = "/v.mp4", demandScore = 80, waPostedAt = now, fbPostedAt = now)
        assertTrue(Readiness.score(Readiness.check(bare, s)) < 30)
        assertEquals(100, Readiness.score(Readiness.check(full, s)))
    }
}
