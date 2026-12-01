package com.tayyab.marketplace.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/** All business settings. Money in paisa, percentages in basis points (100 bp = 1%). */
data class AppSettings(
    val onboarded: Boolean = false,
    val businessName: String = "Tayyab Store",
    val phone: String = "",
    val city: String = "Islamabad",
    val deliveryText: String = "Poore Pakistan mein Cash on Delivery",
    // Goal
    val targetUsd: Int = 700,
    val usdRate: Long = 280,            // PKR per USD (edit in Settings)
    val workDays: Int = 26,
    // Costs per order
    val deliveryCost: Long = 30_000,    // Rs 300
    val packaging: Long = 5_000,        // Rs 50
    val codFeeBp: Long = 400,           // 4%
    val returnRiskBp: Long = 1_000,     // 10% of COD parcels come back
    val minProfit: Long = 80_000,       // Rs 800
    val targetMarginBp: Long = 1_200,   // 12%
    val undercut: Long = 20_000,        // Rs 200 below the cheapest competitor
    val roundTo: Long = 10_000,         // Rs 100
    // Hunting
    val maxItemPrice: Long = 15_000_000, // Rs 150,000 — above this COD risk is too high
    val minItemPrice: Long = 150_000,    // Rs 1,500
    val seeds: String = "air fryer, heater, geyser, blender, iron, kettle, vacuum cleaner, LED TV, microwave, water dispenser",
    val syncHours: Int = 6,
    val posterTemplate: String = "blue_gold",
    val language: String = "UR",        // listing text: UR (Roman Urdu) / EN
    val waBusiness: Boolean = true      // share to WhatsApp Business first
) {
    val targetPkrPaisa: Long get() = targetUsd.toLong() * usdRate * 100
    val seedList: List<String> get() = seeds.split(',').map { it.trim() }.filter { it.isNotEmpty() }
}

class SettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("m360_settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppSettings> = _state.asStateFlow()
    val current: AppSettings get() = _state.value

    private fun load(): AppSettings {
        val raw = prefs.getString("json", null) ?: return AppSettings()
        return runCatching {
            val o = JSONObject(raw); val d = AppSettings()
            AppSettings(
                onboarded = o.optBoolean("onboarded", d.onboarded),
                businessName = o.optString("businessName", d.businessName),
                phone = o.optString("phone", d.phone),
                city = o.optString("city", d.city),
                deliveryText = o.optString("deliveryText", d.deliveryText),
                targetUsd = o.optInt("targetUsd", d.targetUsd),
                usdRate = o.optLong("usdRate", d.usdRate),
                workDays = o.optInt("workDays", d.workDays),
                deliveryCost = o.optLong("deliveryCost", d.deliveryCost),
                packaging = o.optLong("packaging", d.packaging),
                codFeeBp = o.optLong("codFeeBp", d.codFeeBp),
                returnRiskBp = o.optLong("returnRiskBp", d.returnRiskBp),
                minProfit = o.optLong("minProfit", d.minProfit),
                targetMarginBp = o.optLong("targetMarginBp", d.targetMarginBp),
                undercut = o.optLong("undercut", d.undercut),
                roundTo = o.optLong("roundTo", d.roundTo),
                maxItemPrice = o.optLong("maxItemPrice", d.maxItemPrice),
                minItemPrice = o.optLong("minItemPrice", d.minItemPrice),
                seeds = o.optString("seeds", d.seeds),
                syncHours = o.optInt("syncHours", d.syncHours),
                posterTemplate = o.optString("posterTemplate", d.posterTemplate),
                language = o.optString("language", d.language),
                waBusiness = o.optBoolean("waBusiness", d.waBusiness)
            )
        }.getOrElse { AppSettings() }
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        val s = transform(_state.value)
        val o = JSONObject()
            .put("onboarded", s.onboarded).put("businessName", s.businessName).put("phone", s.phone).put("city", s.city)
            .put("deliveryText", s.deliveryText).put("targetUsd", s.targetUsd).put("usdRate", s.usdRate).put("workDays", s.workDays)
            .put("deliveryCost", s.deliveryCost).put("packaging", s.packaging).put("codFeeBp", s.codFeeBp).put("returnRiskBp", s.returnRiskBp)
            .put("minProfit", s.minProfit).put("targetMarginBp", s.targetMarginBp).put("undercut", s.undercut).put("roundTo", s.roundTo)
            .put("maxItemPrice", s.maxItemPrice).put("minItemPrice", s.minItemPrice).put("seeds", s.seeds).put("syncHours", s.syncHours)
            .put("posterTemplate", s.posterTemplate).put("language", s.language).put("waBusiness", s.waBusiness)
        prefs.edit().putString("json", o.toString()).apply()
        _state.value = s
    }

    @Synchronized
    fun nextSeq(key: String): Long {
        val n = prefs.getLong(key, 0L) + 1
        prefs.edit().putLong(key, n).commit()
        return n
    }
}
