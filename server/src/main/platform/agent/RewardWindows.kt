package platform.agent

import content.minigame.barbassault.BAInterfaces
import content.minigame.barbassault.BARewards
import content.minigame.barbassault.BarbAssault
import content.minigame.dungeoneering.Dungeoneering
import content.minigame.dungeoneering.Rewards
import content.minigame.fistofguthix.FistOfGuthix
import content.minigame.fistofguthix.FogShop
import content.minigame.mta.MTAShop
import content.minigame.pestcontrol.KorasiReward
import content.minigame.pestcontrol.PCRewardInterface
import content.minigame.questing.QuestingWindow
import content.minigame.soulwars.SoulWars
import content.minigame.soulwars.SoulWarsGame
import content.minigame.soulwars.SoulWarsRewards
import content.minigame.stealingcreation.StealingCreation
import content.minigame.stealingcreation.StealingCreationShop
import content.minigame.vinesweeper.Vinesweeper
import content.skill.SkillingExtend
import content.skill.SkillingUnlock
import content.skill.slayer.Capability
import content.skill.slayer.Gear
import content.skill.slayer.GearTiers
import content.skill.slayer.OneOff
import content.skill.slayer.Points
import content.skill.slayer.RewardHomes
import content.skill.slayer.SlayerRewardsInterface
import core.api.amountInInventory
import core.api.getItemName
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import org.rs09.consts.Items

/**
 * The windows that sell for points, tokens or tickets, by their interface: the client's scripts or pictures draw most of
 * what they sell, so observe, interface and rewards name each row here from the table its own buttons sell from.
 */
object RewardWindows {
    /** A row: what it sells, its price, and the button that picks it (null: an item of the window's grid). */
    class Row(val name: String, val price: String, val button: Int?, val owned: Boolean = false, val what: String? = null) {
        val label get() = "$name: ${if (owned) "owned" else price}"
    }

    /** A window: its name, what the player has to spend, its rows, and the button that buys the picked row, where picking does not. */
    private class Window(val name: String, val have: (Player) -> String, val confirm: Int? = null, val rows: (Player) -> List<Row>)

    private fun tokens(name: String, id: Int): (Player) -> String = { "${amountInInventory(it, id)} $name" }

    private const val PEST_CONTROL = 267
    private const val MAGE_ARENA = 197
    private const val RUNECRAFTING_GUILD = 779
    private const val AGILITY_ARENA = 6
    private val PIZAZZ = listOf("Telekinetic", "Alchemist", "Enchantment", "Graveyard")
    private val WINDOWS = mapOf(
        PEST_CONTROL to Window("Void Knights' rewards", { "${it.savedData.activityData.pestPoints} Pest Control points" }, 96) { p ->
            PCRewardInterface.Reward.values().filter { it != PCRewardInterface.Reward.KORASIS_SWORD || KorasiReward.sold() }.map { r ->
                if (r == PCRewardInterface.Reward.KORASIS_SWORD) return@map Row(r.getName(), if (KorasiReward.bought(p)) KorasiReward.price(p) else "${r.points} points", r.childs[1], owned = KorasiReward.has(p))
                // experience and charms sell in three sizes, a button each after the header
                val b = r.childs
                val price = if (b.size < 4) "${r.points} points" else r.getPoints(1).let { "$it point${if (it == 1) "" else "s"}" } + "; ${r.getPoints(2)} at button ${b[2]}, ${r.getPoints(3)} at ${b[3]}"
                Row(r.getName(), price, b[1])
            }
        },
        BAInterfaces.SHOP to Window("Commander Connad's rewards", { p -> BarbAssault.Role.values().joinToString { "${BarbAssault.points(p, it)} ${it.title}" } + " Honour Points" }, BAInterfaces.CONFIRM) { p ->
            BARewards.NAMES.mapIndexed { i, name ->
                val button = BAInterfaces.ROWS[i]
                if (i < 4) {
                    val role = BarbAssault.Role.values().first { name.startsWith(it.title) }
                    val next = BarbAssault.level(p, role) + 1
                    if (next > 5) Row("$name 5", "", button, owned = true) else Row("$name $next", "${BarbAssault.LEVEL_COST[next]} ${role.title} points", button)
                } else if (i < 13) {
                    val kit = BARewards.KIT[i - 4]
                    Row(name, (if (kit.points > 0) "${kit.points} points in every role" else "%,d coins".format(kit.coins)) + (if (kit.queen) " and a Penance Queen kill" else ""), button)
                } else Row(name, "${BARewards.GAMBLE_COST[i - 13]} points of one role", button)
            }
        },
        MAGE_ARENA to Window("Mage Training Arena rewards", { p -> PIZAZZ.withIndex().joinToString { (i, n) -> "${p.savedData.activityData.getPizazzPoints(i)} $n" } + " Pizazz Points" }) { _ ->
            MTAShop.ITEMS.mapIndexed { i, it -> Row(it.name, PIZAZZ.withIndex().joinToString { (k, n) -> "${MTAShop.PRICES[i][k]} $n" }, null) }
        },
        SoulWars.REWARDS to Window("Nomad's rewards", { "${SoulWarsGame.zeal(it)} zeal" }) { p ->
            SoulWarsRewards.SKILLS.mapIndexed { i, s -> Row("${Skills.SKILL_NAME[s]} experience, ${SoulWarsRewards.xpPerZeal(s, p.skills.getStaticLevel(s))}", "1 zeal (option 1 buys 10, 2 buys 100)", SoulWarsRewards.SKILL + i) } +
                SoulWarsRewards.Charm.values().map { Row("${it.count(p.properties.currentCombatLevel)} ${it.name.lowercase()} charms", "${it.price} zeal", SoulWarsRewards.CHARM + it.ordinal) } +
                SoulWarsRewards.Pet.values().map { Row(it.title, "${it.price} zeal and its trophy", SoulWarsRewards.PET + it.ordinal) } +
                Row("Gamble", "${SoulWarsRewards.GAMBLE_PRICE} zeal", SoulWarsRewards.GAMBLE)
        },
        FistOfGuthix.SHOP to Window("Fist of Guthix rewards", tokens("tokens", FistOfGuthix.TOKEN)) { _ ->
            FogShop.REWARDS.map { (button, r) -> Row(getItemName(r.id), "${r.cost} tokens (option 1 buys)", button) }
        },
        StealingCreationShop.IFACE to Window("Stealing Creation rewards", { "${it.getAttribute(StealingCreation.REWARD_POINTS, 0)} points" }, StealingCreationShop.PURCHASE) { _ ->
            StealingCreationShop.COLUMNS.map { (button, id) -> Row(getItemName(id), "${StealingCreation.SHOP[id]} points", button) }
        },
        Rewards.IFACE to Window("Dungeoneering rewards", { "${Dungeoneering.tokens(it)} tokens" }) { _ ->
            Rewards.STOCK.mapIndexed { i, r -> Row(getItemName(r.id), "%,d tokens, %d Dungeoneering".format(r.cost, r.level), Rewards.item(i)) }
        },
        RUNECRAFTING_GUILD to Window("Runecrafting Guild rewards", tokens("tokens", Items.RUNECRAFTING_GUILD_TOKEN_13650), 163) { _ ->
            val shop = content.area.wiztower.TokenExchangeInterface()
            (0..115).map { it to shop.getItem(it) }.filter { it.second.id > 0 }.map { (button, i) -> Row(i.name, "${i.price} tokens", button) }
        },
        Vinesweeper.IFACE to Window("Vinesweeper rewards", { "${it.getAttribute("vinesweeper:points", 0)} points" }) { _ ->
            Vinesweeper.REWARDS.toSortedMap().map { (button, r) -> Row(getItemName(r.itemID), "${r.points} points (option 1 buys)", button) } + Row("Farming experience", "every point you have", Vinesweeper.TRADE_FOR_XP_BUTTON)
        },
        QuestingWindow.IFACE to Window("Questing Reward Shop (tabs: Speedrun at button ${QuestingWindow.TAB}, Holiday at ${QuestingWindow.TAB + 1})", { "%,d Questing Points".format(QuestingWindow.state(it).shopBalance) }) { p ->
            // a set has a cell for each of its items, any of which buys it
            QuestingWindow.state(p).let { s -> s.shopCells.zip(s.shopStatus) }.withIndex().distinctBy { it.value.first.id }.map { (i, cell) ->
                val (e, status) = cell
                val price = if (e.tier < 0) "$status Questing Points" else if (status == "Claim") "free" else "free once every quest meets its time, $status"
                if (status == "Owned") Row(e.name, "", QuestingWindow.ROW + i, owned = true) else Row(e.name, "$price (option 1 buys)", QuestingWindow.ROW + i)
            }
        },
        // its own text prints the prices
        AGILITY_ARENA to Window("Agility Arena ticket exchange", tokens("tickets", 2996)) { _ -> emptyList() },
    )
    private val SI = SlayerRewardsInterface

    /** Interface [id]'s window; the Questing window's only on its shop's page. */
    private fun window(p: Player, id: Int) = WINDOWS[id]?.takeIf { id != QuestingWindow.IFACE || QuestingWindow.state(p).page == QuestingWindow.SHOP_PAGE }

    /** Interface [id]'s rows when it is a window of rewards, else none. */
    fun rows(p: Player, id: Int): List<Row> = if (id == SI.IFACE) master(p, SI.skilling(p), SI.tab(p)) else window(p, id)?.rows?.invoke(p).orEmpty()

    /** Interface [id] as observe and interface name it, or null when it sells no rewards. */
    fun view(p: Player, id: Int): Map<String, Any?>? {
        val w = window(p, id)
        if (w == null && id != SI.IFACE) return null
        return linkedMapOf<String, Any?>("name" to (w?.name ?: "${master(SI.skilling(p))} rewards"), "have" to (w?.have?.invoke(p) ?: have(p, SI.skilling(p))),
            "rewards" to rows(p, id).map { r -> linkedMapOf<String, Any?>("name" to r.name, "price" to r.price).also { if (r.owned) it["owned"] = true; if (r.button != null) it["button"] = r.button } }).also {
            (w?.confirm ?: SI.CONFIRM.takeIf { id == SI.IFACE })?.let { c -> it["confirm"] = c }
        }
    }

    // ---- the Slayer masters' and the Skilling master's ----

    private fun master(skilling: Boolean) = if (skilling) "Skilling master's" else "Slayer master's"
    private fun points(skilling: Boolean) = if (skilling) Points.SKILLING else Points.SLAYER
    fun have(p: Player, skilling: Boolean) = points(skilling).let { "${it.balance(p)} ${it.label} points" }

    private fun row(p: Player, e: SlayerRewardsInterface.Entry, button: Int): Row {
        e.capability?.let { return Row(it.label, "${it.cost} points", button, it.has(p), it.text) }
        val g = e.gear!!
        val t = GearTiers.tier(p, g)
        if (GearTiers.lost(p, g)) return Row(g.tiers[t - 1].name, "free: reclaim the one you lost", button - SI.ENTRY + SI.RECLAIM)
        val next = g.tiers.getOrNull(t) ?: return Row(g.tiers.last().name, "", button, true, g.tiers.last().text)
        return Row(next.name, "${next.cost} points", button, false, next.text)
    }

    /** What the masters' window sells on [tab]: its unlocks (the Extend tab's own there), the Buy tab's goods and what a task's end costs. */
    private fun master(p: Player, skilling: Boolean, tab: Int): List<Row> {
        val entries = if (tab == SI.EXTEND_TAB) (if (skilling) SkillingExtend.shown().map { SlayerRewardsInterface.Entry(capability = it, extend = true) } else emptyList()) else SI.entries(skilling)
        val buys = if (skilling) content.skill.SkillingRewards.BUY_LIST else SI.BUY_LIST
        return entries.mapIndexed { i, e -> row(p, e, SI.ENTRY + i) } +
            buys.mapIndexed { i, b -> Row(b.name, "${b.cost} points (option 1 buys)", SI.BUY + i, what = b.description) } +
            Row("Cancel your task", "${SI.CANCEL_PRICE} points", SI.CANCEL) + Row("Block your task", "${SI.BLOCK_PRICE} points", SI.BLOCK)
    }

    /** The masters' whole list, as `rewards` gives it. */
    fun list(p: Player, skilling: Boolean): List<Map<String, Any?>> = (master(p, skilling, SI.UNLOCK_TAB) + if (skilling) master(p, true, SI.EXTEND_TAB).takeWhile { it.button!! < SI.RECLAIM } else emptyList()).map { r ->
        linkedMapOf<String, Any?>("name" to r.name, "price" to r.price.removeSuffix(" (option 1 buys)")).also { if (r.owned) it["owned"] = true else if (r.what != null) it["what"] = r.what }
    }

    /** What [p] owns of the masters' unlocks: the one-offs, and each tiered gear at its tier. */
    fun unlocked(p: Player): List<String> = (oneOffs().filter { it.has(p) }.map { it.label } +
        Gear.values().filter { GearTiers.tier(p, it) > 0 }.map { it.tiers[GearTiers.tier(p, it) - 1].name }).distinct()

    private fun oneOffs(): List<OneOff> = Capability.values().toList<OneOff>() + SkillingUnlock.values() + SkillingExtend.shown()

    /** A fixture: [name] unlocked as its master sells it, the points for it given first. */
    fun give(p: Player, name: String): String {
        val key = Tools.nameKey(name)
        oneOffs().firstOrNull { Tools.nameKey(it.label) == key }?.let { o ->
            if (o.has(p)) return o.label
            o.points.spend(p, -o.cost)
            val said = o.buy(p)
            if (!o.has(p)) throw ToolError(said)
            return o.label
        }
        val g = Gear.values().firstOrNull { g -> g.tiers.any { Tools.nameKey(it.name) == key } }
            ?: throw ToolError("no unlock \"$name\"${Names.near(name, oneOffs().map { it.label } + Gear.values().flatMap { g -> g.tiers.map { it.name } })}")
        val want = g.tiers.indexOfFirst { Tools.nameKey(it.name) == key } + 1
        val points = RewardHomes.home(g) ?: Points.SKILLING
        while (GearTiers.tier(p, g) < want) {
            val t = GearTiers.tier(p, g)
            points.spend(p, -g.tiers[t].cost)
            val said = GearTiers.unlock(p, g, points)
            if (GearTiers.tier(p, g) == t) throw ToolError(said)
        }
        return g.tiers[want - 1].name
    }

    /** Whether the masters' window is open for [p] in [skilling]'s mode. */
    fun open(p: Player, skilling: Boolean) = p.interfaceManager.opened?.id == SI.IFACE && SI.skilling(p) == skilling

    /** Buys [name] in the open window, or cancels the task ([name] null), through the window's own buttons, and closes it. Whether what it pressed costs nothing. */
    fun press(p: Player, skilling: Boolean, name: String?): Boolean {
        try {
            if (name == null) { SI.click(p, SI.OP1, SI.CANCEL); SI.click(p, SI.OP1, SI.CONFIRM); return false }
            val key = Tools.nameKey(name)
            for (tab in listOf(SI.UNLOCK_TAB, SI.EXTEND_TAB)) {
                val row = master(p, skilling, tab).filter { it.button!! < SI.CANCEL }.firstOrNull { Tools.nameKey(it.name) == key } ?: continue
                if (row.owned) throw ToolError("${row.name} is yours already")
                SI.click(p, SI.OP1, SI.TAB + tab)
                SI.click(p, if (row.button!! in SI.BUY until SI.BUY + SI.BUYS) SI.OP2 else SI.OP1, row.button)
                SI.click(p, SI.OP1, SI.CONFIRM)
                return row.button in SI.RECLAIM until SI.BUY
            }
            // a tier of a gear that is not the next one
            Gear.values().firstOrNull { g -> g.tiers.any { Tools.nameKey(it.name) == key } }?.let { g ->
                val t = GearTiers.tier(p, g)
                if (!RewardHomes.sells(points(skilling), g)) throw ToolError("$name is sold for ${RewardHomes.pointsLabel(g)} points, by the other master")
                throw ToolError(if (g.tiers.indexOfFirst { Tools.nameKey(it.name) == key } < t) "$name is yours already" else "$name comes after ${g.tiers[t].name}: buy that first")
            }
            throw ToolError("no reward \"$name\"${Names.near(name, list(p, skilling).map { it["name"].toString() })}")
        } finally { if (p.interfaceManager.opened?.id == SI.IFACE) SI.click(p, SI.OP1, SI.CLOSE) }
    }
}
