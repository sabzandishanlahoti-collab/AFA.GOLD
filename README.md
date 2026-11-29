# AFA GOLD

Independent Android XAUUSD terminal foundation with a dark gold/copper dashboard.

## Current milestone
- Android/Kotlin + Jetpack Compose dashboard with a scrollable phone layout
- Market status panel for XAUUSD and Alpari bridge state
- Six engine status modules: FLOW, LIQUIDITY, STRUCTURE, VOLATILITY, SNIPER, RISK
- Account and risk status placeholders
- Broker data interface, fail-closed quote/account guards, and a validated market-data display pipeline
- Market-data pipeline distinguishes disconnected, rejected, and validated quote states; it never fabricates prices
- OHLCV candle guard validates broker-supplied symbol, time range, finite positive OHLC prices, high/low consistency, and non-negative finite volume
- Candle validation is structural only; historical candle retrieval and chart rendering remain disconnected until a verified broker source is implemented
- Unit tests run before the debug APK is packaged in CI

## Current limitations
- The dashboard is a foundation UI. It does not display live prices or account values until a verified broker feed is implemented.
- No broker connection, signal generation, or order routing is implemented.
- Live execution and order permission remain disabled.

## Broker integration
Alpari account connectivity depends on the account/server and supported platform APIs. Validate the official connectivity path and demo-account behavior before implementing any bridge. Credentials must never be embedded in source code.

## Build and verification
GitHub Actions runs `gradle testDebugUnitTest assembleDebug`, uploads the debug APK, and publishes unit-test XML reports when available.

## Safety
This project is software scaffolding, not investment advice. A future live-trading path must require verified market data, validated account state, explicit risk controls, and user confirmation.
