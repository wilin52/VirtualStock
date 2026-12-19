# VirtualStock 架构设计文档

> 版本：1.0  
> 日期：2026-12-17  
> 范围：Android 港股模拟盘 VirtualStock  
> 重点：本地模型 / 在线模型、交易文档（交易记录与审计日志）设计

本文中的“交易文档”指**可持久化、可关联、可回放的结构化交易记录**，不是 PDF 或 Word 回单。交易文档包括：下单意图、限价委托、成交回单、AI 决策日志、持仓快照、复盘摘要和问答记录。

---

## 1. 系统总览

### 1.1 技术基线

| 项目 | 设计 |
| --- | --- |
| 平台 | Android |
| 语言 | Kotlin |
| UI | Jetpack Compose + Material 3 |
| 最低版本 | API 24 |
| 编译 / 目标版本 | API 37 |
| 架构模式 | 单 Activity、单 ViewModel、单向数据流 |
| 依赖注入 | 无 Hilt，构造简单对象 |
| 本地存储 | SharedPreferences 内的单个 JSON 文档 |
| 网络 | 原生 HttpURLConnection / 协程 |
| AI | 本地 `AiEngine` + 可选 OpenAI 兼容在线模型 |
| 账户 | 人工账户与 AI 自动账户完全隔离 |

### 1.2 分层架构

```mermaid
flowchart TD
    UI[Compose Screens] --> VM[AppViewModel]
    VM --> QE[QaEngine / QaOptimizer / ReviewEngine]
    VM --> AI[AiEngine 本地模型]
    VM --> LLM[LlmClient 在线模型]
    VM --> TE[TradingEngine]
    VM --> REPO[MarketRepository]
    REPO --> API[MarketApi 公开数据接口]
    VM --> STORE[AppStore SharedPreferences]
    LLM --> EXT[OpenAI 兼容 chat/completions]
    TE --> DOC[AccountBook / TradeRecord / AutoTradeLog]
    VM --> DOC
```

| 层 | 主要职责 | 关键文件 |
| --- | --- | --- |
| UI 层 | 页面、导航、图表、点击交互、下单表单 | `ui/AppRoot.kt`、`ui/screens/*.kt`、`ui/components/*.kt` |
| 应用状态层 | 页面状态、轮询、提交事务、协调模型与交易 | `AppViewModel.kt` |
| AI 层 | 本地打分、在线增强、问答、复盘、策略优化 | `ai/AiEngine.kt`、`ai/LlmClient.kt`、`ai/QaEngine.kt`、`ai/QaOptimizer.kt`、`ai/ReviewEngine.kt` |
| 交易领域层 | 撮合、费用、持仓、盈亏、限价结算 | `data/TradingEngine.kt` |
| 数据层 | 行情、分时、K 线、宏观、淡仓、新闻 | `data/MarketRepository.kt`、`data/MarketApi.kt` |
| 持久化层 | AppData 序列化、加载、保存 | `data/AppStore.kt` |
| 领域模型 | 账户、订单、成交、日志、AI 配置、问答消息 | `data/Models.kt` |

### 1.3 代码结构

```text
app/src/main/java/com/wilin/virtualstock/
├── MainActivity.kt
├── AppViewModel.kt              # 状态、轮询、交易、模型编排
├── data/
│   ├── Models.kt                # 所有领域数据模型、格式化工具
│   ├── TradingEngine.kt         # 成交、费用、限价、持仓、今日盈亏
│   ├── MarketApi.kt             # 腾讯 / FRED / SFC / Google News
│   ├── MarketRepository.kt      # 行情缓存、聚合、在线分析入口
│   └── AppStore.kt              # SharedPreferences JSON v2
├── ai/
│   ├── AiEngine.kt              # 本地量化打分
│   ├── LlmClient.kt             # 在线模型 enhance / chat / tool loop
│   ├── QaEngine.kt              # 本地问答 + 在线系统提示上下文
│   ├── QaOptimizer.kt           # 自动策略优化方案
│   └── ReviewEngine.kt          # 本地自动交易复盘
└── ui/
    ├── AppRoot.kt
    ├── components/              # 图表、卡片、标签、输入框
    └── screens/                 # 自选、行情、交易、AI、我的、详情、问答等
```

### 1.4 运行时状态

`AppUiState` 是内存中的完整页面状态。业务上最重要的是 `AppData`，它会被持久化：

| 状态 | 位置 | 持久化 |
| --- | --- | --- |
| 账户、持仓、订单、待成交委托 | `AppData.accounts` | 是 |
| 自选、AI 配置、自动策略、自动日志 | `AppData` | 是 |
| 在线模型设置、API Key | `AppData.aiSettings` | 是 |
| 行情快照、当前详情、图表周期、AI 研判结果 | `AppUiState` | 否 |
| 在线问答消息、问答模式、优化提案 | `AppUiState` | 否，仅内存 |
| 在线自动评分缓存 | `AppViewModel` 私有 Map | 否 |

大部分业务变更通过 `commit(data, message)` 完成：保存 JSON、更新状态、重算当前账户的 `AccountMetrics`。

### 1.5 轮询与事件循环

```mermaid
sequenceDiagram
    participant Poll as startPolling
    participant Repo as MarketRepository
    participant VM as AppViewModel
    participant TE as TradingEngine
    participant AE as AiEngine
    participant LLM as 在线模型

    loop 工作日详情页约 4 秒 / 其他页约 8 秒 / 周末约 30 秒
        Poll->>VM: refreshQuotes()
        VM->>Repo: loadQuotes()
        Repo-->>VM: 实时或缓存/演示行情
        VM->>TE: settlePending(人工账户)
        VM->>TE: metrics(activeBook)
        VM->>Repo: 宏观、详情分时
        VM->>AE: 本地打分
        opt 自动买卖开启在线模型
            VM->>LLM: 在线评分/工具查询
            LLM-->>VM: 信号、置信度、评分
        end
        VM->>VM: evaluateAutoTrades()
        VM->>VM: ensureDailyRecommendations()
    end
```

轮询顺序是：先发布最新报价，再尝试结算限价单，再刷新详情分时与宏观，最后执行自动策略评估。自动策略的隔夜数据每 15 分钟刷新一次。

---

## 2. 双账户与交易域

### 2.1 账户隔离

```text
AccountKind.MANUAL -> manualBook
AccountKind.AI     -> aiBook
```

| 规则 | 说明 |
| --- | --- |
| 人工下单 | 永远进入 `manualBook` |
| AI 自动策略 | 永远进入 `aiBook` |
| 手工单与 AI 自动单 | 不共享现金、持仓、收益、费用 |
| AI 自动策略开关 | 只影响 `aiBook`，不改变人工持仓 |
| 详情交易历史 / 图表买卖点 | 可以同时展示两个账户，但需标明账户归属 |
| 账户切换 | 只影响当前查看的 activeBook 与指标 |

AI 自动配置按股票独立存在，通过 `autoConfigs[code]` 保存。账户对比页分别计算人工账户和 AI 自动账户的收益、费用、胜率和持仓。

### 2.2 交易类型

| 交易类型 | 入口 | 账户 | 说明 |
| --- | --- | --- | --- |
| 人工市价买入/卖出 | 交易页、详情页、AI 自动页快捷入口 | 人工 | 立即用最新报价撮合 |
| 人工限价委托 | 人工账户票据 | 人工 | 进入 `pendingOrders`，轮询中满足条件才成交 |
| AI 自动买入 | 自动策略 | AI | 信号、置信度、因子数、预算、冷却时间、每日次数共同约束 |
| AI 信号卖出 | 自动策略 | AI | 偏空且置信度、因子数达标 |
| AI 止损 | 自动策略 | AI | 本地价格规则，先于信号判断 |
| AI 止盈 | 自动策略 | AI | 本地价格规则，先于信号判断 |
| AI 撤销人工限价 | 人工票据 | 人工 | 只撤销待成交记录 |

### 2.3 成交与费用

`TradingEngine` 是模拟交易核心：

```mermaid
flowchart LR
    T[OrderIntent] --> M{市价还是限价}
    M -->|市价| E[execute]
    M -->|限价| P[create PendingOrder]
    P -->|轮询价格穿越| E
    E --> B[更新 AccountBook]
    B --> O[追加 TradeRecord]
    O --> M1[重算 AccountMetrics]
    E --> L[可选 AutoTradeLog]
```

费用构成：

| 费用 | 规则 |
| --- | --- |
| 佣金 | `max(3.0, gross * 0.03%)` |
| 印花税 | `ceil(gross * 0.1%)`（买卖双边，首个整元） |
| 交易费 | `gross * 0.00565%` |
| SFC 征费 | `gross * 0.0027%` |
| AFRC 征费 | `gross * 0.00015%` |
| 合计 | `FeeBreakdown.total` |

当前 `TradeRecord.fee` 只保存总费用；费用分项在计算后汇总，不单独持久化。

### 2.4 持仓与盈亏

- 成本使用**加权平均成本**，买入费用计入持仓成本；不是 FIFO。
- 卖出费用从净收入里扣除，并计入已实现盈亏。
- `totalAssets = cash + 持仓市值`。
- `totalPnl = totalAssets - initialCapital`。
- `todayPnl` 不是简单的“今日持仓数量 × 今日价格变化”，而是：
  - 先重构昨日收盘时点的现金和持仓；
  - 再与当前总权益比较；
  - 这样能正确处理今天新开仓、清仓、费用和资金流。
- 今日盈亏使用香港时区的交易日起点。
- 午夜后到开盘前，当前行情可能仍属于上一交易日：此时以该快照价作为今日起点，不把上一交易日的全天涨跌误算成今日；新交易时段行情更新后再按昨收计算。

### 2.5 当前明确约束

1. **待成交限价单不占用资金/股票**：下单时会检查可用资金或持仓，但后续多张委托可能重复使用同一笔现金或同一批持仓；成交时仍会再次校验，失败则保留在待成交列表并产生提示。
2. **待成交单与最终成交回单没有持久化的关联 ID**：成交后 `PendingOrder` 被移除，`TradeRecord.id` 是新生成的 UUID，原委托 ID 不保留。
3. **`TradeStatus` 枚举已定义但当前业务主要通过 `pendingOrders` 是否存在表达状态**。
4. 每个账户最多保留最近 500 笔 `TradeRecord`；自动日志最多 150 条。
5. 持仓和现金是 materialized snapshot（物化快照），交易记录是历史流水；当前不会在启动时从历史流水重放重建持仓。

这些约束不影响当前模拟交易，但在扩展成真实交易系统或完整审计系统时需要补齐。

---

## 3. 交易文档设计

### 3.1 文档定义

本系统的交易文档分为 6 类：

| 文档 | 是否持久化 | 作用 |
| --- | --- | --- |
| 下单意图 `OrderTicket` | 否 | UI 当前选择：股票、方向；提交后生成具体订单 |
| 待成交委托 `PendingOrder` | 是 | 限价委托，存在于 `AccountBook.pendingOrders` 时表示未成交 |
| 成交回单 `TradeRecord` | 是 | 已成交的不可变交易流水，交易文档的核心 |
| AI 决策日志 `AutoTradeLog` | 是 | 自动策略为什么开仓/平仓/止损/止盈，以及当时模型与数据 |
| 持仓快照 `Position` | 是 | 当前持仓数量与含费加权成本 |
| 复盘文档 `AiReviewResult` | 否 | 由成交、日志、行情派生的复盘视图 |

策略参数 `AutoTradeConfig`、账户台账 `AccountBook`、问答消息 `QaMessage` 是交易文档的配置与查询上下文。

### 3.2 文档关联关系

```mermaid
erDiagram
    ACCOUNT_BOOK ||--o{ TRADE_RECORD : contains
    ACCOUNT_BOOK ||--o{ PENDING_ORDER : contains
    ACCOUNT_BOOK ||--o{ POSITION : holds
    TRADE_RECORD ||--o| AUTO_TRADE_LOG : "tradeId 关联"
    ACCOUNT_BOOK ||--o{ AUTO_TRADE_CONFIG : configures
    AI_REVIEW ||--o{ TRADE_RECORD : summarizes
    ACCOUNT_BOOK {
        double cash
        double realizedPnl
        double totalFees
    }
    TRADE_RECORD {
        string id
        string side
        int quantity
        double price
        string source
        double fee
        double net
        double realizedPnl
    }
    AUTO_TRADE_LOG {
        string id
        string tradeId
        string action
        string model
        string signal
    }
```

### 3.3 TradeRecord：成交回单字段

| 字段 | 类型 | 含义 |
| --- | --- | --- |
| `id` | String | 成交唯一 UUID |
| `code` | String | 5 位港股代码 |
| `name` | String | 股票名称快照 |
| `side` | BUY / SELL | 买卖方向 |
| `quantity` | Int | 成交股数 |
| `price` | Double | 成交价 |
| `gross` | Double | 成交金额，按 `price × quantity` 四舍五入两位 |
| `fee` | Double | 总费用（不保存分项） |
| `net` | Double | 买入为负的现金流出，卖出为正的现金流入 |
| `timestamp` | Long | 成交时间，毫秒时间戳 |
| `source` | OrderSource | MANUAL / AI / AUTO / STOP_LOSS / TAKE_PROFIT / LIMIT |
| `note` | String | 备注；AI 自动单包含模型、评分、置信度 |
| `realizedPnl` | Double | 卖出已实现盈亏；买入为 0 |
| `costBasis` | Double | 卖出成本基础，或买入的含费总成本 |

核心不变量：

```text
gross = round2(price * quantity)
buy.net = -(gross + fee)
sell.net = gross - fee
buy.realizedPnl = 0
sell.realizedPnl = round2((price - avgCost) * quantity - fee)
sell.costBasis = round2(avgCost * quantity)
```

### 3.4 PendingOrder：限价委托字段

| 字段 | 类型 | 含义 |
| --- | --- | --- |
| `id` | String | 委托唯一 UUID |
| `code` | String | 股票代码 |
| `name` | String | 股票名称 |
| `side` | BUY / SELL | 方向 |
| `quantity` | Int | 委托股数 |
| `limitPrice` | Double | 限价 |
| `createdAt` | Long | 创建时间 |

成交规则：

- 买入：最新价 `<= limitPrice` 时成交，按 `min(limitPrice, latest)` 成交。
- 卖出：最新价 `>= limitPrice` 时成交，按 `max(limitPrice, latest)` 成交。
- 委托记录成交失败时仍保留在待成交列表，并产生提示。
- 取消委托直接从 `pendingOrders` 删除。

### 3.5 AutoTradeLog：AI 决策日志字段

| 字段 | 类型 | 含义 |
| --- | --- | --- |
| `id` | String | 日志 UUID |
| `code` | String | 股票代码 |
| `message` | String | 人类可读事件 |
| `timestamp` | Long | 事件时间 |
| `action` | String | BUY / SELL / STOP / TAKE / START / STOP / DATA / ERROR / CONFIG |
| `tradeId` | String | 对应成交 `TradeRecord.id`，事件类日志为空 |
| `side` | BUY / SELL? | 方向 |
| `quantity` | Int | 数量 |
| `price` | Double | 价格 |
| `reason` | String | 下单原因 |
| `signal` | Signal? | 当时模型信号 |
| `confidence` | Int | 当时置信度 |
| `score` | Double | 当时综合评分 |
| `model` | String | 产生信号的实际模型，或本地规则标签 |

`action` 区分：

| action | 是否交易 | 说明 |
| --- | --- | --- |
| `BUY` / `SELL` | 是 | 自动账户开仓/信号平仓 |
| `STOP` / `TAKE` | 是 | 本地止损/止盈规则 |
| `START` / `STOP` | 否 | 策略启停 |
| `DATA` | 否 | 隔夜数据就绪或刷新 |
| `ERROR` | 否 | 行情、模型或执行失败 |
| `CONFIG` | 否 | 用户确认应用了问答优化方案 |

模型归属规则：

- 本地信号：`本地量化引擎`
- 在线信号：`在线模型 · {model}`
- 在线调用失败后本地回退：`本地量化引擎（在线模型调用失败）`
- 止损/止盈：`本地规则 · 止损` / `本地规则 · 止盈`

订单备注 `TradeRecord.note` 也会写入模型来源，因此日志被截断后，成交回单仍保留可读的模型信息。

### 3.6 交易文档生命周期

```mermaid
stateDiagram-v2
    [*] --> Intent
    Intent --> Pending: 限价单
    Intent --> Filled: 市价单
    Pending --> Filled: 价格穿越 limit
    Pending --> Cancelled: 用户撤单
    Filled --> [*]
    Cancelled --> [*]
```

人工市价：

```mermaid
sequenceDiagram
    participant UI as 交易页
    participant VM as AppViewModel
    participant TE as TradingEngine
    participant DB as AccountBook
    UI->>VM: submitManualOrder
    VM->>TE: execute(manualBook, quote, side, qty)
    TE->>DB: 扣/加现金、更新持仓
    TE-->>DB: 追加 TradeRecord
    VM->>DB: 保存 AppData
    VM-->>UI: 刷新 metrics 与成交历史
```

AI 自动：

```mermaid
sequenceDiagram
    participant Poll as 自动评估
    participant EV as Evidence
    participant AI as AiEngine / 在线评分
    participant CFG as AutoTradeConfig
    participant TE as TradingEngine
    participant LOG as AutoTradeLog
    Poll->>EV: 准备行情/宏观/淡仓/新闻/分时
    Poll->>AI: analyze()
    AI-->>Poll: signal / confidence / score
    Poll->>CFG: 检查 minConfidence、因子数、每日次数、冷却
    Poll->>TE: execute(aiBook)
    TE-->>Poll: TradeRecord
    Poll->>LOG: 追加 BUY / SELL / STOP / TAKE
    LOG-->>Poll: tradeId 关联
```

### 3.7 持久化格式与保留策略

`AppStore` 使用：

```text
SharedPreferences 名称: virtual_stock_store
key: app_data
顶层 version: 2
```

`AppData` 持久化内容：

- 是否完成初始引导
- 初始资金
- 当前查看账户
- 两个账户各自的现金、持仓、成交、待成交、已实现盈亏和累计费用
- 自选股
- 自动策略配置
- 自动日志
- AI 设置
- 创建时间

保留策略：

- `AccountBook.orders` 最多 500 条，新增成交追加到头部。
- `autoLogs` 最多 150 条。
- 真实 Q&A 消息只在内存中，应用重启或清空后丢失。
- 在线自动评分缓存只在内存中，重启后重新请求。

### 3.8 交易文档示例

```json
{
  "id": "2f5d6c8e-6d1d-4d8d-a1a7-09e3b7f1c9a2",
  "code": "09911",
  "name": "赤子城科技",
  "side": "BUY",
  "quantity": 2000,
  "price": 8.4,
  "gross": 16800.0,
  "fee": 24.97,
  "net": -16824.97,
  "timestamp": 1784275200000,
  "source": "AUTO",
  "note": "自动买入 · 在线模型 · deepseek-chat · 评分 0.42 · 置信度 68%",
  "realizedPnl": 0.0,
  "costBasis": 16824.97
}
```

```json
{
  "id": "c1d8f7b2-9be4-4e33-96f3-0fd3d7a6f7aa",
  "code": "09911",
  "message": "AI 自动买入 赤子城科技 2000 股",
  "timestamp": 1784275200000,
  "action": "BUY",
  "tradeId": "2f5d6c8e-6d1d-4d8d-a1a7-09e3b7f1c9a2",
  "side": "BUY",
  "quantity": 2000,
  "price": 8.4,
  "reason": "AI 信号偏多（置信度 68%，评分 0.42，同向因子 4 个）；主动买盘占优；价格站上短期均线；空仓建仓",
  "signal": "BUY",
  "confidence": 68,
  "score": 0.42,
  "model": "在线模型 · deepseek-chat"
}
```

### 3.9 图表中的交易文档投影

详情页走势不是另一套交易记录，而是从两个账户的 `TradeRecord` 投影：

- 分时按成交时间映射到分钟点；日K/周K/月K 按成交日映射到对应 K 线。
- 人工账户和 AI 自动账户分别分组：
  - 圆形：人工账户
  - 方形：AI 自动账户
  - `B` 买入、`S` 卖出、`T` 同一时点同一账户既有买入又有卖出
  - 标记旁显示该账户在该点的总成交数量
- 选中或拖动到某个时点后，悬浮提示追加买卖价格、数量和模型归属。
- 下方成交摘要可点击，打开明细弹窗；弹窗的逐笔成交按人工账户和 AI自动账户分成两段，不再混排。
- 同一个时点若两个账户都有成交，标记左右错开。

### 3.10 交易文档的演进建议

后续扩展建议：

1. 将 `positions`、`cash` 与历史流水之间增加重建/对账逻辑。
2. 给 `PendingOrder` 增加 `status`、`filledAt`、`linkedTradeId`、`cancelledAt`、`cancelReason`。
3. 限价买入冻结资金、限价卖出冻结股票，避免多张委托重复占用。
4. 将交易流水作为 append-only event log，账户快照由重放派生。
5. 将交易文档迁出 SharedPreferences，改用 SQLite/Room 或本地文件数据库，并增加版本迁移。
6. 导出交易回单 / 对账单（PDF/CSV）时以 `TradeRecord + AutoTradeLog` 为数据源。

---

## 4. 本地模型

### 4.1 定位

本地模型 `AiEngine` 是确定性的可解释量化规则引擎，不依赖网络，不训练价格预测模型。它的输出可以被追溯到一个因子和一项公开数据。

本地模型在多个位置使用：

- 详情页 AI 研判（在线模型不可用时的主引擎）
- 行情页每日 AI 推荐
- AI 自动交易的默认信号来源
- 自动止损/止盈之外的风险判断
- 交易问答的本地规则回答
- AI 复盘 `ReviewEngine`

### 4.2 输入

| 输入 | 用途 |
| --- | --- |
| `StockQuote` | 当前价、涨跌幅、日内高低、成交量 |
| `List<PricePoint>` | 分时累计成交量估算主动买卖 |
| `List<Candle>` | MA5、MA20、5 日动量 |
| `MacroData` | 美债、美联储利率、美元指数、恒指 |
| `ShortPosition?` | SFC 淡仓比例 |
| `List<NewsItem>` | 中国政策新闻和个股/淡仓新闻情绪 |

### 4.3 因子权重

| 因子 | 权重 | 计算要点 |
| --- | --- | --- |
| 价格动量 `momentum` | 17% | 日内涨跌幅 60% + 5 日涨幅 40% |
| 主动买卖 `flow` | 18% | 分时累计成交量按价格方向拆分后的主动买盘比例 |
| 技术结构 `technical` | 16% | 价与 MA5、MA20 关系 + 5 日动量 |
| 美债/利率 `rates` | 16% | 10 年期美债、美联储利率水平与变化 |
| 美元流动性 `dollar` | 7% | 美元指数变化 |
| 中国政策 `china` | 10% | 中国政策新闻关键词情绪 |
| 个股资讯 `news` | 10% | 个股/淡仓新闻关键词情绪 |
| 淡仓压力 `short` | 6% | SFC 淡仓占已发行股本比例 |

```text
score = sum(factor_i * weight_i)   // -1 .. 1
signal = BUY if score >= 0.18
         SELL if score <= -0.18
         HOLD otherwise
```

置信度不是盈利概率，而是由评分换算的展示指标：

- `|score| < 0.08`：约 45%～58%
- 其他：约 52%～92%

### 4.4 同向因子与自动交易门槛

`confirmingFactorCount(analysis)` 统计与信号方向一致且 `score * direction >= 0.15` 的因子数：

- 自动策略配置 `minConfirmingFactors` 控制最少同向因子数。
- 自动策略还受 `minConfidence`、`maxTradesPerDay`、`allowOffHours`、2 分钟冷却、止损/止盈优先次序约束。

### 4.5 本地模型的边界

- 不预测未来价格，不保证收益。
- 规则因子权重固定，当前问答优化器不会修改因子权重。
- 不使用本地因子生成订单，订单仍由 `TradingEngine` 以最新模拟行情执行。
- 离线演示行情、宏观回退数据会降低可信度，并写入 AI 风险提示和数据质量说明。

---

## 5. 在线模型

### 5.1 配置与总开关

`AiSettings` 字段：

| 字段 | 默认值 | 作用 |
| --- | --- | --- |
| `remoteEnabled` | false | 在线模型主开关；控制股票评分/问答是否走在线 |
| `autoUseOnline` | false | 自动买卖是否使用在线模型，依赖主开关和已配置 Key |
| `baseUrl` | `https://api.deepseek.com/v1` | OpenAI 兼容接口 |
| `model` | `deepseek-chat` | 模型名 |
| `apiKey` | 空 | 仅在配置并使用在线功能时发送给服务商 |

`configured = remoteEnabled && apiKey.isNotBlank() && baseUrl.isNotBlank()`。

在线能力分三条路径：

1. **研究增强**：`/chat/completions` 返回结构化评分/信号/置信度/总结。
2. **自动交易**：同一结构化评分在自动策略开关打开时进入 AI 自动账户决策。
3. **交易问答**：支持普通 `chat` 与 function calling 工具调用。

### 5.1.1 多服务商支持

`AiSettings.provider` + `AiProviders` 描述服务商元数据（Base URL、默认模型、接口风格、Key 前缀）：

| 服务商 | 接口风格 | 在线问答工具 |
| --- | --- | --- |
| DeepSeek | OpenAI 兼容 `/chat/completions` | 支持 |
| Codex (OpenAI) | OpenAI 兼容 `/chat/completions` | 支持 |
| Claude (Anthropic) | Anthropic `/v1/messages` | 回退普通 chat |
| Gemini (Google) | `generateContent` | 回退普通 chat |

`LlmClient` 根据 `providerInfo.style` 路由请求，并提供 `listModels()` 从各家 `/models` 接口拉取模型列表。模型选择页可切换到任一服务商、拉取模型列表或手动填写任意模型 ID。

### 5.2 在线研究增强：`LlmClient.enhance`

流程：

```mermaid
sequenceDiagram
    participant VM as AppViewModel
    participant Repo as MarketRepository
    participant Local as AiEngine
    participant LLM as LlmClient.enhance
    participant API as 在线模型

    VM->>Repo: analyze(quote, minute, candles, macro, short, news, aiSettings)
    Repo->>Local: 先计算本地基线
    Local-->>Repo: AiAnalysis
    alt remoteEnabled && API Key 已配置
        Repo->>LLM: 发送本地因子 + 宏观 + 新闻摘要
        LLM->>API: POST /chat/completions
        API-->>LLM: JSON signal/confidence/score/summary
        LLM-->>Repo: 覆盖信号、置信度、评分、结论、风险
    else 未配置或调用失败
        Repo-->>VM: 本地引擎，或标注“在线模型调用失败”
    end
```

- 在线模型返回的 `score`、`signal`、`confidence` 会覆盖本地分析结果。
- 卡片会标注评分来源是本地模型、在线模型还是本地回退。
- 在线模型失败不会阻断主流程，会退回本地引擎。
- 本地因子拆解仍保留，作为模型解释参考。

### 5.2.1 在线结果一致性

`LlmClient.enhance` 只把在线模型的 `score` 作为权威输入，`signal` 与 `confidence` 由本地 `AiEngine.signalForScore / confidenceForScore` 重新推导，避免在线模型返回互相矛盾的 `signal / confidence`。在线自动模式额外要求至少 2 个本地同向因子，作为“在线评分 + 本地共识”过滤。

### 5.3 在线自动买卖

```mermaid
sequenceDiagram
    participant Eval as evaluateAutoTrades
    participant Cache as OnlineAutoCache
    participant API as 在线模型
    participant TE as TradingEngine
    participant LOG as AutoTradeLog

    Eval->>Cache: 查询该股票在线分析（约 15 分钟 TTL）
    alt 缓存缺失/过期
        Eval->>API: 异步重新评分（全局最多 2 个并发）
    end
    Eval->>Eval: 先检查本地止损/止盈
    alt 无止损止盈
        Eval->>Eval: 使用缓存信号 + minConfidence + 因子数 + 冷却 + 每日次数
        Eval->>TE: 满足条件才执行
        TE->>LOG: 写入 tradeId、signal、confidence、score、model
    end
```

| 机制 | 设计 |
| --- | --- |
| 开关 | AI 设置和自动策略页的「自动买卖使用在线模型」，默认关闭 |
| 依赖 | 需先启用在线模型并填写 API Key |
| 缓存 | 每只股票约 15 分钟；最多同时 2 个在线请求 |
| 优先级 | 止损/止盈本地立即检查；在线信号不绕过本地风控 |
| 失败 | 在线评分失败回退本地，并在订单日志记录实际模型 |
| 共识 | 在线自动模式至少要求 2 个本地同向因子 |
| 风控 | 账户级：最大同时持仓数、当日亏损熔断、连续止损暂停，仅限制新开仓 |
| 停止/止盈归属 | `本地规则 · 止损` / `本地规则 · 止盈` |

在线自动评分不持久化，应用重启后会重新查询；每次自动评估最多在需要时触发一次新评分。

### 5.4 交易问答：本地问答与在线问答

模式：

- `QaMode.LOCAL`：规则引擎 `QaEngine.answer`
- `QaMode.ONLINE`：`LlmClient.chatWithTools`，支持工具调用

在线问答的上下文包括：

- 当前模拟账户、持仓、订单、复盘摘要
- 当前关注订单/股票
- 最近问答历史
- 模型通过工具查询到的线上行情、日 K、新闻、宏观数据

### 5.5 工具调用 agent

在线问答采用 OpenAI 兼容 `chat/completions` 的 `tools` / function calling：

| 工具 | 参数 | 返回 |
| --- | --- | --- |
| `query_stock_data` | `code` 必填；`days`、`include_news`、`include_short` 可选 | 最新报价、日 K、区间统计、MA5/10/20、分时摘要；可选新闻、SFC 淡仓 |
| `query_market_overview` | 无 | 美债、美联储利率、美元指数、恒指快照 |
| `search_news` | `query` 必填；`limit` 可选 | Google News 新闻标题与来源 |

循环：

```mermaid
sequenceDiagram
    participant Model as 在线模型
    participant Client as LlmClient.chatWithTools
    participant VM as AppViewModel
    participant Data as 公开数据源

    VM->>Client: 系统提示 + 历史 + 问题 + tools
    Client->>Model: POST /chat/completions
    alt 模型返回 tool_calls
        Model-->>Client: tool_calls
        Client->>VM: executeQaAgentTool(name, arguments)
        VM->>Data: 行情/日K/新闻/宏观查询
        Data-->>VM: 数据
        VM-->>Client: 工具结果
        Client->>Model: assistant(tool_calls) + tool results
        Model-->>Client: 最终回答或继续调用工具
    else 模型直接回答
        Model-->>Client: final content
    end
    Client-->>VM: 最终回答
```

- 最多允许约 4 轮工具调用。
- 工具结果作为 `role=tool` 消息回传；请求循环会持续到模型返回最终文本。
- 系统提示要求：涉及最新 price、走势、K线、新闻、淡仓、宏观时必须先调用工具。
- 只在模型返回失败或缺少必要工具时，应用才会回退到旧的“先预取数据再普通 chat”路径。
- 回答上方显示实际查询范围；该备注来自工具结果的 `note` 和回退预取结果。

### 5.6 在线问答的数据回退

`AppViewModel.loadQaOnlineData` 保留作为回退：

1. 识别问题中的股票代码、股票名称或关注标的。
2. 查询最新报价、腾讯日 K（“近一周”默认 5 个交易日）、分时摘要、相关新闻、SFC 淡仓、宏观/恒指快照。
3. 把查询结果拼进系统提示，再调用普通 `chat`。
4. 如果在线模型接口失败，回退到本地 `QaEngine.answer`，并说明在线调用失败。

### 5.7 问答优化

`QaOptimizer` 用于“帮我优化自动策略”类问题：

- 本地规则生成 `QaOptimizationPlan`。
- 在线模型可返回 JSON 参数修改建议。
- 所有远程建议都经过本地范围和字段校验。
- 只允许修改已有 AI 自动策略的以下参数：
  - 最低置信度
  - 最少同向因子数
  - 每日最大成交次数
  - 休市演练
  - 预算
  - 止损/止盈
- 用户必须在卡片上点击「应用到自动策略」，否则不修改任何配置。
- 不修改人工账户、不改因子权重、不直接下单。

### 5.8 在线模型的安全、成本与隐私

| 项 | 当前设计 |
| --- | --- |
| 订单执行 | 在线模型不能直接下单；只返回分数、信号或建议 |
| 自动流控 | 最低置信度、同向因子、冷却、每日次数、止损止盈优先 |
| 优化 | 需用户确认；远程 JSON 本地校验 |
| 工具权限 | 仅查询，无下单/撤单工具 |
| 缓存 | 自动评分约 15 分钟、最多 2 并发 |
| 失败 | 研究、自动评分、问答均有本地或预取回退 |
| API Key | 保存在应用私有 SharedPreferences，当前明文；不写入 APK |
| 隐私 | 在线问答会发送问题、相关账户摘要和查询数据给模型接口 |
| 成本 | 在线研究、在线自动评分、在线问答和工具调用都可能消耗 Token；界面提示约 15 分钟刷新和额外成本 |

---

## 6. 模型路由矩阵

| 功能 | 默认 | 在线开关 | 在线模型用途 | 失败策略 |
| --- | --- | --- | --- | --- |
| 个股 AI 研判 | 本地 | `remoteEnabled` | 返回评分、信号、置信度、总结 | 本地回退 |
| 每日 AI 推荐 | 本地扫描 + top N 在线复核 | `remoteEnabled` 已配置即启用 | 重新评分高/低候选 | 在线失败回退本地 |
| 自动交易信号 | 本地 | `autoUseOnline` + `remoteEnabled` | 信号、置信度、评分 | 本地回退并记录模型 |
| 止损/止盈 | 本地规则 | 不受在线开关影响 | 无 | 立即执行 |
| 自动复盘 | 本地 + 可选在线复盘 | `remoteEnabled` 已配置即启用 | 复盘结论与改进建议 | 在线失败回退本地 |
| 交易问答 | 本地规则 | 用户切换 `QaMode.ONLINE` | function calling 工具 + 回答 | 预取数据 chat，再本地 |
| 问答策略优化 | 本地规则 | 可用远程 | 生成参数建议 | 本地方案 |
| 详情图表 | 本地数据投影 | 无 | 无 | 无 |

---

## 7. 数据源、缓存与更新

| 数据 | 来源 | 缓存/刷新 |
| --- | --- | --- |
| 港股报价 | 腾讯 `qt.gtimg.cn` 的 `r_hk` | 每轮轮询；失败时使用上次缓存或离线演示 |
| 分时 | 腾讯 minute 接口 | 详情页 30 秒缓存；打开详情时刷新 |
| 日 K | 腾讯 `web.ifzq.gtimg.cn` | 详情页 10 分钟缓存；K 线失败可能回退合成数据 |
| 港股搜索 | 腾讯 smartbox + 本地股票池 | 输入防抖后查询 |
| 美债/美联储/美元 | FRED、美国财政部、纽约联储、Frankfurter 代理 | 10 分钟缓存 |
| SFC 淡仓 | 香港证监会周度 CSV | 当前会话按股票缓存 |
| 新闻 | Google News RSS | 宏观新闻约 5 分钟缓存；个股页面每次按需刷新 |
| 宏观/恒指 | 上述接口聚合 | 10 分钟缓存 |
| 盘口 | 本地模拟生成 | 非交易所十档数据，明确标注模拟 |

在线问答工具中的 `query_stock_data` 使用“真实日 K 请求”，不把详情页的合成 K 线当作线上数据；失败时会明确告诉模型无法获取。在线问答工具还会使用 Google News 检索关键词，以及宏观/利率/美元/恒指快照。

---

## 8. UI 与导航

- 单 Activity：`MainActivity` 注入 `AppViewModel`，由 `AppRoot` 渲染当前 `Screen`。
- 页面使用 sealed `Screen` 导航，不引入 Navigation Compose。
- 主导航：自选、行情、交易、AI、我的。
- 详细页：图表、轮证、资讯、分析、公司。
- 图表交互：
  - 分时、5 日、日 K、周 K、月 K 支持点击/拖动十字线。
  - 悬浮提示显示价格、成交量或 OHLC。
  - 成交点按账户区分形状，按 B/S/T 区分方向，并显示数量。
  - 下方成交摘要可点击查看该时点逐笔明细。
- 本地/在线切换入口：
  - AI 投研页的模型设置
  - 交易问答页顶部模型模式
  - 自动策略页的「自动买卖使用在线模型」
  - AI 模型设置页的自动买卖开关

---

## 9. 测试与可观测性

当前 JVM 单元测试（共 40 个）覆盖：

- 双账户隔离
- 本地 AI 打分与因子
- 交易费用、买卖、持仓、今日盈亏、上一交易时段快照、限价单
- 分时合并一致性
- 问答本地解释、无卖出条件、人工/AI 订单区分、策略优化识别
- 策略优化参数解析、合并与应用
- 图表日期/成交点映射
- 在线评分 mock 接口解析
- 同一时点人工/AI 交易汇总

可观测性：

- 自动交易日志记录 signal、confidence、score、action、reason、model、tradeId。
- 成交备注包含 AI 模型标签。
- 图表和复盘都从交易文档派生。
- 在线问答回答带 `dataNote`，展示实际查询范围。
- 当前没有 Crashlytics、埋点 SDK 或远程日志上传。

---

## 10. 已知约束与后续路线

### 10.1 当前约束

- 无真实券商接入，全部为模拟撮合。
- 无 Room，全部业务状态序列化为 SharedPreferences 中的单个 JSON。
- API Key 为明文保存；Android 清单当前允许备份。
- 限价单未冻结资金/股票，也没有成交后的原委托 ID 关联。
- 交易流水有 500 条上限，自动日志有 150 条上限，不是完整审计存储。
- 在线自动评分不持久化，重启后重新请求；在线信号不绕过本地风控。
- 在线问答 agent 依赖模型服务商支持 `tools` / function calling；不支持时回退普通 chat。
- 每日 AI 推荐默认本地快速扫描；在线模型已配置时，对本地评分最高的前 5 只和最低的前 5 只做在线复核后重新排序，避免全量调用模型产生大量 Token。
- 问答消息只在内存中；重启会丢失。

### 10.2 建议演进

1. 交易流水改为 append-only event log，并从流水重建账户快照。
2. 限价委托增加冻结、状态、原委托 ID、取消原因，支持完整委托生命周期。
3. 将存储迁到 SQLite/Room，支持迁移、查询与导出。
4. 为在线工具调用增加请求/工具调用审计和额度控制。
5. 增加更细的模型路由：按功能、股票、成本或置信度选择本地/在线。
6. 对在线工具结果做结构化 JSON 化，便于模型稳定解析与前端审计。
7. 增加导出交易回单/月度对账单的文档模板。

---

## 11. 结论

VirtualStock 的核心设计可以概括为：

- **本地模型负责确定性打分和风控，在线模型负责增强研究、可选自动评分和工具化问答。**
- **交易文档以 `TradeRecord` 为成交核心，以 `AutoTradeLog` 为 AI 决策审计，以 `AccountBook` 为当前账户快照。**
- **模型不能直接下单；订单必须经过 `TradingEngine` 和本地风控；在线优化建议必须经用户确认。**
- **所有模型输出都通过网络失败回退、本地校验和日志归属保持可解释、可追踪。**
