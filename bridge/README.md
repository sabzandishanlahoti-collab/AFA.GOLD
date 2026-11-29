# AFA GOLD MT5 read-only companion (experimental)

This companion retrieves a single symbol's current bid/ask from a running MetaTrader 5 terminal via the official Python package. It does not contain order-placement functions.

## Setup (Windows desktop)

1. Install Python 3.10+ and open a terminal.
2. Run: `py -m pip install MetaTrader5`
3. Ensure MetaTrader 5 is installed, running, and logged into the desired demo account; keep the terminal open.
4. Set a long random secret in PowerShell: `$env:AFA_BRIDGE_TOKEN="replace-with-32-plus-random-characters"`
5. Run: `py mt5_readonly_bridge.py` from this folder.
6. The bridge listens only on 127.0.0.1:8765. It intentionally cannot be reached from other devices directly.

## Important limitation

The Android adapter currently expects HTTPS. This companion is loopback HTTP only and is not yet integrated with the app's UI/configuration. Do not expose this HTTP service to the internet or LAN. For phone-to-PC access, use a properly configured authenticated HTTPS reverse proxy/tunnel, then add token configuration and certificate validation to the Android app before connecting. Do not disable TLS verification or use public, unauthenticated tunnels.

The symbol must exactly match the broker's naming (some use suffixes). Only quote data is returned; there is no account or trading endpoint.
