package com.wilin.virtualstock.ai

import com.wilin.virtualstock.data.AutoTradeConfig
import com.wilin.virtualstock.data.QaMode
import java.util.Locale
import org.json.JSONObject

data class QaConfigChange(
    val code: String,
    val name: String,
    val before: AutoTradeConfig,
    val after: AutoTradeConfig
)

data class QaOptimizationPlan(
    val explanation: String,
    val changes: List<QaConfigChange>,
    val source: QaMode
)

/**
 * Deterministic strategy optimiser used by the local Q&A and as the safe
 * fallback for the optional online optimiser. An LLM may propose values, but
 * every proposal is validated here and the user still has to confirm it.
 */
object QaOptimizer {

    private val directWords = listOf(
        "优化", "调参", "调整参数", "修改参数", "修改策略", "调整策略", "改进策略", "帮我修改",
        "帮我调整", "帮我改", "多因子", "同向因子", "因子确认", "增加因子", "设置建议", "参数建议",
        "修改一下", "改一下", "调整一下", "帮我设置"
    )
    private val actionWords = listOf(
        "提高", "降低", "调高", "调低", "调大", "调小", "增加", "减少", "关闭", "开启",
        "打开", "调整", "修改", "设置", "改成", "设为", "调一下", "调一调"
    )
    private val parameterWords = listOf(
        "策略", "参数", "置信", "因子", "预算", "止损", "止盈", "次数", "休市", "盘后", "仓位"
    )

    fun isOptimizationRequest(question: String): Boolean {
        val isWhyQuestion = listOf("为什么", "为何", "是什么", "什么意思", "怎么理解").any { question.contains(it) }
        val isExplicitChange = listOf("帮我", "优化", "修改", "调整", "调高", "调低", "提高", "降低", "设置").any { question.contains(it) }
        if (isWhyQuestion && !isExplicitChange) return false
        if (directWords.any { question.contains(it) }) return true
        if (actionWords.any { question.contains(it) } && parameterWords.any { question.contains(it) }) return true
        return question.contains("帮我") && question.contains("改")
    }

    fun localPlan(question: String, ctx: QaContext): QaOptimizationPlan {
        val explicitCode = QaEngine.mentionedCode(question, ctx.data)
        val targetsAll = listOf("全部", "所有", "每只", "每个策略", "所有策略").any { question.contains(it) }
        val allEnabled = ctx.data.autoConfigs.values.filter { it.enabled }
        val activeCodes = (ctx.data.aiBook.positions.keys + ctx.data.aiBook.orders
            .filter { it.source in setOf(com.wilin.virtualstock.data.OrderSource.AUTO, com.wilin.virtualstock.data.OrderSource.STOP_LOSS, com.wilin.virtualstock.data.OrderSource.TAKE_PROFIT) }
            .sortedByDescending { it.timestamp }
            .take(5)
            .map { it.code }).distinct()
        val active = activeCodes.mapNotNull { ctx.data.autoConfigs[it] }.filter { it.enabled }
        val targets: List<AutoTradeConfig> = when {
            explicitCode != null -> listOfNotNull(ctx.data.autoConfigs[explicitCode])
            targetsAll -> allEnabled
            active.isNotEmpty() -> active
            else -> emptyList()
        }
        if (targets.isEmpty()) {
            val why = when {
                explicitCode != null -> "${QaEngine.nameOf(explicitCode)} 还没有自动策略配置。"
                else -> "当前没有可用的自动策略或近期自动成交样本，暂时没有依据给出参数修改。"
            }
            return QaOptimizationPlan("$why\n\n可以先在“自动”页面配置策略，或给我更多交易样本。", emptyList(), QaMode.LOCAL)
        }
        val wantsMulti = listOf("多因子", "同向因子", "因子确认", "增加因子").any { question.contains(it) }
        val wantsConfidence = listOf("信号强度", "置信度", "提高置信", "最低置信").any { question.contains(it) }
        val wantsFewerTrades = listOf("频繁", "交易太多", "减少交易", "每日次数", "日内次数").any { question.contains(it) }
        val wantsNoOffHours = listOf("休市", "盘后", "非交易时段").any { question.contains(it) }
        val generic = listOf("优化", "调参", "帮我修改", "帮我改", "修改策略", "调整策略", "改进策略", "帮我调整", "整体调整", "全面优化").any { question.contains(it) }

        val changes = targets.mapNotNull { before ->
            val after = before.copy(
                minConfidence = if (generic || wantsConfidence) maxOf(before.minConfidence, 70) else before.minConfidence,
                minConfirmingFactors = if (generic || wantsMulti) maxOf(before.minConfirmingFactors, 2) else before.minConfirmingFactors,
                maxTradesPerDay = if (generic || wantsFewerTrades) minOf(before.maxTradesPerDay, 3) else before.maxTradesPerDay,
                allowOffHours = if (generic || wantsNoOffHours) false else before.allowOffHours
            )
            if (after != before) QaConfigChange(before.code, QaEngine.nameOf(before.code), before, after) else null
        }
        val explanation = buildString {
            val r = ctx.review
            append("当前 AI 自动账户共 ${r.autoTrades} 笔自动成交、${r.closedTrades} 笔已平仓")
            if (r.closedTrades > 0) append("，胜率 ${String.format(Locale.US, "%.1f", r.winRatePct)}%")
            append("，已实现 ${String.format(Locale.US, "%+,.2f", r.realizedPnl)}，浮动 ${String.format(Locale.US, "%+,.2f", r.openPnl)}，累计费用 ${String.format(Locale.US, "%,.2f", r.totalFees)}。\n\n")
            if (changes.isEmpty()) {
                append("这些策略已经满足当前保守参数，暂时没有可应用的修改。")
            } else {
                append("根据当前样本和你的要求，我建议对以下策略做更保守的调整：\n")
                changes.forEach { change ->
                    append("• ${change.name} ${change.code}：${changeDescriptions(change).joinToString("，")}\n")
                }
                append("\n这只会调整 AI 自动账户的模拟策略参数，不会立即下单；应用后从下一次自动评估开始生效。当前样本仍然很少，无法保证收益。")
            }
        }
        return QaOptimizationPlan(explanation, changes, QaMode.LOCAL)
    }

    fun changeDescriptions(change: QaConfigChange): List<String> {
        val a = change.before
        val b = change.after
        val out = mutableListOf<String>()
        if (a.minConfidence != b.minConfidence) out += "最低信号强度 ${a.minConfidence}/100 → ${b.minConfidence}/100"
        if (a.minConfirmingFactors != b.minConfirmingFactors) out += "同向因子 ${a.minConfirmingFactors} → ${b.minConfirmingFactors} 个"
        if (a.maxTradesPerDay != b.maxTradesPerDay) out += "每日自动成交 ${a.maxTradesPerDay} → ${b.maxTradesPerDay} 次"
        if (a.allowOffHours != b.allowOffHours) out += "休市演练 ${if (a.allowOffHours) "开" else "关"} → ${if (b.allowOffHours) "开" else "关"}"
        if (a.budgetHkd != b.budgetHkd) out += "单次预算 ${money(a.budgetHkd)} → ${money(b.budgetHkd)}"
        if (a.stopLossPct != b.stopLossPct) out += "止损 ${fmtPct(a.stopLossPct)} → ${fmtPct(b.stopLossPct)}"
        if (a.takeProfitPct != b.takeProfitPct) out += "止盈 ${fmtPct(a.takeProfitPct)} → ${fmtPct(b.takeProfitPct)}"
        return out
    }

    fun remoteSystemPrompt(ctx: QaContext): String = buildString {
        appendLine("你是港股模拟盘的策略优化助手。你只能处理模拟自动策略，不能提供实盘交易指令。")
        appendLine("可以使用用户的问题和对话历史，但只能修改上下文里已有的股票自动策略；不能新增股票，不能启用/停用策略。")
        appendLine("允许调整的字段和范围：")
        appendLine("- minConfidence：50 到 90（整数）")
        appendLine("- minConfirmingFactors：0 到 4（整数；0 表示不额外要求，2 表示至少两个同向因子达到 0.15 才允许信号交易）")
        appendLine("- maxTradesPerDay：1 到 10（整数）")
        appendLine("- allowOffHours：true 或 false")
        appendLine("- budgetHkd：20000 到 1000000")
        appendLine("- stopLossPct：2 到 20")
        appendLine("- takeProfitPct：5 到 50")
        appendLine("只输出需要修改的字段；如果某字段不变就不要输出。样本不足或不能确定时 changes 为空。")
        appendLine("这是模拟盘，可以明确提出模拟策略的优化建议；但不要声称你已经修改，应用会展示给用户确认的“应用”按钮。")
        appendLine("只返回单个 JSON 对象，不要 Markdown，不要代码围栏。格式：")
        appendLine("""{"explanation":"中文解释，说明依据和风险，不超过220字","changes":[{"code":"00728","minConfidence":70,"minConfirmingFactors":2}]}""")
        appendLine()
        appendLine("本地模型规则（用于判断参数）：")
        appendLine("综合分 = 0.17×动量 + 0.18×主动买卖 + 0.16×技术 + 0.16×美债利率 + 0.07×美元 + 0.10×中国政策 + 0.10×个股资讯 + 0.06×SFC淡仓。")
        appendLine("综合分 ≥ +0.18 为偏多，≤ -0.18 为偏空，否则观望。当前信号强度由综合分换算，不是赚钱概率。")
        appendLine("自动策略买入要求：空仓 + 偏多 + 信号强度 ≥ minConfidence + 同向因子数 ≥ minConfirmingFactors。")
        appendLine("自动信号卖出要求：持仓 + 偏空 + 信号强度 ≥ minConfidence + 同向因子数 ≥ minConfirmingFactors；止损和止盈优先。")
        appendLine()
        appendLine("【当前模拟账户上下文】")
        append(QaEngine.buildContext(ctx))
    }

    /**
     * Validate an online model's JSON proposal. All ranges and stock codes are
     * checked locally; absent/unknown fields are ignored.
     */
    fun parseRemote(raw: String, ctx: QaContext): QaOptimizationPlan? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val root = runCatching { JSONObject(raw.substring(start, end + 1)) }.getOrNull() ?: return null
        val explanation = root.optString("explanation").trim()
        val array = root.optJSONArray("changes") ?: return null
        val changes = mutableListOf<QaConfigChange>()
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            val code = o.optString("code").trim()
            val before = ctx.data.autoConfigs[code] ?: continue
            if (!before.enabled) continue
            var after = before
            if (o.has("minConfidence")) {
                after = after.copy(minConfidence = o.optInt("minConfidence", after.minConfidence).coerceIn(50, 90))
            }
            if (o.has("minConfirmingFactors")) {
                after = after.copy(minConfirmingFactors = o.optInt("minConfirmingFactors", after.minConfirmingFactors).coerceIn(0, 4))
            }
            if (o.has("maxTradesPerDay")) {
                after = after.copy(maxTradesPerDay = o.optInt("maxTradesPerDay", after.maxTradesPerDay).coerceIn(1, 10))
            }
            if (o.has("allowOffHours")) {
                after = after.copy(allowOffHours = o.optBoolean("allowOffHours", after.allowOffHours))
            }
            if (o.has("budgetHkd")) {
                after = after.copy(budgetHkd = (o.optDouble("budgetHkd", after.budgetHkd).coerceIn(20_000.0, 1_000_000.0) / 1000.0).toLong() * 1000.0)
            }
            if (o.has("stopLossPct")) {
                after = after.copy(stopLossPct = o.optDouble("stopLossPct", after.stopLossPct).coerceIn(2.0, 20.0))
            }
            if (o.has("takeProfitPct")) {
                after = after.copy(takeProfitPct = o.optDouble("takeProfitPct", after.takeProfitPct).coerceIn(5.0, 50.0))
            }
            if (after != before) changes += QaConfigChange(code, QaEngine.nameOf(code), before, after)
        }
        if (changes.isEmpty()) return null
        return QaOptimizationPlan(
            explanation = explanation.ifBlank { "在线优化模型建议对自动策略做以下调整，请在应用前确认。" },
            changes = changes,
            source = QaMode.ONLINE
        )
    }

    /** Apply only fields that were different in the proposal, so later manual edits are not overwritten. */
    fun merge(before: AutoTradeConfig, current: AutoTradeConfig, after: AutoTradeConfig): AutoTradeConfig {
        var out = current
        if (after.minConfidence != before.minConfidence) out = out.copy(minConfidence = after.minConfidence)
        if (after.minConfirmingFactors != before.minConfirmingFactors) out = out.copy(minConfirmingFactors = after.minConfirmingFactors)
        if (after.maxTradesPerDay != before.maxTradesPerDay) out = out.copy(maxTradesPerDay = after.maxTradesPerDay)
        if (after.allowOffHours != before.allowOffHours) out = out.copy(allowOffHours = after.allowOffHours)
        if (after.budgetHkd != before.budgetHkd) out = out.copy(budgetHkd = after.budgetHkd)
        if (after.stopLossPct != before.stopLossPct) out = out.copy(stopLossPct = after.stopLossPct)
        if (after.takeProfitPct != before.takeProfitPct) out = out.copy(takeProfitPct = after.takeProfitPct)
        return out
    }

    private fun money(value: Double): String = String.format(Locale.US, "HK$ %,.0f", value)
    private fun fmtPct(value: Double): String = if (value == value.toLong().toDouble()) "${value.toLong()}%" else String.format(Locale.US, "%.1f%%", value)
}
