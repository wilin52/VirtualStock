package com.wilin.virtualstock.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class AppStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(): AppData {
        val raw = prefs.getString(KEY_DATA, null) ?: return AppData()
        return runCatching { decode(JSONObject(raw)) }.getOrElse { AppData() }
    }

    fun save(data: AppData) {
        prefs.edit().putString(KEY_DATA, encode(data).toString()).apply()
    }

    fun clear() {
        prefs.edit().remove(KEY_DATA).apply()
    }

    private fun encode(data: AppData): JSONObject = JSONObject().apply {
        put("version", 2)
        put("onboarded", data.onboarded)
        put("initialCapital", data.initialCapital)
        put("activeAccount", data.activeAccount.name)
        put("accounts", JSONObject().apply {
            put(AccountKind.MANUAL.name, encodeBook(data.manualBook))
            put(AccountKind.AI.name, encodeBook(data.aiBook))
        })
        put("watchlist", JSONArray(data.watchlist))
        put("autoConfigs", JSONArray().apply {
            data.autoConfigs.values.forEach { c ->
                put(JSONObject().apply {
                    put("code", c.code)
                    put("enabled", c.enabled)
                    put("budgetHkd", c.budgetHkd)
                    put("stopLossPct", c.stopLossPct)
                    put("takeProfitPct", c.takeProfitPct)
                    put("minConfidence", c.minConfidence)
                    put("minConfirmingFactors", c.minConfirmingFactors)
                    put("maxTradesPerDay", c.maxTradesPerDay)
                    put("allowOffHours", c.allowOffHours)
                })
            }
        })
        put("autoLogs", JSONArray().apply {
            data.autoLogs.take(150).forEach { l ->
                put(JSONObject().apply {
                    put("id", l.id)
                    put("code", l.code)
                    put("message", l.message)
                    put("timestamp", l.timestamp)
                    put("action", l.action)
                    put("tradeId", l.tradeId)
                    put("side", l.side?.name ?: "")
                    put("quantity", l.quantity)
                    put("price", l.price)
                    put("reason", l.reason)
                    put("signal", l.signal?.name ?: "")
                    put("confidence", l.confidence)
                    put("score", l.score)
                    put("model", l.model)
                    put("factorScores", JSONObject().apply {
                        l.factorScores.forEach { (key, value) -> put(key, value) }
                    })
                    put("availableFactors", JSONArray(l.availableFactors))
                })
            }
        })
        put("decisionSnapshots", JSONArray().apply {
            data.decisionSnapshots.takeLast(1200).forEach { snapshot ->
                put(JSONObject().apply {
                    put("code", snapshot.code)
                    put("timestamp", snapshot.timestamp)
                    put("quoteTimestamp", snapshot.quoteTimestamp)
                    put("price", snapshot.price)
                    put("isLive", snapshot.isLive)
                    put("signal", snapshot.signal.name)
                    put("score", snapshot.score)
                    put("confidence", snapshot.confidence)
                    put("model", snapshot.model)
                    put("factorScores", JSONObject().apply {
                        snapshot.factorScores.forEach { (key, value) -> put(key, value) }
                    })
                    put("dataQuality", snapshot.dataQuality)
                    put("availableFactors", JSONArray(snapshot.availableFactors))
                    put("budgetHkd", snapshot.budgetHkd)
                    put("lotSize", snapshot.lotSize)
                })
            }
        })
        put("aiSettings", JSONObject().apply {
            put("remoteEnabled", data.aiSettings.remoteEnabled)
            put("autoUseOnline", data.aiSettings.autoUseOnline)
            put("provider", data.aiSettings.provider)
            put("baseUrl", data.aiSettings.baseUrl)
            put("model", data.aiSettings.model)
            put("apiKey", data.aiSettings.apiKey)
            put("apiKeys", JSONObject().apply {
                data.aiSettings.apiKeys.forEach { (provider, key) -> put(provider, key) }
            })
            put("providerModels", JSONObject().apply {
                data.aiSettings.providerModels.forEach { (provider, model) -> put(provider, model) }
            })
            put("providerBaseUrls", JSONObject().apply {
                data.aiSettings.providerBaseUrls.forEach { (provider, baseUrl) -> put(provider, baseUrl) }
            })
        })
        put("autoRisk", JSONObject().apply {
            put("maxPositions", data.autoRisk.maxPositions)
            put("dailyLossLimitPct", data.autoRisk.dailyLossLimitPct)
            put("pauseAfterStops", data.autoRisk.pauseAfterStops)
        })
        put("createdAt", data.createdAt)
    }

    private fun encodeBook(book: AccountBook): JSONObject = JSONObject().apply {
        put("cash", book.cash)
        put("realizedPnl", book.realizedPnl)
        put("totalFees", book.totalFees)
        put("positions", JSONArray().apply {
            book.positions.values.forEach { p ->
                put(JSONObject().apply {
                    put("code", p.code)
                    put("name", p.name)
                    put("quantity", p.quantity)
                    put("avgCost", p.avgCost)
                })
            }
        })
        put("orders", JSONArray().apply {
            book.orders.forEach { o ->
                put(JSONObject().apply {
                    put("id", o.id)
                    put("code", o.code)
                    put("name", o.name)
                    put("side", o.side.name)
                    put("quantity", o.quantity)
                    put("price", o.price)
                    put("gross", o.gross)
                    put("fee", o.fee)
                    put("net", o.net)
                    put("timestamp", o.timestamp)
                    put("source", o.source.name)
                    put("note", o.note)
                    put("realizedPnl", o.realizedPnl)
                    put("costBasis", o.costBasis)
                })
            }
        })
        put("pendingOrders", JSONArray().apply {
            book.pendingOrders.forEach { o ->
                put(JSONObject().apply {
                    put("id", o.id)
                    put("code", o.code)
                    put("name", o.name)
                    put("side", o.side.name)
                    put("quantity", o.quantity)
                    put("limitPrice", o.limitPrice)
                    put("createdAt", o.createdAt)
                })
            }
        })
    }

    private fun decode(json: JSONObject): AppData {
        val capital = json.optDouble("initialCapital", 1_000_000.0).let {
            if (it.isNaN() || it <= 0.0) 1_000_000.0 else it
        }
        val accounts = mutableMapOf<AccountKind, AccountBook>()
        val accountsJson = json.optJSONObject("accounts")
        if (accountsJson != null) {
            for (kind in AccountKind.entries) {
                val book = accountsJson.optJSONObject(kind.name)
                if (book != null) accounts[kind] = decodeBook(book, capital)
            }
        }
        if (accounts.isEmpty()) {
            // Version 1 migration: the old single account becomes the manual account.
            accounts[AccountKind.MANUAL] = decodeLegacyBook(json, capital)
        }
        for (kind in AccountKind.entries) {
            if (accounts[kind] == null) accounts[kind] = AccountBook(cash = capital)
        }

        val watchlist = mutableListOf<String>()
        json.optJSONArray("watchlist")?.let { arr ->
            for (i in 0 until arr.length()) watchlist += arr.optString(i)
        }
        val autoConfigs = mutableMapOf<String, AutoTradeConfig>()
        json.optJSONArray("autoConfigs")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val c = AutoTradeConfig(
                    code = o.optString("code"),
                    enabled = o.optBoolean("enabled"),
                    budgetHkd = o.optDouble("budgetHkd", 200_000.0),
                    stopLossPct = o.optDouble("stopLossPct", 7.0),
                    takeProfitPct = o.optDouble("takeProfitPct", 14.0),
                    minConfidence = o.optInt("minConfidence", 62),
                    minConfirmingFactors = o.optInt("minConfirmingFactors", 0),
                    maxTradesPerDay = o.optInt("maxTradesPerDay", 6),
                    allowOffHours = o.optBoolean("allowOffHours", true)
                )
                if (c.code.isNotBlank()) autoConfigs[c.code] = c
            }
        }
        val autoLogs = mutableListOf<AutoTradeLog>()
        json.optJSONArray("autoLogs")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                autoLogs += AutoTradeLog(
                    id = o.optString("id"),
                    code = o.optString("code"),
                    message = o.optString("message"),
                    timestamp = o.optLong("timestamp"),
                    action = o.optString("action"),
                    tradeId = o.optString("tradeId"),
                    side = o.optString("side").takeIf { it.isNotBlank() }?.let {
                        runCatching { Side.valueOf(it) }.getOrNull()
                    },
                    quantity = o.optInt("quantity"),
                    price = o.optDouble("price", 0.0),
                    reason = o.optString("reason"),
                    signal = o.optString("signal").takeIf { it.isNotBlank() }?.let {
                        runCatching { Signal.valueOf(it) }.getOrNull()
                    },
                    confidence = o.optInt("confidence"),
                    score = o.optDouble("score", 0.0),
                    model = o.optString("model").ifBlank {
                        if (o.optString("action") in setOf("BUY", "SELL", "STOP", "TAKE")) "本地量化引擎" else ""
                    },
                    factorScores = o.optJSONObject("factorScores")?.let { factors ->
                        factors.keys().asSequence().mapNotNull { key ->
                            val value = factors.optDouble(key, Double.NaN)
                            key.takeIf { value.isFinite() }?.let { it to value }
                        }.toMap()
                    } ?: emptyMap(),
                    availableFactors = o.optJSONArray("availableFactors")?.let { factors ->
                        (0 until factors.length()).mapNotNull { index -> factors.optString(index).takeIf { it.isNotBlank() } }
                    } ?: emptyList()
                )
            }
        }
        val ai = json.optJSONObject("aiSettings")
        val decisionSnapshots = mutableListOf<AiDecisionSnapshot>()
        json.optJSONArray("decisionSnapshots")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val code = o.optString("code")
                val signal = runCatching { Signal.valueOf(o.optString("signal")) }.getOrNull()
                val factors = o.optJSONObject("factorScores")?.let { factorJson ->
                    factorJson.keys().asSequence().mapNotNull { key ->
                        val value = factorJson.optDouble(key, Double.NaN)
                        key.takeIf { value.isFinite() }?.let { it to value }
                    }.toMap()
                } ?: emptyMap()
                if (code.isNotBlank() && signal != null && o.optDouble("price", 0.0) > 0.0) {
                    decisionSnapshots += AiDecisionSnapshot(
                        code = code,
                        timestamp = o.optLong("timestamp"),
                        quoteTimestamp = o.optString("quoteTimestamp"),
                        price = o.optDouble("price"),
                        isLive = o.optBoolean("isLive"),
                        signal = signal,
                        score = o.optDouble("score", 0.0),
                        confidence = o.optInt("confidence"),
                        model = o.optString("model"),
                        factorScores = factors,
                        dataQuality = o.optString("dataQuality"),
                        availableFactors = o.optJSONArray("availableFactors")?.let { factorArray ->
                            (0 until factorArray.length()).mapNotNull { index ->
                                factorArray.optString(index).takeIf { it.isNotBlank() }
                            }
                        } ?: emptyList(),
                        budgetHkd = o.optDouble("budgetHkd", 0.0),
                        lotSize = o.optInt("lotSize", 0)
                    )
                }
            }
        }
        val activeProvider = AiProviders.from(ai?.optString("provider") ?: "deepseek").id
        val activeApiKey = ai?.optString("apiKey") ?: ""
        val savedApiKeys = ai?.optJSONObject("apiKeys")?.let { keys ->
            keys.keys().asSequence().mapNotNull { provider ->
                keys.optString(provider).takeIf { it.isNotBlank() }?.let { provider to it }
            }.toMap()
        }.orEmpty()
        val savedModels = ai?.optJSONObject("providerModels")?.let { models ->
            models.keys().asSequence().mapNotNull { provider ->
                models.optString(provider).takeIf { it.isNotBlank() }?.let { provider to it }
            }.toMap()
        }.orEmpty()
        val savedBaseUrls = ai?.optJSONObject("providerBaseUrls")?.let { baseUrls ->
            baseUrls.keys().asSequence().mapNotNull { provider ->
                baseUrls.optString(provider).takeIf { it.isNotBlank() }?.let { provider to it }
            }.toMap()
        }.orEmpty()
        val activeBaseUrl = ai?.optString("baseUrl")?.takeIf { it.isNotBlank() } ?: "https://api.deepseek.com/v1"
        val activeModel = ai?.optString("model")?.takeIf { it.isNotBlank() } ?: "deepseek-chat"
        val aiSettings = AiSettings(
            remoteEnabled = ai?.optBoolean("remoteEnabled") ?: false,
            autoUseOnline = ai?.optBoolean("autoUseOnline") ?: false,
            provider = activeProvider,
            baseUrl = activeBaseUrl,
            model = activeModel,
            apiKey = activeApiKey,
            apiKeys = savedApiKeys + (if (activeApiKey.isNotBlank()) mapOf(activeProvider to activeApiKey) else emptyMap()),
            providerModels = savedModels + mapOf(activeProvider to activeModel),
            providerBaseUrls = savedBaseUrls + mapOf(activeProvider to activeBaseUrl)
        )
        val riskJson = json.optJSONObject("autoRisk")
        val autoRisk = AutoRiskControl(
            maxPositions = riskJson?.optInt("maxPositions", 8) ?: 8,
            dailyLossLimitPct = riskJson?.optDouble("dailyLossLimitPct", 3.0) ?: 3.0,
            pauseAfterStops = riskJson?.optInt("pauseAfterStops", 2) ?: 2
        )
        val active = runCatching {
            AccountKind.valueOf(json.optString("activeAccount", AccountKind.MANUAL.name))
        }.getOrDefault(AccountKind.MANUAL)
        return AppData(
            onboarded = json.optBoolean("onboarded", false),
            initialCapital = capital,
            accounts = accounts,
            activeAccount = active,
            watchlist = if (watchlist.isEmpty()) StockCatalog.defaultWatchlist else watchlist,
            autoConfigs = autoConfigs,
            autoLogs = autoLogs,
            decisionSnapshots = decisionSnapshots.takeLast(1200),
            aiSettings = aiSettings,
            autoRisk = autoRisk,
            createdAt = json.optLong("createdAt", System.currentTimeMillis())
        )
    }

    private fun decodeBook(json: JSONObject, capital: Double): AccountBook {
        return AccountBook(
            cash = json.optDouble("cash", capital),
            positions = decodePositions(json.optJSONArray("positions")),
            orders = decodeOrders(json.optJSONArray("orders")),
            pendingOrders = decodePending(json.optJSONArray("pendingOrders")),
            realizedPnl = json.optDouble("realizedPnl", 0.0),
            totalFees = json.optDouble("totalFees", 0.0)
        )
    }

    private fun decodeLegacyBook(json: JSONObject, capital: Double): AccountBook {
        return AccountBook(
            cash = json.optDouble("cash", capital),
            positions = decodePositions(json.optJSONArray("positions")),
            orders = decodeOrders(json.optJSONArray("orders")),
            pendingOrders = decodePending(json.optJSONArray("pendingOrders")),
            realizedPnl = json.optDouble("realizedPnl", 0.0),
            totalFees = json.optDouble("totalFees", 0.0)
        )
    }

    private fun decodePositions(arr: JSONArray?): Map<String, Position> {
        val positions = mutableMapOf<String, Position>()
        arr?.let { array ->
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                val p = Position(
                    code = o.optString("code"),
                    name = o.optString("name"),
                    quantity = o.optInt("quantity"),
                    avgCost = o.optDouble("avgCost")
                )
                if (p.code.isNotBlank() && p.quantity > 0) positions[p.code] = p
            }
        }
        return positions
    }

    private fun decodeOrders(arr: JSONArray?): List<TradeRecord> {
        val orders = mutableListOf<TradeRecord>()
        arr?.let { array ->
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                orders += TradeRecord(
                    id = o.optString("id"),
                    code = o.optString("code"),
                    name = o.optString("name"),
                    side = runCatching { Side.valueOf(o.optString("side")) }.getOrDefault(Side.BUY),
                    quantity = o.optInt("quantity"),
                    price = o.optDouble("price"),
                    gross = o.optDouble("gross"),
                    fee = o.optDouble("fee"),
                    net = o.optDouble("net"),
                    timestamp = o.optLong("timestamp"),
                    source = runCatching { OrderSource.valueOf(o.optString("source")) }
                        .getOrDefault(OrderSource.MANUAL),
                    note = o.optString("note"),
                    realizedPnl = o.optDouble("realizedPnl", 0.0),
                    costBasis = o.optDouble("costBasis", 0.0)
                )
            }
        }
        return orders
    }

    private fun decodePending(arr: JSONArray?): List<PendingOrder> {
        val pending = mutableListOf<PendingOrder>()
        arr?.let { array ->
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                pending += PendingOrder(
                    id = o.optString("id"),
                    code = o.optString("code"),
                    name = o.optString("name"),
                    side = runCatching { Side.valueOf(o.optString("side")) }.getOrDefault(Side.BUY),
                    quantity = o.optInt("quantity"),
                    limitPrice = o.optDouble("limitPrice"),
                    createdAt = o.optLong("createdAt")
                )
            }
        }
        return pending
    }

    companion object {
        private const val PREFS = "virtual_stock_store"
        private const val KEY_DATA = "app_data"
    }
}
