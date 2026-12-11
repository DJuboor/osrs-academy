package content.skill.slayer

import content.skill.slayer.Master
import content.skill.slayer.SlayerManager
import content.skill.slayer.Tasks
import content.skill.summoning.Familiar
import core.api.sendMessage
import core.cache.def.impl.NPCDefinition
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.combat.ImpactHandler.HitsplatType
import core.game.node.entity.npc.AbstractNPC
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.system.config.NPCConfigParser
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.tools.RandomFunction
import org.rs09.consts.Items
import kotlin.math.ceil

/**
 * OSRS's superior slayer monsters (the Bigger and badder unlock, [Capability.BIGGER_AND_BADDER]): an on-task kill of a
 * monster whose task has one may bring it, 1 in [SPAWN_CHANCE], on the killer's tile ([roll]). It is that player's alone
 * for [OWNED_TICKS] and leaves after [DESPAWN_TICKS]. It is the base monster's cache definition, bigger and recoloured
 * (server/tools/cache NEW_NPCS), driven by the base's handler class and behaviour, with its requirements (earmuffs, nose peg,
 * mirror shield, witchwood icon, leaf-bladed weapons, rock hammer, salt) and drop table. Killing it gives its hitpoints
 * x [XP_PER_HP] Slayer XP, one task kill and [POINTS_IN_TASKS] task's worth of Slayer points ([points]; SlayerManager),
 * [DROP_ROLLS] rolls on the base's table, and a roll at [uniqueChance] for an imbued heart or eternal gem ([SuperiorItems]).
 */
object Superiors {
    // The dials, in one place
    const val SPAWN_CHANCE = 200
    const val OWNED_TICKS = 200 // 2 minutes
    const val DESPAWN_TICKS = 300 // 3 minutes
    const val XP_PER_HP = 10
    const val DROP_ROLLS = 3
    /** Slayer points a kill pays, in tasks' worth: the master's base task points, scaled as a task's ([points]). */
    const val POINTS_IN_TASKS = 1
    /** Attack and Defence over the base monster's. */
    const val STAT_SCALE = 1.25

    /** The superior-only roll: 1 in (200 - level² / 200), level the base task's Slayer requirement (OSRS's). */
    @JvmStatic fun uniqueChance(slayerLevel: Int): Int = 200 - slayerLevel * slayerLevel / 200

    /** A superior: NPC [id], from [task]'s monster [base], with OSRS's combat [level], [hp] and [maxHit]. */
    class Superior(val id: Int, val task: Tasks, val base: Int, val level: Int, val hp: Int, val maxHit: Int) {
        val xp: Double get() = hp * XP_PER_HP.toDouble()
    }

    /** The cache's NPC ids (server/tools/cache Edits.kt NEW_NPCS mirrors them). */
    val ALL = listOf(
        Superior(8591, Tasks.CRAWLING_HAND, 1648, 46, 55, 7),        // Crushing hand
        Superior(8592, Tasks.CAVE_CRAWLERS, 1600, 68, 60, 6),       // Chasm crawler
        Superior(8593, Tasks.BANSHEE, 1612, 70, 60, 8),             // Screaming banshee
        Superior(8594, Tasks.ROCK_SLUGS, 1631, 86, 125, 11),        // Giant rockslug
        Superior(8595, Tasks.COCKATRICES, 1620, 89, 95, 11),        // Cockathrice
        Superior(8596, Tasks.PYREFIENDS, 1633, 97, 125, 15),        // Flaming pyrelord
        Superior(8597, Tasks.BASILISKS, 1616, 135, 170, 16),        // Monstrous basilisk
        Superior(8598, Tasks.INFERNAL_MAGES, 1643, 168, 175, 20),   // Malevolent mage
        Superior(8599, Tasks.BLOODVELDS, 1618, 202, 380, 20),       // Insatiable bloodveld
        Superior(8600, Tasks.JELLIES, 1637, 206, 190, 22),          // Vitreous jelly
        Superior(8601, Tasks.TUROTHS, 1622, 133, 200, 15),          // Spiked turoth
        Superior(8602, Tasks.CAVE_HORRORS, 4353, 206, 340, 26),     // Cave abomination
        Superior(8603, Tasks.ABERRANT_SPECTRES, 1604, 253, 250, 30), // Abhorrent spectre
        Superior(8604, Tasks.DUST_DEVILS, 1624, 264, 300, 26),      // Choke devil
        Superior(8605, Tasks.KURASKS, 1608, 295, 290, 27),          // King kurask
        Superior(8606, Tasks.GARGOYLES, 1610, 349, 270, 38),        // Marble gargoyle
        Superior(8607, Tasks.NECHRYAELS, 1613, 300, 300, 30),       // Nechryarch
        Superior(8608, Tasks.ABYSSAL_DEMONS, 1615, 342, 400, 31),   // Greater abyssal demon
        Superior(8609, Tasks.DARK_BEASTS, 2783, 374, 550, 40),      // Night beast
    )
    private val byId = ALL.associateBy { it.id }
    private val byTask = ALL.associateBy { it.task }

    const val MARBLE_GARGOYLE = 8606
    const val GIANT_ROCKSLUG = 8594

    private const val OWNER = "academy:superior-owner"
    private const val OWNED_UNTIL = "academy:superior-until"

    @JvmStatic fun forId(id: Int): Superior? = byId[id]

    /**
     * Each superior's definition as its base's (combat stats, animations, bonuses, drop table, behaviour), with its own
     * hitpoints, Attack and Defence [STAT_SCALE] higher, and Strength (and Magic, for a caster) for its max hit. Done
     * once, at the first spawn, after the configs, drop tables and NPC handlers have loaded.
     */
    private val defined: Unit by lazy {
        for (s in ALL) {
            val base = NPCDefinition.forId(s.base)
            val def = NPCDefinition.forId(s.id)
            val config = def.handlers
            config.putAll(base.handlers)
            val bonuses = base.getConfiguration<IntArray?>(NPCConfigParser.BONUSES, null) ?: IntArray(15)
            config[NPCConfigParser.LIFEPOINTS] = s.hp
            for (key in listOf(NPCConfigParser.ATTACK_LEVEL, NPCConfigParser.DEFENCE_LEVEL)) {
                config[key] = (base.getConfiguration(key, 1) * STAT_SCALE).toInt()
            }
            config[NPCConfigParser.STRENGTH_LEVEL] = maxOf(1, ceil((s.maxHit - 0.5) * 640 / (bonuses[11] + 64)).toInt() - 9)
            if (base.getConfiguration<CombatStyle?>(NPCConfigParser.COMBAT_STYLE, null) == CombatStyle.MAGIC) {
                val b = bonuses[13]
                config[NPCConfigParser.MAGIC_LEVEL] = maxOf(1, ceil(((s.maxHit - 1) * 10 - 14 - b / 8.0) / (1 + b * 0.016865)).toInt())
            }
            config["slayer_exp"] = s.xp
            def.dropTables = base.dropTables
            NPCBehavior.register(intArrayOf(s.id), NPCBehavior.forId(s.base))
        }
    }

    /**
     * After an on-task kill of [npc] (SlayerManager): with the unlock, 1 in [oneIn] its task's superior appears on
     * [player]'s tile. Returns it, if it came. None where the preset's power is off (platform.scaling.Power).
     */
    @JvmStatic @JvmOverloads
    fun roll(player: Player, npc: NPC, oneIn: Int = SPAWN_CHANCE): NPC? {
        if (!platform.scaling.Power.on || forId(npc.id) != null || !Capability.BIGGER_AND_BADDER.has(player)) return null
        val superior = byTask[SlayerManager.getInstance(player).task] ?: return null
        if (!RandomFunction.roll(chance(player, oneIn))) return null
        player.setAttribute("/save:$SEEN", true)
        return spawn(player, superior)
    }

    /** Set once this task's superior has come (saved); cleared when a task is given or finished (SlayerUtils,
     *  SlayerManager). Read and removed by this bare key: removeAttribute does not strip "/save:". */
    const val SEEN = "slayer:superior-seen"

    /**
     * The odds of this kill bringing the superior, one in the result: [oneIn]; with superior_per_task (Express) and none
     * yet this task, one in the kills left counting this one, never longer odds than [oneIn], so the last kill brings it.
     */
    @JvmStatic fun chance(player: Player, oneIn: Int = SPAWN_CHANCE): Int {
        if (!platform.scaling.Scaling.superiorPerTask || player.getAttribute(SEEN, false)) return oneIn
        return SlayerManager.getInstance(player).amount.coerceIn(1, oneIn)
    }

    /** [superior] on [player]'s tile, theirs for [OWNED_TICKS], attacking them; gone after [DESPAWN_TICKS] if alive. */
    fun spawn(player: Player, superior: Superior): NPC {
        defined
        val loc = player.location
        val npc = AbstractNPC.forId(superior.base)?.construct(superior.id, loc) ?: NPC(superior.id, loc)
        npc.isRespawn = false
        npc.init()
        npc.task = superior.task // the base's Slayer requirement and task
        npc.setAttribute(OWNER, player)
        npc.setAttribute(OWNED_UNTIL, GameWorld.ticks + OWNED_TICKS)
        sendMessage(player, "<col=ff0000>A superior foe has appeared...</col>")
        npc.attack(player)
        GameWorld.Pulser.submit(object : Pulse(DESPAWN_TICKS) {
            override fun pulse(): Boolean {
                if (npc.isActive && !DeathTask.isDead(npc)) npc.clear()
                return true
            }
        })
        return npc
    }

    /** The player a superior is reserved for, while it is. */
    @JvmStatic fun owner(npc: NPC): Player? =
        if (GameWorld.ticks < npc.getAttribute(OWNED_UNTIL, 0)) npc.getAttribute<Player?>(OWNER, null) else null

    /** Whether [attacker] may fight [npc] (NPC.isAttackable): a superior's owner alone, at first. */
    @JvmStatic fun canAttack(npc: NPC, attacker: Entity, message: Boolean): Boolean {
        val owner = owner(npc) ?: return true
        val player = (attacker as? Familiar)?.owner ?: attacker as? Player ?: return true
        if (player == owner) return true
        if (message) sendMessage(player, "That monster is after someone else.")
        return false
    }

    /**
     * The Slayer points a superior kill pays (SlayerManager): [POINTS_IN_TASKS] times the player's master's base task
     * points, as a task's completion reckons them (Scaling.slayerTable), times the preset's slayer_points.
     */
    @JvmStatic fun points(player: Player): Int {
        val master = SlayerManager.getInstance(player).flags.getMaster()
        val scale = platform.scaling.Scaling.slayerPoints
        val table = platform.scaling.Scaling.slayerTable(master)
        return PointsRate.of(player, (table[0] * POINTS_IN_TASKS * maxOf(1.0, scale)).toInt())
    }

    /** A superior kill's points, added to [player]'s, up to the 64,000 a task's stop at. */
    @JvmStatic fun reward(player: Player) {
        val flags = SlayerManager.getInstance(player).flags
        val points = points(player)
        if (points <= 0 || flags.getPoints() >= 64000) return
        flags.incrementPoints(points)
        if (flags.getPoints() > 64000) flags.setPoints(64000)
        sendMessage(player, "You receive $points Slayer points for slaying a superior foe; you have ${flags.getPoints()}.")
    }

    /** Rolls on a superior's table (NPCDropTables.drop): its base's [DROP_ROLLS] times. */
    @JvmStatic fun rolls(npc: NPC): Int = if (forId(npc.id) != null) DROP_ROLLS else 1

    /** A superior's own roll (NPCDropTables.drop), at [uniqueOdds]: an imbued heart or eternal gem, half each. */
    @JvmStatic fun unique(npc: NPC, drops: MutableList<Item>) {
        val s = forId(npc.id) ?: return
        if (RandomFunction.RANDOM.nextDouble() >= uniqueOdds(s.task.levelReq)) return
        drops.add(Item(if (RandomFunction.random(2) == 0) SuperiorItems.IMBUED_HEART else SuperiorItems.ETERNAL_GEM))
    }

    /** The heart-or-gem roll's chance: the preset's superior_unique_one_in as set, or with 0 [uniqueChance] boosted by the drop dials. */
    @JvmStatic fun uniqueOdds(slayerLevel: Int): Double = platform.scaling.Scaling.superiorUniqueOneIn.let {
        if (it > 0) 1.0 / it else platform.scaling.Drops.chance(uniqueChance(slayerLevel))
    }

    /**
     * The marble gargoyle's rock hammer and the giant rockslug's salt, used on them by hand as on their bases
     * (GargoyleNPC.RockHammerHandler, RockSlug); the unlocks' automatic finishes come with the base handlers.
     */
    class Listener : InteractionListener {
        override fun defineListeners() {
            onUseWith(IntType.NPC, Items.ROCK_HAMMER_4162, MARBLE_GARGOYLE) { player, _, with ->
                val npc = with as NPC
                if (npc.skills.lifepoints > 10) sendMessage(player, "The gargoyle isn't weak enough to be harmed by the hammer.")
                else {
                    sendMessage(player, "The gargoyle cracks apart.")
                    npc.impactHandler.manualHit(player, npc.skills.lifepoints, HitsplatType.NORMAL)
                }
                true
            }
            onUseWith(IntType.NPC, Items.BAG_OF_SALT_4161, GIANT_ROCKSLUG) { player, used, with ->
                val npc = with as NPC
                if (!core.api.removeItem(player, used.id)) return@onUseWith false
                if (npc.skills.lifepoints >= 5) sendMessage(player, "Your bag of salt is ineffective. The rockslug is not weak enough.")
                else {
                    sendMessage(player, "The rockslug shrivels up and dies.")
                    npc.impactHandler.manualHit(player, npc.skills.lifepoints, HitsplatType.NORMAL)
                }
                true
            }
        }
    }
}
