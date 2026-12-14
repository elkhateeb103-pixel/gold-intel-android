#!/usr/bin/env python3
"""Gold Intel bridge: serves the broker's own prices to the phone.

Runs on the Windows PC where the MetaTrader 5 terminal is installed and logged
in to the Exness account. It reads candles and the live tick straight from the
terminal and exposes them on the local network. No password is used or stored:
the terminal is already signed in.

Install once:    pip install MetaTrader5 flask
Run:             python mt5_bridge.py
Then open on the phone (same Wi-Fi):  http://<PC-IP>:8787/health

The app shows its own address bar; put http://<PC-IP>:8787 there.
"""

import json
import socket
import time

from flask import Flask, jsonify, request

app = Flask(__name__)

SYMBOL_DEFAULT = "XAUUSDc"

TF = {
    "1m": 1,
    "5m": 5,
    "15m": 15,
    "30m": 30,
    "1h": 60,
    "4h": 240,
    "1d": 1440,
}


def mt5():
    import MetaTrader5 as m
    if not m.initialize():
        raise RuntimeError("MT5 initialize failed: " + str(m.last_error()))
    return m


@app.after_request
def cors(resp):
    resp.headers["Access-Control-Allow-Origin"] = "*"
    resp.headers["Cache-Control"] = "no-store"
    return resp


@app.get("/health")
def health():
    try:
        m = mt5()
        info = m.terminal_info()
        acc = m.account_info()
        return jsonify({
            "ok": True,
            "terminal": getattr(info, "name", "mt5"),
            "connected": bool(getattr(info, "connected", False)),
            "account": getattr(acc, "login", None),
            "currency": getattr(acc, "currency", None),
            "server": getattr(acc, "server", None),
            "time": int(time.time()),
        })
    except Exception as e:
        return jsonify({"ok": False, "error": str(e)}), 500


@app.get("/account")
def account():
    try:
        m = mt5()
        a = m.account_info()
        return jsonify({
            "ok": True,
            "login": a.login,
            "currency": a.currency,
            "balance": a.balance,
            "equity": a.equity,
            "margin_free": a.margin_free,
            "leverage": a.leverage,
        })
    except Exception as e:
        return jsonify({"ok": False, "error": str(e)}), 500


@app.get("/tick")
def tick():
    try:
        m = mt5()
        sym = request.args.get("symbol", SYMBOL_DEFAULT)
        t = m.symbol_info_tick(sym)
        if t is None:
            return jsonify({"ok": False, "error": "no tick for " + sym}), 404
        spread = round(t.ask - t.bid, 3)
        return jsonify({
            "ok": True,
            "symbol": sym,
            "bid": t.bid,
            "ask": t.ask,
            "spread": spread,
            "time": int(t.time) * 1000,
        })
    except Exception as e:
        return jsonify({"ok": False, "error": str(e)}), 500


@app.get("/candles")
def candles():
    try:
        m = mt5()
        sym = request.args.get("symbol", SYMBOL_DEFAULT)
        tf = request.args.get("tf", "5m")
        count = min(int(request.args.get("count", "500")), 5000)
        if tf not in TF:
            return jsonify({"ok": False, "error": "bad tf"}), 400
        rates = m.copy_rates_from_pos(sym, TF[tf], 0, count)
        if rates is None or len(rates) == 0:
            return jsonify({"ok": False, "error": "no rates for " + sym}), 404
        out = []
        for r in rates:
            out.append({
                "t": int(r["time"]) * 1000,
                "o": float(r["open"]),
                "h": float(r["high"]),
                "l": float(r["low"]),
                "c": float(r["close"]),
                "v": float(r["tick_volume"]),
            })
        return app.response_class(
            json.dumps({"ok": True, "symbol": sym, "tf": tf, "bars": out}),
            mimetype="application/json",
        )
    except Exception as e:
        return jsonify({"ok": False, "error": str(e)}), 500


def local_ip():
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        ip = s.getsockname()[0]
        s.close()
        return ip
    except Exception:
        return "127.0.0.1"


if __name__ == "__main__":
    print("Gold Intel bridge on http://%s:8787  (health, tick, candles, account)" % local_ip())
    app.run(host="0.0.0.0", port=8787, threaded=True)
