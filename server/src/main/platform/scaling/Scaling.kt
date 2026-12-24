package platform.scaling

import content.skill.slayer.Master
import core.ServerConstants
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The world's pace (server/data/academy/presets.json), from its preset's dials ([Preset]):
 * - levelling C = 1500 / hours_to_max: how much faster than the real game levelling goes (1,500 hours to 99 there);
 * - playing P = sqrt(C) per hour: how much faster playing flows go (batches, drops, points, growth); the per-action
 *   dials hold P x 400 / 600 (Express's tick), and Research keeps them at its 100 ms tick, Express's game at 4x;
 * - per action K: what the XP settings compress each action by at 99 (xp_multiplier x the real curve's XP to 99 over
 *   this world's).
 * These are reported; the dials themselves (a Slayer task's size, its points) are set per preset from them.
 */
object Scaling {
    val levelling get() = 1500.0 / ServerConstants.HOURS_TO_MAX
    val playing get() = sqrt(levelling)
    val perAction get() = ServerConstants.XP_MULTIPLIER * xpTo99(7.0) / xpTo99(ServerConstants.XP_CURVE_DIVISOR)

    /** XP to level 99 on a curve with the given divisor (7 is RuneScape's: 13,034,431). */
    fun xpTo99(divisor: Double): Double {
        var points = 0.0
        for (l in 1 until 99) points += floor(l + 300.0 * 2.0.pow(l / divisor))
        return floor(points / 4)
    }

    /** Kills per Slayer task, x the real game's. */
    val slayerTaskSize get() = Preset.double("slayer_task_size")
    /** Slayer points per task, x the real game's; above 1, points also come from the first task and from Turael. */
    val slayerPoints get() = Preset.double("slayer_points")

    /**
     * A master's points for a task, its 10th and its 50th in a row, before the [slayerPoints] dial: 2009's table, and
     * with the dial above 1 a ladder flattened at the low end (rule E7): Turael and Mazchna 6, Vannaka 8,
     * Chaeldar 12, Sumona 14, Duradel 15, each with 2009's five and fifteen times for the streaks.
     */
    @JvmStatic fun slayerTable(master: Master): IntArray = if (slayerPoints <= 1) master.taskPoints else when (master) {
        Master.TURAEL, Master.MAZCHNA -> intArrayOf(6, 30, 90)
        Master.VANNAKA -> intArrayOf(8, 40, 120)
        Master.CHAELDAR -> intArrayOf(12, 60, 180)
        Master.SUMONA -> intArrayOf(14, 70, 210)
        else -> master.taskPoints
    }

    /**
     * A points price paid per task (cancel, block, a ring of slaying), from 2009's: x the points dial, so it costs as
     * many of Duradel's tasks here as it did there.
     */
    @JvmStatic fun pointPrice(authentic: Int): Int = authentic // 2009's Slayer prices on every preset: a x20 / task-size scaling made a lamp 52,000 points

    /**
     * A points price for what turns into coins or XP (the rune bundle, broad ammunition, bought XP), from 2009's: x the
     * points dial and over the task size, so an hour of tasks buys no more of it than in 2009 (rule E7).
     */
    @JvmStatic fun goodsPrice(authentic: Int): Int = authentic // 2009's prices, as pointPrice

    /** [price] to two significant figures: 4,575 is 4,600. */
    private fun tidy(price: Double): Int {
        if (price < 100) return price.roundToInt()
        val unit = 10.0.pow(floor(log10(price)) - 1)
        return ((price / unit).roundToInt() * unit).roundToInt()
    }

    /** A wait meant for a person (a drop on the ground, a quest lever resetting), [ticks] at 600 ms, in this world's ticks. */
    /** The free_construction dial (Express): building
     *  in a house takes no materials, nails, coins or runes. The tools and the level are still needed, and the XP given. */
    @JvmStatic val freeConstruction: Boolean get() = Preset.dials["free_construction"] == true

    /** The gwd_calm dial (Express):
     *  the God Wars Dungeon's followers never pick a player as a target themselves (GodWarsNPC). */
    @JvmStatic val gwdCalm: Boolean get() = Preset.dials["gwd_calm"] == true

    /** The abyss_aggressive dial (Express): the Abyss's creatures attack a player of any combat level (AbyssalNPC). */
    @JvmStatic val abyssAggressive: Boolean get() = Preset.dials["abyss_aggressive"] == true

    /** A skill's own XP rate on top of the world's (skill_xp: {skill name: factor}); 1 for a skill it doesn't name.
     *  Express speeds Smithing, Firemaking and Hunter, whose 99 took far longer than the rest. */
    @JvmStatic fun skillXp(slot: Int): Double =
        ((Preset.dials["skill_xp"] as? Map<*, *>)?.get(core.game.node.entity.skill.Skills.SKILL_NAME[slot]) as? Number)?.toDouble() ?: 1.0

    /** Ticks a smithing action takes at the anvil and at the furnace (smithing_ticks); 0 keeps 2009's [authentic]. */
    @JvmStatic fun smithingTicks(authentic: Int): Int = (Preset.dials["smithing_ticks"] as? Number)?.toInt()?.takeIf { it > 0 } ?: authentic

    /** Ticks between a person's mining swings (mining_ticks); 0, and every bot, keeps 2009's [authentic]. */
    @JvmStatic fun miningTicks(player: core.game.node.entity.player.Player, authentic: Int): Int =
        (Preset.dials["mining_ticks"] as? Number)?.toInt()?.takeIf { it > 0 && !player.isArtificial } ?: authentic

    /** The rocks_stay dial (Express): a rock a person mines never runs out. Bots' rocks still deplete. */
    @JvmStatic fun rocksStay(player: core.game.node.entity.player.Player): Boolean = Preset.dials["rocks_stay"] == true && !player.isArtificial

    /** The ultra_pouch dial (Express; a pouch of up to
     *  10,000 essence): the Abyss's creatures drop the ultra pouch after the giant pouch (content.skill.runecrafting.UltraPouch). */
    @JvmStatic val ultraPouch: Boolean get() = Preset.dials["ultra_pouch"] == true

    /** The superior_per_task dial (Express; one superior at least
     *  once a Slayer task): content.skill.slayer.Superiors.chance. */
    @JvmStatic val superiorPerTask: Boolean get() = Preset.dials["superior_per_task"] == true

    /** The superior_unique_one_in dial (Express 1; not only after a
     *  player is maxed): a superior's heart-or-gem roll, 1 in this as set; 0 is OSRS's (content.skill.slayer.Superiors.unique). */
    @JvmStatic val superiorUniqueOneIn: Int get() = Preset.long("superior_unique_one_in").toInt()

    /** Tokens a Fist of Guthix game pays, x the preset's fog_tokens (Express 10: a scroll in at most
     *  five games on Express). */
    @JvmStatic fun fogTokens(tokens: Int): Int = (tokens * Preset.double("fog_tokens")).roundToInt()

    /** Dungeoneering XP a floor pays, x the preset's dg_xp, on top of the world's XP rate (Express 5):
     *  content.minigame.dungeoneering.FloorEnd. */
    @JvmStatic val dgXp: Double get() = Preset.double("dg_xp")

    /** Tokens a floor pays, x the preset's dg_tokens (Express 10, as fog_tokens). */
    @JvmStatic val dgTokens: Double get() = Preset.double("dg_tokens")

    /** The dg_floors_by_level dial (Express; a floor by level, not by
     *  whether it was reached before): a floor is open to whoever has its level (content.minigame.dungeoneering.Member.open). */
    @JvmStatic val dgFloorsByLevel: Boolean get() = Preset.dials["dg_floors_by_level"] == true

    /** An enchanted bolt's chance [p] against a monster as if rolled the preset's bolt_effects times (Express 2):
     *  1 - (1 - p)^n. */
    @JvmStatic fun boltEffectChance(p: Double): Double = boltEffectChance(null, p)

    /** The same for [attacker]'s bolts: its own [BOLT_EFFECTS] in place of the dial where it has one. */
    @JvmStatic fun boltEffectChance(attacker: core.game.node.entity.Entity?, p: Double): Double =
        1.0 - Math.pow(1.0 - p, attacker?.getAttribute(BOLT_EFFECTS, 0.0)?.takeIf { it > 0.0 } ?: Preset.double("bolt_effects"))

    /** A player's own bolt_effects in place of the dial (an RL cave or Inferno set's, env_reset bolt_effects: a Bench run on
     *  the dev world plays under Express's dials, as the Bench's kernel does). */
    const val BOLT_EFFECTS = "academy:bolt-effects"

    @JvmStatic fun waits(ticks: Int): Int = (ticks * Preset.double("wait_scale")).roundToInt()

    /** A Farming wait of [minutes] (the real game's, wall clock at 600 ms): counted in this world's ticks, x the preset's farming_growth. */
    @JvmStatic fun farmMillis(minutes: Long): Long = (minutes * 60_000.0 * ServerConstants.TICK_MS / 600.0 / Preset.double("farming_growth")).toLong()

    /** A respawn of [ticks] (an NPC, a rock, a tree), shorter by the preset's respawn, at least a tick. */
    /** A rock, tree, stall, chest or picked plant's respawn: the next tick with the instant_resources dial, else [respawn]. */
    @JvmStatic fun resourceRespawn(ticks: Int): Int = if (Preset.dials["instant_resources"] == true && ticks > 0) 1 else respawn(ticks)

    /** A player's own attack speed in place of the dial (an RL duel's, env_reset attack_speed: a lockstep world fights
     *  under the live world's dial for some pairs and 2009's for others). */
    const val ATTACK_SPEED = "academy:attack-speed"

    /** A player's own rune_saving in place of the dial (an RL duel's or boss set's, env_reset rune_saving). */
    const val RUNE_SAVING = "academy:rune-saving"

    /** The share of [p]'s casts that use no runes: its own [RUNE_SAVING] where it has one, else the rune_saving dial. */
    @JvmStatic fun runeSaving(p: core.game.node.entity.player.Player): Double = p.getAttribute(RUNE_SAVING, 0.0).takeIf { it > 0.0 } ?: Preset.double("rune_saving")

    /** How many times as fast as in 2009 [p] attacks: its own [ATTACK_SPEED] where it has one, else the player_attack_speed dial; never under 1. */
    @JvmStatic fun attackSpeed(p: core.game.node.entity.player.Player): Double = max(1.0, p.getAttribute(ATTACK_SPEED, 0.0).takeIf { it > 0.0 } ?: Preset.double("player_attack_speed"))

    /** The ticks until a person's next attack: 2009's divided by the player_attack_speed dial (or the player's own
     *  [ATTACK_SPEED]), never under one. Bots and NPCs keep 2009's. */
    @JvmStatic fun attackDelay(entity: core.game.node.entity.Entity, ticks: Int): Int {
        if (entity !is core.game.node.entity.player.Player || entity.isArtificial) return ticks
        val f = attackSpeed(entity)
        return if (f == 1.0) ticks else max(1, kotlin.math.floor(ticks / f).toInt()) // rounded down: a 5-tick spell is 2, not 3
    }

    /** Whether people play by this world's clock: a research world's shorter tick (100 ms) is a sped-up one that programs count. */
    private val watched get() = ServerConstants.TICK_MS >= 300

    /** The ticks here that last [ticks] of the game's 600 ms: an attack told by its animation, which clients play in real time, lands no sooner. */
    @JvmStatic fun realTicks(ticks: Int): Int = if (watched) kotlin.math.ceil(ticks * 600.0 / ServerConstants.TICK_MS).toInt() else ticks

    /** Client cycles (20 ms) a tick lasts: when a projectile is to arrive with its hit. */
    @JvmStatic fun cyclesPerTick(): Int = if (watched) (ServerConstants.TICK_MS / 20).toInt() else 30

    @JvmStatic fun respawn(ticks: Int): Int = if (ticks <= 0) ticks else max(1, (ticks / Preset.double("respawn")).roundToInt())

    /** Points a minigame pays (Pest Control, the Mage Training Arena), x the preset's minigame_points. */
    @JvmStatic fun minigamePoints(points: Int): Int = (points * Preset.double("minigame_points")).roundToInt()

    /** A Slayer task's kills for this world, never under [min] once scaled. */
    @JvmStatic @JvmOverloads fun count(n: Int, min: Int = 5): Int = if (slayerTaskSize == 1.0) n else max(min, (n * slayerTaskSize).roundToInt())
}
