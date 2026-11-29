#!/usr/bin/env python3
"""Loopback-only read-only MT5 quote bridge for AFA GOLD. No order API."""
import json, os, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse, parse_qs

TOKEN = os.environ.get("AFA_BRIDGE_TOKEN", "")
HOST, PORT = "127.0.0.1", int(os.environ.get("AFA_BRIDGE_PORT", "8765"))
if len(TOKEN) < 24:
    raise SystemExit("Set AFA_BRIDGE_TOKEN to a random secret of at least 24 characters.")

try:
    import MetaTrader5 as mt5
except ImportError:
    raise SystemExit("Install MetaTrader5 Python package: pip install MetaTrader5")

class Handler(BaseHTTPRequestHandler):
    def do_GET(self):
        parsed = urlparse(self.path)
        if parsed.path != "/v1/quote":
            self.send_error(404); return
        if self.headers.get("Authorization") != "Bearer " + TOKEN:
            self.send_error(401); return
        symbol = parse_qs(parsed.query).get("symbol", ["XAUUSD"])[0]
        if not mt5.initialize():
            self.reply({"connected": False}); return
        try:
            info = mt5.symbol_info(symbol)
            if info is None or (not info.visible and not mt5.symbol_select(symbol, True)):
                self.reply({"connected": False}); return
            tick = mt5.symbol_info_tick(symbol)
            if tick is None or tick.bid <= 0 or tick.ask <= 0 or tick.ask < tick.bid:
                self.reply({"connected": False}); return
            # MT5 tick time is seconds since epoch; convert to milliseconds.
            stamp = int(getattr(tick, "time_msc", 0) or int(tick.time * 1000))
            self.reply({"connected": True, "symbol": symbol, "bid": tick.bid,
                        "ask": tick.ask, "timestampMillis": stamp, "source": "MT5"})
        finally:
            mt5.shutdown()
    def reply(self, data):
        raw = json.dumps(data).encode()
        self.send_response(200); self.send_header("Content-Type","application/json")
        self.send_header("Content-Length",str(len(raw))); self.end_headers(); self.wfile.write(raw)
    def log_message(self, fmt, *args):
        print("bridge:", fmt % args)

print(f"AFA read-only bridge listening on {HOST}:{PORT}; keep this loopback-only.")
ThreadingHTTPServer((HOST, PORT), Handler).serve_forever()
