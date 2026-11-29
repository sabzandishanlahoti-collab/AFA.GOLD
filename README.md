# AFA GOLD

Independent Android XAUUSD terminal foundation with a dark gold/copper dashboard.

## Current milestone
- Android/Kotlin + Jetpack Compose dashboard with a scrollable phone layout
- Market status panel for XAUUSD and Alpari bridge state
- Six engine status modules: FLOW, LIQUIDITY, STRUCTURE, VOLATILITY, SNIPER, RISK
- Account and risk status placeholders
- Broker data interface, fail-closed quote/account guards, and validated market-data display pipeline
- Market-data pipeline distinguishes disconnected, rejected, and validated quote states; it never fabricates prices
- Read-only account data pipeline distinguishes disconnected, rejected, and verified account snapshots; it never authorizes orders
- OHLCV candle guard validates broker-supplied symbol, time range, finite positive OHLC prices, high/low consistency, and non-negative finite volume
- Candle history pipeline publishes only structurally valid, chronological broker candles
- CandleHistoryPort defines explicit XAUUSD history requests, supported timeframes, and a hard 5,000-candle request cap
- CandleHistoryService validates requests, preserves disconnected states, rejects invalid broker responses, and propagates coroutine cancellation
- Broker history remains disconnected until a verified official adapter is implemented; no synthetic candles are generated
- Unit tests run before the debug APK is packaged in CI

## Current limitations
- The dashboard is a foundation UI. It does not display live prices or account values until a verified broker feed is implemented.
- Historical candle retrieval remains disconnected until an official broker/platform adapter is implemented and verified.
- No broker connection, signal generation, or order routing is implemented.
- Live execution and order permission remain disabled.

## Broker integration
Alpari account connectivity depends on the account/server and supported platform APIs. Validate the official connectivity path and demo-account behavior before implementing any bridge. A future history adapter must preserve broker-provided OHLCV values and pass them through CandleHistoryService and CandleHistoryPipeline before display. Credentials must never be embedded in source code.

## Build and verification
GitHub Actions runs `gradle testDebugUnitTest assembleDebug`, uploads the debug APK, and publishes unit-test XML reports when available.

## Safety
This project is software scaffolding, not investment advice. A future live-trading path must require verified market data, validated account state, explicit risk controls, and user confirmation.
