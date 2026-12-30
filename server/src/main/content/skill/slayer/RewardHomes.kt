package content.skill.slayer

import content.minigame.dungeoneering.RewardItems as DungeoneeringItems
import content.skill.SkillingTasks
import content.system.Collectors
import core.ServerConstants
import core.api.getStatLevel
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import org.rs09.consts.Items

/**
 * One home for every reward (world.one_home_rewards): the Slayer masters sell what helps you fight, the Skilling master
 * what helps you gather, and no reward is sold for both kinds of points. Prices and levels are OSRS's where it has the
 * reward. Tiers bought before keep their place: only who sells the next one, and for what, changes.
 *
 * And no looting without picking up (world.no_auto_loot): the containers' top tiers that took a kill's drops do something
 * else instead ([tiers], GearPickup), and those who bought them for that can hand them back ([HandBack]). The
 * bonecrusher and the charm collector still work by themselves, as the real game's do.
 */
object RewardHomes {
    val on: Boolean get() = ServerConstants.ONE_HOME_REWARDS
    val noAutoLoot: Boolean get() = ServerConstants.NO_AUTO_LOOT

    private val SKILLING = setOf(Gear.SEED_BOX, Gear.MINING_BAG, Gear.TOOLBELT)

    /** Who sells [gear], or null where either master does. */
    fun home(gear: Gear): Points? = if (!on) null else if (gear in SKILLING) Points.SKILLING else Points.SLAYER

    fun sells(points: Points, gear: Gear): Boolean = home(gear).let { it == null || it == points }

    /** "Slayer", "skilling" or, where either buys it, "Slayer or skilling". */
    fun pointsLabel(gear: Gear): String = home(gear)?.label ?: "Slayer or skilling"

    /** The levels a tier needs, by gear and the tier it unlocks: OSRS's divine rune pouch and herb sack, and the demon horn necklace's. */
    private val LEVELS = mapOf(
        (Gear.RUNE_POUCH to 2) to (Skills.CRAFTING to 75),
        (Gear.HERB_SACK to 1) to (Skills.HERBLORE to 58),
        (Gear.BONECRUSHER to 3) to (Skills.PRAYER to 90),
    )

    /** What goes into the bonecrusher to make its necklace, as OSRS makes one from the dragonbone necklace. */
    const val NECKLACE = DungeoneeringItems.DEMON_HORN_NECKLACE

    /** Why [player] can't have [gear]'s tier [tier] yet, besides its points; null when they can. */
    fun refusal(player: Player, gear: Gear, tier: Int): String? {
        if (!on) return null
        LEVELS[gear to tier]?.let { (skill, level) ->
            if (getStatLevel(player, skill) < level) return "You need a ${Skills.SKILL_NAME[skill]} level of $level for the ${gear.tiers[tier - 1].name.lowercase()}."
        }
        if (gear == Gear.BONECRUSHER && tier == 3 && player.inventory.getAmount(NECKLACE) < 1)
            return "You need a demon horn necklace in your inventory, from the rewards trader in Daemonheim."
        return null
    }

    /** What [gear]'s tier [tier] uses up besides points, just bought. */
    fun use(player: Player, gear: Gear, tier: Int) {
        if (on && gear == Gear.BONECRUSHER && tier == 3) player.inventory.remove(Item(NECKLACE))
    }

    /** [base], a gear's tiers, as this world sells them. */
    fun tiers(gear: Gear, base: List<Tier>): List<Tier> =
        if (!on && !noAutoLoot) base else base.mapIndexed { i, t -> loot(gear, i + 1, t).let { if (on) homed(gear, i + 1, it) else it } }

    private fun Tier.with(text: String, cell: String, cost: Int = this.cost) = Tier(name, text, cost, cell)
    private fun Tier.at(cost: Int, needs: String = "") = Tier(name, if (needs.isEmpty()) text else "$text $needs", cost, if (needs.isEmpty()) cell else "$cell $needs")

    private fun homed(gear: Gear, tier: Int, t: Tier): Tier = when (gear to tier) {
        Gear.RUNE_POUCH to 1 -> t.at(750)
        Gear.RUNE_POUCH to 2 -> t.at(500, "Needs 75 Crafting.")
        Gear.HERB_SACK to 1 -> t.with("${t.text} Needs 58 Herblore.", "Holds 30 of each grimy herb you pick up. Needs 58 Herblore.", 750)
        Gear.HERB_SACK to 2 -> t.at(500)
        Gear.LOOTING_BAG to 1 -> t.at(10)
        Gear.BONECRUSHER to 3 -> t.with("Each bone it crushes restores Prayer points as well, worn or carried. Takes a demon horn necklace from your inventory. Needs 90 Prayer.",
            "Also restores Prayer. Takes a demon horn necklace.")
        Gear.TOOLBELT to 3 -> t.with("Endless water, and room for 1,000 buckets of your own supercompost, each enough for two patches, with nothing carried.",
            "Endless water, and stores your own supercompost.")
        else -> t
    }

    private fun loot(gear: Gear, tier: Int, t: Tier): Tier = if (!noAutoLoot) t else when (gear to tier) {
        Gear.RUNE_POUCH to 3 -> t.with("Holds five types of rune, and runes of a type already in the pouch go into it when you pick them up.",
            "Holds five types; runes you pick up of a type in it go in.")
        Gear.HERB_SACK to 4 -> t.with("Grimy herbs you harvest from herb patches go straight into it.", "Herbs you harvest from herb patches go straight in.")
        Gear.SEED_BOX to 4 -> t.with("Seeds you pickpocket go straight into it, and tree and fruit tree seeds in it become saplings, with no plant pot or watering.",
            "Pickpocketed seeds go straight in; tree seeds grow.")
        Gear.MINING_BAG to 3 -> t.with("Coal and gems you pick up from the ground go into it.", "Coal and gems you pick up go in.")
        Gear.LOOTING_BAG to 3 -> t.with("Holds ${Collectors.LOOT_SLOTS * 3} items.", "Holds ${Collectors.LOOT_SLOTS * 3} items.")
        else -> t
    }

    // ---- Ring bling: one lesson for both rings, or with one home each, a lesson from each master ----

    /** In [SlayerRewards.unlocks]: Ring bling was bought from a Slayer master who teaches the ring of slaying alone. */
    const val SLAYING_ONLY = "RING_BLING_SLAYING_ONLY"
    /** In [SkillingTasks.unlocks]: the Skilling master's own lesson, the gatherer's rings alone. */
    const val GATHERERS = "RING_BLING"

    @JvmStatic fun knowsSlaying(player: Player): Boolean = SlayerManager.getInstance(player).flags.isRingUnlocked() ||
        !on && GATHERERS in SkillingTasks.of(player).unlocks

    @JvmStatic fun knowsGatherers(player: Player): Boolean = GATHERERS in SkillingTasks.of(player).unlocks ||
        SlayerManager.getInstance(player).flags.isRingUnlocked() && !(on && SLAYING_ONLY in SlayerRewards.of(player).unlocks)

    // ---- the ring of wealth and the Gold accumulator ----

    /** Whether a kill's coins may reach [player] by the Gold accumulator: where looting is by hand, only by a worn ring of wealth. */
    fun takesCoins(player: Player): Boolean = !noAutoLoot || player.equipment.getAmount(Items.RING_OF_WEALTH_2572) > 0
}

/**
 * The six rewards that looted for their owner before world.no_auto_loot: whoever had bought one can hand it back once, for
 * its full price, in Slayer or skilling points (the save never recorded which had paid). The Skilling master takes them
 * (SkillingMaster.Dialogue). What was owned is written down at the first login with the setting on, so one bought since,
 * knowing what it does, can't be.
 */
enum class HandBack(val label: String, val cost: Int, val gear: Gear?) {
    RUNE_COLLECTOR("Rune collector", 300, Gear.RUNE_POUCH),
    GATHERERS_SACK("Gatherer's sack", 300, Gear.HERB_SACK),
    MASTERS_SEED_BOX("Master's seed box", 300, Gear.SEED_BOX),
    PROSPECTORS_BAG("Prospector's bag", 300, Gear.MINING_BAG),
    SCAVENGERS_BAG("Scavenger's bag", 300, Gear.LOOTING_BAG),
    GOLD_ACCUMULATOR("Gold accumulator", 150, null);

    private fun owned(player: Player): Boolean = if (gear != null) GearTiers.tier(player, gear) >= gear.max
        else Capability.GOLD_ACCUMULATOR.has(player)

    companion object {
        /** Writes down, once, which of the six [player] has; true if there are any, so they are told. */
        fun note(player: Player): Boolean {
            val r = SlayerRewards.of(player)
            if (!RewardHomes.noAutoLoot || r.handBackNoted) return false
            r.handBackNoted = true
            values().filter { it.owned(player) }.forEach { r.handBack.add(it.name) }
            return r.handBack.isNotEmpty()
        }

        /** What [player] can still hand back. */
        fun open(player: Player): List<HandBack> =
            if (!RewardHomes.noAutoLoot) emptyList() else values().filter { it.name in SlayerRewards.of(player).handBack && it.owned(player) }

        /** Takes [what] back and pays its price in [points]; returns the message. */
        fun take(player: Player, what: HandBack, points: Points): String {
            if (what !in open(player)) return "You have none of those to hand back."
            if (!points.fits(player, what.cost)) return "You can't hold that many more ${points.label} points."
            if (what == SCAVENGERS_BAG && Collectors.of(player).loot.itemCount() > Collectors.LOOT_SLOTS * 2)
                return "Your looting bag holds more than the large one would. Bank some of it first."
            val r = SlayerRewards.of(player)
            r.handBack.remove(what.name)
            if (what.gear == null) r.unlocks.remove(Capability.GOLD_ACCUMULATOR.name)
            else {
                GearTiers.setTier(player, what.gear, what.gear.max - 1)
                bankExcess(player, what.gear)
            }
            points.give(player, what.cost)
            return "Done. That's the ${what.label.lowercase()} back with me, and ${what.cost} ${points.label} points for you."
        }

        /** What a smaller pouch or box no longer has a place for goes to the bank; with no room there it stays, to be taken out. */
        private fun bankExcess(player: Player, gear: Gear) {
            val r = SlayerRewards.of(player)
            val (store, ids) = when (gear) {
                Gear.RUNE_POUCH -> r.pouch to r.pouch.contents.keys.drop(r.pouchSlots)
                Gear.SEED_BOX -> r.seeds to r.seeds.contents.keys.filter { it in SlayerRewards.SAPLINGS }
                else -> return
            }
            for (id in ids) {
                val item = Item(id, store.amount(id))
                if (player.bank.hasSpaceFor(item) && player.bank.add(item)) store.take(id, item.amount)
            }
            if (gear == Gear.RUNE_POUCH) RunePouchVarps.send(player)
        }
    }
}
