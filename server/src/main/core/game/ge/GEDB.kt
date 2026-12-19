package core.game.ge

import core.ServerConstants
import core.cache.def.impl.ItemDefinition
import platform.integrations.sqlite.SQLiteProvider
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import java.sql.Connection

/**
 * Collection of methods for interacting with the grand exchange databases
 * @author Ceikry
 */
object GEDB {
    lateinit var db: SQLiteProvider

    /** academy: whether [init] has opened the database (a startup thread waits on it before reading prices). */
    fun ready(): Boolean = ::db.isInitialized

    fun init() {
        init (ServerConstants.GRAND_EXCHANGE_DATA_PATH + "grandexchange.db")
    }

    fun init (path: String) {
        db = SQLiteProvider(path, expectedTables)
        db.initTables { createdTable: String ->
            if (createdTable == "price_index")
                populateInitialPriceIndex()
        }
    }

    @JvmStatic fun run(closure: (conn: Connection) -> Unit) {
        db.run(closure)
    }

    var expectedTables = hashMapOf(
        "player_offers" to "CREATE TABLE player_offers(" +
                "uid INTEGER PRIMARY KEY ASC," +
                "player_uid      INTEGER," +
                "item_id         INTEGER," +
                "amount_total    INTEGER," +
                "amount_complete INTEGER," +
                "offered_value   INTEGER," +
                "time_stamp      INTEGER," +
                "offer_state     INTEGER," +
                "is_sale         INTEGER," +
                "withdraw_items  STRING ," +
                "slot_index      INTEGER," +
                "total_coin_xc   INTEGER)",
        "bot_offers" to "CREATE TABLE bot_offers(" +
                "item_id         INTEGER," +
                "amount          INTEGER)",
        "price_index" to "CREATE TABLE price_index(" +
                "item_id         INTEGER," +
                "value           INTEGER," +
                "total_value     INTEGER," +
                "unique_trades   INTEGER," +
                "last_update     INTEGER)",
        // academy: the bots' hourly buying counts, and what keeps a guide from being steered (platform.market.BotMarket, GuideGuard)
        "bot_caps" to "CREATE TABLE bot_caps(who TEXT, item_id INTEGER, since INTEGER, amount INTEGER, PRIMARY KEY (who, item_id))",
        "guide_day" to "CREATE TABLE guide_day(item_id INTEGER PRIMARY KEY, day INTEGER, anchor INTEGER)",
        "guide_pairs" to "CREATE TABLE guide_pairs(item_id INTEGER, a INTEGER, b INTEGER, time INTEGER, PRIMARY KEY (item_id, a, b))",
        "guide_seasoned" to "CREATE TABLE guide_seasoned(uid INTEGER PRIMARY KEY)",
        "buy_limits" to platform.market.BuyLimit.TABLE, // academy: each account's buy limit window per item
        "limit_holders" to platform.market.LimitHolder.TABLE, // academy: the login whose limits each character's trades count against
        "bot_books" to platform.market.BotMarket.BOOKS // academy: the GE bots' market makers, a book per item
    ).apply { putAll(platform.market.History.TABLES) } // academy: the market's history, trades and days

    private fun populateInitialPriceIndex()
    {
        //price index isn't worth transferring, so we're just going to make a new one.
        run {
            it.autoCommit = false // academy: one transaction; a commit per row took 80-125 s for a new database
            with (it.prepareStatement(PriceIndex.INSERT_QUERY)) {
                ItemDefinition.getDefinitions().values.forEach { def ->
                    if (platform.market.Values.onExchange(def)) { // academy: what the exchange takes (a buy limit), not every tradeable
                        setInt(1, def.id)
                        setInt(2, def.getAlchemyValue(true))
                        setInt(3, def.getAlchemyValue(true))
                        setInt(4, 0)
                        setInt(5, 0)
                        execute()
                    }
                }
            }
            it.commit()
            it.autoCommit = true
        }

    }
}