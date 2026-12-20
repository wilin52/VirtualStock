package com.wilin.virtualstock

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wilin.virtualstock.ai.AiEngine
import com.wilin.virtualstock.ai.LlmClient
import com.wilin.virtualstock.ai.QaContext
import com.wilin.virtualstock.ai.QaConfigChange
import com.wilin.virtualstock.ai.QaEngine
import com.wilin.virtualstock.ai.QaOptimizationPlan
import com.wilin.virtualstock.ai.AiReviewResult
import com.wilin.virtualstock.ai.QaOptimizer
import com.wilin.virtualstock.ai.ReviewEngine
import com.wilin.virtualstock.data.AccountBook
import com.wilin.virtualstock.data.AccountKind
import com.wilin.virtualstock.data.AccountMetrics
import com.wilin.virtualstock.data.AiAnalysis
import com.wilin.virtualstock.data.AiDecisionSnapshot
import com.wilin.virtualstock.data.AiSettings
import com.wilin.virtualstock.data.AppData
import com.wilin.virtualstock.data.AppStore
import com.wilin.virtualstock.data.AiProviders
import com.wilin.virtualstock.data.AutoRiskControl
import com.wilin.virtualstock.data.AutoTradeConfig
import com.wilin.virtualstock.data.AutoTradeLog
import com.wilin.virtualstock.data.Candle
import com.wilin.virtualstock.data.ChartPeriod
import com.wilin.virtualstock.data.DetailTab
import com.wilin.virtualstock.data.MacroData
import com.wilin.virtualstock.data.MainTab
import com.wilin.virtualstock.data.MarketClock
import com.wilin.virtualstock.data.MarketRepository
import com.wilin.virtualstock.data.NewsItem
import com.wilin.virtualstock.data.RecommendationItem
import com.wilin.virtualstock.data.OrderSource
import com.wilin.virtualstock.data.OrderTicket
import com.wilin.virtualstock.data.QaMessage
import com.wilin.virtualstock.data.QaMode
import com.wilin.virtualstock.data.QaRole
import com.wilin.virtualstock.data.ShortPosition
import com.wilin.virtualstock.data.Side
import com.wilin.virtualstock.data.Signal
import com.wilin.virtualstock.data.Stock
import com.wilin.virtualstock.data.StockCatalog
import com.wilin.virtualstock.data.StockDetailData
import com.wilin.virtualstock.data.StockQuote
import com.wilin.virtualstock.data.TradeRecord
import com.wilin.virtualstock.data.TradingEngine
import com.wilin.virtualstock.data.alignQuoteWithMinute
import com.wilin.virtualstock.data.formatBigMoney
import com.wilin.virtualstock.data.formatPrice
import com.wilin.virtualstock.data.formatVolume
import com.wilin.virtualstock.data.mergeQuoteIntoMinute
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.min

sealed interface Screen {
    data object Setup : Screen
    data class Main(val tab: MainTab = MainTab.WATCHLIST) : Screen
    data class Detail(val code: String) : Screen
    data class AutoTrade(val code: String) : Screen
    data object Compare : Screen
    data object AiReview : Screen
    data object AiQa : Screen
    data object AiSettings : Screen
    data object ModelSelect : Screen
}

data class AppUiState(
    val screen: Screen = Screen.Setup,
    val lastMainTab: MainTab = MainTab.WATCHLIST,
    val data: AppData = AppData(),
    val metrics: AccountMetrics = AccountMetrics(0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0),
    val quotes: Map<String, StockQuote> = emptyMap(),
    val liveQuoteCount: Int = 0,
    val lastQuoteAt: Long = 0L,
    val detail: StockDetailData? = null,
    val detailLoading: Boolean = false,
    val detailError: String? = null,
    val detailTab: DetailTab = DetailTab.CHART,
    val chartPeriod: ChartPeriod = ChartPeriod.INTRADAY,
    val news: List<NewsItem> = emptyList(),
    val newsCode: String? = null,
    val newsLoading: Boolean = false,
    val newsError: String? = null,
    val macro: MacroData? = null,
    val shortPosition: ShortPosition? = null,
    val analysis: AiAnalysis? = null,
    val analysisCode: String? = null,
    val aiCode: String? = null,
    val aiLoading: Boolean = false,
    val aiStep: String = "",
    val aiError: String? = null,
    val searchQuery: String = "",
    val searchResults: List<Stock> = emptyList(),
    val searchLoading: Boolean = false,
    val ticket: OrderTicket? = null,
    val message: String? = null,
    val autoLastDataAt: Long = 0L,
    val recommendations: List<RecommendationItem> = emptyList(),
    val recommendationsLoading: Boolean = false,
    val recommendationsError: String? = null,
    val recommendationsAt: Long = 0L,
    val recommendationsDate: String? = null,
    val lastRecommendationAttemptAt: Long = 0L,
    val recommendationsScanned: Int = 0,
    val recommendationsOnlineCount: Int = 0,
    val review: AiReviewResult? = null,
    val reviewLoading: Boolean = false,
    val reviewError: String? = null,
    val qaMessages: List<QaMessage> = emptyList(),
    val qaMode: QaMode = QaMode.LOCAL,
    val qaLoading: Boolean = false,
    val qaError: String? = null,
    val qaFocusCode: String? = null,
    val qaFocusTradeId: String = "",
    val qaReturnScreen: Screen? = null,
    val qaProposal: QaOptimizationPlan? = null,
    val modelSelectProvider: String = "deepseek",
    val modelList: List<String> = emptyList(),
    val modelListLoading: Boolean = false,
    val modelListError: String? = null
) {
    val selectedQuote: StockQuote?
        get() = when (val s = screen) {
            is Screen.Detail -> quotes[s.code] ?: detail?.quote
            is Screen.AutoTrade -> quotes[s.code]
            else -> aiCode?.let { quotes[it] }
        }
}

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val store = AppStore(application)
    private val repo = MarketRepository()
    private val dataMutex = Any()

    private val initialData = store.load()
    private val initialDemoQuotes = initialData.watchlist
        .mapNotNull { StockCatalog.find(it) }
        .associate { it.code to repo.demoQuote(it) }

    private val _state = MutableStateFlow(
        AppUiState(
            screen = if (initialData.onboarded) Screen.Main(MainTab.WATCHLIST) else Screen.Setup,
            data = initialData,
            metrics = TradingEngine.metrics(initialData.activeBook, initialDemoQuotes, initialData.initialCapital),
            quotes = initialDemoQuotes,
            aiCode = initialData.watchlist.firstOrNull()
        )
    )
    val state: StateFlow<AppUiState> = _state.asStateFlow()

    private var pollJob: Job? = null
    private var searchJob: Job? = null
    private var analysisJob: Job? = null
    private var newsJob: Job? = null
    private var recommendationJob: Job? = null
    private var qaJob: Job? = null
    private var reviewJob: Job? = null
    private val evidence = mutableMapOf<String, AutoEvidence>()
    private val preparingEvidence = mutableSetOf<String>()
    private val lastAutoTradeAt = mutableMapOf<String, Long>()
    private val onlineAutoCache = mutableMapOf<String, OnlineAutoCache>()
    private val onlineAutoPreparing = mutableSetOf<String>()
    private val onlineAutoGate = Semaphore(2)
    private var onlineAutoEpoch = 0

    init {
        if (initialData.onboarded) {
            startPolling()
        }
    }

    // ------------------------------------------------------------------ setup

    fun createAccount(amount: Double) {
        require(amount >= 10_000) { "初始资金不能低于 HK$ 10,000" }
        val fresh = AppData(
            onboarded = true,
            initialCapital = amount,
            accounts = AccountKind.entries.associateWith { AccountBook(cash = amount) },
            activeAccount = AccountKind.MANUAL,
            watchlist = StockCatalog.defaultWatchlist,
            createdAt = System.currentTimeMillis()
        )
        store.save(fresh)
        _state.update {
            it.copy(
                screen = Screen.Main(MainTab.WATCHLIST),
                lastMainTab = MainTab.WATCHLIST,
                data = fresh,
                metrics = TradingEngine.metrics(fresh.activeBook, it.quotes, fresh.initialCapital),
                aiCode = fresh.watchlist.firstOrNull(),
                analysis = null,
                analysisCode = null,
                message = "人工账户与 AI 账户已创建，各 HK$ ${String.format("%,.0f", amount)}"
            )
        }
        startPolling()
        viewModelScope.launch { refreshQuotes() }
    }

    fun resetSimulation(amount: Double) {
        require(amount >= 10_000) { "初始资金不能低于 HK$ 10,000" }
        val reset = initialConfigReset(amount)
        store.save(reset)
        evidence.clear()
        lastAutoTradeAt.clear()
        _state.update {
            it.copy(
                screen = Screen.Main(MainTab.WATCHLIST),
                lastMainTab = MainTab.WATCHLIST,
                data = reset,
                metrics = TradingEngine.metrics(reset.activeBook, it.quotes, reset.initialCapital),
                analysis = null,
                analysisCode = null,
                ticket = null,
                autoLastDataAt = 0,
                message = "两个模拟账户已重置，各 HK$ ${String.format("%,.0f", amount)}"
            )
        }
        viewModelScope.launch { refreshQuotes() }
    }

    private fun initialConfigReset(amount: Double): AppData {
        val current = _state.value.data
        return current.copy(
            onboarded = true,
            initialCapital = amount,
            accounts = AccountKind.entries.associateWith { AccountBook(cash = amount) },
            activeAccount = AccountKind.MANUAL,
            autoConfigs = current.autoConfigs.mapValues { it.value.copy(enabled = false) },
            autoLogs = emptyList(),
            createdAt = System.currentTimeMillis()
        )
    }

    // --------------------------------------------------------------- navigation

    fun selectTab(tab: MainTab) {
        _state.update {
            val code = if (tab == MainTab.AI) {
                it.aiCode ?: it.data.watchlist.firstOrNull()
            } else {
                it.aiCode
            }
            it.copy(
                screen = Screen.Main(tab),
                lastMainTab = tab,
                aiCode = code,
                message = it.message
            )
        }
    }

    fun openStock(code: String) {
        val normalized = StockCatalog.normalizeCode(code)
        val existing = _state.value.detail?.takeIf { it.quote.code == normalized }
        _state.update {
            it.copy(
                screen = Screen.Detail(normalized),
                detail = existing,
                detailLoading = existing == null,
                detailError = null,
                detailTab = DetailTab.CHART,
                chartPeriod = ChartPeriod.INTRADAY,
                aiCode = normalized,
                analysis = if (it.analysisCode == normalized) it.analysis else null,
                aiError = null
            )
        }
        viewModelScope.launch {
            val detail = runCatching { repo.loadDetail(normalized) }.getOrElse { error ->
                _state.update {
                    if (it.screen is Screen.Detail && it.screen.code == normalized) {
                        it.copy(detailLoading = false, detailError = error.message ?: "行情加载失败")
                    } else it
                }
                return@launch
            }
            if (detail == null) {
                _state.update {
                    if (it.screen is Screen.Detail && it.screen.code == normalized) {
                        it.copy(detailLoading = false, detailError = "找不到该港股代码")
                    } else it
                }
                return@launch
            }
            _state.update { current ->
                if (current.screen !is Screen.Detail || current.screen.code != normalized) {
                    current
                } else {
                    val quotes = current.quotes + (normalized to detail.quote)
                    current.copy(
                        detail = detail,
                        detailLoading = false,
                        detailError = null,
                        quotes = quotes,
                        metrics = TradingEngine.metrics(current.data.activeBook, quotes, current.data.initialCapital)
                    )
                }
            }
            loadNews(normalized, detail.quote)
        }
    }

    fun openAutoTrade(code: String) {
        val normalized = StockCatalog.normalizeCode(code)
        _state.update {
            it.copy(screen = Screen.AutoTrade(normalized), aiCode = normalized)
        }
        ensureQuote(normalized)
        ensureAutoEvidence(normalized, force = false, announce = false)
    }

    fun openAiFor(code: String) {
        val normalized = StockCatalog.normalizeCode(code)
        _state.update {
            it.copy(
                screen = Screen.Main(MainTab.AI),
                lastMainTab = MainTab.AI,
                aiCode = normalized,
                analysis = if (it.analysisCode == normalized) it.analysis else null,
                analysisCode = if (it.analysisCode == normalized) it.analysisCode else null
            )
        }
        generateAnalysis(normalized)
    }

    fun openCompare() {
        _state.update { it.copy(screen = Screen.Compare) }
    }

    fun openReview() {
        _state.update { it.copy(screen = Screen.AiReview) }
        generateReview()
    }

    fun generateReview() {
        val current = _state.value
        val local = ReviewEngine.review(
            aiBook = current.data.aiBook,
            manualBook = current.data.manualBook,
            initialCapital = current.data.initialCapital,
            autoLogs = current.data.autoLogs,
            quotes = current.quotes,
            decisionSnapshots = current.data.decisionSnapshots
        )
        val settings = current.data.aiSettings
        _state.update {
            it.copy(
                review = local,
                reviewLoading = settings.configured,
                reviewError = null
            )
        }
        if (!settings.configured) return
        reviewJob?.cancel()
        reviewJob = viewModelScope.launch {
            try {
                val raw = LlmClient(settings).chat(
                    history = emptyList(),
                    question = "请根据统计数据生成复盘结论和改进建议。",
                    systemPrompt = ReviewEngine.remoteSystemPrompt(local)
                )
                val online = ReviewEngine.parseOnline(local, raw, settings.model)
                _state.update { it.copy(review = online, reviewLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        reviewLoading = false,
                        reviewError = e.message ?: "在线复盘生成失败"
                    )
                }
            }
        }
    }

    fun openAiSettings() {
        _state.update { it.copy(screen = Screen.AiSettings) }
    }

    fun openModelSelect() {
        val settings = _state.value.data.aiSettings
        _state.update {
            it.copy(
                screen = Screen.ModelSelect,
                modelSelectProvider = settings.provider,
                modelList = emptyList(),
                modelListError = null
            )
        }
    }

    fun setModelSelectProvider(id: String) {
        _state.update {
            it.copy(modelSelectProvider = id, modelList = emptyList(), modelListError = null)
        }
    }

    fun loadModelList(providerId: String, baseUrl: String, apiKey: String) {
        val provider = AiProviders.from(providerId)
        val base = baseUrl.trim().trimEnd('/').ifBlank { provider.baseUrl }
        _state.update { it.copy(modelListLoading = true, modelListError = null, modelList = emptyList()) }
        viewModelScope.launch {
            try {
                val models = LlmClient(
                    AiSettings(
                        remoteEnabled = true,
                        provider = providerId,
                        baseUrl = base,
                        model = provider.defaultModel,
                        apiKey = apiKey.trim()
                    )
                ).listModels()
                _state.update { it.copy(modelListLoading = false, modelList = models) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        modelListLoading = false,
                        modelListError = e.message ?: "获取模型列表失败"
                    )
                }
            }
        }
    }

    fun saveModelSelection(
        providerId: String,
        baseUrl: String,
        model: String,
        apiKey: String,
        apiKeys: Map<String, String> = emptyMap(),
        providerModels: Map<String, String> = emptyMap(),
        providerBaseUrls: Map<String, String> = emptyMap()
    ) {
        val provider = AiProviders.from(providerId)
        val base = baseUrl.trim().trimEnd('/').ifBlank { provider.baseUrl }
        val modelName = model.trim().ifBlank { provider.defaultModel }
        val key = apiKey.trim()
        if (key.isNotBlank() && !base.startsWith("http")) {
            showMessage("Base URL 需要以 http:// 或 https:// 开头")
            return
        }
        val current = _state.value.data.aiSettings
        val providerKeys = current.apiKeys.toMutableMap().apply {
            apiKeys.forEach { (id, savedKey) ->
                if (savedKey.isBlank()) remove(id) else put(id, savedKey.trim())
            }
            if (key.isBlank()) remove(providerId) else put(providerId, key)
        }
        val savedModels = current.providerModels + providerModels.filterValues { it.isNotBlank() } + (providerId to modelName)
        val savedBaseUrls = current.providerBaseUrls + providerBaseUrls.filterValues { it.isNotBlank() } + (providerId to base)
        val updated = current.copy(
            remoteEnabled = key.isNotBlank(),
            autoUseOnline = current.autoUseOnline,
            provider = providerId,
            baseUrl = base,
            model = modelName,
            apiKey = key,
            apiKeys = providerKeys,
            providerModels = savedModels,
            providerBaseUrls = savedBaseUrls
        )
        onlineAutoCache.clear()
        onlineAutoEpoch++
        commit(_state.value.data.copy(aiSettings = updated), "已选择 ${provider.label} / $modelName")
        _state.update {
            it.copy(
                analysis = null,
                analysisCode = null,
                screen = Screen.AiSettings
            )
        }
    }

    fun openQa(code: String? = null, tradeId: String? = null) {
        val current = _state.value
        if (current.screen is Screen.AiQa) return
        val focusTrade = tradeId?.let { id ->
            current.data.aiBook.orders.firstOrNull { it.id == id }
                ?: current.data.manualBook.orders.firstOrNull { it.id == id }
        }
        val focusCode = focusTrade?.code ?: code?.let { StockCatalog.normalizeCode(it) }
        val focusId = focusTrade?.id.orEmpty()
        val sameConversation = current.qaFocusCode == focusCode && current.qaFocusTradeId == focusId &&
            current.qaMessages.isNotEmpty()
        val context = buildQaContext(current, focusCode, focusId)
        val messages = if (sameConversation) {
            current.qaMessages
        } else {
            listOf(
                QaMessage(
                    id = UUID.randomUUID().toString(),
                    role = QaRole.ASSISTANT,
                    text = QaEngine.greeting(context),
                    mode = QaMode.LOCAL
                )
            )
        }
        _state.update {
            it.copy(
                screen = Screen.AiQa,
                qaReturnScreen = current.screen,
                qaFocusCode = focusCode,
                qaFocusTradeId = focusId,
                qaMessages = messages,
                qaMode = if (sameConversation) current.qaMode else QaMode.LOCAL,
                qaLoading = false,
                qaError = null,
                qaProposal = if (sameConversation) current.qaProposal else null
            )
        }
    }

    fun setQaMode(mode: QaMode) {
        if (mode == QaMode.ONLINE && !_state.value.data.aiSettings.configured) {
            showMessage("请先在 AI 投研页配置在线模型和 API Key")
            return
        }
        _state.update { it.copy(qaMode = mode, qaError = null) }
    }

    fun clearQa() {
        qaJob?.cancel()
        val current = _state.value
        val context = buildQaContext(current, current.qaFocusCode, current.qaFocusTradeId)
        _state.update {
            it.copy(
                qaMessages = listOf(
                    QaMessage(
                        id = UUID.randomUUID().toString(),
                        role = QaRole.ASSISTANT,
                        text = QaEngine.greeting(context),
                        mode = QaMode.LOCAL
                    )
                ),
                qaMode = QaMode.LOCAL,
                qaLoading = false,
                qaError = null,
                qaProposal = null
            )
        }
    }

    fun askQa(question: String) {
        val trimmed = question.trim()
        if (trimmed.isEmpty() || _state.value.qaLoading) return
        val current = _state.value
        val settings = current.data.aiSettings
        if (current.qaMode == QaMode.ONLINE && !settings.configured) {
            showMessage("在线模型未配置，请先在 AI 投研页配置")
            return
        }
        val history = current.qaMessages
        val ctx = buildQaContext(current, current.qaFocusCode, current.qaFocusTradeId)
        val useRemote = current.qaMode == QaMode.ONLINE && settings.configured
        val optimization = QaOptimizer.isOptimizationRequest(trimmed)
        _state.update {
            it.copy(
                qaMessages = it.qaMessages + QaMessage(
                    id = UUID.randomUUID().toString(),
                    role = QaRole.USER,
                    text = trimmed
                ),
                qaLoading = true,
                qaError = null,
                qaProposal = null
            )
        }
        qaJob = viewModelScope.launch {
            var answer = ""
            var answerMode = QaMode.LOCAL
            var proposal: QaOptimizationPlan? = null
            var onlineDataNote = ""
            if (optimization) {
                val localPlan = runCatching { QaOptimizer.localPlan(trimmed, ctx) }.getOrNull()
                if (localPlan == null) {
                    answer = "本地优化规则生成失败，暂时无法分析策略参数。"
                } else if (useRemote) {
                    try {
                        val raw = LlmClient(settings).chat(
                            history = history,
                            question = trimmed,
                            systemPrompt = QaOptimizer.remoteSystemPrompt(ctx)
                        )
                        val remotePlan = QaOptimizer.parseRemote(raw, ctx)
                        if (remotePlan != null) {
                            answer = remotePlan.explanation
                            answerMode = QaMode.ONLINE
                            proposal = remotePlan.takeIf { it.changes.isNotEmpty() }
                        } else {
                            answer = "在线优化模型没有返回可应用的参数修改，已使用本地优化规则：\n\n" + localPlan.explanation
                            proposal = localPlan.takeIf { it.changes.isNotEmpty() }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        answer = "在线优化模型调用失败（${e.message ?: "网络错误"}）。以下为本地优化结果：\n\n" + localPlan.explanation
                        proposal = localPlan.takeIf { it.changes.isNotEmpty() }
                    }
                } else {
                    answer = localPlan.explanation
                    proposal = localPlan.takeIf { it.changes.isNotEmpty() }
                }
            } else {
                val local = runCatching { QaEngine.answer(trimmed, ctx) }
                    .getOrElse { "本地问答生成失败：${it.message ?: "未知错误"}" }
                answer = local
                if (useRemote) {
                    val toolNotes = mutableListOf<String>()
                    val toolNames = mutableListOf<String>()
                    var agentAnswered = false
                    val needsStockTool = QaEngine.mentionedCodes(trimmed, ctx.data).isNotEmpty() ||
                        qaFocusCodes(trimmed, ctx).isNotEmpty()
                    try {
                        answer = LlmClient(settings).chatWithTools(
                            history = history,
                            question = trimmed,
                            systemPrompt = QaEngine.remoteSystemPrompt(ctx, toolsAvailable = true),
                            tools = qaAgentTools()
                        ) { name, arguments ->
                            toolNames += name
                            val outcome = executeQaAgentTool(name, arguments)
                            if (outcome.note.isNotBlank()) toolNotes += outcome.note
                            outcome.content
                        }
                        answerMode = QaMode.ONLINE
                        onlineDataNote = toolNotes.distinct().joinToString("、")
                        agentAnswered = true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (ignored: Exception) {
                        agentAnswered = false
                    }
                    // If the provider rejected tools, or the model answered a
                    // market-data question without calling any tool, fall back
                    // to app-side retrieval and a normal chat call.
                    if (!agentAnswered ||
                        (toolNotes.isEmpty() && qaNeedsOnlineData(trimmed, ctx)) ||
                        (needsStockTool && "query_stock_data" !in toolNames)
                    ) {
                        val onlineQuery = try {
                            loadQaOnlineData(trimmed, ctx)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (ignored: Exception) {
                            null
                        }
                        val answerCtx = if (onlineQuery != null) {
                            ctx.copy(
                                onlineData = onlineQuery.promptText,
                                onlineDataNote = onlineQuery.note
                            )
                        } else {
                            ctx
                        }
                        try {
                            answer = LlmClient(settings).chat(
                                history = history,
                                question = trimmed,
                                systemPrompt = QaEngine.remoteSystemPrompt(answerCtx)
                            )
                            answerMode = QaMode.ONLINE
                            onlineDataNote = onlineQuery?.note.orEmpty()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            answer = "在线模型调用失败（${e.message ?: "网络错误"}）。以下为本地回答：\n\n$local"
                            answerMode = QaMode.LOCAL
                            onlineDataNote = ""
                        }
                    }
                }
            }
            _state.update {
                it.copy(
                    qaMessages = (it.qaMessages + QaMessage(
                        id = UUID.randomUUID().toString(),
                        role = QaRole.ASSISTANT,
                        text = answer,
                        mode = answerMode,
                        dataNote = onlineDataNote
                    )).takeLast(40),
                    qaLoading = false,
                    qaError = null,
                    qaProposal = proposal
                )
            }
        }
    }

    fun dismissQaProposal() {
        _state.update { it.copy(qaProposal = null) }
    }

    fun applyQaProposal() {
        val plan = _state.value.qaProposal ?: return
        val applied = mutableListOf<QaConfigChange>()
        for (change in plan.changes) {
            val current = _state.value.data.autoConfigs[change.code] ?: continue
            val merged = QaOptimizer.merge(change.before, current, change.after)
            if (merged != current) {
                updateAutoConfig(merged)
                applied += change
            }
        }
        if (applied.isEmpty()) {
            _state.update { it.copy(qaProposal = null) }
            showMessage("没有需要应用的参数变化")
            return
        }
        val summary = applied.joinToString("；") {
            "${it.name} ${it.code}：${QaOptimizer.changeDescriptions(it).joinToString("，")}"
        }
        val dataNow = _state.value.data
        val logged = addAutoLog(dataNow, applied.first().code, "CONFIG", "问答应用优化：$summary")
        commit(logged, "已应用到 ${applied.size} 只 AI 自动策略")
        val message = "已应用到 AI 自动账户的自动策略：\n" +
            applied.joinToString("\n") {
                "• ${it.name} ${it.code}：${QaOptimizer.changeDescriptions(it).joinToString("，")}"
            } +
            "\n\n下一次自动评估开始使用新参数，不会立即下单；这是模拟策略调整，不保证收益。"
        _state.update {
            it.copy(
                qaProposal = null,
                qaMessages = (it.qaMessages + QaMessage(
                    id = UUID.randomUUID().toString(),
                    role = QaRole.ASSISTANT,
                    text = message,
                    mode = QaMode.LOCAL
                )).takeLast(40),
                qaLoading = false,
                qaError = null
            )
        }
    }

    private fun buildQaContext(state: AppUiState, focusCode: String?, focusTradeId: String): QaContext {
        val review = ReviewEngine.review(
            aiBook = state.data.aiBook,
            manualBook = state.data.manualBook,
            initialCapital = state.data.initialCapital,
            autoLogs = state.data.autoLogs,
            quotes = state.quotes,
            decisionSnapshots = state.data.decisionSnapshots
        )
        return QaContext(
            data = state.data,
            quotes = state.quotes,
            review = review,
            focusCode = focusCode,
            focusTradeId = focusTradeId,
            analysis = state.analysis,
            analysisCode = state.analysisCode
        )
    }

    private data class QaOnlineQuery(val promptText: String, val note: String)
    private data class QaToolOutcome(val content: String, val note: String)

    private fun qaContainsAny(text: String, words: List<String>): Boolean =
        words.any { text.contains(it) }

    private fun qaLookbackDays(question: String): Int {
        val days = Regex("""(?<!\d)(\d{1,2})\s*[天日]""").find(question)
            ?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (days != null) return days.coerceIn(3, 60)
        val weeks = Regex("""(?<!\d)(\d{1,2})\s*周""").find(question)
            ?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (weeks != null) return (weeks * 5).coerceIn(5, 60)
        return when {
            question.contains("一周") -> 5
            question.contains("一个月") || question.contains("30天") -> 30
            question.contains("三个月") || question.contains("90天") -> 60
            question.contains("今天") || question.contains("今日") ||
                question.contains("盘中") || question.contains("分时") -> 3
            else -> 10
        }
    }

    private fun qaAsksMacro(question: String): Boolean = qaContainsAny(
        question,
        listOf("大盘", "恒指", "恒生指数", "港股", "市场", "宏观", "美债", "美元", "美联储", "利率", "政策", "行情")
    )

    private fun qaAsksNews(question: String): Boolean = qaContainsAny(
        question,
        listOf("新闻", "消息", "资讯", "公告", "事件", "利好", "利空", "为什么涨", "为什么跌", "原因", "发生什么")
    )

    private fun qaAsksShort(question: String): Boolean = qaContainsAny(
        question,
        listOf("淡仓", "沽空", "做空", "空头", "卖空")
    )

    private fun qaFocusCodes(question: String, ctx: QaContext): List<String> {
        val code = ctx.focusCode ?: ctx.analysisCode ?: return emptyList()
        val refers = listOf("这只", "这个", "这笔", "该股", "该笔", "它", "此股").any { question.contains(it) }
        if (refers) return listOf(code)
        val asksSubject = qaContainsAny(
            question,
            listOf("走势", "趋势", "K线", "k线", "均线", "技术", "支撑", "压力", "近一周", "近一月",
                "为什么涨", "为什么跌", "原因", "新闻", "消息")
        )
        val asksMarket = qaContainsAny(question, listOf("大盘", "恒指", "恒生指数", "港股", "市场", "宏观", "美债", "美元", "美联储"))
        return if (asksSubject && !asksMarket) listOf(code) else emptyList()
    }

    private fun qaNeedsOnlineData(question: String, ctx: QaContext): Boolean {
        if (QaEngine.mentionedCodes(question, ctx.data).isNotEmpty()) return true
        if (qaFocusCodes(question, ctx).isNotEmpty()) return true
        return qaAsksMacro(question) || qaAsksNews(question)
    }

    private fun qaFunctionTool(
        name: String,
        description: String,
        properties: JSONObject,
        required: List<String> = emptyList()
    ): JSONObject = JSONObject().apply {
        put("type", "function")
        put("function", JSONObject().apply {
            put("name", name)
            put("description", description)
            put("parameters", JSONObject().apply {
                put("type", "object")
                put("properties", properties)
                if (required.isNotEmpty()) {
                    put("required", JSONArray().apply { required.forEach { put(it) } })
                }
            })
        })
    }

    private fun qaAgentTools(): JSONArray = JSONArray().apply {
        put(qaFunctionTool(
            name = "query_stock_data",
            description = "查询港股最新公开行情与近期走势：最新报价、指定交易日数的日K、区间涨跌、最高最低、MA5/10/20、分时摘要；可附带相关新闻和SFC淡仓。回答股价、走势、K线、新闻和原因问题时使用。",
            properties = JSONObject().apply {
                put("code", JSONObject().apply {
                    put("type", "string")
                    put("description", "港股代码，如 09911")
                })
                put("days", JSONObject().apply {
                    put("type", "integer")
                    put("description", "最近多少个交易日，默认5，范围3-60")
                })
                put("include_news", JSONObject().apply {
                    put("type", "boolean")
                    put("description", "是否同时查询相关新闻，默认false")
                })
                put("include_short", JSONObject().apply {
                    put("type", "boolean")
                    put("description", "是否同时查询SFC淡仓，默认false")
                })
            },
            required = listOf("code")
        ))
        put(qaFunctionTool(
            name = "query_market_overview",
            description = "查询最新宏观与恒生指数快照：美债10Y、美联储有效利率、美元指数、恒指。回答大盘、宏观、利率、美元、恒指问题时使用。",
            properties = JSONObject(),
            required = emptyList()
        ))
        put(qaFunctionTool(
            name = "search_news",
            description = "用关键词检索最新公开新闻，返回标题与来源。用于查询最新消息、政策、事件或个股新闻。",
            properties = JSONObject().apply {
                put("query", JSONObject().apply {
                    put("type", "string")
                    put("description", "新闻检索关键词，例如 09911 赤子城科技 或 美联储 利率")
                })
                put("limit", JSONObject().apply {
                    put("type", "integer")
                    put("description", "返回条数，默认5，范围1-10")
                })
            },
            required = listOf("query")
        ))
    }

    private suspend fun executeQaAgentTool(name: String, arguments: String): QaToolOutcome {
        val args = try {
            if (arguments.isBlank()) JSONObject() else JSONObject(arguments)
        } catch (e: Exception) {
            return QaToolOutcome("工具参数解析失败：${e.message ?: "无效的 JSON"}", "")
        }
        return when (name) {
            "query_stock_data" -> {
                val raw = args.optString("code").trim()
                val digits = raw.filter { it.isDigit() }
                if (digits.isEmpty() || digits.length > 5) {
                    return QaToolOutcome("请提供有效的港股代码，例如 09911。", "")
                }
                val code = StockCatalog.normalizeCode(raw)
                val days = args.optInt("days", 5).coerceIn(3, 60)
                val result = buildQaStockOnlineData(
                    code = code,
                    lookbackDays = days,
                    includeNews = args.optBoolean("include_news", false),
                    includeShort = args.optBoolean("include_short", false)
                )
                QaToolOutcome(result.first, result.second)
            }
            "query_market_overview" -> {
                val macro = buildQaMacroOnlineData()
                QaToolOutcome(macro.first, macro.second)
            }
            "search_news" -> {
                val query = args.optString("query").trim().ifBlank { args.optString("keyword").trim() }
                if (query.isBlank()) return QaToolOutcome("请提供新闻检索关键词。", "")
                val limit = args.optInt("limit", 5).coerceIn(1, 10)
                val news = buildQaNewsBlock(query, "线上新闻检索：$query", limit)
                QaToolOutcome(news.first, news.second)
            }
            else -> QaToolOutcome("未知工具：$name", "")
        }
    }

    private fun qaMovingAverage(candles: List<Candle>, period: Int): Double? {
        val slice = candles.takeLast(period)
        return if (slice.size == period) slice.sumOf { it.close } / period else null
    }

    private suspend fun buildQaNewsBlock(
        query: String,
        title: String,
        limit: Int = 5
    ): Pair<String, String> {
        val news = runCatching { repo.loadQuestionNews(query, limit) }.getOrDefault(emptyList())
        val sb = StringBuilder()
        sb.appendLine("【$title】")
        if (news.isEmpty()) {
            sb.appendLine("未检索到相关线上新闻。")
            return sb.toString().trimEnd() to ""
        }
        news.take(limit).forEach { item ->
            sb.appendLine("- ${item.title}（${item.source}）")
        }
        return sb.toString().trimEnd() to "相关新闻"
    }

    private suspend fun buildQaMacroOnlineData(): Pair<String, String> {
        val macro = runCatching { repo.loadMacro() }.getOrNull() ?: return Pair("", "")
        val sb = StringBuilder()
        sb.appendLine("【宏观/指数】数据时间 ${macro.asOf.ifBlank { "未知" }}；状态 ${if (macro.isLive) "公开数据" else "回退/演示数据"}。")
        val us10 = macro.us10y?.let { String.format(Locale.US, "%.2f%%", it) } ?: "暂无"
        val us10Chg = macro.us10yChangeBp?.let { String.format(Locale.US, "%+.1fbp", it) } ?: "暂无"
        val fed = macro.fedRate?.let { String.format(Locale.US, "%.2f%%", it) } ?: "暂无"
        val dollar = macro.dollarIndex?.let { String.format(Locale.US, "%.2f", it) } ?: "暂无"
        val dollarChg = macro.dollarChangePct?.let { String.format(Locale.US, "%+.2f%%", it) } ?: "暂无"
        val hsi = macro.hsi?.let { String.format(Locale.US, "%.2f", it) } ?: "暂无"
        val hsiChg = macro.hsiChangePct?.let { String.format(Locale.US, "%+.2f%%", it) } ?: "暂无"
        sb.appendLine("美债10Y $us10（5日 $us10Chg）；美联储有效利率 $fed；美元指数 $dollar（5日 $dollarChg）；恒生指数 $hsi（$hsiChg）。")
        return sb.toString().trimEnd() to "宏观/恒指快照"
    }

    private suspend fun buildQaStockOnlineData(
        code: String,
        lookbackDays: Int,
        includeNews: Boolean,
        includeShort: Boolean
    ): Pair<String, String> {
        val quote = runCatching { repo.loadQuote(code) }.getOrNull()
            ?: return Pair("【$code】线上行情查询失败：未取得报价。", "$code 查询失败")
        val name = quote.name.ifBlank { code }
        val sb = StringBuilder()
        val notes = mutableListOf<String>()
        sb.appendLine("【$name ${quote.code}】")
        if (quote.isLive) {
            sb.appendLine(
                "最新报价（${quote.timestamp.ifBlank { "时间未知" }}，腾讯公开行情）：现价 ${formatPrice(quote.price)}，" +
                    "涨跌 ${String.format(Locale.US, "%+.2f%%", quote.changePct)}，今开 ${formatPrice(quote.open)}，" +
                    "最高 ${formatPrice(quote.high)}，最低 ${formatPrice(quote.low)}，昨收 ${formatPrice(quote.prevClose)}，" +
                    "成交量 ${formatVolume(quote.volume)}，成交额 ${formatBigMoney(quote.turnover)}。"
            )
            notes += "$name ${quote.code} 最新报价"
        } else {
            sb.appendLine(
                "最新报价：未取得实时公开行情；当前只有离线演示价 ${formatPrice(quote.price)}，不能当作最新线上数据使用。"
            )
        }
        val candles = runCatching { repo.loadLiveCandles(code, 120) }.getOrDefault(emptyList())
        if (candles.isEmpty()) {
            sb.appendLine("日K：未能从线上接口取得该股日K，无法据此判断近一周走势。")
            notes += "$name ${quote.code} 日K获取失败"
        } else {
            val lastN = candles.takeLast(lookbackDays)
            sb.appendLine("近期日K（最近 ${lastN.size} 个交易日；腾讯公开日K，非模拟合成）：")
            lastN.forEachIndexed { index, candle ->
                val previousClose = when {
                    index > 0 -> lastN[index - 1].close
                    candles.size > lastN.size -> candles[candles.size - lastN.size - 1].close
                    else -> candle.open
                }
                val pct = if (previousClose > 0) (candle.close / previousClose - 1.0) * 100.0 else 0.0
                sb.appendLine(
                    "${candle.time} 开 ${formatPrice(candle.open)} 高 ${formatPrice(candle.high)} " +
                        "低 ${formatPrice(candle.low)} 收 ${formatPrice(candle.close)} " +
                        "涨跌 ${String.format(Locale.US, "%+.2f%%", pct)} 量 ${formatVolume(candle.volume)}"
                )
            }
            val first = lastN.first()
            val last = lastN.last()
            val periodPct = if (first.close > 0) (last.close / first.close - 1.0) * 100.0 else 0.0
            sb.appendLine(
                "区间：${first.time} 收盘 ${formatPrice(first.close)} → ${last.time} 收盘 ${formatPrice(last.close)}，" +
                    "涨跌 ${String.format(Locale.US, "%+.2f%%", periodPct)}；区间最高 ${formatPrice(lastN.maxOf { it.high })}，" +
                    "最低 ${formatPrice(lastN.minOf { it.low })}。"
            )
            val ma5 = qaMovingAverage(candles, 5)?.let { formatPrice(it) } ?: "数据不足"
            val ma10 = qaMovingAverage(candles, 10)?.let { formatPrice(it) } ?: "数据不足"
            val ma20 = qaMovingAverage(candles, 20)?.let { formatPrice(it) } ?: "数据不足"
            sb.appendLine("均线：MA5 $ma5，MA10 $ma10，MA20 $ma20。")
            notes += "$name ${quote.code} 近${lastN.size}个交易日日K"
        }
        if (quote.isLive) {
            val minute = runCatching { repo.loadFreshMinute(code) }.getOrNull().orEmpty()
            if (minute.size >= 2) {
                val high = minute.maxOf { it.price }
                val low = minute.minOf { it.price }
                sb.appendLine(
                    "分时摘要（${minute.first().time}-${minute.last().time}）：最新 ${formatPrice(minute.last().price)}，" +
                        "最高 ${formatPrice(high)}，最低 ${formatPrice(low)}。"
                )
            }
        }
        if (includeShort) {
            val short = runCatching { repo.loadShortPosition(quote) }.getOrNull()
            if (short == null) {
                sb.appendLine("SFC淡仓：未取得数据。")
            } else {
                sb.appendLine(
                    "SFC淡仓：${String.format(Locale.US, "%,d", short.shares)} 股，" +
                        "占已发行股本 ${short.pctOfShares?.let { String.format(Locale.US, "%.2f%%", it) } ?: "暂无"}，" +
                        "申报日 ${short.reportDate}。"
                )
                notes += "SFC淡仓"
            }
        }
        if (includeNews) {
            val news = buildQaNewsBlock("$name ${quote.code} 股票", "相关新闻（$name）", 5)
            if (news.first.isNotBlank()) {
                sb.appendLine(news.first)
                if (news.second.isNotBlank()) notes += news.second
            }
        }
        return sb.toString().trimEnd() to notes.joinToString("、")
    }

    private suspend fun loadQaOnlineData(question: String, ctx: QaContext): QaOnlineQuery? {
        val explicitCodes = QaEngine.mentionedCodes(question, ctx.data)
        val focusCodes = if (explicitCodes.isEmpty()) qaFocusCodes(question, ctx) else emptyList()
        val codes = (explicitCodes + focusCodes).distinct().take(3)
        val asksMacro = qaAsksMacro(question)
        val asksNews = qaAsksNews(question)
        val asksShort = qaAsksShort(question)
        if (codes.isEmpty() && !asksMacro && !asksNews) return null
        val lookback = qaLookbackDays(question)
        val blocks = mutableListOf<String>()
        val notes = mutableListOf<String>()
        codes.forEach { code ->
            val result = buildQaStockOnlineData(code, lookback, asksNews, asksShort)
            blocks += result.first
            if (result.second.isNotBlank()) notes += result.second
        }
        if (asksMacro || codes.isNotEmpty()) {
            val macro = buildQaMacroOnlineData()
            if (macro.first.isNotBlank()) {
                blocks += macro.first
                if (macro.second.isNotBlank()) notes += macro.second
            }
        }
        if (asksNews && codes.isEmpty()) {
            val query = question.replace("\n", " ").trim().take(40)
            val news = buildQaNewsBlock(query, "线上新闻检索：$query", 5)
            if (news.first.isNotBlank()) {
                blocks += news.first
                if (news.second.isNotBlank()) notes += news.second
            }
        }
        if (blocks.isEmpty()) return null
        return QaOnlineQuery(
            promptText = blocks.joinToString("\n\n"),
            note = notes.distinct().joinToString("、").ifBlank { "行情查询" }
        )
    }

    fun back(): Boolean {
        val current = _state.value
        if (current.ticket != null) {
            _state.update { it.copy(ticket = null) }
            return true
        }
        return when (current.screen) {
            is Screen.Detail, is Screen.AutoTrade, Screen.Compare, Screen.AiReview, Screen.AiQa, Screen.AiSettings -> {
                if (current.screen == Screen.AiQa) {
                    _state.update { it.copy(screen = it.qaReturnScreen ?: Screen.Main(MainTab.AI)) }
                } else {
                    _state.update { it.copy(screen = Screen.Main(it.lastMainTab)) }
                }
                true
            }
            Screen.ModelSelect -> {
                _state.update { it.copy(screen = Screen.AiSettings) }
                true
            }
            else -> false
        }
    }

    fun setDetailTab(tab: DetailTab) {
        _state.update { it.copy(detailTab = tab) }
        if (tab == DetailTab.NEWS) {
            val code = _state.value.detail?.quote?.code
            if (code != null && (_state.value.newsCode != code || _state.value.news.isEmpty())) {
                loadNews(code, _state.value.detail!!.quote)
            }
        }
    }

    fun setChartPeriod(period: ChartPeriod) {
        _state.update { it.copy(chartPeriod = period) }
    }

    fun selectAiStock(code: String) {
        val normalized = StockCatalog.normalizeCode(code)
        _state.update {
            val changed = it.aiCode != normalized
            it.copy(
                aiCode = normalized,
                analysis = if (changed) null else it.analysis,
                analysisCode = if (changed) null else it.analysisCode,
                aiError = null
            )
        }
        ensureQuote(normalized)
        val quote = _state.value.quotes[normalized]
        if (quote != null && _state.value.newsCode != normalized) {
            loadNews(normalized, quote)
        }
    }

    // ------------------------------------------------------------------ quotes

    private fun startPolling() {
        if (pollJob?.isActive == true) return
        pollJob = viewModelScope.launch {
            while (isActive) {
                if (_state.value.data.onboarded) {
                    runCatching { refreshQuotes() }
                    refreshStaleEvidence()
                }
                val detailOpen = _state.value.screen is Screen.Detail
                delay(
                    when {
                        !MarketClock.isWeekday() -> 30_000
                        detailOpen -> 4_000
                        else -> 8_000
                    }
                )
            }
        }
    }

    fun refreshNow() {
        viewModelScope.launch { refreshQuotes() }
    }

    fun refreshRecommendations() {
        ensureDailyRecommendations(force = true)
    }

    private fun ensureDailyRecommendations(force: Boolean = false) {
        if (recommendationJob?.isActive == true) return
        val snapshot = _state.value
        if (!snapshot.data.onboarded) return
        val today = MarketClock.todayKey()
        if (!force && snapshot.recommendationsDate == today && snapshot.recommendations.isNotEmpty()) {
            return
        }
        if (!force && System.currentTimeMillis() - snapshot.lastRecommendationAttemptAt < 10 * 60_000L) {
            return
        }
        val codes = (
            StockCatalog.recommendationUniverse +
                snapshot.data.watchlist +
                snapshot.data.manualBook.positions.keys +
                snapshot.data.aiBook.positions.keys
            ).distinct().take(24)
        val attemptAt = System.currentTimeMillis()
        _state.update {
            it.copy(
                recommendationsLoading = true,
                recommendationsError = null,
                lastRecommendationAttemptAt = attemptAt
            )
        }
        recommendationJob = viewModelScope.launch {
            try {
                val onlineSettings = snapshot.data.aiSettings.takeIf { it.configured }
                val items = repo.scanRecommendations(codes, onlineSettings, 10)
                if (items.isEmpty()) throw IllegalStateException("扫描未取得有效行情")
                _state.update {
                    it.copy(
                        recommendations = items,
                        recommendationsLoading = false,
                        recommendationsError = null,
                        recommendationsAt = System.currentTimeMillis(),
                        recommendationsDate = today,
                        recommendationsScanned = items.size,
                        recommendationsOnlineCount = items.count { it.analysis.model.startsWith("在线模型") }
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        recommendationsLoading = false,
                        recommendationsError = e.message ?: "推荐生成失败"
                    )
                }
            }
        }
    }

    private suspend fun refreshQuotes() {
        val snapshot = _state.value
        if (!snapshot.data.onboarded) return
        val codes = (
            snapshot.data.watchlist +
                snapshot.data.manualBook.positions.keys +
                snapshot.data.aiBook.positions.keys +
                snapshot.data.manualBook.orders.take(80).map { it.code } +
                snapshot.data.aiBook.orders.take(80).map { it.code } +
                snapshot.data.autoConfigs.keys +
                listOfNotNull(snapshot.detail?.quote?.code, snapshot.aiCode)
            ).distinct()
        if (codes.isEmpty()) return
        val bundle = repo.loadQuotes(codes)
        if (bundle.quotes.isEmpty()) return
        val merged = _state.value.quotes + bundle.quotes
        var data = _state.value.data
        val (settledManual, notes) = TradingEngine.settlePending(data.manualBook, merged)
        if (settledManual != data.manualBook) {
            data = data.withManual(settledManual)
            store.save(data)
        }
        val now = System.currentTimeMillis()
        // Publish quotes first so the UI never waits for the slower FRED/HSI fetch.
        _state.update { current ->
            if (!current.data.onboarded) return@update current
            current.copy(
                data = data,
                quotes = merged,
                metrics = TradingEngine.metrics(data.activeBook, merged, data.initialCapital),
                liveQuoteCount = merged.values.count { it.isLive },
                lastQuoteAt = now,
                detail = current.detail?.let { detail ->
                    merged[detail.quote.code]?.let { quote ->
                        detail.copy(
                            quote = quote,
                            minute = mergeQuoteIntoMinute(quote, detail.minute),
                            orderBook = repo.buildOrderBook(quote)
                        )
                    } ?: detail
                },
                message = notes.firstOrNull() ?: current.message
            )
        }
        refreshDetailMinute()
        val macro = runCatching { repo.loadMacro() }
            .onFailure { Log.w("VirtualStock", "macro fetch failed", it) }
            .getOrNull()
        if (macro != null) {
            _state.update { it.copy(macro = macro) }
        }
        evaluateAutoTrades()
        ensureDailyRecommendations()
    }

    /**
     * Detail pages get a fresh minute series on every poll (not only on first
     * open). The series is then re-anchored to the latest realtime quote so the
     * price in the header and the final point on the intraday chart agree.
     */
    private suspend fun refreshDetailMinute() {
        val screen = _state.value.screen as? Screen.Detail ?: return
        if (!MarketClock.isWeekday()) return
        val raw = runCatching { repo.loadFreshMinute(screen.code) }.getOrNull() ?: return
        if (raw.isEmpty()) return
        _state.update { current ->
            val detail = current.detail
            if (detail == null || detail.quote.code != screen.code) return@update current
            val base = current.quotes[screen.code] ?: detail.quote
            val quote = alignQuoteWithMinute(base, raw)
            val quotes = current.quotes + (screen.code to quote)
            current.copy(
                quotes = quotes,
                metrics = TradingEngine.metrics(current.data.activeBook, quotes, current.data.initialCapital),
                detail = detail.copy(
                    quote = quote,
                    minute = mergeQuoteIntoMinute(quote, raw)
                )
            )
        }
    }

    private fun ensureQuote(code: String) {
        if (_state.value.quotes[code]?.isLive == true) return
        viewModelScope.launch {
            val quote = runCatching { repo.loadQuote(code) }.getOrNull() ?: return@launch
            _state.update { current ->
                val quotes = current.quotes + (code to quote)
                current.copy(
                    quotes = quotes,
                    metrics = TradingEngine.metrics(current.data.activeBook, quotes, current.data.initialCapital),
                    liveQuoteCount = quotes.values.count { it.isLive },
                    detail = current.detail?.takeIf { it.quote.code == code }?.let {
                        it.copy(
                            quote = quote,
                            minute = mergeQuoteIntoMinute(quote, it.minute),
                            orderBook = repo.buildOrderBook(quote)
                        )
                    } ?: current.detail
                )
            }
        }
    }

    // ------------------------------------------------------------------ search

    fun onSearchQueryChange(query: String) {
        _state.update {
            it.copy(
                searchQuery = query,
                searchResults = if (query.isBlank()) emptyList() else StockCatalog.searchLocal(query),
                searchLoading = query.isNotBlank()
            )
        }
        searchJob?.cancel()
        if (query.isBlank()) return
        searchJob = viewModelScope.launch {
            delay(320)
            val results = runCatching { repo.search(query) }.getOrDefault(emptyList())
            _state.update {
                if (it.searchQuery == query) {
                    it.copy(searchResults = results, searchLoading = false)
                } else it
            }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _state.update { it.copy(searchQuery = "", searchResults = emptyList(), searchLoading = false) }
    }

    fun toggleWatchlist(code: String) {
        val normalized = StockCatalog.normalizeCode(code)
        val current = _state.value
        val exists = normalized in current.data.watchlist
        val watchlist = if (exists) {
            current.data.watchlist - normalized
        } else {
            current.data.watchlist + normalized
        }
        val data = current.data.copy(watchlist = watchlist)
        commit(data, if (exists) "已从自选移除" else "已加入自选")
        if (!exists) ensureQuote(normalized)
    }

    // ----------------------------------------------------------------- trading

    fun openTicket(code: String, side: Side) {
        val normalized = StockCatalog.normalizeCode(code)
        _state.update { current ->
            // Manual orders always belong to the human account.
            val data = current.data.copy(activeAccount = AccountKind.MANUAL)
            if (current.data.activeAccount == AccountKind.AI) store.save(data)
            current.copy(
                ticket = OrderTicket(normalized, side),
                data = data,
                metrics = TradingEngine.metrics(data.manualBook, current.quotes, data.initialCapital),
                message = if (current.data.activeAccount == AccountKind.AI) {
                    "手动下单会进入人工账户，已从 AI 自动账户切换"
                } else {
                    current.message
                }
            )
        }
        ensureQuote(normalized)
    }

    fun closeTicket() {
        _state.update { it.copy(ticket = null) }
    }

    fun submitOrder(side: Side, quantity: Int, limitPrice: Double, isLimit: Boolean) {
        val current = _state.value
        val ticket = current.ticket ?: return
        val quote = current.quotes[ticket.code] ?: run {
            showMessage("行情尚未就绪，请稍后重试")
            return
        }
        try {
            require(quantity > 0) { "请输入有效数量" }
            val manual = current.data.manualBook
            val sharesHeld = manual.positions[ticket.code]?.quantity ?: 0
            if (side == Side.SELL) {
                require(sharesHeld >= quantity) { "可卖数量不足，当前持仓 $sharesHeld 股" }
            }
            var book = manual
            var pending = false
            if (isLimit) {
                require(limitPrice > 0) { "请输入有效限价" }
                val marketable = when (side) {
                    Side.BUY -> limitPrice + 1e-9 >= quote.price
                    Side.SELL -> limitPrice - 1e-9 <= quote.price
                }
                if (marketable) {
                    book = TradingEngine.execute(
                        book, quote, side, quantity,
                        source = OrderSource.MANUAL,
                        note = "限价单即时成交 @${formatPrice(limitPrice)}",
                        priceOverride = quote.price
                    )
                } else {
                    book = TradingEngine.addPending(book, quote, side, quantity, limitPrice)
                    pending = true
                }
            } else {
                book = TradingEngine.execute(
                    book, quote, side, quantity,
                    source = OrderSource.MANUAL,
                    note = "市价模拟成交"
                )
            }
            val data = current.data.withManual(book).copy(activeAccount = AccountKind.MANUAL)
            commit(
                data,
                if (pending) {
                    "人工账户限价委托已提交：${if (side == Side.BUY) "买入" else "卖出"} " +
                        "${quote.name} $quantity 股 @${formatPrice(limitPrice)}"
                } else {
                    "人工账户模拟${if (side == Side.BUY) "买入" else "卖出"}成功：" +
                        "${quote.name} $quantity 股 @${formatPrice(quote.price)}"
                }
            )
            _state.update { it.copy(ticket = null) }
        } catch (e: Exception) {
            showMessage(e.message ?: "委托失败")
        }
    }

    fun cancelPending(id: String) {
        val current = _state.value.data
        val manual = TradingEngine.cancelPending(current.manualBook, id)
        commit(current.withManual(manual), "已撤销人工账户限价委托")
    }

    fun dismissMessage() {
        _state.update { it.copy(message = null) }
    }

    // ---------------------------------------------------------------------- AI

    fun generateAnalysis(codeArg: String? = null) {
        if (analysisJob?.isActive == true) return
        val current = _state.value
        val code = codeArg
            ?: current.aiCode
            ?: current.detail?.quote?.code
            ?: current.data.watchlist.firstOrNull()
        if (code == null) {
            showMessage("请先选择一只股票")
            return
        }
        val normalized = StockCatalog.normalizeCode(code)
        val settings = current.data.aiSettings
        _state.update {
            it.copy(
                aiCode = normalized,
                aiLoading = true,
                aiError = null,
                aiStep = "并行检索行情、隔夜宏观、淡仓与资讯…",
                analysis = if (it.analysisCode == normalized) it.analysis else null,
                detailTab = if (it.screen is Screen.Detail && it.screen.code == normalized)
                    DetailTab.ANALYSIS else it.detailTab
            )
        }
        analysisJob = viewModelScope.launch {
            try {
                val quote = _state.value.quotes[normalized]
                    ?: repo.loadQuote(normalized)
                    ?: throw IllegalStateException("无法获取行情")
                _state.update { it.copy(aiStep = "获取分时、K线与实时盘口…") }
                val detailDeferred = async {
                    _state.value.detail?.takeIf { it.quote.code == normalized }
                        ?: repo.loadDetail(normalized)
                }
                val macroDeferred = async {
                    _state.value.macro?.takeIf { it.isLive } ?: repo.loadMacro()
                }
                val shortDeferred = async {
                    _state.value.shortPosition?.takeIf { it.code == normalized }
                        ?: repo.loadShortPosition(quote)
                }
                val newsDeferred = async {
                    _state.value.news.takeIf {
                        _state.value.newsCode == normalized && it.isNotEmpty()
                    } ?: repo.loadNewsBundle(quote)
                }
                _state.update { it.copy(aiStep = "汇总美债、美元、政策与淡仓信号…") }
                val detail = detailDeferred.await() ?: throw IllegalStateException("K线数据不可用")
                val macro = macroDeferred.await()
                val short = shortDeferred.await()
                val news = newsDeferred.await()
                _state.update {
                    it.copy(
                        macro = macro,
                        shortPosition = short,
                        news = news,
                        newsCode = normalized,
                        aiStep = if (settings.configured) "在线模型生成结论…" else "计算因子权重与风险…"
                    )
                }
                val analysis = repo.analyze(
                    quote = quote,
                    minute = detail.minute,
                    candles = detail.candles,
                    macro = macro,
                    short = short,
                    news = news,
                    aiSettings = settings,
                    candlesAreSynthetic = detail.candlesAreSynthetic
                )
                _state.update {
                    it.copy(
                        analysis = analysis,
                        analysisCode = normalized,
                        aiLoading = false,
                        aiStep = "",
                        aiError = null,
                        quotes = it.quotes + (normalized to quote),
                        metrics = TradingEngine.metrics(it.data.activeBook, it.quotes + (normalized to quote), it.data.initialCapital),
                        detail = it.detail?.takeIf { detail -> detail.quote.code == normalized }?.let { detail ->
                            detail.copy(
                                quote = quote,
                                minute = mergeQuoteIntoMinute(quote, detail.minute),
                                orderBook = repo.buildOrderBook(quote)
                            )
                        } ?: it.detail
                    )
                }
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        aiLoading = false,
                        aiStep = "",
                        aiError = e.message ?: "AI 分析失败"
                    )
                }
            }
        }
    }

    fun saveAiSettings(settings: AiSettings) {
        val sanitized = settings.copy(
            baseUrl = settings.baseUrl.trim().trimEnd('/'),
            model = settings.model.trim(),
            apiKey = settings.apiKey.trim()
        )
        if (sanitized.remoteEnabled && sanitized.apiKey.isBlank()) {
            showMessage("启用在线模型需要填写 API Key")
            return
        }
        if (sanitized.baseUrl.isNotBlank() && !sanitized.baseUrl.startsWith("http")) {
            showMessage("Base URL 需要以 http:// 或 https:// 开头")
            return
        }
        val providerKeys = _state.value.data.aiSettings.apiKeys + sanitized.apiKeys
        val updatedKeys = if (sanitized.apiKey.isBlank()) {
            providerKeys - sanitized.provider
        } else {
            providerKeys + (sanitized.provider to sanitized.apiKey)
        }
        val normalized = sanitized.copy(
            autoUseOnline = sanitized.autoUseOnline && sanitized.remoteEnabled,
            apiKeys = updatedKeys,
            providerModels = _state.value.data.aiSettings.providerModels + sanitized.providerModels +
                (sanitized.provider to sanitized.model),
            providerBaseUrls = _state.value.data.aiSettings.providerBaseUrls + sanitized.providerBaseUrls +
                (sanitized.provider to sanitized.baseUrl)
        )
        onlineAutoCache.clear()
        onlineAutoEpoch++
        commit(_state.value.data.copy(aiSettings = normalized), "AI 模型设置已保存")
        _state.update { it.copy(analysis = null, analysisCode = null) }
    }

    // ------------------------------------------------------------------ auto

    fun setAutoUseOnline(enabled: Boolean) {
        val current = _state.value.data.aiSettings
        if (enabled && !current.configured) {
            showMessage("请先在 AI 模型设置中启用在线模型并填写 API Key")
            return
        }
        if (current.autoUseOnline == enabled) return
        onlineAutoCache.clear()
        onlineAutoEpoch++
        commit(
            _state.value.data.copy(aiSettings = current.copy(autoUseOnline = enabled)),
            if (enabled) "自动买卖将使用在线模型评分" else "自动买卖将使用本地模型评分"
        )
    }

    private data class OnlineAutoCache(val analysis: AiAnalysis, val at: Long)

    private fun ensureOnlineAutoAnalysis(code: String) {
        val settings = _state.value.data.aiSettings
        if (!settings.autoUseOnline || !settings.configured) return
        val now = System.currentTimeMillis()
        val cached = onlineAutoCache[code]
        if (cached != null && now - cached.at < 15 * 60_000L) return
        if (!onlineAutoPreparing.add(code)) return
        val epoch = onlineAutoEpoch
        val evidenceNow = evidence[code]
        val quote = _state.value.quotes[code]
        if (evidenceNow == null || quote == null) {
            onlineAutoPreparing.remove(code)
            return
        }
        viewModelScope.launch {
            try {
                onlineAutoGate.withPermit {
                    if (epoch != onlineAutoEpoch || !_state.value.data.aiSettings.autoUseOnline ||
                        !_state.value.data.aiSettings.configured
                    ) return@withPermit
                    evidence[code]?.let { ev ->
                        val analysis = repo.analyze(
                            quote = quote,
                            minute = ev.minute,
                            candles = ev.candles,
                            macro = ev.macro,
                            short = ev.short,
                            news = ev.news,
                            aiSettings = settings,
                            candlesAreSynthetic = ev.candlesAreSynthetic
                        )
                        if (epoch == onlineAutoEpoch &&
                            _state.value.data.aiSettings.autoUseOnline &&
                            _state.value.data.aiSettings.configured
                        ) {
                            onlineAutoCache[code] = OnlineAutoCache(analysis, System.currentTimeMillis())
                        }
                    }
                }
            } finally {
                onlineAutoPreparing.remove(code)
            }
        }
    }

    fun autoConfigFor(code: String): AutoTradeConfig =
        _state.value.data.autoConfigs[StockCatalog.normalizeCode(code)]
            ?: AutoTradeConfig(code = StockCatalog.normalizeCode(code))

    fun updateAutoConfig(config: AutoTradeConfig) {
        val normalized = StockCatalog.normalizeCode(config.code)
        val old = _state.value.data.autoConfigs[normalized]
        val wasEnabled = old?.enabled == true
        var data = _state.value.data.copy(
            autoConfigs = _state.value.data.autoConfigs + (normalized to config.copy(code = normalized))
        )
        if (config.enabled && !wasEnabled) {
            data = addAutoLog(data, normalized, "START", "自动策略已启动，开始盯盘")
        } else if (!config.enabled && wasEnabled) {
            data = addAutoLog(data, normalized, "STOP", "自动策略已暂停")
        }
        commit(data, if (!config.enabled && wasEnabled) "自动策略已暂停" else if (config.enabled && !wasEnabled) "自动策略已启动" else "策略参数已保存")
        if (config.enabled) {
            ensureAutoEvidence(normalized, force = !wasEnabled, announce = !wasEnabled)
        }
    }

    fun toggleAuto(code: String, enabled: Boolean) {
        updateAutoConfig(autoConfigFor(code).copy(enabled = enabled))
    }

    fun updateAutoRisk(risk: AutoRiskControl) {
        commit(_state.value.data.copy(autoRisk = risk), "自动交易账户级风控已更新")
    }

    private data class AutoEvidence(
        val macro: MacroData,
        val short: ShortPosition?,
        val news: List<NewsItem>,
        val candles: List<Candle>,
        val candlesAreSynthetic: Boolean,
        val minute: List<com.wilin.virtualstock.data.PricePoint>,
        val at: Long
    )

    private fun refreshStaleEvidence() {
        val now = System.currentTimeMillis()
        _state.value.data.autoConfigs.values.filter { it.enabled }.forEach { config ->
            val ev = evidence[config.code]
            if (ev == null || now - ev.at > 15 * 60_000L) {
                ensureAutoEvidence(config.code, force = false, announce = false)
            }
        }
    }

    private fun ensureAutoEvidence(code: String, force: Boolean, announce: Boolean) {
        if (preparingEvidence.contains(code)) return
        val current = evidence[code]
        if (!force && current != null && System.currentTimeMillis() - current.at < 15 * 60_000L) return
        preparingEvidence += code
        viewModelScope.launch {
            try {
                val quote = _state.value.quotes[code] ?: repo.loadQuote(code) ?: return@launch
                val detailDeferred = async { repo.loadDetail(code) }
                val macroDeferred = async {
                    _state.value.macro?.takeIf { it.isLive } ?: repo.loadMacro()
                }
                val shortDeferred = async { repo.loadShortPosition(quote) }
                val newsDeferred = async { repo.loadNewsBundle(quote) }
                val detail = detailDeferred.await() ?: return@launch
                val macro = macroDeferred.await()
                val short = shortDeferred.await()
                val news = newsDeferred.await()
                evidence[code] = AutoEvidence(
                    macro = macro,
                    short = short,
                    news = news,
                    candles = detail.candles,
                    candlesAreSynthetic = detail.candlesAreSynthetic,
                    minute = detail.minute,
                    at = System.currentTimeMillis()
                )
                _state.update {
                    val quotes = it.quotes + (code to quote)
                    it.copy(
                        quotes = quotes,
                        metrics = TradingEngine.metrics(it.data.activeBook, quotes, it.data.initialCapital),
                        macro = macro,
                        shortPosition = short,
                        news = if (it.newsCode == code) news else it.news,
                        autoLastDataAt = System.currentTimeMillis()
                    )
                }
                if (announce) {
                    commit(
                        addAutoLog(
                            _state.value.data, code, "DATA",
                            "隔夜数据已就绪：美债/美元、SFC淡仓、近3日资讯"
                        ),
                        null
                    )
                }
            } catch (_: Exception) {
                if (announce) {
                    commit(
                        addAutoLog(_state.value.data, code, "ERROR", "隔夜数据加载失败，本轮不自动交易"),
                        null
                    )
                }
            } finally {
                preparingEvidence -= code
            }
        }
    }

    private fun evaluateAutoTrades() {
        val snapshot = _state.value
        val enabled = snapshot.data.autoConfigs.values.filter { it.enabled }
        if (enabled.isEmpty()) return
        val settings = snapshot.data.aiSettings
        val autoOnline = settings.autoUseOnline && settings.configured
        for (config in enabled) {
            val quote = _state.value.quotes[config.code] ?: continue
            val ev = evidence[config.code]
            if (ev == null) {
                ensureAutoEvidence(config.code, force = false, announce = false)
                continue
            }
            if (!config.allowOffHours && !MarketClock.isOpen()) continue
            val now = System.currentTimeMillis()
            if (now - (lastAutoTradeAt[config.code] ?: 0L) < 120_000L) continue
            val dataNow = _state.value.data
            val tradesToday = dataNow.autoLogs.count {
                it.code == config.code && it.timestamp >= MarketClock.startOfDayHk() &&
                    it.action in setOf("BUY", "SELL", "STOP", "TAKE")
            }
            if (tradesToday >= config.maxTradesPerDay) continue
            val risk = dataNow.autoRisk
            val openPositions = dataNow.aiBook.positions.size
            val lossCapHit = risk.dailyLossLimitPct > 0 &&
                TradingEngine.metrics(dataNow.aiBook, _state.value.quotes, dataNow.initialCapital).todayPnl <=
                -dataNow.initialCapital * risk.dailyLossLimitPct / 100.0
            val pausedByStops = risk.pauseAfterStops > 0 &&
                consecutiveStops(dataNow.autoLogs, config.code) >= risk.pauseAfterStops
            val minFactors = if (autoOnline) maxOf(config.minConfirmingFactors, 2) else config.minConfirmingFactors
            val position = dataNow.aiBook.positions[config.code]
            val localAnalysis = AiEngine.analyze(
                quote, ev.minute, ev.candles, ev.macro, ev.short, ev.news, ev.candlesAreSynthetic
            )
            val stopPrice = position?.let { it.avgCost * (1 - config.stopLossPct / 100.0) }
            val takePrice = position?.let { it.avgCost * (1 + config.takeProfitPct / 100.0) }
            when {
                position != null && stopPrice != null && quote.price <= stopPrice -> {
                    recordDecisionSnapshot(config.code, quote, localAnalysis, config.budgetHkd)
                    autoSell(config, quote, position, "STOP", "触发止损", localAnalysis)
                }
                position != null && takePrice != null && quote.price >= takePrice -> {
                    recordDecisionSnapshot(config.code, quote, localAnalysis, config.budgetHkd)
                    autoSell(config, quote, position, "TAKE", "触发止盈", localAnalysis)
                }
                else -> {
                    val decisionAnalysis: AiAnalysis? = if (autoOnline) {
                        val cached = onlineAutoCache[config.code]
                        if (cached == null) {
                            ensureOnlineAutoAnalysis(config.code)
                            null
                        } else {
                            if (now - cached.at > 15 * 60_000L) {
                                ensureOnlineAutoAnalysis(config.code)
                            }
                            cached.analysis
                        }
                    } else {
                        localAnalysis
                    }
                    if (decisionAnalysis != null) {
                        recordDecisionSnapshot(config.code, quote, decisionAnalysis, config.budgetHkd)
                        when {
                            position == null && decisionAnalysis.signal == Signal.BUY &&
                                decisionAnalysis.confidence >= config.minConfidence &&
                                AiEngine.confirmingFactorCount(decisionAnalysis) >= minFactors &&
                                !lossCapHit &&
                                openPositions < risk.maxPositions &&
                                !pausedByStops -> {
                                autoBuy(config, quote, decisionAnalysis)
                            }
                            position != null && decisionAnalysis.signal == Signal.SELL &&
                                decisionAnalysis.confidence >= config.minConfidence &&
                                AiEngine.confirmingFactorCount(decisionAnalysis) >= minFactors -> {
                                autoSell(config, quote, position, "SELL", "AI 转空减仓", decisionAnalysis)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun recordDecisionSnapshot(code: String, quote: StockQuote, analysis: AiAnalysis, budgetHkd: Double) {
        val data = _state.value.data
        val now = System.currentTimeMillis()
        val lastAt = data.decisionSnapshots.asReversed()
            .firstOrNull { it.code == code && it.model == analysis.model }
            ?.timestamp ?: 0L
        if (now - lastAt < 60 * 60_000L) return
        val snapshot = AiDecisionSnapshot(
            code = code,
            timestamp = now,
            quoteTimestamp = quote.timestamp,
            price = quote.price,
            isLive = quote.isLive,
            signal = analysis.signal,
            score = analysis.score,
            confidence = analysis.confidence,
            model = analysis.model,
            factorScores = analysis.factors.associate { it.key to it.score },
            dataQuality = analysis.dataQuality,
            availableFactors = analysis.factors.filter { it.available }.map { it.key },
            budgetHkd = budgetHkd,
            lotSize = quote.lotSize
        )
        commit(data.copy(decisionSnapshots = (data.decisionSnapshots + snapshot).takeLast(1200)), null)
    }

    private fun consecutiveStops(logs: List<AutoTradeLog>, code: String): Int {
        var count = 0
        val trades = logs.filter { it.code == code && it.action in setOf("BUY", "SELL", "STOP", "TAKE") }
            .sortedByDescending { it.timestamp }
        for (log in trades) {
            if (log.action == "STOP") count++ else return count
        }
        return count
    }

    private fun buildBuyReason(analysis: AiAnalysis, quote: StockQuote): String {
        val flow = analysis.factors.firstOrNull { it.key == "flow" }?.value ?: ""
        val tech = analysis.factors.firstOrNull { it.key == "technical" }?.value ?: ""
        return "AI 信号偏多（信号强度 ${analysis.confidence}/100，评分 ${"%.2f".format(analysis.score)}，同向因子 ${AiEngine.confirmingFactorCount(analysis)} 个）；" +
            "$flow；$tech；空仓建仓"
    }

    private fun autoBuy(config: AutoTradeConfig, quote: StockQuote, analysis: AiAnalysis) {
        val dataNow = _state.value.data
        val ai = dataNow.aiBook
        val budget = min(config.budgetHkd, ai.cash * 0.95)
        val qty = TradingEngine.quantityForBudget(budget * 0.995, quote.price, quote.lotSize)
        if (qty <= 0) return
        try {
            val newAi = TradingEngine.execute(
                ai, quote, Side.BUY, qty,
                source = OrderSource.AUTO,
                note = "自动买入 · ${analysis.model} · 评分 ${"%.2f".format(analysis.score)} · 信号强度 ${analysis.confidence}/100"
            )
            val newData = dataNow.withAi(newAi)
            lastAutoTradeAt[config.code] = System.currentTimeMillis()
            val trade = newAi.orders.firstOrNull()
            val detailReason = buildBuyReason(analysis, quote)
            val logged = addAutoLog(
                newData, config.code, "BUY",
                "自动买入 ${quote.name} $qty 股 @${formatPrice(quote.price)}，信号强度 ${analysis.confidence}/100",
                trade = trade,
                reason = detailReason,
                signal = analysis.signal,
                confidence = analysis.confidence,
                score = analysis.score,
                model = analysis.model,
                factorScores = analysis.factors.associate { it.key to it.score },
                availableFactors = analysis.factors.filter { it.available }.map { it.key }
            )
            commit(logged, "AI 自动买入 ${quote.name} $qty 股")
        } catch (e: Exception) {
            commit(
                addAutoLog(_state.value.data, config.code, "ERROR", "自动买入失败：${e.message}"),
                null
            )
        }
    }

    private fun autoSell(
        config: AutoTradeConfig,
        quote: StockQuote,
        position: com.wilin.virtualstock.data.Position,
        action: String,
        reason: String,
        analysis: AiAnalysis
    ) {
        try {
            val source = when (action) {
                "STOP" -> OrderSource.STOP_LOSS
                "TAKE" -> OrderSource.TAKE_PROFIT
                else -> OrderSource.AUTO
            }
            val dataNow = _state.value.data
            val modelLabel = when (action) {
                "STOP" -> "本地规则 · 止损"
                "TAKE" -> "本地规则 · 止盈"
                else -> analysis.model
            }
            val newAi = TradingEngine.execute(
                dataNow.aiBook, quote, Side.SELL, position.quantity,
                source = source,
                note = "$reason · ${modelLabel} · 评分 ${"%.2f".format(analysis.score)}"
            )
            val newData = dataNow.withAi(newAi)
            lastAutoTradeAt[config.code] = System.currentTimeMillis()
            val trade = newAi.orders.firstOrNull()
            val detailReason = when (action) {
                "STOP" -> "现价 ${formatPrice(quote.price)} 触发止损（成本 ${formatPrice(position.avgCost)}，止损线 ${formatPrice(position.avgCost * (1 - config.stopLossPct / 100.0))}）"
                "TAKE" -> "现价 ${formatPrice(quote.price)} 触发止盈（成本 ${formatPrice(position.avgCost)}，止盈线 ${formatPrice(position.avgCost * (1 + config.takeProfitPct / 100.0))}）"
                else -> "AI 转为偏空（信号强度 ${analysis.confidence}/100，评分 ${"%.2f".format(analysis.score)}）；" +
                    (analysis.factors.firstOrNull { it.key == "flow" }?.value ?: "")
            }
            val logged = addAutoLog(
                newData, config.code, action,
                "$reason：卖出 ${quote.name} ${position.quantity} 股 @${formatPrice(quote.price)}",
                trade = trade,
                reason = detailReason,
                signal = analysis.signal,
                confidence = analysis.confidence,
                score = analysis.score,
                model = modelLabel,
                factorScores = analysis.factors.associate { it.key to it.score },
                availableFactors = analysis.factors.filter { it.available }.map { it.key }
            )
            commit(logged, "$reason：AI 已卖出 ${quote.name} ${position.quantity} 股")
        } catch (e: Exception) {
            commit(
                addAutoLog(_state.value.data, config.code, "ERROR", "$reason 卖出失败：${e.message}"),
                null
            )
        }
    }

    private fun addAutoLog(
        data: AppData,
        code: String,
        action: String,
        message: String,
        trade: TradeRecord? = null,
        reason: String = "",
        signal: Signal? = null,
        confidence: Int = 0,
        score: Double = 0.0,
        model: String = "",
        factorScores: Map<String, Double> = emptyMap(),
        availableFactors: List<String> = emptyList()
    ): AppData {
        val log = AutoTradeLog(
            id = UUID.randomUUID().toString(),
            code = code,
            message = message,
            timestamp = System.currentTimeMillis(),
            action = action,
            tradeId = trade?.id.orEmpty(),
            side = trade?.side,
            quantity = trade?.quantity ?: 0,
            price = trade?.price ?: 0.0,
            reason = reason,
            signal = signal,
            confidence = confidence,
            score = score,
            model = model,
            factorScores = factorScores,
            availableFactors = availableFactors
        )
        return data.copy(autoLogs = (listOf(log) + data.autoLogs).take(150))
    }

    // ------------------------------------------------------------------ misc

    fun loadNews(code: String, quote: StockQuote) {
        if (newsJob?.isActive == true) newsJob?.cancel()
        _state.update {
            it.copy(
                newsLoading = true,
                newsError = null,
                news = if (it.newsCode == code) it.news else emptyList(),
                newsCode = code
            )
        }
        newsJob = viewModelScope.launch {
            try {
                val news = repo.loadNewsBundle(quote)
                _state.update {
                    if (it.newsCode == code) {
                        it.copy(news = news, newsLoading = false, newsError = null)
                    } else it
                }
            } catch (e: Exception) {
                _state.update {
                    if (it.newsCode == code) {
                        it.copy(newsLoading = false, newsError = e.message ?: "资讯加载失败")
                    } else it
                }
            }
        }
    }

    fun chartCandles(period: ChartPeriod): List<Candle> {
        val candles = _state.value.detail?.candles ?: return emptyList()
        return repo.aggregateCandles(candles, period)
    }

    fun stockName(code: String): String =
        _state.value.quotes[code]?.name ?: StockCatalog.find(code)?.name ?: code

    fun selectAccount(kind: AccountKind) {
        val data = _state.value.data.copy(activeAccount = kind)
        store.save(data)
        _state.update { current ->
            current.copy(
                data = data,
                metrics = TradingEngine.metrics(data.activeBook, current.quotes, data.initialCapital),
                message = if (kind == AccountKind.AI) "已切换到 AI 自动账户" else "已切换到人工账户"
            )
        }
    }

    private fun AppData.withManual(book: AccountBook): AppData =
        copy(accounts = accounts + (AccountKind.MANUAL to book))

    private fun AppData.withAi(book: AccountBook): AppData =
        copy(accounts = accounts + (AccountKind.AI to book))

    private fun commit(data: AppData, message: String?) {
        synchronized(dataMutex) {
            store.save(data)
            _state.update {
                it.copy(
                    data = data,
                    metrics = TradingEngine.metrics(data.activeBook, it.quotes, data.initialCapital),
                    message = message ?: it.message
                )
            }
        }
    }

    private fun showMessage(message: String) {
        _state.update { it.copy(message = message) }
    }

    fun formatRelative(timestamp: Long): String {
        if (timestamp <= 0) return "尚未更新"
        val diff = System.currentTimeMillis() - timestamp
        return when {
            diff < 60_000 -> "刚刚"
            diff < 3_600_000 -> "${diff / 60_000} 分钟前"
            diff < 86_400_000 -> "${diff / 3_600_000} 小时前"
            else -> "${diff / 86_400_000} 天前"
        }
    }

    fun latestTradeFor(code: String): TradeRecord? =
        _state.value.data.orders.firstOrNull { it.code == code }

    fun signalLabel(signal: Signal): String = when (signal) {
        Signal.BUY -> "偏多"
        Signal.SELL -> "偏空"
        Signal.HOLD -> "观望"
    }

    fun confidenceDisplay(analysis: AiAnalysis?): String {
        if (analysis == null) return "--"
        return "${analysis.confidence}%"
    }

    fun strength(analysis: AiAnalysis?): Float =
        analysis?.let { ((it.score + 1f) / 2f).toFloat().coerceIn(0f, 1f) } ?: 0.5f

    fun hasRemoteModel(): Boolean = _state.value.data.aiSettings.configured

    fun absScore(analysis: AiAnalysis?): Double = analysis?.let { abs(it.score) } ?: 0.0
}
