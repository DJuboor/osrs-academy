package platform.scaling

import core.api.utils.WeightBasedTable
import core.api.utils.WeightedItem
import org.rs09.consts.Items
import kotlin.math.max
import kotlin.math.min

/**
 * Drops (server/data/academy/presets.json, phase 3): the allow-listed entries of a drop table (rares at 1 in [RARE] or rarer,
 * entries worth [VALUABLE] at 1 in [VALUABLE_RARE] or rarer, charms, clue scrolls, the rare drop table) come
 * [multiplier] times as often, never boosted past 1 in [cap] (an entry already more common keeps its rate), and clue
 * scrolls at least 1 in [clueFloor] where a table has them. The rest of the table shares what's left in its own
 * proportions, so a kill still drops one thing per roll; an allow-listed entry the table has no room to boost keeps
 * its own rate, and no entry comes less often than before uniques counted by value.
 */
object Drops {
    /** At this chance or rarer in its table an entry counts as a rare. */
    const val RARE = 1.0 / 100
    /**
     * An entry worth this much (the world's item value, data/academy/item-values.json) counts as a rare from 1 in
     * [VALUABLE_RARE]: the spear at K'ril and the Saradomin sword at Zilyana sit at 1 in 90 (46 kills in Express,
     * no spear). Of the 1,142 entries between 1 in 50 and 1 in 100 only 15 are worth 40,000 or more (the Corporeal
     * Beast's spirit shield at 43,700 the cheapest boss unique), 11 of them from 1 in 55; the next is a dragon spear at
     * 37,300, and raw lobster, feathers and the rest of that band are worth a few hundred.
     */
    const val VALUABLE = 40_000
    /** From this chance down a [VALUABLE] entry counts as a rare: the revenant knights' rune armour at 1 in 50 is their common table. */
    const val VALUABLE_RARE = 1.0 / 55
    private val CHARMS = setOf(Items.GOLD_CHARM_12158, Items.GREEN_CHARM_12159, Items.CRIMSON_CHARM_12160, Items.BLUE_CHARM_12163)
    private val CLUES get() = setOf(WeightBasedTable.SLOT_CLUE_EASY, WeightBasedTable.SLOT_CLUE_MEDIUM, WeightBasedTable.SLOT_CLUE_HARD)

    val multiplier get() = Preset.double("drop_multiplier")
    val cap get() = Preset.long("drop_cap")
    val clueFloor get() = Preset.long("clue_floor")

    /**
     * The weights to roll [items] (summing to [total]) with in this world, or null when they stand as they are.
     */
    fun weights(items: List<WeightedItem>, total: Double): DoubleArray? {
        if ((multiplier <= 1.0 && clueFloor <= 0) || total <= 0) return null
        val ceiling = if (cap > 0) 1.0 / cap else 1.0
        val p = DoubleArray(items.size) { items[it].weight / total }
        val target = DoubleArray(items.size) { p[it] }
        fun boost(i: Int): Double {
            val t = max(p[i], min(p[i] * multiplier, ceiling))
            return if (items[i].id in CLUES && clueFloor > 0) max(t, 1.0 / clueFloor) else t
        }
        val rank = compareByDescending<Int> { i ->
            val id = items[i].id
            if (id in CHARMS || id in CLUES || id == WeightBasedTable.SLOT_RDT) Long.MAX_VALUE else value(id)
        }
        // First the fixed boosts: clues,
        // charms and the rare drop table, then rares from the most valuable down, while the rest of the table keeps at
        // least half its share (a table full of 1/128 entries, the Dagannoth Kings', would otherwise overflow)
        val boosted = BooleanArray(items.size)
        var gained = 0.0
        var boostedShare = 0.0
        for (i in (0 until items.size).filter { allowed(items[it].id, p[it], byValue = false) }.sortedWith(rank)) {
            val g = boost(i) - p[i]
            if (g <= 0 || gained + g > 0.5 * (1.0 - boostedShare - p[i])) continue
            boosted[i] = true; target[i] = boost(i); gained += g; boostedShare += p[i]
        }
        val oldGained = gained
        // Then the other listed entries (the valuable uniques, and rares the first pass had no room for), from the
        // most valuable down, paid by the entries off the list while those keep at least 35% of their share. A listed
        // entry still without room keeps its own rate, never less. The rare drop table at 1 in 4 takes a fifth of each
        // general's table; at 35% the spear, the Saradomin sword, the steam battlestaff, Zilyana's magic seed and every
        // godsword shard still fit at all four
        val listed = BooleanArray(items.size) { allowed(items[it].id, p[it]) }
        val rest = 1.0 - (0 until items.size).filter { listed[it] }.sumOf { p[it] }
        for (i in (0 until items.size).filter { listed[it] && !boosted[it] }.sortedWith(rank)) {
            val g = boost(i) - p[i]
            if (g <= 0 || gained + g > 0.65 * rest) continue
            target[i] = boost(i); gained += g
        }
        if (gained <= 0) return null
        if (gained >= rest) {
            // the entries off the list cannot pay for the first pass alone: the weights as they were, the unboosted
            // rares sharing the cost
            val left = 1.0 - boostedShare
            if (left <= oldGained) return null
            val keep = (left - oldGained) / left
            return DoubleArray(items.size) { i -> total * if (boosted[i]) target[i] else p[i] * keep }
        }
        val keep = (rest - gained) / rest
        return DoubleArray(items.size) { i -> total * if (listed[i]) target[i] else p[i] * keep }
    }

    /** Coins a monster drops come [coinMultiplier] times as many, and no more often: that is the whole of the coin dial. */
    val coinMultiplier get() = Preset.double("coin_drops")

    /**
     * The kill_coins dial (on in Express): coins a person gets from every monster, on top of its table, by its combat
     * level: about 3,000 at level 1, 20,000 by level 40, rising to 30,000 by level 149, and 55,000 from level 150 up
     * (bosses and the strongest monsters); each kill 50% to 150% of that, never under 2,000. Bots get none.
     */
    @JvmStatic fun killCoins(npc: core.game.node.entity.npc.NPC, player: core.game.node.entity.player.Player?): Int {
        if (Preset.dials["kill_coins"] != true || player == null || player.isArtificial) return 0
        // Daemonheim's monsters drop its own coins and nothing that leaves a floor
        if (content.minigame.dungeoneering.Dungeon.of(player) != null) return 0
        if (minigameMonster(npc)) return 0
        val level = npc.definition.combatLevel
        if (level <= 0) return 0
        val average = when {
            level >= 150 -> 55_000.0
            level >= 40 -> 20_000.0 + (level - 40) * (10_000.0 / 109)
            else -> 3_000.0 + level * (17_000.0 / 40)
        }
        val roll = kotlin.math.max(2_000.0, average * (0.5 + core.tools.RandomFunction.RANDOM.nextDouble()))
        // the drop then goes through [coins] with every other coin drop (x coin_drops): divided here so the pile is this
        return kotlin.math.max(1, (roll / kotlin.math.max(1.0, coinMultiplier)).toInt())
    }

    /**
     * A minigame's own monster: the source game gave it no drop at all (no table here either; the game's points or chest
     * are the reward), so no kill coins: Pest Control's pests, portals and knight, the Penance, Soul Wars' avatars and
     * creatures, the Fight Caves' and the Inferno's waves, the Barrows and Rise of the Six brothers, Kolodion, Pyramid
     * Plunder's mummy and swarm, Vinesweeper's rabbits, the jungle cleanup's own threats and all in the Theatre of Blood. Castle Wars' and Soul Wars'
     * barricades drop nothing at all.
     */
    private fun minigameMonster(npc: core.game.node.entity.npc.NPC): Boolean =
        npc.getExtension<Any?>(content.minigame.pestcontrol.PestControlSession::class.java) != null
            || content.minigame.barbassault.Kind.of(npc.id) != null || npc.id == content.minigame.barbassault.BarbAssault.QUEEN
            || npc.id == content.minigame.barbassault.BarbAssault.QUEEN_SPAWN
            || npc is content.minigame.soulwars.SoulWarsAvatar || npc is content.minigame.soulwars.SoulWarsCreature
            || npc is content.area.tzhaar.TzhaarFightCaveNPC || npc.id in content.minigame.inferno.Inferno.NIB..content.minigame.inferno.Inferno.SUPPORT
            || npc is content.minigame.barrows.BarrowBrother || npc.id in content.minigame.riseofthesix.RiseOfTheSix.BROTHERS
            || npc is content.minigame.magearena.KolodionNPC || npc is content.minigame.pyramidplunder.PyramidPlunderNPC
            || npc is content.minigame.vinesweeper.VinesweeperNPC || npc.id in content.minigame.theatreofblood.Theatre.CREATURES
            || npc.getAttribute(content.minigame.tbwcleanup.TbwThreats.ATTR_SPAWNED, false)

    /** [item], with a coin stack scaled by [coinMultiplier]. */
    @JvmStatic fun coins(item: core.game.node.item.Item): core.game.node.item.Item =
        if (item.id != Items.COINS_995 || coinMultiplier == 1.0) item
        else core.game.node.item.Item(Items.COINS_995, min(Int.MAX_VALUE.toLong(), (item.amount * coinMultiplier).toLong()).toInt())

    /** A rare's chance of 1 in [oneIn], boosted like an allow-listed table entry (for rolls made outside the tables). */
    @JvmStatic fun chance(oneIn: Int): Double {
        val p = 1.0 / oneIn
        if (multiplier <= 1.0) return p
        return max(p, min(p * multiplier, if (cap > 0) 1.0 / cap else 1.0))
    }

    /** Whether a rare rolled outside the drop tables (a defender, a Barrows piece, the Pharaoh's sceptre) comes this time. */
    @JvmStatic fun roll(oneIn: Int): Boolean = core.tools.RandomFunction.RANDOM.nextDouble() < chance(oneIn)

    /** OSRS's valuable-drop red: a drop line in chat worth [VALUABLE] or more in all, its looter's and its group's. */
    const val VALUABLE_COLOUR = "<col=ef1020>"

    /** [item]'s worth in all at the world's item values, noted or not. */
    @JvmStatic fun worth(item: core.game.node.item.Item): Long = value(if (item.definition.isUnnoted) item.id else item.noteChange) * item.amount

    /** A drop line's colour: [VALUABLE_COLOUR] for a drop worth [VALUABLE] or more, else [plain]. */
    @JvmStatic fun dropColour(worth: Long, plain: String) = if (worth >= VALUABLE) VALUABLE_COLOUR else plain

    /** [item]'s drop line colour: by its worth, but a coin pile is never valuable, however big. */
    @JvmStatic fun dropColour(item: core.game.node.item.Item, plain: String) =
        if (item.id == Items.COINS_995) plain else dropColour(worth(item), plain)

    private fun value(id: Int) = runCatching { core.cache.def.impl.ItemDefinition.forId(id).value.toLong() }.getOrDefault(0L)

    private fun allowed(id: Int, p: Double, byValue: Boolean = true) = id != 0 && id != Items.COINS_995 &&
        (p <= RARE || id in CHARMS || id in CLUES || id == WeightBasedTable.SLOT_RDT || (byValue && p <= VALUABLE_RARE && value(id) >= VALUABLE))
}
