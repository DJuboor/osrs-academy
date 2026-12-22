package platform.bots.minigames.duel

import content.minigame.duel.DuelArea
import content.minigame.duel.DuelRule
import content.minigame.duel.DuelRule.*
import content.minigame.duel.DuelSession
import content.minigame.duel.StakeContainer
import core.game.container.Container
import core.game.container.impl.EquipmentContainer
import core.game.ge.GrandExchange
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.GameWorld
import platform.bots.minigames.Arms
import platform.bots.minigames.Competence
import platform.bots.minigames.Footwork
import platform.bots.minigames.Gear
import platform.bots.minigames.MinigameBot
import platform.bots.minigames.Pvp
import kotlin.random.Random

/** The rule sets duellers asked for by name, and the words their ads used for them. */
enum class Preset(val words: List<String>, val rules: List<DuelRule>) {
    NORMAL(listOf("normal", "all on", "any rules"), emptyList()),
    MELEE(listOf("whip dds", "melee", "whip/dds", "melee only"), listOf(NO_RANGE, NO_MAGIC)),
    NO_FORFEIT(listOf("no forf", "nf melee"), listOf(NO_RANGE, NO_MAGIC, DuelRule.NO_FORFEIT)),
    NFNP(listOf("nf np", "no food no pray"), listOf(NO_RANGE, NO_MAGIC, NO_FOOD, NO_PRAYER)),
    BOXING(listOf("boxing", "box"), listOf(NO_WEAPON, NO_RANGE, NO_MAGIC)),
    NO_ARM(listOf("no arm", "no armour"), listOf(NO_HATS, NO_BODY, NO_LEGS, NO_RANGE, NO_MAGIC)),
    RANGE(listOf("range only", "ranged", "range"), listOf(NO_MELEE, NO_MAGIC)),
}

/** A challenge a bot means to make: to whom, staked or friendly, under which rules, for how many coins. */
class Plan(val partner: Player, val staked: Boolean, val preset: Preset, val coins: Int) {
    val made = GameWorld.ticks
    var sent = -1
}

/**
 * A bot inside a duel session: it sets its rules (when the challenge was its own), puts up and matches stakes with the
 * stake screen's own container, accepts both screens, and fights under the rules: specs, prayers and food only where
 * the rules allow them, a forfeit when it is beaten and may. A session that stalls before the fight is declined.
 */
object DuelFight {
    const val RULES = 637
    const val STAKE_RULES = 631
    const val CONFIRM = 639
    const val STAKE_CONFIRM = 626
    const val WON = 633
    const val STAKE_WON = 634
    private const val RULES_ACCEPT = 83
    private const val STAKE_ACCEPT = 102
    private const val CONFIRM_ACCEPT = 35
    private const val STAKE_CONFIRM_ACCEPT = 53
    const val COINS = 995
    /** ticks a session may sit on the rule screens before the bot gives up on it */
    private const val SETUP_TIMEOUT = 250

    private val FRIENDLY_EQUIP = mapOf(NO_HATS to 46, NO_CAPES to 47, NO_AMULET to 48, NO_ARROWS to 49, NO_WEAPON to 50, NO_BODY to 51,
        NO_SHIELD to 52, NO_LEGS to 53, NO_RINGS to 54, NO_BOOTS to 55, NO_GLOVES to 56)
    private val STAKED_EQUIP = mapOf(NO_HATS to 57, NO_CAPES to 58, NO_AMULET to 59, NO_ARROWS to 60, NO_WEAPON to 61, NO_BODY to 62,
        NO_SHIELD to 63, NO_LEGS to 64, NO_RINGS to 65, NO_BOOTS to 66, NO_GLOVES to 67)

    private val now get() = GameWorld.ticks

    /** The button that toggles [r] on the friendly (637) or staked (631) rules screen, as DuelSession reads them. */
    fun ruleButton(staked: Boolean, r: DuelRule): Int {
        val i = r.ordinal
        if (i >= 12) return (if (staked) STAKED_EQUIP else FRIENDLY_EQUIP).getValue(r)
        if (!staked) return 19 + 2 * i
        val b = 29 + 2 * when (i) { 10 -> 11; 11 -> 10; else -> i }
        return if (b > 49) b + 1 else b
    }

    /** True when a bot dressed for [ranger] can still hit anything under [rules]. */
    fun canFight(p: Player, ranger: Boolean, rules: Collection<DuelRule>): Boolean {
        if (FUN_WEAPONS in rules) return false
        val main = p.getAttribute(Gear.MAIN, 0)
        val unarmed = NO_WEAPON in rules || (NO_SHIELD in rules && Gear.twoHanded(main))
        return if (ranger && !unarmed) NO_RANGE !in rules && NO_ARROWS !in rules else NO_MELEE !in rules
    }

    /** the armour slots a bot will not give up unless the rule is one of its own */
    private val ARMOUR = listOf(NO_HATS to "helm", NO_BODY to "body", NO_LEGS to "legs")

    /**
     * Why the bot will not fight under [rules], as it would say it, or null when it will: a bot fights with its own
     * weapon, armour, food and feet, and turns down terms that take away one it needs (rule E9). A rule of its
     * [favourite] set is its own choice (a boxer boxes, a no-armour dueller strips) and never a reason.
     */
    fun objection(bot: MinigameBot, ranger: Boolean, rules: Collection<DuelRule>, favourite: Preset?): String? {
        val p = bot.player
        val own = favourite?.rules ?: emptyList()
        fun imposed(r: DuelRule) = r in rules && r !in own
        val main = p.getAttribute(Gear.MAIN, 0)
        return when {
            FUN_WEAPONS in rules -> "fun weapons? lol no"
            imposed(NO_WEAPON) -> "no weapon? lol no"
            imposed(NO_SHIELD) && Gear.twoHanded(main) -> if (ranger) "no shield = no bow, no" else "no shield? i use a 2h, no"
            imposed(NO_SHIELD) && p.equipment.get(EquipmentContainer.SLOT_SHIELD) != null -> "no shield? lol no"
            ranger && (imposed(NO_RANGE) || imposed(NO_ARROWS)) -> "im a ranger, range on or no fight"
            ranger && imposed(NO_MOVEMENT) -> "no movement vs melee? no ty"
            !ranger && NO_MELEE in rules -> "no melee? i only melee"
            imposed(NO_FOOD) && DuelArenaBots.role(bot) == DuelRole.TANK -> "no food? nah i need my food"
            else -> ARMOUR.firstOrNull { (r, _) -> imposed(r) && p.equipment.get(r.equipmentSlot) != null }?.let { "no ${it.second}? keep armour on or no" }
                ?: if (!canFight(p, ranger, rules)) DuelTalk.DECLINE_RULES.random() else null
        }
    }

    fun rules(s: DuelSession) = s.rules.filterNotNull()

    /**
     * A stake's worth to a bot: coins at face value, anything else at the lower of the Grand Exchange's guide and its
     * high alchemy value (rule E9), so an item whose guide runs ahead of what it can be turned into is not matched in
     * coins at the guide.
     */
    fun value(c: Container?): Long = c?.toArray()?.filterNotNull()?.sumOf { value(it) } ?: 0L

    fun value(item: Item): Long =
        if (item.id == COINS) item.amount.toLong()
        else minOf(GrandExchange.getRecommendedPrice(item.id), item.definition.getAlchemyValue(true)).coerceAtLeast(0).toLong() * item.amount

    /** combat levels a person may be above a bot before it will not stake against them (the elite back themselves) */
    const val LEVEL_GAP = 15

    /** One decision inside a session. */
    fun think(bot: MinigameBot, s: DuelSession, ranger: Boolean) {
        val p = bot.player
        val m = bot.memory
        if (m["since"] == null) { m["since"] = now; snapshot(bot) }
        when (val opened = p.interfaceManager.opened?.id) {
            RULES, STAKE_RULES -> return setup(bot, s, opened, ranger)
            CONFIRM, STAKE_CONFIRM -> {
                if (stalled(bot)) return
                if (!p.getAttribute("duel:accepted", false) && bot.ready()) {
                    bot.clickButton(opened, if (opened == CONFIRM) CONFIRM_ACCEPT else STAKE_CONFIRM_ACCEPT)
                    bot.acted()
                }
                return
            }
            STAKE_WON -> { m["won"] = true; if (bot.ready()) { bot.closeInterfaces(); bot.acted() }; return }
            null -> {}
            else -> { if (bot.ready()) { bot.closeInterfaces(); bot.acted() }; return }
        }
        if (s.fightState == 2) return
        fight(bot, s, ranger)
    }

    private fun stalled(bot: MinigameBot): Boolean {
        val since = bot.memory["since"] as? Int ?: return false
        if (now - since < SETUP_TIMEOUT) return false
        if (Random.nextBoolean()) DuelArenaBots.talk(bot, DuelTalk.GIVE_UP.random())
        bot.closeInterfaces() // the screen's close declines the session
        bot.acted()
        return true
    }

    private fun setup(bot: MinigameBot, s: DuelSession, opened: Int, ranger: Boolean) {
        if (!bot.ready() || stalled(bot)) return
        val p = bot.player
        val m = bot.memory
        val staked = opened == STAKE_RULES
        val foe = s.getOpposite(p)
        val plan = (m["plan"] as? Plan)?.takeIf { it.partner === foe }
        bot.task = "setting up a duel with ${foe.username}"
        // our own challenge: our rules, one click a decision, as a player ticks the boxes
        if (plan != null) {
            @Suppress("UNCHECKED_CAST")
            val pending = m.getOrPut("pending") { plan.preset.rules.toMutableList() } as MutableList<DuelRule>
            while (pending.isNotEmpty() && s.hasRule(pending[0])) pending.removeAt(0)
            if (pending.isNotEmpty()) { bot.clickButton(opened, ruleButton(staked, pending.removeAt(0))); bot.acted(); return }
        }
        // the terms the bot is asked to fight under: it says what is wrong with them, once per change, and waits
        // for better ones (the session times out if none come)
        val terms = rules(s)
        val objection = objection(bot, ranger, terms, plan?.preset ?: m["favourite"] as? Preset)
        if (objection != null) {
            if (m["objected"] != terms) { m["objected"] = terms; DuelArenaBots.talk(bot, objection) }
            bot.acted(); return
        }
        m["foe"] = foe
        if (staked && !foe.isArtificial) {
            // a stake it would not take: said once, and the session declined (the screen's close does that)
            val gap = foe.properties.currentCombatLevel - p.properties.currentCombatLevel
            val no = when {
                DuelArenaBots.sulking(bot, foe) -> DuelTalk.SULK.random()
                gap > LEVEL_GAP && bot.profile.competence != Competence.ELITE -> "${DuelTalk.TOO_HIGH.random()} ${foe.properties.currentCombatLevel}"
                else -> null
            }
            if (no != null) { DuelArenaBots.talk(bot, no); bot.closeInterfaces(); bot.acted(); return }
        }
        if (staked) {
            val mine = s.getContainer(p)
            val theirs = s.getOppositeContainer(p)
            val theirValue = value(theirs)
            val purse = p.inventory.getAmount(COINS).toLong() + mine.getAmount(COINS)
            if (purse <= 0 && theirValue > 0) { once(bot, "rich", DuelTalk.BROKE.random()); bot.acted(); return }
            // its own offer goes up first; once they have put something up it never has more in than they do
            val offer = plan?.coins?.toLong() ?: purse
            val target = (if (theirValue > 0) minOf(theirValue, offer) else if (plan != null) offer else 0L).coerceAtMost(purse).toInt()
            if (adjust(p, mine, target)) { bot.acted(); return }
            val staking = mine.getAmount(COINS)
            val ok = (theirValue > 0 || foe.getAttribute("duel:accepted", false)) && staking <= theirValue && (if (plan != null) theirValue >= plan.coins.toLong().coerceAtMost(purse) else staking >= theirValue * 8 / 10)
            if (!ok) {
                if (plan != null || theirValue == 0L) once(bot, "stake", DuelTalk.NO_STAKE.random())
                else once(bot, "rich", DuelTalk.TOO_RICH.random().let { if (it.endsWith("is")) "$it ${DuelTalk.gp(purse.toInt())}" else it })
                bot.acted(); return
            }
            m["staked"] = staking
        }
        if (!p.getAttribute("duel:accepted", false)) bot.clickButton(opened, if (staked) STAKE_ACCEPT else RULES_ACCEPT)
        bot.acted()
    }

    /** Moves coins in or out of the bot's stake until it is [target] (a twentieth short will do, never over); true if it changed anything. */
    private fun adjust(p: Player, mine: StakeContainer, target: Int): Boolean {
        val have = mine.getAmount(COINS)
        val slack = target / 20
        if (target > have + slack) {
            val slot = p.inventory.getSlot(Item(COINS))
            if (slot < 0) return false
            mine.offer(slot, minOf(target - have, p.inventory.getAmount(COINS)))
            return true
        }
        if (have > target) {
            mine.withdraw(mine.getSlot(Item(COINS)), have - target)
            return true
        }
        return false
    }

    private fun once(bot: MinigameBot, key: String, line: String) {
        if (bot.memory["said:$key"] == true) return
        bot.memory["said:$key"] = true
        DuelArenaBots.talk(bot, line)
    }

    /** The bot's worn items as the duel found them, so whatever the rules took off goes back on after. */
    private fun snapshot(bot: MinigameBot) {
        bot.memory["worn"] = (0 until 14).mapNotNull { bot.player.equipment.get(it)?.id }
    }

    private fun fight(bot: MinigameBot, s: DuelSession, ranger: Boolean) {
        val p = bot.player
        val m = bot.memory
        val rules = rules(s)
        if (m["fightFrom"] == null) {
            m["fightFrom"] = now
            // specs the rules forbid are never tried: the bot forgets its spec weapon for this duel
            val spec = p.getAttribute(Gear.SPEC, 0)
            if (spec != 0 && (NO_SPECIAL_ATTACKS in rules || NO_WEAPON in rules || (NO_SHIELD in rules && Gear.twoHanded(spec)))) {
                m["spec"] = spec; p.removeAttribute(Gear.SPEC)
            }
            // nor a style or a piece they close; held still it doesn't step, and with no food and no prayer the first special counts most
            Arms.close(bot, setOfNotNull(Pvp.Style.MELEE.takeIf { NO_MELEE in rules }, Pvp.Style.RANGED.takeIf { NO_RANGE in rules || NO_ARROWS in rules },
                Pvp.Style.MAGIC.takeIf { NO_MAGIC in rules }), rules.map { it.equipmentSlot }.filter { it >= 0 }.toSet())
            if (NO_MOVEMENT in rules) Footwork.root(bot)
            if (NO_FOOD in rules && NO_PRAYER in rules) Pvp.openWithSpecial(bot)
        }
        val foe = s.getOpposite(p) ?: return
        if (s.fightState != 1) return
        // with the Duel Arena's dial on (rl_bots_duel) the seat server's policy fights for it, stepped at the tick's
        // end (platform.rl.Seats), and this tick's scripted turn below is its fallback; the forfeit stays the bot's
        val turn = {
            if (NO_PRAYER !in rules) Pvp.pray(bot, foe)
            if (NO_FOOD !in rules && Pvp.sustain(bot, *Gear.FOOD)) bot.acted()
            else if (bot.ready()) { if (bot.canAttack(foe)) Pvp.engage(bot, foe); bot.acted() }
        }
        if (platform.rl.Seats.seat(bot, foe, "duel", rules, turn)) {
            bot.task = "duelling ${foe.username}"
            if (bot.ready() && NO_FORFEIT !in rules && beaten(bot, foe, rules)) forfeit(bot)
            return
        }
        // the shared fighter, as far as the rules let it: prayers that follow the foe's style at the bot's own
        // quickness, food at its own threshold, a step back to eat, and its kit's attack
        if (NO_PRAYER !in rules) Pvp.pray(bot, foe)
        if (Footwork.isAway(bot)) return
        if (NO_FOOD !in rules && Pvp.sustain(bot, *Gear.FOOD)) { bot.acted(); return }
        if (!bot.ready()) return
        if (NO_FORFEIT !in rules && beaten(bot, foe, rules)) { forfeit(bot); return }
        bot.task = "duelling ${foe.username}"
        if (bot.canAttack(foe)) {
            Pvp.engage(bot, foe)
            if (NO_FOOD !in rules) Footwork.breakOff(bot, foe, *Gear.FOOD)
        }
        bot.acted()
    }

    /** Out of food and nearly dead against a healthy foe, or a duel that has dragged on and is being lost. */
    private fun beaten(bot: MinigameBot, foe: Player, rules: List<DuelRule>): Boolean {
        val mine = bot.hp.toDouble() / bot.maxHp
        val theirs = foe.skills.lifepoints.toDouble() / foe.skills.maximumLifepoints
        val noFood = NO_FOOD in rules || Gear.FOOD.none { bot.player.inventory.containsItem(Item(it)) }
        if (noFood && mine < 0.2 && theirs > 0.5 && Random.nextInt(4) == 0) return true
        val from = bot.memory["fightFrom"] as? Int ?: return false
        return now - from > 600 && mine < theirs
    }

    /** As the trapdoor's "Yes" does: marked as forfeiting, then out to the arena's respawn spots. */
    private fun forfeit(bot: MinigameBot) {
        bot.task = "forfeiting"
        if (Random.nextBoolean()) DuelArenaBots.talk(bot, listOf("forfeit", "gf im out", "nope", "ff").random())
        bot.player.setAttribute("duel:forfeit", true)
        bot.player.teleport(DuelArea.RESPAWN_LOCATIONS.random())
        bot.acted()
    }

    /** After the duel: worn items back on, the spec weapon remembered, prayers off. */
    fun afterwards(bot: MinigameBot) {
        val p = bot.player
        val m = bot.memory
        Pvp.forget(bot)
        @Suppress("UNCHECKED_CAST")
        val worn = m.remove("worn") as? List<Int> ?: emptyList()
        for (id in worn) if (!p.equipment.containsItem(Item(id)) && p.inventory.containsItem(Item(id))) bot.wield(id)
        (m.remove("spec") as? Int)?.let { p.setAttribute(Gear.SPEC, it) }
        if (p.equipment.get(EquipmentContainer.SLOT_WEAPON)?.id == p.getAttribute(Gear.SPEC, -1)) p.settings.isSpecialToggled = false
        p.prayer.reset()
        for (k in listOf("since", "fightFrom", "pending", "plan", "objected", "foe", "staked", "said:stake", "said:rich")) m.remove(k)
    }
}
