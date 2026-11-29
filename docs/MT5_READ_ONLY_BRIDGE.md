# AFA read-only MT5 bridge

A prototype companion now exists in `bridge/mt5_readonly_bridge.py`. It uses the MetaTrader5 Python API to fetch a real terminal tick for a requested symbol and returns bid/ask/time. It binds strictly to loopback (127.0.0.1), requires a bearer token, and exposes no trading or account endpoints.

## Current integration status

- Desktop companion prototype: added; requires Windows/Python/MT5 setup.
- Android adapter: HTTPS-only; companion prototype is HTTP loopback, intentionally not directly reachable from Android.
- Android endpoint/token configuration and secure HTTPS proxy integration: pending.
- No LIVE state is claimed until the Android side receives and validates a fresh real quote.

See bridge/README.md for setup and constraints. Do not publicly expose the local HTTP endpoint.
