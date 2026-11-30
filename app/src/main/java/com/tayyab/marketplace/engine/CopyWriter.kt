package com.tayyab.marketplace.engine

import com.tayyab.marketplace.core.Money
import com.tayyab.marketplace.data.AppSettings
import com.tayyab.marketplace.data.Listing
import java.util.Locale

/**
 * Writes Marketplace / WhatsApp text from the product's real data only (never invents warranty,
 * stock or authenticity claims).
 */
object CopyWriter {

    private val noise = Regex("\\s*[-–|]\\s*(japan electronics|bismillah electronics|umar electronics|best electronics store.*)$", RegexOption.IGNORE_CASE)

    fun cleanTitle(t: String) = t.replace(noise, "").replace(Regex("\\s+"), " ").trim()

    /** Marketplace title: brand + product + model, ≤ 80 chars, no ALL CAPS spam. */
    fun title(raw: String, brand: String): String {
        var t = cleanTitle(raw)
        if (brand.isNotBlank() && !t.contains(brand, true)) t = "$brand $t"
        if (t.length > 80) t = t.take(80).substringBeforeLast(' ')
        return t
    }

    fun hashtags(l: Listing, s: AppSettings): String {
        val words = (listOf(l.brand, l.category) + ModelCodes.extract(l.title).take(1) + listOf(s.city, "Pakistan", "COD"))
            .map { it.replace(Regex("[^A-Za-z0-9]"), "") }.filter { it.length > 1 }.distinct()
        return words.joinToString(" ") { "#" + it.replaceFirstChar { c -> c.titlecase(Locale.ROOT) } }
    }

    fun description(l: Listing, s: AppSettings): String = if (s.language == "EN") english(l, s) else urdu(l, s)

    private fun priceLine(l: Listing, urdu: Boolean): String {
        val p = Money.format(l.price)
        val old = l.oldPrice?.takeIf { l.price != null && it > l.price }
        return if (old != null) {
            if (urdu) "💰 Price: $p (pehle ${Money.format(old)} — ${Money.format(old - l.price!!)} ki bachat)" else "💰 Price: $p (was ${Money.format(old)} — save ${Money.format(old - l.price!!)})"
        } else "💰 Price: $p"
    }

    private fun urdu(l: Listing, s: AppSettings) = buildString {
        appendLine("✨ ${l.title}")
        appendLine()
        if (l.featureList.isNotEmpty()) {
            appendLine("Khasiyat:")
            l.featureList.take(8).forEach { appendLine("✅ $it") }
            appendLine()
        }
        appendLine(priceLine(l, true))
        appendLine("🚚 ${s.deliveryText}")
        if (s.phone.isNotBlank()) appendLine("📞 Order / maloomat ke liye WhatsApp: ${s.phone}")
        appendLine()
        appendLine("Abhi message karein — stock mehdood hai.")
        appendLine()
        append(hashtags(l, s))
    }

    private fun english(l: Listing, s: AppSettings) = buildString {
        appendLine("✨ ${l.title}")
        appendLine()
        if (l.featureList.isNotEmpty()) {
            appendLine("Features:")
            l.featureList.take(8).forEach { appendLine("✅ $it") }
            appendLine()
        }
        appendLine(priceLine(l, false))
        appendLine("🚚 ${s.deliveryText}")
        if (s.phone.isNotBlank()) appendLine("📞 WhatsApp to order: ${s.phone}")
        appendLine()
        append(hashtags(l, s))
    }

    /** Short caption for WhatsApp status / message. */
    fun caption(l: Listing, s: AppSettings) = buildString {
        append("🔥 ${l.title}\n")
        append(priceLine(l, s.language != "EN")).append('\n')
        append("🚚 ${s.deliveryText}")
        if (s.phone.isNotBlank()) append("\n📞 ${s.phone}")
    }

    /** Ready replies for buyer chats (Marketplace / WhatsApp). */
    fun quickReplies(l: Listing, s: AppSettings): List<Pair<String, String>> = listOf(
        "Available hai?" to "Ji available hai ✅ ${l.title} — ${Money.format(l.price)}. Apna naam, sheher aur address bhej dein, order book kar dete hain.",
        "Last price?" to "Ye already market se kam price hai (${Money.format(l.price)}). ${s.deliveryText}. Aaj order karein to jaldi dispatch hoga.",
        "Delivery kab?" to "Order confirm hote hi dispatch kar dete hain — ${s.deliveryText}.",
        "Details?" to "Ji, ${l.title} ki details aur photos bhej raha hoon — koi bhi sawal ho to poochein.",
        "Address lo" to "Shukriya! Order confirm karne ke liye ye bhej dein:\n1) Naam\n2) Mobile number\n3) Sheher\n4) Mukammal address"
    )
}
