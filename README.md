# AFA GOLD

Independent Android XAUUSD terminal foundation with a dark gold/copper dashboard.

## Current milestone
- Android/Kotlin + Jetpack Compose dashboard with a scrollable phone layout
- Market status panel for XAUUSD and Alpari bridge state
- Six engine status modules: FLOW, LIQUIDITY, STRUCTURE, VOLATILITY, SNIPER, RISK
- Account and risk status placeholders
- Broker data interface and fail-closed validation guards
- Unit tests run before the debug APK is packaged in CI

## Current limitations
- The dashboard is a foundation UI. It does not display live prices or account values.
- No broker connection, signal generation, or order routing is implemented.
- Live execution and order permission remain disabled.

## Broker integration
Alpari account connectivity depends on the account/server and supported platform APIs. Validate the official connectivity path and demo-account behavior before implementing any bridge. Credentials must never be embedded in source code.

## Build and verification
GitHub Actions runs `gradle testDebugUnitTest assembleDebug` and uploads the debug APK artifact when tests and compilation succeed.

## Safety
This project is software scaffolding, not investment advice. A future live-trading path must require verified market data, validated account state, explicit risk controls, and user confirmation.
