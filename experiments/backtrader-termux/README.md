# AFA GOLD — Backtrader / Termux experiment

This folder is deliberately isolated from the Android application. It tests whether a small Python backtest can run directly on an Android phone using Termux.

## What this proves — and what it does not

- Runs a simple SMA crossover strategy against a local OHLCV CSV.
- Uses the classic `backtrader` package without pandas, numpy, numba, or matplotlib.
- Models a user-supplied estimated spread as fixed adverse slippage and applies a configurable commission fraction.
- Does **not** connect to Alpari, fetch market data, read an MT5 account, or place orders.
- The strategy is only a smoke-test example, not one of AFA's six production engines.
- Position sizing, contract size, leverage, swaps, variable spread, and broker-specific execution rules are not modelled. Results are not a realistic XAUUSD profit forecast.

## Install on Android with Termux

Install Termux from a trusted source, open it, then run:

```sh
pkg update
pkg install python git
python -m venv ~/afa-bt-env
source ~/afa-bt-env/bin/activate
python -m pip install --upgrade pip
python -m pip install -r requirements.txt
python -c "import backtrader as bt; print('Backtrader import OK')"
```

No plotting package is installed, to avoid heavy dependencies on the phone.

## Get the experiment files

Download this repository branch as a ZIP from GitHub, extract it using Android's file manager, and enter this folder in Termux. Alternatively, if Git is available:

```sh
git clone --branch experiment/backtrader-termux https://github.com/sabzandishanlahoti-collab/AFA.GOLD.git
cd AFA.GOLD/experiments/backtrader-termux
```

## CSV format

The input file must have a header and these columns in this exact order:

```csv
datetime,open,high,low,close,volume
2026-01-05 00:00:00,....,....,....,....,....
```

Datetime format is `YYYY-MM-DD HH:MM:SS`. Prices must be numeric and OHLC values must be valid. Use genuine historical XAUUSD candles from a source you are entitled to use. Do not use the included synthetic smoke-test fixture as market history.

## Run

```sh
python backtest.py smoke_test_synthetic.csv
```

For a real historical file:

```sh
python backtest.py /path/to/XAUUSD_M5.csv --fast 5 --slow 20 --spread 0.30 --commission 0.0002
```

The spread and commission defaults are examples only. Replace them with the actual account's costs before interpreting results.

## Smoke-test fixture

`smoke_test_synthetic.csv` is generated deterministic test data. It exists only to confirm that the package imports, CSV parsing works, the strategy executes, and a report is printed. It is **not** real gold data and must never be used to judge profitability.
