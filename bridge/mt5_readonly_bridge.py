#!/usr/bin/env python3
"""Read-only MT5 quote bridge for AFA GOLD. HTTPS on private interfaces; no order API."""
import hmac
import ipaddress
import json
import os
import ssl
import time
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse, parse_qs

TOKEN = os.environ.get("AFA_BRIDGE_TOKEN", "")
HOST = os.environ.get("AFA_BRIDGE_HOST", "127.0.0.1")
PORT = int(os.environ.get("AFA_BRIDGE_PORT", "8765"))
CERT_FILE = os.environ.get("AFA_BRIDGE_TLS_CERT", "")
KEY_FILE = os.environ.get("AFA_BRIDGE_TLS_KEY", "")
MT5_LOCK = threading.Lock()

if not (24 <= len(TOKEN) <= 256) or any(ch not in "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789._~-" for ch in TOKEN):
    raise SystemExit("Set AFA_BRIDGE_TOKEN to a 24-256 character URL-safe random secret.")
if not 1 <= PORT <= 65535:
    raise SystemExit("AFA_BRIDGE_PORT must be between 1 and 65535.")
try:
    BIND_ADDRESS = ipaddress.ip_address(HOST)
except ValueError:
    raise SystemExit("AFA_BRIDGE_HOST must be a literal interface IP address, not a hostname.")
CGNAT_RANGE = ipaddress.ip_network("100.64.0.0/10")
IS_CGNAT = BIND_ADDRESS.version == 4 and BIND_ADDRESS in CGNAT_RANGE
if not (BIND_ADDRESS.is_loopback or BIND_ADDRESS.is_private or
        BIND_ADDRESS.is_link_local or IS_CGNAT):
    # Includes public routable addresses. Never expose this service on a public interface.
    raise SystemExit("AFA_BRIDGE_HOST must be loopback, private, link-local or CGNAT VPN interface IP.")

USE_TLS = bool(CERT_FILE or KEY_FILE)
if USE_TLS and not (CERT_FILE and KEY_FILE):
    raise SystemExit("Set both AFA_BRIDGE_TLS_CERT and AFA_BRIDGE_TLS_KEY.")
if not BIND_ADDRESS.is_loopback and not USE_TLS:
    raise SystemExit("Non-loopback binding requires HTTPS certificate and private key.")

try:
    import MetaTrader5 as mt5
except ImportError:
    raise SystemExit("Install MetaTrader5 package: py -m pip install MetaTrader5")

class Handler(BaseHTTPRequestHandler):
    server_version = "AFAQuoteBridge"
    sys_version = ""

    def do_GET(self):
        parsed = urlparse(self.path)
        if parsed.path not in ("/v1/quote", "/v1/ticks"):
            self.reply(404, {"connected": False, "error": "not_found"})
            return
        supplied = self.headers.get("Authorization", "")
        if not hmac.compare_digest(supplied, "Bearer " + TOKEN):
            self.reply(401, {"connected": False, "error": "unauthorized"})
            return
        try:
            params = parse_qs(parsed.query, strict_parsing=True)
        except ValueError:
            self.reply(400, {"connected": False, "error": "invalid_query"})
            return
        allowed = {"symbol"} if parsed.path == "/v1/quote" else {"symbol", "sinceMillis", "limit"}
        if set(params) - allowed:
            self.reply(400, {"connected": False, "error": "invalid_query"})
            return
        symbol_values = params.get("symbol", ["XAUUSD"])
        if len(symbol_values) != 1 or not symbol_values[0] or len(symbol_values[0]) > 32:
            self.reply(400, {"connected": False, "error": "invalid_symbol"})
            return
        symbol = symbol_values[0]
        with MT5_LOCK:
            try:
                # Keep the MT5 session alive between 500 ms quote polls. Reinitialize
                # lazily after terminal loss instead of initialize/shutdown per request.
                if mt5.terminal_info() is None and not mt5.initialize():
                    self.reply(503, {"connected": False, "error": "terminal_unavailable"})
                    return
                info = mt5.symbol_info(symbol)
                if info is None:
                    self.reply(503, {"connected": False, "error": "symbol_unavailable"})
                    return
                if not info.visible and not mt5.symbol_select(symbol, True):
                    self.reply(503, {"connected": False, "error": "symbol_not_selected"})
                    return
                if parsed.path == "/v1/ticks":
                    try:
                        since_values = params.get("sinceMillis", [""])
                        limit_values = params.get("limit", ["200"])
                        if len(since_values) != 1 or len(limit_values) != 1:
                            raise ValueError("invalid tick query")
                        since_ms = int(since_values[0])
                        limit = int(limit_values[0])
                        now_ms = int(time.time() * 1000)
                        if since_ms < 0 or since_ms > now_ms + 1000 or not 1 <= limit <= 500:
                            raise ValueError("tick query out of bounds")
                        # Bound historical catch-up while allowing clients to reconnect after outages.
                        since_ms = max(since_ms, now_ms - 60000)
                        from datetime import datetime
                        ticks = mt5.copy_ticks_from(symbol, datetime.fromtimestamp(since_ms / 1000.0), mt5.COPY_TICKS_ALL, limit)
                        if ticks is None:
                            self.reply(503, {"connected": False, "error": "ticks_unavailable"})
                            return
                        rows = []
                        for item in ticks:
                            stamp = int(getattr(item, "time_msc", 0) or 0)
                            if stamp < since_ms or stamp > now_ms + 1000:
                                continue
                            rows.append({"timestampMillis": stamp, "bid": float(item.bid), "ask": float(item.ask),
                                         "last": float(item.last), "volume": float(item.volume)})
                        self.reply(200, {"connected": True, "symbol": symbol, "ticks": rows, "source": "MT5"})
                    except (ValueError, TypeError):
                        self.reply(400, {"connected": False, "error": "invalid_tick_query"})
                    return
                tick = mt5.symbol_info_tick(symbol)
                if tick is None:
                    self.reply(503, {"connected": False, "error": "tick_unavailable"})
                    return
                bid, ask = float(tick.bid), float(tick.ask)
                if not (bid > 0 and ask > 0 and ask >= bid):
                    self.reply(503, {"connected": False, "error": "invalid_tick"})
                    return
                stamp = int(getattr(tick, "time_msc", 0) or 0)
                if stamp <= 0:
                    stamp = int(float(getattr(tick, "time", 0) or 0) * 1000)
                now_ms = int(time.time() * 1000)
                if stamp <= 0 or stamp > now_ms + 5000 or now_ms - stamp > 15000:
                    self.reply(503, {"connected": False, "error": "stale_tick"})
                    return
                self.reply(200, {"connected": True, "symbol": symbol, "bid": bid,
                                 "ask": ask, "timestampMillis": stamp, "source": "MT5"})
            except Exception:
                self.reply(503, {"connected": False, "error": "quote_read_failed"})

    def reply(self, status, data):
        raw = json.dumps(data, separators=(",", ":")).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(raw)))
        self.send_header("Cache-Control", "no-store")
        self.send_header("Pragma", "no-cache")
        self.send_header("X-Content-Type-Options", "nosniff")
        self.end_headers()
        try:
            self.wfile.write(raw)
        except (BrokenPipeError, ConnectionResetError):
            pass

    def log_message(self, fmt, *args):
        # Never log query strings, tokens or quote payloads.
        print("bridge: request completed")

class BridgeServer(ThreadingHTTPServer):
    daemon_threads = True
    allow_reuse_address = False
    request_queue_size = 16
    _slots = threading.BoundedSemaphore(8)

    def get_request(self):
        request, address = super().get_request()
        request.settimeout(5.0)
        return request, address

    def process_request(self, request, client_address):
        if not self._slots.acquire(timeout=1.0):
            self.shutdown_request(request)
            return
        try:
            super().process_request(request, client_address)
        except Exception:
            self._slots.release()
            raise

    def process_request_thread(self, request, client_address):
        try:
            super().process_request_thread(request, client_address)
        finally:
            self._slots.release()

server = BridgeServer((str(BIND_ADDRESS), PORT), Handler)
if USE_TLS:
    tls = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    tls.minimum_version = ssl.TLSVersion.TLSv1_2
    try:
        tls.load_cert_chain(certfile=CERT_FILE, keyfile=KEY_FILE)
    except (OSError, ssl.SSLError) as exc:
        server.server_close()
        raise SystemExit("Unable to load bridge TLS certificate/key.") from exc
    server.socket = tls.wrap_socket(server.socket, server_side=True)

scheme = "https" if USE_TLS else "http"
print(f"AFA read-only bridge listening on {scheme}://{HOST}:{PORT}; no order API.")
try:
    server.serve_forever()
finally:
    server.server_close()
    with MT5_LOCK:
        mt5.shutdown()
