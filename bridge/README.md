# MT5 bridge

The app reads the broker's own prices through this small local server instead
of a public futures feed.

## What it does

Runs on the Windows PC that has the MetaTrader 5 terminal installed and signed
in to the Exness account. It asks the terminal for candles, the live tick
(bid / ask / spread) and the account numbers, and serves them as JSON on your
local network. It never needs, asks for or stores the account password: the
terminal is already logged in.

## Steps, once

1. On the PC, open the MT5 terminal and sign in to the Exness account as usual,
   and make sure the XAUUSDc symbol is visible in Market Watch.
2. Install Python 3.10 or newer, then in a command window run:

       pip install MetaTrader5 flask

3. Save `mt5_bridge.py` anywhere on the PC and run:

       python mt5_bridge.py

   It prints an address like `http://192.168.1.20:8787`.

4. On the phone, on the same Wi-Fi, open that address with `/health` added.
   If it answers `"ok": true`, the bridge works.

## Endpoints

- `/health` — terminal connected, account number, server, currency
- `/tick?symbol=XAUUSDc` — bid, ask, spread, time
- `/candles?symbol=XAUUSDc&tf=5m&count=500` — bars as `t, o, h, l, c, v`
- `/account` — balance, equity, free margin, leverage

Allowed `tf` values: 1m, 5m, 15m, 30m, 1h, 4h, 1d.

## Notes

- Every number comes from the terminal. Nothing is invented or interpolated.
- If the PC or the terminal is off, the app says the bridge is unreachable and
  keeps working on the public feed.
- The bridge is read-only: it never sends an order.
