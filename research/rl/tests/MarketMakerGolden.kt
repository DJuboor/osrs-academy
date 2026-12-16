// SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
// The market makers' golden run (tests/marketmaker_golden.json, test_market.py): six books of MarketMaker.kt stepped 600
// game hours each, a lot bought and sold now and then, every hour's state and quote written out. Compiled beside the
// server's own MarketMaker.kt with nothing else (it is pure), with any Kotlin compiler:
//   kotlinc server/src/main/platform/market/MarketMaker.kt research/rl/tests/MarketMakerGolden.kt -d out
//   java -Dout=research/rl/tests/marketmaker_golden.json -cp out:kotlin-stdlib.jar MarketMakerGoldenKt
// then the file's "source" line names MarketMaker.kt's sha256 (the test wraps the cases with it).
import platform.market.MarketMaker

fun main() {
    // (item, value, limit, mid, stock offset from target, hour0, balance)
    val cases = listOf(
        listOf(385.0, 1000.0, 10000.0, 980.0, 0.0, 490000.0, 1.0),
        listOf(453.0, 180.0, 25000.0, 200.0, -2000.0, 490123.0, 0.4),
        listOf(2363.0, 12000.0, 10000.0, 11500.0, 5000.0, 491000.0, 1.0),
        listOf(1615.0, 9000.0, 100.0, 9500.0, -10.0, 492000.0, 3.0),
        listOf(1127.0, 39000.0, 70.0, 38000.0, 0.0, 492500.0, 0.25),
        listOf(561.0, 250.0, 25000.0, 240.0, 0.0, 493001.0, 2.5),
    )
    val sb = StringBuilder("[")
    for ((ci, c) in cases.withIndex()) {
        val item = c[0].toInt(); val rate = MarketMaker.rate(c[2].toInt())
        val b = MarketMaker.open(item, c[1], rate, c[3], c[5].toLong(), c[6])
        b.stock = maxOf(0, b.stock + c[4].toInt())
        if (ci > 0) sb.append(",")
        sb.append("{\"case\":[${c.joinToString(",")}],\"hours\":[")
        val caps = MarketMaker.Caps(if (item == 1615) 7000 else Int.MAX_VALUE, (c[1] * 0.3).toInt(), (c[3] * 1.25).toInt())
        for (h in 1..600) {
            MarketMaker.advance(b, c[5].toLong() + h)
            val q = MarketMaker.quote(b, caps)
            if (h > 1) sb.append(",")
            sb.append("[${b.hour},${b.mid},${b.fundamental},${b.stock},${b.cash},${b.supply},${b.demand},${b.shockUntil},${q.bid},${q.ask}]")
            if (h % 97 == 0) { MarketMaker.bought(b, b.lot, q.bid.coerceAtLeast(1)) }
            if (h % 131 == 0) { MarketMaker.sold(b, minOf(b.lot, b.stock), q.ask.coerceAtLeast(1)) }
        }
        sb.append("]}")
    }
    sb.append("]")
    java.io.File(System.getProperty("out")).writeText(sb.toString())
}
