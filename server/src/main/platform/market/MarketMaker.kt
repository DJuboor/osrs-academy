package platform.market

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * The GE bots as market makers (rule E2): for each commodity they hold a finite stock and a purse, and quote a bid and
 * an ask around a mid price that they move to find the market. The model is here, pure (no database, no clock): a [Book]
 * per item, [quote] for its prices now, [bought] and [sold] for a fill, [hour] for an hour of the world.
 *
 * - The world outside the people trades with them every hour ([hour]): its producers sell (drops, skilling output) and
 *   its consumers buy (food, potions, runes, ammunition), about [Book.rate] units an hour between them (an item's buy
 *   limit says how much of it trades: [rate]), split by the item's [Book.balance] (what the world uses over what it
 *   makes, platform.market.Flows): producers [Book.rate] / sqrt(balance), consumers [Book.rate] x sqrt(balance). Each
 *   side answers the price ([ELASTICITY]): over the item's fundamental worth more is sold to them and less bought; under
 *   it the other way, so the flows clear at the fundamental x balance^(1 / (2 x [ELASTICITY])) and the mid drifts
 *   there. The hour's flows vary ([NOISE], the noise traders).
 * - The fundamental drifts ([DRIFT]) and is pulled back to the item's value ([REVERT]); now and then a shock (an update,
 *   a boss's drops rising) multiplies the supply or the demand for a while ([SHOCK_CHANCE]).
 * - They aim to hold [TARGET_HOURS] of the world's flow, hold at most [STOCK_CAP] times that, and lean their quotes
 *   against their stock ([SKEW]): a full stock quotes lower, an empty one higher; the spread widens too ([WIDEN]).
 *   Every hour the mid itself moves against the stock ([ADAPT]): that is how they find the price the world clears at.
 * - A liquid item (a large flow) has a tight spread, a thin one a wide one ([halfSpread]).
 * - Their purse for an item starts at, and refills toward, what the target stock is worth ([REFILL]); it pays for what
 *   they buy from people, takes what people pay them, and holds at most [CASH_CAP] times its start. The world's own
 *   flows move stock only: no coins come from them.
 * Every random draw comes from a seed of the item and the hour ([seed]), so a world's history replays exactly.
 */
object MarketMaker {
    /** Half the spread of the most liquid item, and of the thinnest. */
    const val SPREAD_LIQUID = 0.015
    const val SPREAD_THIN = 0.12
    /** The world's flow, units an hour, at which an item's spread is half way between the two. */
    const val FLOW_HALF = 100.0
    /** An item's world flow each way an hour, as a share of its buy limit (a limit is four hours' buying for one account). */
    const val FLOW_OF_LIMIT = 1.0 / 8
    /** The stock they aim to hold, in hours of the world's flow, and the most they hold, in targets. */
    const val TARGET_HOURS = 12.0
    const val STOCK_CAP = 3.0
    /** How far their quotes lean against a full (or empty) stock, and how much wider the spread gets there. */
    const val SKEW = 0.1
    const val WIDEN = 1.0
    /** How far the mid moves in an hour against a full (or empty) stock. */
    const val ADAPT = 0.002
    /** How strongly the world's selling and buying answer the price. */
    const val ELASTICITY = 2.0
    /** The hour's flows vary by this share (a standard deviation): the noise traders. */
    const val NOISE = 0.3
    /** The fundamental's own drift an hour (a standard deviation of its log), and its pull back to the item's value an hour. */
    const val DRIFT = 0.01
    const val REVERT = 1.0 / 168
    /** The chance an item's supply or demand is shocked in an hour (about once a fortnight), by how much, and for how long. */
    const val SHOCK_CHANCE = 1.0 / (24 * 14)
    const val SHOCK_MIN = 1.5
    const val SHOCK_MAX = 3.0
    const val SHOCK_HOURS_MIN = 6
    const val SHOCK_HOURS_MAX = 48
    /** The purse refills this share of its start an hour, and holds at most this many times its start. */
    const val REFILL = 0.05
    const val CASH_CAP = 2.0
    /** A fill is made in lots of this share of the target, so a large order walks the quotes. */
    const val LOTS = 20

    /**
     * One item's market maker. [value] is the item's own worth (the remap's), the fundamental's anchor; [balance] what
     * the world uses of it over what it makes (platform.market.Flows: data, not saved with the book).
     */
    class Book(val item: Int, val value: Double, val rate: Double, var mid: Double, var fundamental: Double, var stock: Int, var cash: Long, var hour: Long,
               var supply: Double = 1.0, var demand: Double = 1.0, var shockUntil: Long = 0, var balance: Double = 1.0) {
        val target get() = max(1.0, rate * TARGET_HOURS)
        /** How far the stock is from the target, -1 (empty) to 1 (full and over); 0 for an item the world doesn't trade (what people sold is all its stock). */
        val lean get() = if (rate <= 0) 0.0 else ((stock - target) / target).coerceIn(-1.0, 1.0)
        /** What the purse starts at and refills toward: the target stock at the mid. */
        val endowment get() = (target * mid).toLong()
        val lot get() = max(1, (target / LOTS).toInt())
        val capacity get() = (target * STOCK_CAP).toInt()
    }

    /** The bounds the rest of the market puts on a quote: the bid at most [bidCap], the ask at least [askFloor] and at most [askCap]. */
    class Caps(val bidCap: Int, val askFloor: Int, val askCap: Int)

    /** A bid and an ask; 0 where they don't quote that side (no purse, no stock, or a cap under 1). */
    data class Quote(val bid: Int, val ask: Int)

    /** An item's world flow an hour from its buy limit. */
    fun rate(limit: Int): Double = limit * FLOW_OF_LIMIT

    /** A new book at [mid], its fundamental there too, holding its target and its purse full. */
    fun open(item: Int, value: Double, rate: Double, mid: Double, hour: Long, balance: Double = 1.0): Book {
        val b = Book(item, max(1.0, value), rate, max(1.0, mid), max(1.0, mid), 0, 0, hour, balance = balance)
        b.stock = if (rate > 0) b.target.toInt() else 0
        b.cash = if (rate > 0) b.endowment else 0
        return b
    }

    /** Half the spread: [SPREAD_THIN] for an item nobody makes or uses, toward [SPREAD_LIQUID] as the flow grows; wider off the target stock. */
    fun halfSpread(b: Book): Double =
        (SPREAD_LIQUID + (SPREAD_THIN - SPREAD_LIQUID) * FLOW_HALF / (FLOW_HALF + b.rate)) * (1 + WIDEN * abs(b.lean))

    /** Their prices now, within [caps]: the mid leant against the stock, the spread either side. */
    fun quote(b: Book, caps: Caps): Quote {
        val h = halfSpread(b)
        val r = b.mid * (1 - SKEW * b.lean)
        var ask = max(ceil(r * (1 + h)).toInt(), caps.askFloor).coerceAtMost(caps.askCap)
        var bid = min(floor(r * (1 - h)).toInt(), caps.bidCap)
        if (bid >= ask) bid = ask - 1
        if (bid < 1 || b.cash < bid || b.stock >= b.capacity) bid = 0
        if (b.stock < 1 || ask < 1) ask = 0
        return Quote(bid, ask)
    }

    /** They bought [n] from a person at [price] each. */
    fun bought(b: Book, n: Int, price: Int) { b.stock += n; b.cash -= n.toLong() * price }

    /** They sold [n] to a person at [price] each; the purse keeps at most [CASH_CAP] times its start. */
    fun sold(b: Book, n: Int, price: Int) { b.stock -= n; b.cash = min(b.cash + n.toLong() * price, (CASH_CAP * b.endowment).toLong()) }

    /** The seed of [item]'s draws in [hour]. */
    fun seed(item: Int, hour: Long): Long = hour * 1_000_003L + item * 7_919L

    /** An hour of the world for [b]: shocks, the fundamental, the world's flows, the mid moving against the stock, the purse refilling. */
    fun hour(b: Book, rng: java.util.Random) {
        b.hour++
        if (b.rate <= 0) return
        if (b.hour >= b.shockUntil) { b.supply = 1.0; b.demand = 1.0 }
        if (rng.nextDouble() < SHOCK_CHANCE) {
            val m = SHOCK_MIN + (SHOCK_MAX - SHOCK_MIN) * rng.nextDouble()
            if (rng.nextBoolean()) b.supply = m else b.demand = m
            b.shockUntil = b.hour + SHOCK_HOURS_MIN + rng.nextInt(SHOCK_HOURS_MAX - SHOCK_HOURS_MIN + 1)
        }
        b.fundamental = exp(ln(b.fundamental) + REVERT * (ln(b.value) - ln(b.fundamental)) + DRIFT * rng.nextGaussian())
        // the world trades at their quotes: the mid leant against their stock, which damps the hunt for the price
        val ratio = b.mid * (1 - SKEW * b.lean) / b.fundamental
        val tilt = sqrt(b.balance)
        val sold = units(b.rate / tilt * ratio.pow(ELASTICITY) * b.supply * max(0.0, 1 + NOISE * rng.nextGaussian()), rng)
        val wanted = units(b.rate * tilt * (1 / ratio).pow(ELASTICITY) * b.demand * max(0.0, 1 + NOISE * rng.nextGaussian()), rng)
        b.stock = min(b.capacity, b.stock + sold)
        b.stock = max(0, b.stock - wanted)
        b.mid *= exp(-ADAPT * b.lean)
        if (b.cash < b.endowment) b.cash = min(b.endowment, b.cash + (REFILL * b.endowment).toLong())
        b.cash = min(b.cash, (CASH_CAP * b.endowment).toLong())
    }

    /** [x] units, the fraction rounded up with its chance. */
    private fun units(x: Double, rng: java.util.Random): Int = floor(x).toInt() + if (rng.nextDouble() < x - floor(x)) 1 else 0

    /** [b] stepped to [hour], at most [MAX_CATCHUP] hours (a world down for days doesn't replay them all). */
    fun advance(b: Book, hour: Long) {
        if (hour - b.hour > MAX_CATCHUP) b.hour = hour - MAX_CATCHUP
        while (b.hour < hour) hour(b, java.util.Random(seed(b.item, b.hour + 1)))
    }
    const val MAX_CATCHUP = 24L
}
