"""The Grand Exchange's port (rs_rl.market) against the server: java.util.Random's draws, MarketMaker.kt's books hour by
hour (a golden run of the Kotlin itself), the backstop's prices at the table's guides (the server's own, MarketTableTest),
and the exchange's rules: the standing offer's price, the tax, the buy limit's window, the guide's band and day step,
collection, abort and modify, and passes skipped only where they change nothing; and a session recorded on the dev world
replayed through the port (rs_rl.marketparity)."""
import json
import pathlib

import pytest

from rs_rl import market as mk
from rs_rl import marketparity
from rs_rl.market import GE, Item, Market, Table

HERE = pathlib.Path(__file__).resolve().parent


def test_java_random_draws_as_the_jvm():
    # Given java.util.Random(123456789)'s draws, read off jshell
    r = mk.JavaRandom(123456789)
    # Then the port draws the same: gaussians (the cached second too), a double, a bounded int, a boolean
    assert [r.next_gaussian_() for _ in range(5)] == [2.011512265750413, -0.5278774195932023, -0.24142246805715384,
                                                      0.8672786586477418, 1.3007101225883537]
    assert (r.next_double(), r.next_int(43), r.next_boolean(), r.next_int(16)) == (0.47537249350527133, 24, False, 1)


def test_market_makers_live_their_hours_as_the_kotlin_does():
    # Given MarketMaker.kt's golden run: six books, 600 game hours each, lots bought and sold along the way, the world
    # making more than it uses of some and less of others
    doc = json.loads((HERE / "marketmaker_golden.json").read_text())
    worst, rows = 0.0, 0
    for c in doc["cases"] if isinstance(doc, dict) else doc:
        item, value, limit, mid, off, h0, balance = c["case"]
        b = mk.mm_open(int(item), value, mk.mm_rate(int(limit)), mid, int(h0), balance)
        b.stock = max(0, b.stock + int(off))
        caps = (7000 if int(item) == 1615 else mk.INT_MAX, mk.to_int(value * 0.3), mk.to_int(mid * 1.25))
        for h, want in enumerate(c["hours"], 1):
            # When the port lives the same hours
            mk.mm_advance(b, int(h0) + h)
            bid, ask = mk.mm_quote(b, *caps)
            got = [b.hour, b.mid, b.fundamental, b.stock, b.cash, b.supply, b.demand, b.shock_until, bid, ask]
            # Then every count and quote is the Kotlin's and every price within a few last bits
            for x, y in zip(got, want):
                if isinstance(y, float):
                    worst = max(worst, abs(x - y) / max(1e-12, abs(y)))
                else:
                    assert x == y, (item, h, got, want)
            rows += 1
            if h % 97 == 0:
                mk.mm_bought(b, b.lot, max(1, bid))
            if h % 131 == 0:
                mk.mm_sold(b, min(b.lot, b.stock), max(1, ask))
    assert rows == 3600 and worst < 1e-12


@pytest.mark.skipif(not Table.source().startswith("MarketTableTest"), reason="the table is not the server's export yet")
def test_the_backstop_prices_each_item_as_the_server_did():
    # Given the table the server wrote on a new Express world, with its bid, ask and hourly cap at each guide
    m = Market(makers=False)
    # Then the port's backstop prices every item alike
    for i, it in m.items.items():
        assert (m.bid(i), m.ask(i), m.cap_per_hour(i)) == (it.bid, it.ask, it.cap_per_hour), it.name


def tiny(limit: int = 100, guide: int = 1000, tax: float = 0.02) -> Table:
    """A one-item market (a commodity no shop sells) with the backstop's dials."""
    item = Item(1, "Widget", guide, guide, limit, "commodity", "commodity", None, 600, 400, 800, 1250, 200)
    return Table({"ge_tax": tax, "ge_bot_bid": 0.8, "ge_bot_premium": 3, "ge_bot_hourly_cap": 200_000}, {1: item}, ())


def people(m: Market) -> None:
    m.account(10, coins=10_000_000)
    m.account(20, coins=0, items={1: 1000})


def test_a_trade_is_priced_at_the_offer_that_stood_first_and_the_seller_pays_the_tax():
    # Given a buy standing at 1,010 (inside the band, over the backstop's 800 bid and under its 1,250 ask)
    m = Market(tiny(limit=10_000), makers=False)
    people(m)
    m.place(10, 1, False, 1000, 1010)
    m.drain()
    m.now += 1000
    # When a sale asking 990 comes later
    s = m.place(20, 1, True, 1000, 990)
    m.drain()
    # Then it trades at the standing buy's 1,010, less 2% of each to the seller
    assert s.completed == 1000 and s.box_coins == 1000 * 1010 - 1000 * 20
    assert m.trades[-1].price == 1010 and not m.trades[-1].seller_bot
    # And the guide moves toward the price (a trade between people inside the band counts, weighed against its 1,000)
    assert m.guide[1] == (1000 * 1000 + 1000 * 1010) // 2000


def test_the_buy_limit_holds_a_window_then_the_rest_buys():
    # Given a limit of 100 and the bots' endless supply at their ask
    m = Market(tiny(limit=100), makers=False)
    people(m)
    # When a buy for 250 at the ask is placed
    o = m.place(10, 1, False, 250, 1250)
    m.advance(m.now + GE.PASS)
    # Then the window's 100 buy, the rest waits for the window to reset
    assert o.completed == 100 and m.limit_left(10, 1) == 0
    m.advance(m.now + GE.BUY_WINDOW + 2 * GE.PASS)
    assert o.completed == 200


def test_collecting_frees_a_finished_slot_and_abort_returns_the_rest():
    m = Market(tiny(), makers=False)
    people(m)
    # Given a buy under every seller, which stands
    o = m.place(10, 1, False, 10, 500)
    m.drain()
    assert o.active and m.accounts[10].coins == 10_000_000 - 5000
    # When it is aborted and collected
    m.abort(10, o.slot)
    m.collect(10, o.slot)
    # Then its coins are back and its slot is free
    assert m.accounts[10].coins == 10_000_000 and m.accounts[10].slots[o.slot] is None


def test_a_modified_offer_is_matched_again_and_the_standing_sale_sets_the_price():
    m = Market(tiny(), makers=False)
    people(m)
    # Given a buy at 850 and a sale at 900 standing apart
    a = m.place(10, 1, False, 10, 850)
    m.drain()
    m.now += 1000
    s = m.place(20, 1, True, 10, 900)
    m.drain()
    m.now += 1000
    # When the buy is modified up to 950 (more coins taken for it)
    m.modify(10, a.slot, 10, 950)
    m.drain()
    # Then it meets the sale at once, at the sale's 900 (it stood first), the 50 over refunded to the buyer's box
    assert a.completed == s.completed == 10 and m.trades[-1].price == 900
    assert a.box_coins == 10 * 50 and m.accounts[10].coins == 10_000_000 - 10 * 950


def test_the_guide_ignores_trades_outside_the_band_and_moves_at_most_a_step_a_day():
    m = Market(tiny(), makers=False)
    people(m)
    # A trade at 1,300 is outside 0.8-1.25 of the guide: no change
    m.place(10, 1, False, 10, 1300)
    m.drain()
    m.now += 1000
    m.place(20, 1, True, 10, 1300)
    m.drain()
    assert m.guide[1] == 1000
    # A trade at 1,240 by another pair moves it, but no more than 5% in the day
    m.account(11, coins=10_000_000)
    m.account(21, items={1: 5000})
    for _ in range(5):
        m.now += GE.PAIR_MS + 1
        m.place(11, 1, False, 1000, 1240)
        m.drain()
        m.place(21, 1, True, 1000, 1240)
        m.drain()
        m.collect(11, 0)
        m.collect(21, 0)
    assert m.guide[1] <= 1050


def test_skipping_idle_passes_changes_nothing():
    # Given the same scripted session in a market of the table's items, with and without the skipped passes
    def session(skip: bool) -> list:
        m = Market(now=500_000 * GE.HOUR, skip=skip)
        m.account(10, coins=50_000_000)
        m.advance(m.now + GE.HOUR)
        for k, i in enumerate(sorted(m.items)[:6]):
            q = m.quote(i)
            if q and q[0] > 2:
                m.place(10, i, False, 50 + k, q[0] + 1)
        m.advance(m.now + 30 * GE.HOUR)
        return [(t.time, t.item, t.amount, t.price) for t in m.trades] + sorted(m.guide.items())
    # Then they trade and price alike
    assert session(True) == session(False)


@pytest.mark.parametrize("makers", [True, False])
def test_a_markets_history_replays(makers):
    def run() -> tuple:
        m = Market(now=490_000 * GE.HOUR, makers=makers)
        m.advance(m.now + 48 * GE.HOUR)
        return tuple(sorted(m.guide.items())), tuple(sorted(m.held.items()))
    assert run() == run()


def test_the_dev_worlds_session_with_market_makers_replays_through_the_port():
    # Given a session of two characters on the dev world (marketparity record), its bots market makers with the
    # backstop behind them: a buy walking the diamond book lot by lot, each lot's ask higher, up to the buy limit
    doc = json.loads((HERE / "market_session_dev_makers.json").read_text())
    # Then the port, its books on, ends every step alike
    assert marketparity.check(doc, makers=True) == []


def test_a_bench_worlds_makers_draw_from_its_private_seed():
    # Given the server's draw for an item's hour, and a salted one
    from rs_rl.market import mm_seed
    # Then the server's is unchanged (salt 0) and a salt makes another, so the hour alone does not replay a Bench market
    assert mm_seed(4151, 500_000) == mm_seed(4151, 500_000, 0) != mm_seed(4151, 500_000, 12345)
