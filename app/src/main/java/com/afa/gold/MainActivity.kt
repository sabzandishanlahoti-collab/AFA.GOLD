package com.afa.gold

import java.util.UUID
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.afa.gold.broker.MarketDataState
import com.afa.gold.broker.BrokerReadOnlySnapshot
import com.afa.gold.broker.AccountDataState
import com.afa.gold.broker.BrokerPositionDataState
import com.afa.gold.broker.BrokerConnectionProfile
import com.afa.gold.broker.BrokerConnectionProfileStore
import com.afa.gold.broker.TickCandleChartSnapshot
import com.afa.gold.broker.TickCandleState
import com.afa.gold.broker.Quote
import com.afa.gold.core.TradeHistory
import com.afa.gold.core.TradeHistoryFilter
import com.afa.gold.core.PositionSide
import com.afa.gold.core.TradeHistoryStore
import com.afa.gold.core.PositionBook
import com.afa.gold.core.PortfolioProfitSummary
import com.afa.gold.core.PaperTradingEngine
import com.afa.gold.core.PositionMarketQuote
import com.afa.gold.core.SignalEvaluation
import com.afa.gold.core.EngineName
import com.afa.gold.core.EngineApproval
import com.afa.gold.core.EngineReport
import com.afa.gold.core.MarketSignalAnalyzer
import java.io.File
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Gold = Color(0xFFFFD84D)
private val Copper = Color(0xFFFF9D42)
private val Neon = Color(0xFF29E6D0)
private val Panel = Color(0xFF101C28)
private val Background = Color(0xFF050A12)
private val Muted = Color(0xFFE0EAF4)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashJournal.install(applicationContext)
        setContent { AfaGoldScreen() }
    }
}

@Composable
private fun BrokerConnectionSettings() {
    val context = LocalContext.current
    val store = remember(context) { BrokerConnectionProfileStore(context) }
    var pastedCode by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(runCatching { store.load() }.getOrNull() != null) }
    var status by remember {
        mutableStateOf(
            if (saved) "AFA CODE SAVED • ACCOUNT ACTIVATION PENDING"
            else "PASTE YOUR AFA ACTIVATION CODE"
        )
    }
    Card(
        modifier = Modifier.fillMaxWidth().border(1.dp, Neon.copy(alpha = 0.28f), RoundedCornerShape(14.dp)),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Panel)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            SectionHeading("AFA ACCOUNT", "ONE-TIME ACTIVATION")
            Text("No broker server, port, password or symbol setup.", color = Muted, fontSize = 12.sp)
            OutlinedTextField(
                value = pastedCode,
                onValueChange = { pastedCode = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("AFA1-XXXXX-XXXXX-XXXXX-XXXXX") },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Gold,
                    unfocusedBorderColor = Copper,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    cursorColor = Gold
                )
            )
            Button(
                onClick = {
                    runCatching {
                        val profile = BrokerConnectionProfile.parse(pastedCode)
                        store.save(profile)
                        profile
                    }.onSuccess {
                        saved = true
                        pastedCode = ""
                        status = "CODE SAVED • SERVER ACTIVATION NOT YET AVAILABLE"
                    }.onFailure {
                        status = it.message ?: "INVALID AFA CODE"
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Background)
            ) { Text("ACTIVATE AFA ACCOUNT") }
            if (saved) {
                OutlinedButton(
                    onClick = {
                        store.clear()
                        saved = false
                        status = "AFA CODE CLEARED"
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("REMOVE ACTIVATION CODE") }
            }
            Text(status, color = if (saved) Gold else Muted, fontSize = 12.sp)
            Text(
                "Your broker connection is managed by AFA. Never enter your broker password in this field.",
                color = Muted,
                fontSize = 12.sp
            )
        }
    }
}


@Composable
private fun TickerAllConnectionPanel(
    onConfigurationChanged: () -> Unit,
    liveState: MarketDataState?
) {
    val context = LocalContext.current
    val store = remember(context) { com.afa.gold.broker.TickerAllConfigStore(context) }
    val savedConfig = remember(store) { runCatching { store.load() }.getOrNull() }
    var apiKey by remember(savedConfig) { mutableStateOf(savedConfig?.apiKey ?: "") }
    var accountId by remember(savedConfig) { mutableStateOf(savedConfig?.accountId ?: "") }
    var symbol by remember(savedConfig) { mutableStateOf(savedConfig?.symbol ?: "XAUUSD") }
    var status by remember(savedConfig) {
        mutableStateOf(if (savedConfig != null) "CONFIG SAVED • WAITING FOR BROKER TICKS" else "FREE DEMO FEED NOT CONFIGURED")
    }
    Card(
        modifier = Modifier.fillMaxWidth().border(1.dp, Neon.copy(alpha = 0.35f), RoundedCornerShape(14.dp)),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Panel)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            SectionHeading("TICKERALL • MT5 DEMO", "FREE PLAN • HTTPS + WEBSOCKET")
            Text("Connect your Alpari MT5 demo in the TickerAll dashboard first. Then paste its API key and account ID here. Do not enter your Alpari password in AFA.", color = Muted, fontSize = 12.sp)
            OutlinedTextField(
                value = apiKey, onValueChange = { apiKey = it.trim() },
                modifier = Modifier.fillMaxWidth(), label = { Text("TickerAll API key") },
                singleLine = true, visualTransformation = PasswordVisualTransformation()
            )
            OutlinedTextField(
                value = accountId, onValueChange = { accountId = it.trim() },
                modifier = Modifier.fillMaxWidth(), label = { Text("Broker account ID (acc_...)") },
                singleLine = true
            )
            OutlinedTextField(
                value = symbol, onValueChange = { symbol = it.trim() },
                modifier = Modifier.fillMaxWidth(), label = { Text("Alpari symbol") },
                singleLine = true
            )
            Button(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    runCatching {
                        val config = com.afa.gold.broker.TickerAllConfig(apiKey, accountId, symbol)
                        store.save(config)
                    }.onSuccess {
                        status = "SAVED • WAITING FOR FIRST LIVE TICK"
                        onConfigurationChanged()
                    }.onFailure {
                        status = it.message ?: "INVALID TICKERALL CONFIGURATION"
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Background)
            ) { Text("SAVE & CONNECT DEMO FEED") }
            OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    runCatching { store.clear() }.onSuccess {
                        apiKey = ""; accountId = ""; symbol = "XAUUSD"
                        status = "TICKERALL CONFIGURATION CLEARED"
                        onConfigurationChanged()
                    }.onFailure { status = it.message ?: "CLEAR FAILED" }
                }
            ) { Text("CLEAR TICKERALL CONFIGURATION") }
            val live = liveState as? MarketDataState.Live
            if (live != null) {
                Text("LIVE TICK ACCEPTED • ${live.symbol} • BID ${live.bid} • ASK ${live.ask}", color = Neon, fontSize = 11.sp)
            } else {
                Text(status, color = Gold, fontSize = 11.sp)
            }
            Text("Free plan demo streaming only. AFA does not send orders through this adapter yet. The feed reports bid/ask; it does not supply traded volume.", color = Muted, fontSize = 10.sp)
        }
    }
}

@Composable
private fun ReadOnlyBridgeSettingsPanel(onConfigurationChanged: () -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { com.afa.gold.broker.ReadOnlyBridgeConfigStore(context) }
    val savedConfig = remember(store) { runCatching { store.load() }.getOrNull() }
    var endpoint by remember(savedConfig) { mutableStateOf(savedConfig?.endpoint ?: "") }
    var token by remember(savedConfig) { mutableStateOf(savedConfig?.token ?: "") }
    var symbol by remember(savedConfig) { mutableStateOf(savedConfig?.symbol ?: "XAUUSD") }
    var status by remember { mutableStateOf(if (savedConfig != null) "CONFIGURATION LOADED • NOT TESTED" else "READ-ONLY BRIDGE NOT CONFIGURED") }
    var busy by remember { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Panel)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            SectionHeading("READ-ONLY QUOTE BRIDGE", "HTTPS • TEST ONLY")
            Text("Requires an HTTPS endpoint reachable from this device. Never expose the desktop bridge directly to the public internet.", color = Muted, fontSize = 12.sp)
            OutlinedTextField(endpoint, { endpoint=it }, modifier=Modifier.fillMaxWidth(), label={Text("HTTPS endpoint")}, singleLine=true)
            OutlinedTextField(token, { token=it }, modifier=Modifier.fillMaxWidth(), label={Text("Bearer token")}, singleLine=true, visualTransformation=PasswordVisualTransformation())
            OutlinedTextField(symbol, { symbol=it }, modifier=Modifier.fillMaxWidth(), label={Text("Symbol")}, singleLine=true)
            Button(modifier=Modifier.fillMaxWidth(), enabled=!busy, onClick={
                val config=runCatching { com.afa.gold.broker.ReadOnlyBridgeConfig(endpoint,token,symbol) }.getOrNull()
                if(config==null) status="INVALID CONFIGURATION • HTTPS AND TOKEN REQUIRED"
                else {
                    runCatching { store.save(config) }.onSuccess {
                        busy=true; status="TESTING READ-ONLY QUOTE…"
                        onConfigurationChanged()
                        scope.launch {
                            val result=runCatching { com.afa.gold.broker.ReadOnlyHttpQuoteBridge(config.endpoint,config.token,config.symbol).quote() }
                            status=when(val state=result.getOrElse { MarketDataState.Disconnected }) {
                                is MarketDataState.Live -> "QUOTE ACCEPTED • ${state.symbol} • BID ${state.bid} • ASK ${state.ask}"
                                is MarketDataState.Rejected -> "QUOTE REJECTED • ${state.reason}"
                                MarketDataState.Disconnected -> "CONNECTION FAILED • CHECK HTTPS TUNNEL AND DESKTOP BRIDGE"
                            }
                            busy=false
                        }
                    }.onFailure { status=it.message ?: "SAVE FAILED" }
                }
            }, colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Background)) { Text(if(busy) "TESTING…" else "SAVE & TEST QUOTE") }
            OutlinedButton(modifier=Modifier.fillMaxWidth(), onClick={
                runCatching { store.clear() }.onSuccess { endpoint=""; token=""; symbol="XAUUSD"; status="CONFIGURATION CLEARED"; onConfigurationChanged() }.onFailure { status=it.message ?: "CLEAR FAILED" }
            }) { Text("CLEAR SAVED BRIDGE") }
            Text(status, color=if(status.startsWith("QUOTE ACCEPTED")) Gold else Muted, fontSize=10.sp)
            Text("This test does not feed trading signals, execute orders, or claim a persistent live connection.", color=Muted, fontSize=9.sp)
        }
    }
}

@Composable
fun AfaGoldScreen(
    marketDataState: MarketDataState = MarketDataState.Disconnected,
    tickCandleSnapshot: TickCandleChartSnapshot? = null,
    tickCandleSnapshots: StateFlow<TickCandleChartSnapshot>? = null,
    positionBook: PositionBook? = null,
    floatingProfit: PortfolioProfitSummary? = null,
    accountMetrics: AccountMetrics? = null,
    brokerReadOnlySnapshots: StateFlow<BrokerReadOnlySnapshot>? = null,
    onClosePosition: ((String) -> Unit)? = null,
    onCloseAllPositions: (() -> Unit)? = null,
    injectedPaperTradingEngine: PaperTradingEngine? = null,
    signalEvaluation: SignalEvaluation? = null
) {
    val brokerSnapshotFlow: Flow<BrokerReadOnlySnapshot?> = brokerReadOnlySnapshots ?: remember { flowOf(null) }
    val brokerSnapshot by brokerSnapshotFlow.collectAsState(initial = null)
    val context = LocalContext.current
    val uiPreferences = remember(context) { context.getSharedPreferences("afa-ui-preferences", android.content.Context.MODE_PRIVATE) }
    var persianUi by remember(uiPreferences) { mutableStateOf(uiPreferences.getBoolean("persian_ui", false)) }
    val bridgeConfigStore = remember(context) { com.afa.gold.broker.ReadOnlyBridgeConfigStore(context) }
    val tickerAllConfigStore = remember(context) { com.afa.gold.broker.TickerAllConfigStore(context) }
    var tickerAllConfigRevision by remember { mutableStateOf(0) }
    val tickerAllConfig = remember(tickerAllConfigStore, tickerAllConfigRevision) { runCatching { tickerAllConfigStore.load() }.getOrNull() }
    var bridgeMarketState by remember { mutableStateOf<MarketDataState?>(null) }
    var bridgeConfigRevision by remember { mutableStateOf(0) }
    val bridgeConfig = remember(bridgeConfigStore, bridgeConfigRevision) { runCatching { bridgeConfigStore.load() }.getOrNull() }
    val activeSymbol = tickerAllConfig?.symbol ?: bridgeConfig?.symbol ?: "XAUUSD"
    val tickStore = remember(activeSymbol) { com.afa.gold.broker.TickCandleChartStore(ticksPerCandle = 20, expectedSymbol = activeSymbol) }
    var bridgeTickSnapshot by remember(activeSymbol) { mutableStateOf(tickStore.snapshot()) }
    LaunchedEffect(bridgeConfig, tickerAllConfig, tickStore) {
        bridgeMarketState = MarketDataState.Disconnected
        bridgeTickSnapshot = tickStore.snapshot()
        if (tickerAllConfig != null) {
            val tickSource = com.afa.gold.broker.TickerAllTickDataPort(tickerAllConfig.apiKey, tickerAllConfig.accountId)
            try {
                tickSource.subscribe(tickerAllConfig.symbol) { tick ->
                    val ask = tick.ask
                    if (ask != null) {
                        bridgeMarketState = com.afa.gold.broker.MarketDataPipeline(expectedSymbol = tickerAllConfig.symbol)
                            .evaluate(Quote(tick.symbol, tick.price, ask, tick.timestampMillis), System.currentTimeMillis())
                        bridgeTickSnapshot = tickStore.onTick(tick)
                    }
                }
            } finally {
                bridgeTickSnapshot = tickStore.disconnect()
                bridgeMarketState = MarketDataState.Disconnected
            }
        } else if (bridgeConfig != null) {
            val quoteSource = com.afa.gold.broker.ReadOnlyHttpQuoteBridge(bridgeConfig.endpoint, bridgeConfig.token, bridgeConfig.symbol)
            launch {
                com.afa.gold.broker.ReadOnlyQuotePollingSession(
                    quoteSource, 500L,
                    com.afa.gold.broker.MarketDataPipeline(expectedSymbol = bridgeConfig.symbol)
                ).collect { state -> bridgeMarketState = state }
            }
            val tickSource = com.afa.gold.broker.ReadOnlyHttpTickDataPort(bridgeConfig.endpoint, bridgeConfig.token, 500L)
            com.afa.gold.broker.TickCandleStreamSession(tickSource, bridgeConfig.symbol, tickStore).collect { snapshot ->
                bridgeTickSnapshot = snapshot
            }
        }
    }
    val fallbackSnapshotFlow: Flow<TickCandleChartSnapshot?> = remember(tickCandleSnapshot) {
        flowOf(tickCandleSnapshot)
    }
    val snapshotSource: Flow<TickCandleChartSnapshot?> = tickCandleSnapshots ?: fallbackSnapshotFlow
    val injectedTickSnapshot by snapshotSource.collectAsState(initial = tickCandleSnapshot)
    val displayedTickSnapshot = tickCandleSnapshots?.let { injectedTickSnapshot } ?: bridgeTickSnapshot
    var analysisNowMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    val marketDataPipeline = remember(bridgeConfig?.symbol) {
        com.afa.gold.broker.MarketDataPipeline(expectedSymbol = bridgeConfig?.symbol ?: "XAUUSD")
    }
    // Prefer a fresh broker quote; if it has expired, fall back to a fresh bridge quote.
    // A stale broker snapshot must never mask a usable independently configured bridge.
    val rawMarketState = marketDataPipeline.selectFresh(
        brokerSnapshot?.market,
        bridgeMarketState,
        marketDataState,
        analysisNowMillis
    )
    val displayedMarketState = remember(rawMarketState, analysisNowMillis) {
        marketDataPipeline.refresh(rawMarketState, analysisNowMillis)
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(500L)
            analysisNowMillis = System.currentTimeMillis()
        }
    }
    val signalAnalyzer = remember { MarketSignalAnalyzer() }
    val analysisQuote = (rawMarketState as? MarketDataState.Live)?.let { live ->
        Quote(
            symbol = live.symbol,
            bid = live.bid,
            ask = live.ask,
            timestampMillis = live.timestampMillis
        )
    }
    val initialSignalEvaluation = remember(displayedTickSnapshot, rawMarketState, signalEvaluation) {
        signalEvaluation ?: signalAnalyzer.evaluate(
            candles = displayedTickSnapshot?.candles.orEmpty(),
            quote = analysisQuote,
            nowMillis = System.currentTimeMillis(),
            expectedSymbol = bridgeConfig?.symbol ?: "XAUUSD"
        )
    }
    val latestCandleCloseTime = displayedTickSnapshot?.candles?.lastOrNull()?.closeTimeMillis
    val analyzedSignal = remember(initialSignalEvaluation, analysisQuote, latestCandleCloseTime, analysisNowMillis) {
        signalAnalyzer.revalidate(
            evaluation = initialSignalEvaluation,
            quote = analysisQuote,
            latestCandleCloseTimeMillis = latestCandleCloseTime,
            nowMillis = analysisNowMillis,
            expectedSymbol = bridgeConfig?.symbol ?: "XAUUSD"
        )
    }
    val historyStore = remember(context) {
        TradeHistoryStore(File(context.filesDir, "trade-history.afa"))
    }
    val historyLoad = remember(historyStore) {
        runCatching { historyStore.load() }
    }
    val paperAccountSnapshotStore = remember(context) {
        com.afa.gold.core.PaperAccountSnapshotStore(File(context.filesDir, "paper-account.afa"))
    }
    val paperConfigStore = remember(context) {
        com.afa.gold.core.PaperTradingConfigStore(File(context.filesDir, "paper-config.afa"))
    }
    var savedPaperConfig by remember(paperConfigStore) {
        mutableStateOf(runCatching { paperConfigStore.load() }.getOrNull())
    }
    val configuredPaperEngine = remember(savedPaperConfig, paperAccountSnapshotStore) {
        savedPaperConfig?.let { config ->
            val recovered = runCatching { paperAccountSnapshotStore.load() }.getOrNull()
            runCatching { PaperTradingEngine(config, initialSnapshot = recovered) }.getOrNull()
        }
    }
    val paperTradingEngine = injectedPaperTradingEngine ?: configuredPaperEngine
    fun persistPaperAccount(snapshot: com.afa.gold.core.PaperTradingSnapshot): Boolean =
        runCatching { paperAccountSnapshotStore.save(snapshot) }.isSuccess
    var selectedWorkspace by remember { mutableStateOf("CHART") }
    // Recover persisted paper-account display state even before a trading engine is injected.
    // This is read-only recovery: it does not invent a trading configuration or quote source.
    var paperSnapshot by remember(paperTradingEngine, paperAccountSnapshotStore) {
        mutableStateOf(paperTradingEngine?.snapshot() ?: runCatching { paperAccountSnapshotStore.load() }.getOrNull())
    }
    var paperActionStatus by remember { mutableStateOf<String?>(null) }
    var autoPaperEnabled by remember { mutableStateOf(false) }
    var autoPaperVolumeText by remember(paperTradingEngine?.instrumentSpec) {
        mutableStateOf(paperTradingEngine?.instrumentSpec?.volumeMinimum?.stripTrailingZeros()?.toPlainString() ?: "")
    }
    val autoPaperVolume = runCatching { BigDecimal(autoPaperVolumeText.trim()) }.getOrNull()
    val paperSignalExecutor = remember { com.afa.gold.core.PaperSignalExecutor() }
    val paperQuote = (displayedMarketState as? MarketDataState.Live)
        ?.takeIf {
            val currentAge = analysisNowMillis - it.timestampMillis
            currentAge in 0L..5_000L
        }
        ?.let {
            runCatching {
                PositionMarketQuote(BigDecimal.valueOf(it.bid), BigDecimal.valueOf(it.ask))
            }.getOrNull()
        }
    val activePositionBook = paperSnapshot?.book ?: positionBook
    val marketSymbol = (displayedMarketState as? MarketDataState.Live)?.symbol
    val canStartAutoPaper = paperTradingEngine?.instrumentSpec?.let { spec ->
        paperQuote != null && autoPaperVolume != null && spec.acceptsVolume(autoPaperVolume) &&
            spec.symbol.equals(marketSymbol, ignoreCase = true)
    } == true
    // Protective exits use a stricter freshness bound than the account display.
    // A quote older than 1.5 seconds must never trigger an automatic paper close.
    val protectionQuote = (displayedMarketState as? MarketDataState.Live)
        ?.takeIf {
            val currentAge = analysisNowMillis - it.timestampMillis
            currentAge in 0L..1_500L
        }
        ?.let {
            runCatching {
                PositionMarketQuote(BigDecimal.valueOf(it.bid), BigDecimal.valueOf(it.ask))
            }.getOrNull()
        }
    LaunchedEffect(autoPaperEnabled, analyzedSignal, paperTradingEngine, paperQuote, marketSymbol, autoPaperVolumeText) {
        if (autoPaperEnabled) {
            val activeEngine = paperTradingEngine
            val activeQuote = paperQuote
            val activeSymbol = marketSymbol
            val activeVolume = runCatching { BigDecimal(autoPaperVolumeText.trim()) }.getOrNull()
            if (activeEngine != null && activeQuote != null && !activeSymbol.isNullOrBlank() &&
                activeVolume != null && activeEngine.instrumentSpec?.symbol.equals(activeSymbol, ignoreCase = true)
            ) {
                val sourceQuote = (displayedMarketState as? MarketDataState.Live)
                if (sourceQuote != null) {
                    val execution = paperSignalExecutor.execute(
                        evaluation = analyzedSignal,
                        engine = activeEngine,
                        volume = activeVolume,
                        quote = activeQuote,
                        quoteTimestampMillis = sourceQuote.timestampMillis,
                        nowMillis = analysisNowMillis
                    )
                    if (execution.accepted) {
                        paperSnapshot = execution.snapshot
                        val historySaved = runCatching { historyStore.replace(execution.snapshot.history) }.isSuccess
                        val accountSaved = persistPaperAccount(execution.snapshot)
                        paperActionStatus = if (historySaved && accountSaved) {
                            "AUTO PAPER ENTRY • ${execution.positionId}"
                        } else "AUTO ENTRY ACCEPTED • ACCOUNT SAVE FAILED"
                    }
                }
            }
        }
    }
    LaunchedEffect(paperTradingEngine, protectionQuote, marketSymbol) {
        val activeEngine = paperTradingEngine
        val activeQuote = protectionQuote
        val activeSymbol = marketSymbol
        if (activeEngine != null && activeQuote != null && !activeSymbol.isNullOrBlank()) {
            val protection = activeEngine.processProtection(
                mapOf(activeSymbol to activeQuote),
                System.currentTimeMillis()
            )
            if (protection.triggeredPositionIds.isNotEmpty()) {
                paperSnapshot = protection.state
                val historySaved = runCatching { historyStore.replace(protection.state.history) }.isSuccess
                val accountSaved = persistPaperAccount(protection.state)
                paperActionStatus = when {
                    !historySaved || !accountSaved -> "PROTECTIVE EXIT EXECUTED • SAVE FAILED"
                    else -> "AUTO PROTECTION CLOSED • ${protection.triggeredPositionIds.joinToString()}"
                }
            }
        }
    }
    val closeOne: ((String) -> Unit)? = when {
        paperTradingEngine != null && paperQuote != null -> { id ->
            val position = paperSnapshot?.book?.openPositions?.firstOrNull { it.id == id }
            val activeSymbol = marketSymbol?.trim()
            if (position == null || activeSymbol.isNullOrBlank() ||
                !position.symbol.orEmpty().trim().equals(activeSymbol, ignoreCase = true)
            ) {
                paperActionStatus = "PAPER CLOSE BLOCKED • MATCHING SYMBOL QUOTE REQUIRED"
            } else {
                val result = paperTradingEngine.close(id, paperQuote, System.currentTimeMillis())
                paperSnapshot = result.state
                val persisted = if (result.accepted) { val historyPersisted = runCatching { historyStore.replace(result.state.history) }.isSuccess; val snapshotPersisted = persistPaperAccount(result.state); historyPersisted && snapshotPersisted } else true
                paperActionStatus = when {
                    !result.accepted -> "PAPER CLOSE REJECTED • ${result.error}"
                    !persisted -> "POSITION CLOSED • HISTORY SAVE FAILED"
                    else -> "PAPER POSITION CLOSED • $id"
                }
            }
        }
        paperTradingEngine != null -> null
        else -> onClosePosition
    }
    val closeEvery: (() -> Unit)? = when {
        paperTradingEngine != null && paperQuote != null -> {
            val positions = paperSnapshot?.book?.openPositions.orEmpty()
            val activeSymbol = marketSymbol?.trim()
            val allMatchActiveSymbol = positions.isNotEmpty() && !activeSymbol.isNullOrBlank() &&
                positions.all { it.symbol.orEmpty().trim().equals(activeSymbol, ignoreCase = true) }
            if (allMatchActiveSymbol) ({
                val result = paperTradingEngine.closeAll(
                    mapOf(activeSymbol!! to paperQuote),
                    System.currentTimeMillis()
                )
                paperSnapshot = result.state
                val persisted = if (result.accepted) { val historyPersisted = runCatching { historyStore.replace(result.state.history) }.isSuccess; val snapshotPersisted = persistPaperAccount(result.state); historyPersisted && snapshotPersisted } else true
                paperActionStatus = when {
                    !result.accepted -> "PAPER CLOSE ALL REJECTED • ${result.error}"
                    !persisted -> "CLOSE ALL COMPLETE • ACCOUNT SNAPSHOT SAVE FAILED"
                    else -> "PAPER CLOSE ALL COMPLETE • ${result.closedPositionIds.size} POSITIONS"
                }
            }) else null
        }
        paperTradingEngine != null -> null
        else -> onCloseAllPositions
    }

    MaterialTheme {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Background)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("AFA GOLD", color = Gold, fontSize = 23.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp)
                    Text("XAUUSD  •  TRADING TERMINAL", color = Muted, fontSize = 9.sp, letterSpacing = 1.sp)
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("DEMO / PAPER", color = Gold, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    Text("MT5-STYLE WORKSPACE", color = Muted, fontSize = 10.sp)
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { autoPaperEnabled = true }, enabled = canStartAutoPaper && !autoPaperEnabled, modifier = Modifier.size(76.dp).border(2.dp, Neon.copy(alpha = 0.8f), CircleShape), shape = CircleShape, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00A878), contentColor = Color.White, disabledContainerColor = Color(0xFF24433F), disabledContentColor = Color(0xFFB7D7D0))) { Text("START", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp) }
                Button(onClick = { autoPaperEnabled = false }, enabled = autoPaperEnabled, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(10.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE34F59), contentColor = Color.White, disabledContainerColor = Color(0xFF513239), disabledContentColor = Color(0xFFD8BFC2))) { Text("STOP", fontWeight = FontWeight.Bold, fontSize = 12.sp) }
                Button(onClick = { selectedWorkspace = "TRADE" }, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(10.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF176C91), contentColor = Color.White)) { Text("TRADE", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                Button(onClick = { selectedWorkspace = "HISTORY" }, modifier = Modifier.weight(1f).height(48.dp), shape = RoundedCornerShape(10.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF6D4AA5), contentColor = Color.White)) { Text("HISTORY", fontSize = 10.sp, fontWeight = FontWeight.Bold) }
            }

            Column(
                modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (selectedWorkspace) {
                    "CHART" -> {
                        ChartPanel(displayedMarketState, displayedTickSnapshot)
                        StatusPanel(displayedMarketState, brokerSnapshot)
                    }
                    "TRADE" -> {
                        AccountPanel(accountMetrics, floatingProfit, brokerSnapshot?.account)
                        OpenPositionsPanel(
                            activePositionBook,
                            floatingProfit,
                            brokerSnapshot?.positions,
                            closeOne,
                            closeEvery,
                            paperActionStatus
                        )
                    }
                    "SIGNALS" -> {
                        SignalCenterPanel(analyzedSignal)
                        AutoPaperExecutionPanel(
                            enabled = autoPaperEnabled,
                            onEnabledChange = { autoPaperEnabled = it },
                            volumeText = autoPaperVolumeText,
                            onVolumeChange = { autoPaperVolumeText = it },
                            engine = paperTradingEngine
                        )
                        PaperOrderTicket(
                            engine = paperTradingEngine,
                            quote = paperQuote,
                            marketSymbol = (displayedMarketState as? MarketDataState.Live)?.symbol,
                            onSnapshot = {
                                paperSnapshot = it
                                val historySaved = runCatching { historyStore.replace(it.history) }.isSuccess
                                val accountSaved = persistPaperAccount(it)
                                if (!historySaved || !accountSaved) paperActionStatus = "PAPER ACCOUNT PERSISTENCE FAILED"
                                else paperActionStatus = "PAPER ACCOUNT SAVED"
                            },
                            onStatus = { paperActionStatus = it }
                        )
                    }
                    "HISTORY" -> TradeHistoryPanel(
                        paperSnapshot?.history?.takeIf { it.all().isNotEmpty() } ?: historyLoad.getOrNull(),
                        historyLoad.exceptionOrNull()
                    )
                    "ACCOUNT" -> {
                        StatusPanel(displayedMarketState, brokerSnapshot)
                        AccountPanel(accountMetrics, floatingProfit, brokerSnapshot?.account)
                        PaperTradingSetupPanel(
                            initialConfig = savedPaperConfig,
                            store = paperConfigStore,
                            onSaved = { savedPaperConfig = it }
                        )
                        PaperAccountRecoveryPanel(paperSnapshot)
                        BrokerConnectionSettings()
                        LanguageSettingsPanel(persian = persianUi, onChange = { enabled -> persianUi = enabled; uiPreferences.edit().putBoolean("persian_ui", enabled).apply() })
                        CrashJournalPanel()
                        TickerAllConnectionPanel(onConfigurationChanged = { tickerAllConfigRevision++ }, liveState = bridgeMarketState)
                        ReadOnlyBridgeSettingsPanel(onConfigurationChanged = { bridgeConfigRevision++ })
                    }
                }
            }
            TradingWorkspaceNav(selectedWorkspace, persianUi) { selectedWorkspace = it }
            Text(
                if (displayedMarketState is MarketDataState.Live) "DEMO MARKET FEED • ORDER ROUTING OFF" else "FOUNDATION BUILD • LIVE FEED OFF • ORDER ROUTING OFF",
                color = Muted,
                fontSize = 9.sp,
                letterSpacing = 0.5.sp,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}



@Composable
private fun LanguageSettingsPanel(persian: Boolean, onChange: (Boolean) -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().border(1.dp, Neon.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Panel)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeading(if (persian) "زبان برنامه" else "APP LANGUAGE", if (persian) "انتخاب زبان" else "PERSISTED SETTING")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { onChange(true) }, modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = if (persian) Gold else Color(0xFF19313D), contentColor = if (persian) Background else Color.White)) {
                    Text("فارسی", fontWeight = FontWeight.Bold)
                }
                Button(onClick = { onChange(false) }, modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = if (!persian) Gold else Color(0xFF19313D), contentColor = if (!persian) Background else Color.White)) {
                    Text("English", fontWeight = FontWeight.Bold)
                }
            }
            Text(if (persian) "زبان انتخاب‌شده ذخیره می‌شود. برچسب‌های اصلی منو فارسی شده‌اند." else "Your language choice is saved on this device.", color = Muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun PaperAccountRecoveryPanel(snapshot: com.afa.gold.core.PaperTradingSnapshot?) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Panel)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            SectionHeading("PAPER ACCOUNT RECOVERY", if (snapshot == null) "NO SAVED ACCOUNT" else "LOCAL SNAPSHOT")
            if (snapshot == null) {
                Text("No paper account snapshot has been saved yet. A configured simulation engine and verified market quotes are required before trades can be opened.", color = Muted, fontSize = 10.sp)
            } else {
                StatusLine("VIRTUAL BALANCE", snapshot.balance.toPlainString(), Gold)
                StatusLine("OPEN POSITIONS", snapshot.book.openPositions.size.toString(), Color.White)
                StatusLine("RECORDED DEALS", snapshot.history.all().size.toString(), Color.White)
                StatusLine("ACCOUNT RESTORE", "SNAPSHOT RECOVERED", Gold)
                Text("Recovered locally • no broker execution • floating P/L requires fresh verified quotes", color = Muted, fontSize = 9.sp)
            }
        }
    }
}

private fun accountStateLabel(state: AccountDataState?): String = when (state) {
    null, AccountDataState.Disconnected -> "NOT CONNECTED"
    is AccountDataState.Rejected -> "REJECTED • ${state.reason.name}"
    is AccountDataState.Verified -> "VERIFIED • ${state.currency}"
}

private fun accountStateColor(state: AccountDataState?): Color = when (state) {
    is AccountDataState.Verified -> Gold
    is AccountDataState.Rejected -> Color(0xFFE07A63)
    null, AccountDataState.Disconnected -> Muted
}

private fun positionStateLabel(state: BrokerPositionDataState?): String = when (state) {
    null, BrokerPositionDataState.Disconnected -> "NOT CONNECTED"
    is BrokerPositionDataState.Rejected -> "REJECTED • ${state.reason.name}"
    is BrokerPositionDataState.Verified -> "RECONCILED"
}

private fun positionStateColor(state: BrokerPositionDataState?): Color = when (state) {
    is BrokerPositionDataState.Verified -> Gold
    is BrokerPositionDataState.Rejected -> Color(0xFFE07A63)
    null, BrokerPositionDataState.Disconnected -> Muted
}

@Composable
private fun StatusPanel(marketDataState: MarketDataState, brokerSnapshot: BrokerReadOnlySnapshot?) {
    val feed = when (marketDataState) {
        MarketDataState.Disconnected -> Triple("NOT CONNECTED", Muted, "WAITING FOR BROKER QUOTE")
        is MarketDataState.Rejected -> Triple("QUOTE REJECTED", Color(0xFFE07A63), marketDataState.reason.name)
        is MarketDataState.Live -> Triple("VERIFIED QUOTE", Gold, "AGE " + marketDataState.ageMillis + " ms")
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Panel)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeading("MARKET STATUS", "XAUUSD")
            HorizontalDivider(color = Copper.copy(alpha = 0.45f))
            StatusLine("DATA FEED", feed.first, feed.second)
            Text(feed.third, color = Muted, fontSize = 9.sp)
            StatusLine("BROKER", "ALPARI • NOT CONNECTED", Color(0xFFFF6B5F))
            StatusLine("DECISION CORE", "WAIT", Gold)
            StatusLine("ACCOUNT SNAPSHOT", accountStateLabel(brokerSnapshot?.account), accountStateColor(brokerSnapshot?.account))
            StatusLine("POSITION SYNC", positionStateLabel(brokerSnapshot?.positions), positionStateColor(brokerSnapshot?.positions))
            if (brokerSnapshot?.failures?.isNotEmpty() == true) {
                Text("READ ERRORS • ${brokerSnapshot.failures.joinToString { it.name }}", color = Color(0xFFE07A63), fontSize = 9.sp)
            }
            StatusLine("LIVE EXECUTION", "DISABLED", Color(0xFFE07A63))
        }
    }
}

@Composable
private fun ChartPanel(
    marketDataState: MarketDataState,
    tickCandleSnapshot: TickCandleChartSnapshot?
) {
    val quote = marketDataState as? MarketDataState.Live
    val candles = tickCandleSnapshot?.candles.orEmpty()
    var visibleCount by remember { mutableStateOf(80) }
    val tickStatus = when (val state = tickCandleSnapshot?.streamState) {
        null, TickCandleState.Disconnected -> "TICK STREAM DISCONNECTED"
        is TickCandleState.Building -> "BUILDING ${state.receivedTicks}/${state.targetTicks} TICKS"
        is TickCandleState.CandleReady -> "TICK CANDLE COMPLETED"
        is TickCandleState.Rejected -> "TICK REJECTED • ${state.reason.name}"
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Panel)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeading("XAUUSD TICK CHART", "CANDLES: ${candles.size}")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("VISIBLE", color = Muted, fontSize = 9.sp)
                listOf(20, 40, 80).forEach { count ->
                    val active = visibleCount == count
                    TextButton(
                        onClick = { visibleCount = count },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = if (active) Background else Muted,
                            containerColor = if (active) Gold else Color.Transparent
                        )
                    ) {
                        Text("$count", fontSize = 10.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                    }
                }
                Spacer(Modifier.weight(1f))
                Text("TICK BARS", color = Muted, fontSize = 9.sp)
            }
            if (quote != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f)
                            .background(Color(0xFF332126), RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text("SELL / BID", color = Color(0xFFE07A63), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        Text(price(quote.bid), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                    Column(
                        modifier = Modifier.weight(1f)
                            .background(Color(0xFF183329), RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text("BUY / ASK", color = Color(0xFF48C78E), fontSize = 9.sp, fontWeight = FontWeight.Bold)
                        Text(price(quote.ask), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Box(
                modifier = Modifier.fillMaxWidth().height(235.dp)
                    .background(Color(0xFF171A1D), RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (tickCandleSnapshot != null && candles.isNotEmpty()) {
                    TickCandleChart(tickCandleSnapshot, Modifier.fillMaxSize(), visibleCount)
                } else {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val grid = Color(0xFF34393D)
                        for (i in 1..4) {
                            val y = size.height * i / 5f
                            drawLine(grid, Offset(0f, y), Offset(size.width, y), 1f)
                        }
                        for (i in 1..6) {
                            val x = size.width * i / 7f
                            drawLine(grid, Offset(x, 0f), Offset(x, size.height), 1f)
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            if (tickCandleSnapshot == null) "WAITING FOR VERIFIED TICK STREAM" else "WAITING FOR COMPLETED TICK CANDLE",
                            color = Gold, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "No synthetic prices or candles are displayed",
                            color = Muted, fontSize = 10.sp
                        )
                    }
                }
            }
            Text(tickStatus, color = Muted, fontSize = 9.sp)
            if (quote != null) {
                StatusLine("SPREAD", price(quote.spread), Muted)
                Text("VERIFIED QUOTE • AGE ${quote.ageMillis} ms", color = Muted, fontSize = 9.sp)
            }
            Text(
                if (candles.isEmpty()) "TICK HISTORY EMPTY • BROKER ADAPTER PENDING"
                else "BROKER TICK CANDLES • ${candles.last().priceBasis.name} BASIS • LAST ${candles.last().tickCount} TICKS",
                color = Muted, fontSize = 9.sp, letterSpacing = 0.3.sp
            )
        }
    }
}

private fun price(value: Double): String = String.format(Locale.US, "%.2f", value)


data class AccountMetrics(
    val currency: String,
    val balance: BigDecimal,
    val equity: BigDecimal,
    val freeMargin: BigDecimal
)

@Composable
private fun AccountPanel(
    account: AccountMetrics?,
    floatingProfit: PortfolioProfitSummary?,
    accountState: AccountDataState? = null
) {
    val number = remember { java.text.DecimalFormat("+#,##0.00;-#,##0.00;0.00") }
    val verified = accountState as? AccountDataState.Verified
    val currency = verified?.currency ?: account?.currency.orEmpty()
    fun amount(value: BigDecimal): String = "${number.format(value)} $currency"
    fun verifiedAmount(value: Double): String = "${number.format(value)} $currency"

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Panel)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeading("ACCOUNT & RISK", verified?.currency ?: account?.currency ?: "NO BROKER SNAPSHOT")
            HorizontalDivider(color = Copper.copy(alpha = 0.45f))
            StatusLine("BALANCE", verified?.balance?.let(::verifiedAmount) ?: account?.let { amount(it.balance) } ?: "NOT PROVIDED BY BROKER", Muted)
            StatusLine("EQUITY", verified?.let { verifiedAmount(it.equity) } ?: account?.let { amount(it.equity) } ?: "WAITING FOR ACCOUNT DATA", Muted)
            StatusLine("FREE MARGIN", verified?.let { verifiedAmount(it.freeMargin) } ?: account?.let { amount(it.freeMargin) } ?: "WAITING FOR ACCOUNT DATA", Muted)
            if (accountState is AccountDataState.Rejected) {
                Text("ACCOUNT DATA REJECTED • ${accountState.reason.name}", color = Color(0xFFE07A63), fontSize = 9.sp)
            }
            val floating = floatingProfit?.netProfitLoss
            StatusLine(
                "FLOATING NET",
                floating?.let(::amount) ?: "WAITING FOR VERIFIED QUOTES",
                when {
                    floating == null -> Muted
                    floating >= BigDecimal.ZERO -> Gold
                    else -> Color(0xFFE07A63)
                }
            )
            if (floatingProfit?.rejectedPositionIds?.isNotEmpty() == true) {
                Text(
                    "UNPRICED POSITIONS: ${floatingProfit.rejectedPositionIds.size} • MISSING QUOTE OR CONTRACT SPEC",
                    color = Color(0xFFE07A63),
                    fontSize = 9.sp
                )
            }
            StatusLine("ORDER PERMISSION", "NOT AVAILABLE", Color(0xFFE07A63))
        }
    }
}


@Composable
private fun AutoPaperExecutionPanel(
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    volumeText: String,
    onVolumeChange: (String) -> Unit,
    engine: PaperTradingEngine?
) {
    val spec = engine?.instrumentSpec
    val volume = runCatching { BigDecimal(volumeText.trim()) }.getOrNull()
    val valid = spec != null && volume != null && spec.acceptsVolume(volume)
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Panel)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("AUTO PAPER EXECUTION", color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text("Only unanimous approved signals • simulation only", color = Muted, fontSize = 9.sp)
                }
                Switch(checked = enabled, onCheckedChange = onEnabledChange, enabled = valid)
            }
            OutlinedTextField(
                value = volumeText,
                onValueChange = onVolumeChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("AUTO ORDER VOLUME / LOTS") },
                singleLine = true
            )
            Text(
                when {
                    engine == null -> "ENGINE NOT CONFIGURED"
                    spec == null -> "VERIFIED INSTRUMENT SPEC REQUIRED"
                    !valid -> "VOLUME MUST MATCH BROKER MIN / MAX / STEP"
                    enabled -> "ARMED • fresh quote and current signal required"
                    else -> "DISARMED • no automatic entries"
                },
                color = if (enabled) Gold else Muted,
                fontSize = 9.sp
            )
        }
    }
}

@Composable
private fun PaperOrderTicket(
    engine: PaperTradingEngine?,
    quote: PositionMarketQuote?,
    marketSymbol: String?,
    onSnapshot: (com.afa.gold.core.PaperTradingSnapshot) -> Unit,
    onStatus: (String) -> Unit
) {
    val spec = engine?.instrumentSpec
    var volumeText by remember(engine, spec) {
        mutableStateOf(spec?.volumeMinimum?.stripTrailingZeros()?.toPlainString() ?: "")
    }
    var stopLossText by remember(engine, spec) { mutableStateOf("") }
    var takeProfitText by remember(engine, spec) { mutableStateOf("") }
    val volume = runCatching { BigDecimal(volumeText.trim()) }.getOrNull()
    val stopLoss = stopLossText.trim().takeIf { it.isNotEmpty() }?.let { runCatching { BigDecimal(it) }.getOrNull() }
    val takeProfit = takeProfitText.trim().takeIf { it.isNotEmpty() }?.let { runCatching { BigDecimal(it) }.getOrNull() }
    val protectionInputsValid = (stopLossText.isBlank() || stopLoss != null) &&
        (takeProfitText.isBlank() || takeProfit != null)
    val symbolMatches = spec != null && marketSymbol != null &&
        spec.symbol.equals(marketSymbol, ignoreCase = true)
    val canTrade = engine != null && spec != null && quote != null &&
        symbolMatches && volume != null && spec.acceptsVolume(volume) && protectionInputsValid
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Panel)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            SectionHeading("MANUAL PAPER ORDER", spec?.symbol ?: "INSTRUMENT NOT CONFIGURED")
            Text(
                when {
                    engine == null -> "PAPER ENGINE NOT CONNECTED"
                    spec == null -> "BROKER INSTRUMENT METADATA REQUIRED"
                    quote == null -> "WAITING FOR A FRESH VERIFIED BID / ASK"
                    !symbolMatches -> "MARKET SYMBOL DOES NOT MATCH INSTRUMENT SPEC"
                    else -> "SIMULATED ORDERS ONLY • NO BROKER ROUTING"
                },
                color = Muted,
                fontSize = 9.sp
            )
            OutlinedTextField(
                value = volumeText,
                onValueChange = { volumeText = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("VOLUME / LOTS") },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Gold,
                    unfocusedBorderColor = Copper,
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    cursorColor = Gold
                )
            )
            if (spec != null) {
                Text(
                    "MIN ${spec.volumeMinimum.toPlainString()}  •  MAX ${spec.volumeMaximum.toPlainString()}  •  STEP ${spec.volumeStep.toPlainString()}",
                    color = Muted,
                    fontSize = 9.sp
                )
            }
            OutlinedTextField(
                value = stopLossText,
                onValueChange = { stopLossText = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("STOP LOSS (OPTIONAL PRICE)") },
                singleLine = true
            )
            OutlinedTextField(
                value = takeProfitText,
                onValueChange = { takeProfitText = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("TAKE PROFIT (OPTIONAL PRICE)") },
                singleLine = true
            )
            Text("Protective exits are checked against fresh quotes: bid for LONG, ask for SHORT.", color = Muted, fontSize = 9.sp)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val activeEngine = engine ?: return@Button
                        val activeQuote = quote ?: return@Button
                        val activeSymbol = marketSymbol ?: return@Button
                        val activeVolume = volume ?: return@Button
                        val id = "PAPER-LONG-${UUID.randomUUID()}"
                        val result = activeEngine.open(
                            id, activeSymbol, PositionSide.LONG, activeVolume, activeQuote,
                            System.currentTimeMillis(), stopLoss, takeProfit
                        )
                        onSnapshot(result.state)
                        onStatus(if (result.accepted) "PAPER BUY ACCEPTED • $id"
                            else "PAPER BUY REJECTED • ${result.error}")
                    },
                    enabled = canTrade,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF287A58),
                        contentColor = Color.White,
                        disabledContainerColor = Color(0xFF393D3A),
                        disabledContentColor = Muted
                    )
                ) { Text("BUY / LONG") }
                Button(
                    onClick = {
                        val activeEngine = engine ?: return@Button
                        val activeQuote = quote ?: return@Button
                        val activeSymbol = marketSymbol ?: return@Button
                        val activeVolume = volume ?: return@Button
                        val id = "PAPER-SHORT-${UUID.randomUUID()}"
                        val result = activeEngine.open(
                            id, activeSymbol, PositionSide.SHORT, activeVolume, activeQuote,
                            System.currentTimeMillis(), stopLoss, takeProfit
                        )
                        onSnapshot(result.state)
                        onStatus(if (result.accepted) "PAPER SELL ACCEPTED • $id"
                            else "PAPER SELL REJECTED • ${result.error}")
                    },
                    enabled = canTrade,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF9A4437),
                        contentColor = Color.White,
                        disabledContainerColor = Color(0xFF393331),
                        disabledContentColor = Muted
                    )
                ) { Text("SELL / SHORT") }
            }
        }
    }
}

@Composable
private fun OpenPositionsPanel(
    book: PositionBook?,
    floatingProfit: PortfolioProfitSummary?,
    brokerPositionState: BrokerPositionDataState? = null,
    onClosePosition: ((String) -> Unit)? = null,
    onCloseAllPositions: (() -> Unit)? = null,
    actionStatus: String? = null
) {
    val number = remember { java.text.DecimalFormat("+#,##0.00;-#,##0.00;0.00") }
    val valuations = floatingProfit?.positions?.associate { it.first to it.second.netProfitLoss }.orEmpty()
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Panel)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val positions = book?.openPositions.orEmpty()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionHeading("OPEN POSITIONS", book?.openPositions?.size?.let { "$it ACTIVE" } ?: "NO POSITION SNAPSHOT")
                Button(
                        onClick = { onCloseAllPositions?.invoke() },
                        enabled = onCloseAllPositions != null && positions.isNotEmpty(),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF8F3D32),
                            contentColor = Color.White,
                            disabledContainerColor = Color(0xFF393331),
                            disabledContentColor = Muted
                        )
                    ) { Text("CLOSE ALL", fontSize = 9.sp) }
            }
            HorizontalDivider(color = Copper.copy(alpha = 0.45f))
            if (positions.isEmpty()) {
                Text(
                    if (book == null) "WAITING FOR POSITION BOOK" else "NO OPEN POSITIONS",
                    color = Muted,
                    fontSize = 10.sp
                )
            } else {
                positions.forEach { position ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    "${position.side.name} • ${position.id}",
                                    color = Gold,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    valuations[position.id]?.let(number::format) ?: "UNPRICED",
                                    color = valuations[position.id]?.let {
                                        if (it >= BigDecimal.ZERO) Gold else Color(0xFFE07A63)
                                    } ?: Muted,
                                    fontSize = 11.sp
                                )
                            }
                            Button(
                                onClick = { onClosePosition?.invoke(position.id) },
                                enabled = onClosePosition != null,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF8F3D32),
                                    contentColor = Color.White,
                                    disabledContainerColor = Color(0xFF393331),
                                    disabledContentColor = Muted
                                )
                            ) { Text("CLOSE", fontSize = 9.sp) }
                        }
                        Text(
                            "VOLUME ${position.remainingVolume.toPlainString()}  •  ENTRY ${position.entryPrice.toPlainString()}",
                            color = Muted,
                            fontSize = 9.sp
                        )
                    }
                }
            }
            if (actionStatus != null) {
                Text(actionStatus, color = if (actionStatus.contains("REJECTED")) Color(0xFFE07A63) else Gold, fontSize = 9.sp)
            }
            if (onClosePosition == null || onCloseAllPositions == null) {
                Text("CLOSE CONTROLS LOCKED • VERIFIED PAPER ENGINE + QUOTE REQUIRED", color = Muted, fontSize = 9.sp)
            }
            when (brokerPositionState) {
                is BrokerPositionDataState.Verified -> Text("BROKER SNAPSHOT RECONCILED • ${brokerPositionState.asOfMillis}", color = Gold, fontSize = 9.sp)
                is BrokerPositionDataState.Rejected -> Text("BROKER POSITION SNAPSHOT REJECTED • ${brokerPositionState.reason.name}", color = Color(0xFFE07A63), fontSize = 9.sp)
                BrokerPositionDataState.Disconnected, null -> Text("LOCAL POSITION LEDGER • BROKER EXECUTION NOT CONNECTED", color = Muted, fontSize = 9.sp)
            }
        }
    }
}

@Composable
private fun TradeHistoryPanel(history: TradeHistory?, loadError: Throwable?) {
    var selectedSide by remember(history) { mutableStateOf("ALL") }
    val sideFilter = when (selectedSide) {
        "LONG" -> PositionSide.LONG
        "SHORT" -> PositionSide.SHORT
        else -> null
    }
    val filter = TradeHistoryFilter(side = sideFilter)
    val summaryResult = runCatching { history?.summary(filter) }
    val summary = summaryResult.getOrNull()
    val safeDeals = runCatching { history?.filter(filter)?.take(20).orEmpty() }.getOrDefault(emptyList())
    val number = java.text.DecimalFormat("+#,##0.00;-#,##0.00;0.00")
    fun money(value: BigDecimal): String = number.format(value)
    val dateFormat = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Panel)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SectionHeading("TRADE HISTORY", if (summary == null) "UNAVAILABLE" else "${summary.dealCount} DEALS")
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("ALL", "LONG", "SHORT").forEach { side ->
                    val active = selectedSide == side
                    TextButton(
                        onClick = { selectedSide = side },
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = if (active) Gold else Muted
                        )
                    ) {
                        Text(side, fontSize = 10.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
            HorizontalDivider(color = Copper.copy(alpha = 0.45f))
            when {
                loadError != null -> {
                    Text("HISTORY FILE ERROR • DATA NOT DISCARDED", color = Color(0xFFE07A63), fontSize = 11.sp)
                    Text(loadError.message ?: "Unable to read local trade history", color = Muted, fontSize = 10.sp)
                }
                summary == null -> Text("TRADE HISTORY UNAVAILABLE", color = Muted, fontSize = 11.sp)
                else -> {
                    StatusLine("REALIZED GROSS", money(summary.grossProfitLoss), Color.White)
                    StatusLine("COMMISSION", money(summary.commission), Muted)
                    StatusLine("SWAP", money(summary.swap), Muted)
                    StatusLine("FEES", money(summary.fees), Muted)
                    StatusLine(
                        "REALIZED NET",
                        money(summary.netProfitLoss),
                        if (summary.netProfitLoss >= BigDecimal.ZERO) Gold else Color(0xFFE07A63)
                    )
                    StatusLine("WINS / LOSSES", "${summary.winningDeals} / ${summary.losingDeals}", Muted)
                    val averageNet = if (summary.dealCount > 0) {
                        summary.netProfitLoss.divide(BigDecimal(summary.dealCount), 2, java.math.RoundingMode.HALF_UP)
                    } else BigDecimal.ZERO
                    val profitableShare = if (summary.dealCount > 0) {
                        String.format(Locale.US, "%.1f%%", summary.winningDeals * 100.0 / summary.dealCount)
                    } else "—"
                    StatusLine("AVERAGE NET / DEAL", money(averageNet), Muted)
                    StatusLine("PROFITABLE DEAL SHARE", profitableShare, Muted)
                    HorizontalDivider(color = Copper.copy(alpha = 0.3f))
                    val deals = safeDeals
                    if (deals.isEmpty()) {
                        Text("NO CLOSED DEALS RECORDED", color = Muted, fontSize = 10.sp)
                    } else {
                        deals.forEach { deal ->
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("${deal.symbol} • ${deal.side.name} • ${deal.entry.name}", color = Color.White, fontSize = 10.sp)
                                    Text(
                                        money(deal.netProfitLoss),
                                        color = if (deal.netProfitLoss >= BigDecimal.ZERO) Gold else Color(0xFFE07A63),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Text(
                                    "${dateFormat.format(Date(deal.timestampMillis))}  •  VOL ${deal.volume.toPlainString()}  •  ${deal.reason.name}",
                                    color = Muted,
                                    fontSize = 9.sp
                                )
                            }
                        }
                    }
                    Text("LOCAL JOURNAL • BROKER DEAL IMPORT NOT CONNECTED", color = Muted, fontSize = 9.sp)
                }
            }
        }
    }
}

@Composable
private fun SignalCenterPanel(evaluation: SignalEvaluation?) {
    val engines = EngineName.entries
    val reportByEngine = evaluation?.engineReports?.associateBy { it.engine }.orEmpty()
    val candidate = evaluation?.candidate
    val isExpired = candidate != null && System.currentTimeMillis() >= candidate.expiresAtMillis
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Panel)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeading("SIGNAL CENTER", "AUTO ANALYSIS")
            when {
                evaluation == null -> {
                    StatusLine("SIGNAL ENGINE", "NOT CONNECTED", Color(0xFFE07A63))
                    StatusLine("CURRENT DIRECTION", "NO SIGNAL", Muted)
                    Text("Waiting for strategy output and verified market data. No BUY/SELL signal is being invented.", color = Muted, fontSize = 10.sp)
                }
                evaluation.accepted && candidate != null && !isExpired -> {
                    val isLong = candidate.side == PositionSide.LONG
                    StatusLine("SIGNAL STATUS", "VALIDATED", Gold)
                    StatusLine("DIRECTION", if (isLong) "BUY / LONG" else "SELL / SHORT", if (isLong) Color(0xFF48C78E) else Color(0xFFE07A63))
                    StatusLine("SYMBOL", candidate.symbol, Color.White)
                    StatusLine("ENTRY", candidate.entryPrice.toPlainString(), Color.White)
                    StatusLine("STOP LOSS", candidate.stopLoss.toPlainString(), Color(0xFFE07A63))
                    StatusLine("TAKE PROFIT", candidate.takeProfit.toPlainString(), Gold)
                    StatusLine("REWARD / RISK", evaluation.rewardToRisk?.stripTrailingZeros()?.toPlainString() ?: "—", Gold)
                    StatusLine("VALID FOR", "${((candidate.expiresAtMillis - System.currentTimeMillis()).coerceAtLeast(0L) / 1000L)} SEC", Muted)
                    Text(candidate.rationale, color = Muted, fontSize = 10.sp)
                }
                candidate != null && isExpired -> {
                    StatusLine("SIGNAL STATUS", "EXPIRED", Color(0xFFE07A63))
                    StatusLine("DIRECTION", candidate.side.name, Muted)
                    Text("Expired signals cannot be used for a new paper order.", color = Muted, fontSize = 10.sp)
                }
                else -> {
                    StatusLine("SIGNAL STATUS", "REJECTED", Color(0xFFE07A63))
                    StatusLine("REASON", evaluation.rejection.name, Muted)
                    Text("No trade recommendation is available for this cycle.", color = Muted, fontSize = 10.sp)
                }
            }
            HorizontalDivider(color = Copper.copy(alpha = 0.45f))
            SectionHeading("AFA DECISION DESK", "6 CORE MODULES")
            engines.chunked(2).forEach { pair ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { engine -> EngineCard(engine.name, reportByEngine[engine], Modifier.weight(1f)) }
                }
            }
            Text("Signal validation does not execute an order. Manual paper orders remain separate.", color = Muted, fontSize = 9.sp)
        }
    }
}

@Composable
private fun EngineCard(
    name: String,
    report: EngineReport? = null,
    modifier: Modifier = Modifier
) {
    val status = when {
        report == null -> "WAITING FOR REPORT"
        !report.isValid -> "INVALID REPORT"
        report.approval == EngineApproval.APPROVE -> "APPROVED"
        report.approval == EngineApproval.REJECT -> "REJECTED"
        else -> "REVIEW REQUIRED"
    }
    val statusColor = when (report?.approval) {
        EngineApproval.APPROVE -> Color(0xFF48C78E)
        EngineApproval.REJECT -> Color(0xFFE07A63)
        else -> Muted
    }
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Panel)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(name, color = Gold, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
            Text(status, color = statusColor, fontSize = 9.sp, letterSpacing = 0.4.sp)
            if (!report?.summary.isNullOrBlank()) {
                Text(report!!.summary, color = Muted, fontSize = 9.sp)
            }
        }
    }
}

@Composable
private fun SectionHeading(title: String, detail: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, color = Gold, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Text(detail, color = Muted, fontSize = 10.sp)
    }
}

@Composable
private fun StatusLine(label: String, value: String, valueColor: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Muted, fontSize = 11.sp)
        Text(
            value,
            color = valueColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}


@Composable
private fun TradingWorkspaceNav(selected: String, persian: Boolean, onSelect: (String) -> Unit) {
    val tabs = listOf("CHART", "SIGNALS", "TRADE", "HISTORY", "SETTINGS")
    Column(
        modifier = Modifier.fillMaxWidth()
            .border(1.dp, Neon.copy(alpha = 0.42f), RoundedCornerShape(12.dp))
            .background(Color(0xFF0D1822), RoundedCornerShape(12.dp))
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEach { tab ->
                val active = selected == if (tab == "SETTINGS") "ACCOUNT" else tab
                TextButton(
                    onClick = { onSelect(if (tab == "SETTINGS") "ACCOUNT" else tab) },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = if (active) Gold else Muted
                    )
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            when (tab) {
                                "CHART" -> "▥"
                                "SIGNALS" -> "ϟ"
                                "TRADE" -> "⇄"
                                "HISTORY" -> "◷"
                                "SETTINGS" -> "⚙"
                                else -> "◉"
                            },
                            color = when (tab) {
                                "CHART" -> Color(0xFFFFD84D)
                                "SIGNALS" -> Color(0xFF36E0C2)
                                "TRADE" -> Color(0xFF55B8FF)
                                "HISTORY" -> Color(0xFFC49AFF)
                                else -> Color(0xFFFF9D62)
                            },
                            fontSize = 23.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(if (persian) when (tab) { "CHART" -> "نمودار"; "SIGNALS" -> "سیگنال"; "TRADE" -> "معامله"; "HISTORY" -> "تاریخچه"; else -> "تنظیمات" } else tab, fontSize = 12.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        }
        Text(
            when (selected) {
                "CHART" -> if (persian) "نمایش نمودار بازار" else "MARKET CHART WORKSPACE"
                "SIGNALS" -> if (persian) "تحلیل خودکار و سیگنال‌ها" else "AUTOMATED ANALYSIS & MANUAL SIGNAL ORDERS"
                "TRADE" -> if (persian) "موقعیت‌های باز و وضعیت حساب" else "OPEN POSITIONS & ACCOUNT STATUS"
                "HISTORY" -> if (persian) "معاملات بسته‌شده و گزارش عملکرد" else "CLOSED DEALS & PERFORMANCE JOURNAL"
                else -> if (persian) "تنظیمات حساب و اتصال کارگزاری" else "SETTINGS • ACCOUNT & BROKER CONNECTION"
            },
            modifier = Modifier.fillMaxWidth(),
            color = Muted,
            fontSize = 9.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

@Composable
private fun CrashJournalPanel() {
    val context = LocalContext.current
    var logText by remember { mutableStateOf(CrashJournal.read(context)) }
    Card(modifier = Modifier.fillMaxWidth().border(1.dp, Neon.copy(alpha = 0.45f), RoundedCornerShape(14.dp)), shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = Panel)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SectionHeading("DIAGNOSTIC LOG", "LOCAL • PRIVATE")
            Text("اگر برنامه ناگهانی بسته شود، خطا در این فایل ذخیره می‌شود. پس از بازکردن مجدد، گزارش را کپی کنید.", color = Muted, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { logText = CrashJournal.read(context) }, colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Background)) { Text("READ LOG") }
                OutlinedButton(onClick = {
                    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("AFA GOLD crash log", logText))
                }) { Text("COPY LOG") }
                OutlinedButton(onClick = { CrashJournal.clear(context); logText = CrashJournal.read(context) }) { Text("CLEAR") }
            }
            Text(logText.takeLast(8000), color = Muted, fontSize = 9.sp)
        }
    }
}
