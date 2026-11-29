#!/usr/bin/env python3
"""Loopback-only read-only MT5 quote bridge for AFA GOLD. No order API."""
import hmac
import json
import os
import time
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse, parse_qs

TOKEN = os.environ.get("AFA_BRIDGE_TOKEN", "")
HOST, PORT = "127.0.0.1", int(os.environ.get("AFA_BRIDGE_PORT", "8765"))
MT5_LOCK = threading.Lock()
if len(TOKEN) < 24:
    raise SystemExit("Set AFA_BRIDGE_TOKEN to a random secret of at least 24 characters.")
if not 1 <= PORT <= 65535:
    raise SystemExit("AFA_BRIDGE_PORT must be between 1 and 65535.")

try:
    import MetaTrader5 as mt5
except ImportError:
    raise SystemExit("Install MetaTrader5 package: py -m pip install MetaTrader5")

class Handler(BaseHTTPRequestHandler):
    server_version = "AFAQuoteBridge"
    sys_version = ""

    def do_GET(self):
        parsed = urlparse(self.path)
        if parsed.path != "/v1/quote":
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
        if set(params) - {"symbol"}:
            self.reply(400, {"connected": False, "error": "invalid_query"})
            return
        symbol_values = params.get("symbol", ["XAUUSD"])
        if len(symbol_values) != 1 or not symbol_values[0] or len(symbol_values[0]) > 32:
            self.reply(400, {"connected": False, "error": "invalid_symbol"})
            return
        symbol = symbol_values[0]
        # The MT5 Python API has process-global terminal state. Serialize initialize/read/shutdown.
        with MT5_LOCK:
            if not mt5.initialize():
                self.reply(503, {"connected": False, "error": "terminal_unavailable"})
                return
            try:
                info = mt5.symbol_info(symbol)
                if info is None:
                    self.reply(503, {"connected": False, "error": "symbol_unavailable"})
                    return
                if not info.visible and not mt5.symbol_select(symbol, True):
                    self.reply(503, {"connected": False, "error": "symbol_not_selected"})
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
            finally:
                mt5.shutdown()
    
    def reply(self, status, data):
        raw = json.dumps(data, separators=(",", ":")).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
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
        # Do not log query strings, tokens or quote payloads.
        print("bridge:", fmt % args.split()[:1] if False else fmt % args)

print(f"AFA read-only bridge listening on {HOST}:{PORT}; loopback only.")
ThreadingHTTPServer((HOST, PORT), Handler).serve_forever()
