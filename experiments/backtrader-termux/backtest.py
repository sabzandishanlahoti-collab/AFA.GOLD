#!/usr/bin/env python3
"""Lightweight CSV backtest for Termux. No pandas, numpy, or matplotlib required.

This is a research/backtest utility only. It does not connect to Alpari or place orders.
CSV prices are assumed to be mid prices; spread is modelled as fixed adverse slippage.
"""
import argparse
import os
import sys

import backtrader as bt


class SmaCross(bt.Strategy):
    params = (("fast", 5), ("slow", 15))

    def __init__(self):
        fast = bt.indicators.SimpleMovingAverage(self.data.close, period=self.p.fast)
        slow = bt.indicators.SimpleMovingAverage(self.data.close, period=self.p.slow)
        self.cross = bt.indicators.CrossOver(fast, slow)
        self.closed_trades = 0

    def next(self):
        if not self.position:
            if self.cross > 0:
                self.buy()
            elif self.cross < 0:
                self.sell()
        elif self.position.size > 0 and self.cross < 0:
            self.close()
            self.sell()
        elif self.position.size < 0 and self.cross > 0:
            self.close()
            self.buy()

    def notify_trade(self, trade):
        if trade.isclosed:
            self.closed_trades += 1


def parse_args():
    parser = argparse.ArgumentParser(
        description="Run a simple SMA crossover backtest on an OHLCV CSV file."
    )
    parser.add_argument("csv", help="CSV: datetime,open,high,low,close,volume")
    parser.add_argument("--cash", type=float, default=10000.0)
    parser.add_argument("--fast", type=int, default=5)
    parser.add_argument("--slow", type=int, default=15)
    parser.add_argument("--commission", type=float, default=0.0002,
                        help="Commission fraction per side; 0.0002 = 0.02%%")
    parser.add_argument("--spread", type=float, default=0.30,
                        help="Estimated full spread in XAUUSD price units; applied as half-spread slippage per order")
    return parser.parse_args()


def main():
    args = parse_args()
    if not os.path.isfile(args.csv):
        print("ERROR: CSV file not found:", args.csv, file=sys.stderr)
        return 2
    if args.fast < 1 or args.slow <= args.fast:
        print("ERROR: require 1 <= fast < slow", file=sys.stderr)
        return 2
    if args.cash <= 0 or args.commission < 0 or args.spread < 0:
        print("ERROR: cash must be positive; commission and spread cannot be negative", file=sys.stderr)
        return 2

    cerebro = bt.Cerebro(stdstats=False)
    data = bt.feeds.GenericCSVData(
        dataname=args.csv,
        headers=True,
        datetime=0,
        open=1,
        high=2,
        low=3,
        close=4,
        volume=5,
        openinterest=-1,
        dtformat="%Y-%m-%d %H:%M:%S",
        timeframe=bt.TimeFrame.Minutes,
        compression=1,
    )
    cerebro.adddata(data, name="XAUUSD")
    cerebro.addstrategy(SmaCross, fast=args.fast, slow=args.slow)
    cerebro.broker.setcash(args.cash)
    cerebro.broker.setcommission(commission=args.commission)
    if args.spread:
        cerebro.broker.set_slippage_fixed(args.spread / 2.0, slip_open=True,
                                          slip_limit=True, slip_match=True,
                                          slip_out=False)
    start_value = cerebro.broker.getvalue()
    results = cerebro.run()
    strategy = results[0]
    end_value = cerebro.broker.getvalue()

    print("AFA GOLD / BACKTRADER CSV TEST")
    print("Data file:", os.path.basename(args.csv))
    print("Strategy: SMA crossover (fast={}, slow={})".format(args.fast, args.slow))
    print("Bars loaded:", len(data))
    print("Starting equity: {:.2f}".format(start_value))
    print("Ending equity:   {:.2f}".format(end_value))
    print("Net P/L:         {:.2f}".format(end_value - start_value))
    print("Closed trades:   {}".format(strategy.closed_trades))
    print("Spread model:    {:.4f} full-price units".format(args.spread))
    print("Commission:      {:.5f} per side".format(args.commission))
    print("NOTE: This is not a broker connection, not a live signal, and not a prediction.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
