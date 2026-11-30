package com.tayyab.marketplace.engine

import com.tayyab.marketplace.data.AppSettings

/** Per-order cost model (paisa / basis points). */
data class CostModel(
    val cost: Long,
    val delivery: Long,
    val packaging: Long,
    val codFeeBp: Long,
    val returnRiskBp: Long,
    val other: Long = 0
) {
    companion object {
        fun of(cost: Long, s: AppSettings) = CostModel(cost, s.deliveryCost, s.packaging, s.codFeeBp, s.returnRiskBp)
    }
}

data class PriceOption(val key: String, val label: String, val price: Long, val profit: Long, val marginBp: Long, val note: String)

data class PricePlan(
    val cost: Long,
    val fixedCost: Long,
    val breakEven: Long,
    val minPrice: Long,
    val recommended: PriceOption,
    val options: List<PriceOption>,
    val marketLow: Long?,
    /** true when the recommended price is at or below the cheapest competitor. */
    val cheapest: Boolean,
    val note: String
)

/**
 * COD pricing maths.
 * profit(P) = P − COD% × P − (cost + delivery + packaging + other + returnRisk% × 2 × delivery)
 */
object Pricing {
    fun pct(amount: Long, bp: Long): Long = amount * bp / 10_000

    fun returnProvision(c: CostModel) = pct(c.delivery * 2, c.returnRiskBp)
    fun fixed(c: CostModel) = c.cost + c.delivery + c.packaging + c.other + returnProvision(c)
    fun profitAt(price: Long, c: CostModel) = price - pct(price, c.codFeeBp) - fixed(c)
    fun marginBp(price: Long, profit: Long) = if (price <= 0) 0 else profit * 10_000 / price

    fun priceForProfit(profit: Long, c: CostModel): Long {
        val d = 10_000 - c.codFeeBp
        if (d <= 0) return Long.MAX_VALUE / 4
        return ceilDiv((fixed(c) + profit) * 10_000, d)
    }

    fun priceForMargin(bp: Long, c: CostModel): Long {
        val d = 10_000 - c.codFeeBp - bp
        if (d <= 0) return Long.MAX_VALUE / 4
        return ceilDiv(fixed(c) * 10_000, d)
    }

    /** Round up to [step]; from Rs 1,000 end in …99 (24,999). */
    fun prettyUp(raw: Long, step: Long): Long {
        val s = step.coerceAtLeast(100)
        val up = ((raw + s - 1) / s) * s
        return if (up >= 100_000 && up - 100 >= raw) up - 100 else up
    }

    /** Round down to [step] and end in …99, never above [raw]. */
    fun prettyDown(raw: Long, step: Long): Long {
        val s = step.coerceAtLeast(100)
        val down = (raw / s) * s
        return if (down >= 100_000) down - 100 else down
    }

    fun plan(cost: Long, s: AppSettings, marketLow: Long?): PricePlan {
        val c = CostModel.of(cost, s)
        val be = priceForProfit(0, c)
        val minP = priceForProfit(s.minProfit, c)
        fun opt(key: String, label: String, p: Long, note: String): PriceOption {
            val pr = profitAt(p, c); return PriceOption(key, label, p, pr, marginBp(p, pr), note)
        }
        val target = prettyUp(maxOf(priceForMargin(s.targetMarginBp, c), minP), s.roundTo)
        val options: List<PriceOption>
        val rec: PriceOption
        val note: String
        if (marketLow != null && marketLow > 0) {
            val beat = prettyDown(marketLow - s.undercut, s.roundTo)
            if (beat >= minP) {
                rec = opt("BEST", "Best (sab se sasta)", minOf(beat, maxOf(target, beat)), "Market se ${com.tayyab.marketplace.core.Money.format(marketLow - beat)} kam — pehli nazar mein bikta hai")
                note = "Aap sab stores se saste hain aur profit bhi mehfooz hai."
            } else {
                rec = opt("BEST", "Best", prettyUp(minP, s.roundTo), "Minimum profit wali price")
                note = "Market (${com.tayyab.marketplace.core.Money.format(marketLow)}) itna sasta hai ke undercut par profit nahi bachta — service, delivery aur COD par bechein ya doosra product chunein."
            }
            val fast = opt("FAST", "Fast sale", maxOf(prettyUp(minP, s.roundTo), prettyDown(marketLow - s.undercut * 3, s.roundTo)), "Kam profit, jaldi sale")
            val prem = opt("PREMIUM", "Premium", maxOf(prettyDown(marketLow, s.roundTo), rec.price), "Market ke barabar — free delivery / gift ke sath")
            options = listOf(fast, rec, prem).distinctBy { it.price }.sortedBy { it.price }
        } else {
            rec = opt("BEST", "Best", target, "Target margin ${s.targetMarginBp / 100}%")
            note = "Competitor price nahi mili — margin ke hisab se."
            options = listOf(
                opt("FAST", "Fast sale", prettyUp(minP, s.roundTo), "Minimum profit"),
                rec,
                opt("PREMIUM", "Premium", prettyUp(priceForMargin(s.targetMarginBp * 3 / 2, c), s.roundTo), "Zyada margin")
            ).distinctBy { it.price }.sortedBy { it.price }
        }
        return PricePlan(cost, fixed(c), be, minP, rec, options, marketLow, marketLow == null || rec.price <= marketLow, note)
    }

    private fun ceilDiv(a: Long, b: Long) = if (a <= 0) 0 else (a + b - 1) / b
}

/** $700 / month style goal maths. */
object Goal {
    fun salesNeeded(targetPaisa: Long, profitPerSale: Long): Int =
        if (profitPerSale <= 0) Int.MAX_VALUE else ((targetPaisa + profitPerSale - 1) / profitPerSale).toInt()

    fun perDay(sales: Int, workDays: Int): Double = if (workDays <= 0) sales.toDouble() else sales.toDouble() / workDays
}
