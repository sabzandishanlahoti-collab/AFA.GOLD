# AFA GOLD MT5 read-only companion (experimental)

This companion retrieves a single symbol's current bid/ask from a running MetaTrader 5 terminal via the official Python package. It does not contain order-placement functions.

## Setup (Windows desktop)

1. Install Python 3.10+ and open a terminal.
2. Run: `py -m pip install MetaTrader5`
3. Ensure MetaTrader 5 is installed, running, and logged into the desired demo account; keep the terminal open.
4. Set a long random secret in PowerShell: `$env:AFA_BRIDGE_TOKEN="replace-with-32-plus-random-characters"`
5. Run: `py mt5_readonly_bridge.py` from this folder.
6. The bridge listens only on 127.0.0.1:8765. It intentionally cannot be reached from other devices directly.

## Limitations and security

- This is a read-only quote-snapshot endpoint, not an Android tick stream; it does not provide a basis for claiming native tick-candle streaming.
- The Android adapter currently expects HTTPS. The companion prototype is loopback HTTP only and is not integrated with the app's UI/configuration.
- For phone-to-PC access, retain the loopback-only companion and use a private authenticated path with a separately configured HTTPS intermediary restricted to that private path (such as a VPN interface plus HTTPS reverse proxy). Restrict firewall access to the private path.
- Require TLS certificate validation, authentication, bounded responses, no redirect-following for credentialed requests, and Android-side quote freshness/symbol validation.
- Do not expose the HTTP service to the LAN or internet, disable TLS verification, or use public unauthenticated tunnels. Do not add order/account endpoints.

The symbol must exactly match the broker's naming (some use suffixes). Only quote data is returned.
