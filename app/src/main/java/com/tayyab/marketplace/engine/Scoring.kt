package com.tayyab.marketplace.engine

import com.tayyab.marketplace.core.Money
import com.tayyab.marketplace.data.Ad
import com.tayyab.marketplace.data.AppSettings
import com.tayyab.marketplace.data.ItemRow
import com.tayyab.marketplace.data.Listing
import com.tayyab.marketplace.data.Signal
import com.tayyab.marketplace.data.SignalSource

data class Check(val label: String, val ok: Boolean, val hint: String = "", val points: Int = 0)

/** One product I could sell without buying stock first. */
data class Opportunity(
    val item: ItemRow,
    /** Same product at other stores (cheapest first). */
    val market: List<ItemRow>,
    val plan: PricePlan,
    val demand: Int,
    val demandWhy: List<String>,
    val adCount: Int,
    val maxAdDays: Int,
    val score: Int,
    val parts: List<Pair<String, Int>>,
    val checks: List<Check>,
    val salesForGoal: Int
) {
    val profit get() = plan.recommended.profit
    val price get() = plan.recommended.price
    val zeroRisk get() = checks.all { it.ok }
    val grade get() = when { score >= 80 -> "A+"; score >= 70 -> "A"; score >= 60 -> "B"; score >= 45 -> "C"; else -> "D" }
}

object OpportunityEngine {

    /**
     * Score 0..100 = demand 35 + profit 30 + competition 15 + supplier 10 + ads/season 10.
     * Zero-investment rules: in stock at the supplier, price inside the COD-safe range, profit ≥ minimum.
     */
    fun evaluate(item: ItemRow, sameModel: List<ItemRow>, signals: List<Signal>, ads: List<Ad>, s: AppSettings): Opportunity? {
        val cost = item.price ?: return null
        val market = sameModel.filter { it.storeId != item.storeId && it.available && it.price != null }.sortedBy { it.price }
        val marketLow = market.firstOrNull()?.price
        // A discounted item at the supplier: its own "compare at" price is a fair market reference too
        val reference = listOfNotNull(marketLow, item.oldPrice?.takeIf { it > cost }).minOrNull()
        val plan = Pricing.plan(cost, s, reference)

        // ---- demand ----
        val why = mutableListOf<String>()
        var demand = 0
        signals.filter { matchesKeyword(item.title, it.keyword) }.sortedByDescending { it.score }.take(3).forEach { sig ->
            if (demand == 0) demand = sig.score else demand = minOf(100, demand + sig.score / 5)
            why += "${SignalSource.label(sig.source)}: ${sig.keyword}"
        }
        val codes = ModelCodes.strong(item.modelKey.split(' ').filter { it.isNotBlank() })
        val myAds = ads.filter { a ->
            (codes.isNotEmpty() && codes.any { a.modelKey.contains(it) }) || (a.matchedItemId != null && a.matchedItemId == item.id)
        }
        val maxDays = myAds.maxOfOrNull { it.daysRunning } ?: 0
        if (myAds.isNotEmpty()) {
            why += "${myAds.size} FB ads chal rahe" + if (maxDays > 0) " (sab se purana $maxDays din)" else ""
            demand = minOf(100, demand + 15 + minOf(20, maxDays))
        }
        if (market.size >= 2) { demand = minOf(100, demand + 10); why += "${market.size + 1} stores bech rahe — sabit demand" }
        if (item.discountPct >= 10) why += "Supplier par ${item.discountPct}% sale"

        // ---- parts ----
        val demandPts = demand * 35 / 100
        val profit = plan.recommended.profit
        val profitPts = when {
            profit <= 0 -> 0
            profit >= s.minProfit * 3 -> 30
            else -> (profit * 30 / (s.minProfit * 3)).toInt()
        }
        val compPts = when {
            marketLow == null -> 6                       // nobody else lists it — unknown
            plan.cheapest && profit >= s.minProfit -> 15 // I can be the cheapest and still earn
            plan.cheapest -> 10
            else -> 3
        }
        val supplierPts = (if (item.available) 6 else 0) + (if (item.discountPct >= 5) 4 else 0)
        val seasonPts = when {
            maxDays >= 14 -> 10
            signals.any { it.source == SignalSource.SEASON && matchesKeyword(item.title, it.keyword) } -> 8
            myAds.isNotEmpty() -> 6
            else -> 0
        }
        val score = (demandPts + profitPts + compPts + supplierPts + seasonPts).coerceIn(0, 100)

        val checks = listOf(
            Check("Supplier ke paas stock", item.available, "Out of stock — order na lein", 0),
            Check("COD-safe price range", cost in s.minItemPrice..s.maxItemPrice,
                if (cost > s.maxItemPrice) "Mehngi cheez — customer se advance lein" else "Bohat sasti — delivery kharcha profit kha jata hai"),
            Check("Profit ${Money.format(s.minProfit)}+ per sale", profit >= s.minProfit, "Profit kam hai"),
            Check("Market se sasta ya barabar", plan.cheapest, "Competitor sasta hai — service / delivery par bechein")
        )
        return Opportunity(
            item, market, plan, demand, why, myAds.size, maxDays, score,
            listOf("Demand" to demandPts, "Profit" to profitPts, "Competition" to compPts, "Supplier" to supplierPts, "Ads/Season" to seasonPts),
            checks, Goal.salesNeeded(s.targetPkrPaisa, profit)
        )
    }
}

/** How ready a listing is to sell on its first post. Not a guarantee — a checklist of what wins. */
object Readiness {
    fun check(l: Listing, s: AppSettings): List<Check> {
        val profit = if (l.price != null && l.cost != null) Pricing.profitAt(l.price, CostModel.of(l.cost, s)) else null
        val week = 7L * 86_400_000
        val now = System.currentTimeMillis()
        return listOf(
            Check("3+ saaf photos", l.imageList.size >= 3, "Supplier / gallery se aur photos lagayein", 15),
            Check("Market se sasti ya barabar price", l.price != null && (l.marketLow == null || l.price <= l.marketLow), "Price Lab mein \"Best\" price lagayein", 20),
            Check("Profit mehfooz", profit != null && profit >= s.minProfit, "Cost aur price check karein", 10),
            Check("Title: brand + model + feature", l.title.length in 25..90 && (l.brand.isNotBlank() || ModelCodes.extract(l.title).isNotEmpty()), "Copywriter se title banayein", 10),
            Check("Detailed description (COD, delivery)", l.description.length >= 250, "Copywriter se description banayein", 10),
            Check("Video ad bana hai", l.videoFile.isNotBlank(), "Studio → Video", 10),
            Check("Demand sabit (score 50+)", l.demandScore >= 50, "Hunt se trending product chunein", 15),
            Check("WhatsApp + Marketplace dono par", l.waPostedAt != null && l.fbPostedAt != null, "Dono jagah post karein", 5),
            Check("Pichle 7 din mein post / renew", listOfNotNull(l.waPostedAt, l.fbPostedAt).any { now - it < week }, "Dobara post karein — naye buyers tak jata hai", 5)
        )
    }

    fun score(checks: List<Check>) = checks.filter { it.ok }.sumOf { it.points }
}
