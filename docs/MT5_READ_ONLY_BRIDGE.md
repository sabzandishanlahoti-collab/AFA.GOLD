# AFA Read-only MT5 Tick Bridge Contract

AFA.GOLD currently has no native MT5 terminal connection. This contract defines a small, read-only companion bridge boundary for a desktop running MetaTrader 5. It does not route orders or expose account credentials.

## Required endpoint

The desktop companion may expose an HTTP endpoint on a user-configured address:

GET /v1/quote?symbol=XAUUSD

Response JSON (example schema only; values are illustrative):
```json
{
  "symbol": "XAUUSD",
  "bid": 0,
  "ask": 0,
  "timestampMillis": 0,
  "source": "MT5",
  "connected": true
}
```

The companion must replace the example values with the terminal's current broker quote and timestamp. It must not synthesize prices, interpolate ticks, or substitute timed candle data.

## Acceptance rules

- AFA validates symbol, finite positive bid/ask, bid <= ask, timestamp and quote freshness using its existing MarketDataGuard.
- Reject missing fields, malformed JSON, unexpected symbols, stale/future timestamps and disconnected status.
- Do not cache a quote across its freshness window to claim LIVE; refresh the timestamp only when the companion receives a new broker quote.
- Use a configurable endpoint. No broker endpoint, API key or account credentials are hard-coded in the app.
- Read-only mode is mandatory: the companion exposes quote retrieval only, never order placement, account login or position mutation.
- Prefer loopback/local-network use, with authenticated transport if exposed beyond loopback. Never expose an unauthenticated bridge to the public internet.

## Status

This is a documented interface contract, not a working connector. AFA requires the companion to be running on a PC with MT5 and the user to configure its address before actual quotes can be verified.
