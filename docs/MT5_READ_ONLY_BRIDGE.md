# AFA read-only MT5 bridge

The experimental companion in `bridge/mt5_readonly_bridge.py` reads a real terminal tick for a requested symbol and returns bid/ask/time. It binds strictly to loopback (127.0.0.1), requires a bearer token, and exposes no trading or account endpoints.

## Current integration status

- Desktop companion prototype: added; requires Windows/Python/MT5 setup.
- Android adapter: HTTPS-only; companion prototype is HTTP loopback, intentionally not directly reachable from Android.
- Android endpoint/token configuration and secure HTTPS integration: pending.
- The existing companion endpoint returns a quote snapshot. It is **not** a native tick-stream transport to Android; polling snapshots must not be represented as native ticks or used to fabricate tick-volume candles.
- No LIVE state is claimed until Android receives and validates a fresh real quote.

## Secure connectivity design requirements

The bridge must remain loopback-only. Phone-to-desktop access must use a private authenticated path (for example, a VPN between the devices and an HTTPS service bound to/restricted by that private interface), with firewall scope restricted to the private path. The HTTPS endpoint must use certificate validation, no redirect-following for credentialed requests, bounded responses, authentication, and fresh quote validation. Do not publish the companion HTTP port, disable TLS validation, or use an unauthenticated public tunnel.

Any implementation of the intermediary must be reviewed and tested separately before the Android app is configured to use it. It must remain read-only.

See `bridge/README.md` for the companion setup and limitations.
