# AFA GOLD MT5 read-only companion (experimental)

This companion reads the current bid/ask for one symbol from a running MetaTrader 5 terminal. It exposes only `GET /v1/quote`; it has no account, history, or order-placement API.

## Local desktop mode

1. Install Python 3.10+ and run `py -m pip install MetaTrader5`.
2. Keep MetaTrader 5 running and logged in.
3. In PowerShell, set a random URL-safe token of 24-256 characters:
   `$env:AFA_BRIDGE_TOKEN="use-a-long-random-secret-here"`
4. Run `py mt5_readonly_bridge.py`.

By default it binds only to `127.0.0.1:8765` over HTTP. This is for same-computer diagnostics only; an Android phone cannot reach the desktop's loopback address.

## Phone-to-desktop mode (HTTPS over a private VPN)

The phone must reach the desktop through a private VPN (or an equivalently restricted private network). Do not expose this service directly to the public internet or an unrestricted LAN.

1. Install/configure a private VPN on both devices. Find the desktop's VPN interface IP address.
2. Obtain a TLS certificate whose Subject Alternative Name matches the hostname/IP that the Android app will use. The certificate chain must be trusted by Android's normal system trust store. A self-signed certificate will not work unless it is deliberately installed as trusted on the phone; do not disable certificate validation.
3. Keep the certificate and private key readable only by the desktop service account.
4. In PowerShell, configure:
   ```powershell
   $env:AFA_BRIDGE_TOKEN="use-a-long-random-secret-here"
   $env:AFA_BRIDGE_HOST="100.64.10.20" # replace with the desktop's actual private VPN IP
   $env:AFA_BRIDGE_PORT="8765"
   $env:AFA_BRIDGE_TLS_CERT="C:\path\to\fullchain.pem"
   $env:AFA_BRIDGE_TLS_KEY="C:\path\to\private-key.pem"
   py mt5_readonly_bridge.py
   ```
   The example address is illustrative; use the actual VPN interface address. The server refuses public-routable bind addresses and refuses non-loopback HTTP.
5. Restrict the desktop firewall so TCP port 8765 is reachable only from the phone/VPN subnet or the phone's VPN address. Do not create a router port-forward.
6. Configure the Android adapter with an endpoint such as `https://desktop-vpn.example.net:8765` (use a hostname present in the certificate SAN), the same bearer token, and the exact MT5 symbol name.

The server uses TLS 1.2 or newer in phone mode. Tokens must use only letters, digits, dot, underscore, tilde or hyphen. The MT5 session stays initialized across quote polls, worker concurrency is capped, and idle request sockets time out. Android keeps normal hostname and certificate-chain verification, sends a bearer token, rejects redirects, bounds the response, and validates quote symbol/prices/timestamp before publishing a live quote.

## Security and data limitations

- The default is still loopback-only HTTP. Remote binding requires both a private/link-local IP and a TLS certificate/key pair.
- Public bind addresses, non-loopback HTTP, partial TLS configuration, and invalid certificate/key loading fail closed.
- Keep the token secret; never put it in a URL, source file, screenshot, or log.
- The endpoint is read-only. It does not place orders or expose account credentials.
- This is a periodic quote snapshot, not a native tick stream. MT5 source timestamps are preserved and stale snapshots are rejected.
- The Android adapter and companion do not create a VPN, issue certificates, configure Android trust, or change firewall rules automatically. Those must be set up on the devices/network before the phone can connect.
