# AFA GOLD
Independent Android XAUUSD terminal foundation designed for a controlled Alpari connectivity path.

## Current milestone
- Android/Kotlin + Jetpack Compose shell
- Six engine status placeholders and a decision-core placeholder
- Broker integration interface only; no live order execution is implemented
- CI debug APK build

## Broker integration
Alpari account connectivity depends on the account/server and supported platform APIs. This project intentionally does not embed credentials or implement unattended live execution. Validate market data and order state on a demo account through a supported bridge, with explicit risk controls and user confirmation.

## Build
GitHub Actions runs `gradle assembleDebug` and uploads the debug APK artifact.

## Safety
This is software scaffolding, not investment advice. The UI currently displays placeholder states; it does not fetch live prices or place orders.
