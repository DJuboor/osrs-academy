package content.quest.thefremennikisles

import content.quest.thefremennikisles.FremennikIsles.Companion.ATTR_TROLLS
import content.quest.thefremennikisles.FremennikIsles.Companion.DECAPITATE
import content.quest.thefremennikisles.FremennikIsles.Companion.HEAD
import content.quest.thefremennikisles.FremennikIsles.Companion.KILL_KING
import core.api.*
import core.game.event.EventHook
import core.game.event.NPCKillEvent
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.MultiSwingHandler
import core.game.node.entity.combat.equipment.SwitchAttack
import core.game.node.entity.impl.Animator.Priority
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.ZoneRestriction
import core.game.world.repository.Repository
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import org.rs09.consts.Items

/**
 * The Burgher's raid on the ice trolls' caves (map square 9632, a copy of it for each player as in 2009's own
 * instance). The militia hold the cave mouth with Bork Sigmundson and his supplies; ten trolls must fall to the
 * player before the bridge south to the Troll King may be crossed. The King fights with club, thrown rocks and ice
 * magic, and throws a player who prays against melee across his lair. Dying in here is safe: the militia carry the
 * player out, everything kept.
 */
object TrollCave {
    const val REGION = 9632
    const val ATTR_RUN = "fremisles:cave"
    const val ATTR_SEEN = "/save:fremisles:cave-seen"
    const val TROLLS_NEEDED = 10
    val OUTSIDE: Location = Location.create(2401, 3888, 0)
    val SAFE_DEATH: Location = Location.create(2337, 3806, 0)

    const val KING = 5472
    const val BORK = 5477
    const val MILITIA = 5517
    const val CORPSE = 21622
    const val CORPSE_HEADLESS = 21623

    val ARRIVE = Location.create(2394, 10299, 1)
    val BRIDGE_NORTH = Location.create(2385, 10264, 1)
    val BRIDGE_SOUTH = Location.create(2385, 10259, 1)
    val KING_SPOT = Location.create(2386, 10254, 1)
    val CORPSE_SPOT = Location.create(2386, 10255, 1)

    // the battle at the cave mouth (OSRS's own spawns, its 5823-5826 being 530's frenzied 5525-5527 and the grunt 5524)
    private val TROLLS = listOf(
        5526 to intArrayOf(2376, 10280), 5526 to intArrayOf(2378, 10271), 5527 to intArrayOf(2381, 10285), 5527 to intArrayOf(2382, 10275),
        5524 to intArrayOf(2383, 10281), 5526 to intArrayOf(2386, 10268), 5527 to intArrayOf(2388, 10272), 5524 to intArrayOf(2388, 10277),
        5527 to intArrayOf(2388, 10283), 5525 to intArrayOf(2390, 10286), 5527 to intArrayOf(2393, 10280), 5525 to intArrayOf(2393, 10286),
        5524 to intArrayOf(2394, 10274), 5525 to intArrayOf(2396, 10286), 5526 to intArrayOf(2397, 10271), 5527 to intArrayOf(2398, 10278),
        5526 to intArrayOf(2401, 10285),
        // beyond the eastern bridge, where no militia go
        5521 to intArrayOf(2406, 10259), 5524 to intArrayOf(2413, 10265), 5521 to intArrayOf(2414, 10257), 5524 to intArrayOf(2414, 10277),
        5522 to intArrayOf(2415, 10284), 5523 to intArrayOf(2416, 10272), 5523 to intArrayOf(2419, 10282), 5524 to intArrayOf(2420, 10270),
        5523 to intArrayOf(2420, 10274), 5522 to intArrayOf(2421, 10266),
    )
    private val GUARDS = listOf(intArrayOf(2389, 10290), intArrayOf(2391, 10290), intArrayOf(2393, 10290), intArrayOf(2395, 10290), intArrayOf(2396, 10295), intArrayOf(2397, 10289))
    private val BORK_SPOT = intArrayOf(2397, 10294)

    /** One player's copy of the caves: the Burgher's [raid], or a visit after the quest (no Bork, no King, no safe death). */
    class Run(val base: Location, val raid: Boolean) {
        val npcs = ArrayList<NPC>()
        var king: NPC? = null
        var corpse: Scenery? = null
        fun local(x: Int, y: Int, z: Int = 1): Location = base.transform(x - 2368, y - 10240, z)
        fun local(l: Location): Location = local(l.x, l.y, l.z)
    }

    fun current(player: Player): Run? = getAttribute<Run?>(player, ATTR_RUN, null)
    fun trolls(player: Player) = getAttribute(player, ATTR_TROLLS, 0)

    private var zoneConfigured = false

    /** The eastern cave mouth on the northern isle: the Burgher's raid, during the quest only. */
    fun enter(player: Player) {
        when (FremennikIsles.stage(player)) {
            KILL_KING, DECAPITATE, HEAD -> start(player)
            else -> IslesLines.say(player, IslesScript.L1100())
        }
    }

    /** The western cave mouth leads into the caves once the Troll King is dead. */
    val WEST_MOUTH: Location = Location.create(2316, 3893, 0)

    /** The western and central cave mouths: Jatizso's dead lie there during the raid. */
    fun enterOther(player: Player, node: Scenery) {
        val st = FremennikIsles.stage(player)
        when {
            node.id == 21585 && FremennikIsles.unlocked(player) -> {
                start(player, false)
            }
            st >= FremennikIsles.KILL_KING && st < FremennikIsles.COMPLETE -> {
                IslesLines.say(player, IslesScript.L2024(), 0)
                IslesLines.say(player, IslesScript.L2024(), 1)
            }
            else -> IslesLines.say(player, IslesScript.L1097())
        }
    }

    /** Leaving by the cave openings or the stone ladder: the raid ends at the eastern mouth, a later visit at the western. */
    fun leave(player: Player) {
        val run = current(player)
        end(player, false)
        teleport(player, if (run == null || run.raid) OUTSIDE else WEST_MOUTH)
    }

    /**
     * A copy of the caves for [player] (2009 built the battle per player; the honour guards and the trolls stand in
     * every copy, and a visit after the quest is a copy too, so the static map holds no spawns of its own).
     */
    fun start(player: Player, raid: Boolean = true) {
        end(player, false)
        val regions = arrayOf(DynamicRegion.create(REGION))
        if (!zoneConfigured) { ZoneBuilder.configure(CaveZone); zoneConfigured = true }
        for (region in regions) { CaveZone.registerRegion(region.id); region.toggleMulticombat(); region.setMusicId(MUSIC) }
        val run = Run(regions[0].baseLocation, raid)
        setAttribute(player, ATTR_RUN, run)
        registerLogoutListener(player, ATTR_RUN) { p -> end(p, false); p.location = if (raid) OUTSIDE else WEST_MOUTH }
        if (!raid) {
            for (g in GUARDS) militia(run, g)
            for ((id, at) in TROLLS) spawn(run, id, at, true)
            teleport(player, run.local(ARRIVE))
            return
        }
        player.hook(Event.NPCKilled, KillCounter)
        val st = FremennikIsles.stage(player)
        if (st >= DECAPITATE) {
            // the King lies where he fell: straight to his body
            run.corpse = addScenery(if (inInventory(player, Items.DECAPITATED_HEAD_10842)) CORPSE_HEADLESS else CORPSE, run.local(CORPSE_SPOT), 0, 10)
            teleport(player, run.local(BRIDGE_SOUTH))
            return
        }
        spawn(run, BORK, BORK_SPOT, false)
        for (g in GUARDS) militia(run, g)
        for ((id, at) in TROLLS) spawn(run, id, at, true)
        teleport(player, run.local(ARRIVE))
        if (!getAttribute(player, ATTR_SEEN, false)) {
            setAttribute(player, ATTR_SEEN, true)
            runTask(player, 2) { run.npcs.firstOrNull { it.id == BORK }?.let { openDialogue(player, IslesTalk(listOf(IslesScript.L2028()), IslesDialogues.Rules()), it) } }
        }
        if (trolls(player) >= TROLLS_NEEDED) IslesLines.say(player, IslesScript.L2097())
    }

    /** The cache's own track for this map square (music_regions: 9632 plays "Ogre the Top"). */
    const val MUSIC = 224

    private fun spawn(run: Run, id: Int, at: IntArray, respawn: Boolean): NPC {
        val npc = NPC.create(id, run.local(at[0], at[1]))
        npc.isRespawn = respawn
        npc.init()
        run.npcs.add(npc)
        return npc
    }

    /** One of the Burgher's militia ([MilitiaBehavior] holds the line). */
    private fun militia(run: Run, at: IntArray) { spawn(run, MILITIA, at, true) }

    /** Leaves the cave: everything in the copy goes. */
    fun end(player: Player, toSurface: Boolean) {
        val run = current(player)
        if (run != null) {
            removeAttribute(player, ATTR_RUN)
            clearLogoutListener(player, ATTR_RUN)
            player.unhook(KillCounter)
            for (npc in run.npcs) if (npc.isActive) npc.clear()
            run.npcs.clear()
            run.king?.let { if (it.isActive) it.clear() }
        }
        if (toSurface) teleport(player, OUTSIDE)
    }

    /** The rope bridge south to the King's lair (21316 and 21317). */
    fun crossKingBridge(player: Player, node: Scenery) {
        val run = current(player) ?: return
        val north = node.location.y >= run.local(BRIDGE_NORTH).y - 1
        if (!run.raid) { Bridges.walk(player, node.location, run.local(if (north) BRIDGE_SOUTH else BRIDGE_NORTH)) {}; return }
        if (north) {
            val left = TROLLS_NEEDED - trolls(player)
            if (left > 0 && FremennikIsles.stage(player) == KILL_KING) {
                if (left == 1) IslesLines.say(player, IslesScript.L2093(), 1)
                else sendMessage(player, IslesLines.text(player, IslesScript.L2093(), 0).replace(" X ", " $left "))
                return
            }
            Bridges.walk(player, node.location, run.local(BRIDGE_SOUTH)) { meetKing(player, run) }
        } else Bridges.walk(player, node.location, run.local(BRIDGE_NORTH)) {}
    }

    private fun meetKing(player: Player, run: Run) {
        if (FremennikIsles.stage(player) != KILL_KING || run.king != null) return
        val king = NPC.create(KING, run.local(KING_SPOT))
        king.isRespawn = false
        setAttribute(king, "fremisles:owner", player.username)
        king.init()
        run.king = king
        run.npcs.add(king)
        IslesLines.say(player, IslesScript.L2100(), 0)
        playAudio(player, 3405) // FI_trollking_roar
        runTask(player, 2) { IslesLines.say(player, IslesScript.L2100(), 1, by = king); king.attack(player) }
    }

    fun kingDied(player: Player, king: NPC) {
        val run = current(player) ?: return
        FremennikIsles.setStage(player, DECAPITATE)
        run.corpse = addScenery(CORPSE, run.local(CORPSE_SPOT), 0, 10)
        run.king = null
    }

    fun decapitate(player: Player, node: Scenery) {
        val run = current(player) ?: return
        if (inInventory(player, Items.DECAPITATED_HEAD_10842)) { sendMessage(player, "You already have the Troll King's head."); return }
        if (freeSlots(player) == 0) { sendMessage(player, "You don't have enough room in your inventory."); return }
        lock(player, 3)
        animate(player, 5776)
        runTask(player, 2) {
            addItem(player, Items.DECAPITATED_HEAD_10842)
            replaceScenery(node, CORPSE_HEADLESS, -1)
            FremennikIsles.setStage(player, HEAD)
            sendMessage(player, "You decapitate the Troll King.")
        }
        run.corpse = node
    }

    object KillCounter : EventHook<NPCKillEvent> {
        override fun process(entity: Entity, event: NPCKillEvent) {
            val player = entity as? Player ?: return
            current(player) ?: return
            if (event.npc.id !in 5521..5528 || FremennikIsles.stage(player) != KILL_KING) return
            val n = trolls(player) + 1
            setAttribute(player, ATTR_TROLLS, n)
            if (n == TROLLS_NEEDED) IslesLines.say(player, IslesScript.L2097())
        }
    }

    /** Every copy of the caves: a death here costs nothing; leaving by any road ends the visit. */
    object CaveZone : MapZone("ice troll caves", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON) {
        override fun death(e: Entity, killer: Entity?): Boolean {
            val player = e as? Player ?: return false
            if (current(player)?.raid != true) return false
            end(player, false)
            player.fullRestore()
            player.properties.teleportLocation = SAFE_DEATH
            sendMessage(player, "The militia carry you back to Neitiznot. You have lost nothing.")
            return true
        }

        override fun leave(e: Entity, logout: Boolean): Boolean {
            val player = e as? Player ?: return true
            val run = current(player) ?: return true
            if (!logout) runTask(player, 1) { if (current(player) === run && player.location.regionId != run.base.regionId) end(player, false) }
            return true
        }
    }
}

/** The Ice Troll King: club, thrown rocks, ice; knocks back whoever prays against melee. */
class IceTrollKingBehavior : NPCBehavior(TrollCave.KING) {
    private val attacks = MultiSwingHandler(true,
        SwitchAttack(CombatStyle.MELEE.swingHandler, Animation(5374, Priority.HIGH)),
        SwitchAttack(CombatStyle.RANGE.swingHandler, Animation(5374, Priority.HIGH), null, null, Projectile.create(null as Entity?, null, 276, 40, 30, 50, 50, 14, 255)),
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Animation(5374, Priority.HIGH), null, Graphics(369)))

    private fun owner(self: NPC): Player? = Repository.getPlayerByName(getAttribute(self, "fremisles:owner", ""))

    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler = attacks

    override fun tick(self: NPC): Boolean {
        val player = owner(self)
        if (player == null || !player.isActive || TrollCave.current(player) == null) { self.clear(); return true }
        return true
    }

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        val player = owner(self)
        return attacker === player
    }

    override fun onCreation(self: NPC) {
        self.properties.attackSpeed = 4
    }

    /**
     * 2009's maxima: 20 with his club, 11 with ice, 7 with a rock (2 against the round shield), and a special blow of
     * up to 25 that throws the player back across the lair. Protect from Magic or from Missiles turns the special
     * aside; Protect from Melee draws it every time and takes its full force. His ice holds the player where they stand.
     */
    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        val player = victim as? Player ?: return
        val prayer = player.prayer
        if (state.style == CombatStyle.MELEE) {
            val meleePrayer = prayer.get(PrayerType.PROTECT_FROM_MELEE)
            if (meleePrayer || core.tools.RandomFunction.random(5) == 0) {
                if (prayer.get(PrayerType.PROTECT_FROM_MAGIC) || prayer.get(PrayerType.PROTECT_FROM_MISSILES)) { state.estimatedHit = 0; return }
                state.estimatedHit = core.tools.RandomFunction.random(if (meleePrayer) 26 else 17)
                knockBack(self, player)
                return
            }
        }
        val max = when (state.style) {
            CombatStyle.RANGE -> if (inEquipment(player, Items.FREMENNIK_ROUND_SHIELD_10826)) 2 else 7
            CombatStyle.MAGIC -> 11
            else -> 20
        }
        if (state.estimatedHit > max) state.estimatedHit = max
        if (state.style == CombatStyle.MAGIC && !prayer.get(PrayerType.PROTECT_FROM_MAGIC) && !hasTimerActive(player, "frozen") && !hasTimerActive(player, "frozen:immunity"))
            registerTimer(player, spawnTimer("frozen", 8, true))
    }

    /** Up to three tiles straight away from the King, stopping at the cave wall. */
    private fun knockBack(self: NPC, player: Player) {
        val dx = (player.location.x - self.location.x).coerceIn(-1, 1)
        val dy = (player.location.y - self.location.y).coerceIn(-1, 1)
        if (dx == 0 && dy == 0) return
        var to = player.location
        for (i in 1..3) {
            val next = player.location.transform(dx * i, dy * i, 0)
            if (!core.game.world.map.RegionManager.isTeleportPermitted(next)) break
            to = next
        }
        if (to == player.location) return
        player.walkingQueue.reset()
        forceMove(player, player.location, to, 0, 20, null, 1157)
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = owner(self) ?: killer as? Player ?: return
        TrollCave.kingDied(player, self)
    }
}

/** The frenzied trolls' rocks: the round shield turns them, from 6 to 2 at most (2009). */
class CaveTrollBehavior : NPCBehavior(5523, 5527) {
    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        val player = victim as? Player ?: return
        if (state.style == CombatStyle.RANGE && inEquipment(player, Items.FREMENNIK_ROUND_SHIELD_10826) && state.estimatedHit > 2) state.estimatedHit = 2
    }
}

/**
 * The Burgher's honour guards in the caves (5517): level 115 (the cache's own level; its config gives 10 hitpoints),
 * they stand their ground and take on any ice troll that comes within six tiles, in a raid's copy or the caves after.
 */
class MilitiaBehavior : NPCBehavior(TrollCave.MILITIA) {
    private val TROLL_IDS = (5521..5528).toList().toIntArray()

    override fun onCreation(self: NPC) {
        for (skill in intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE)) self.skills.setStaticLevel(skill, 90)
        self.skills.setStaticLevel(Skills.HITPOINTS, 115)
        self.skills.lifepoints = 115
        self.isAggressive = false
        self.properties.attackAnimation = Animation(390, Priority.HIGH)
        self.properties.defenceAnimation = Animation(388, Priority.HIGH)
        self.properties.deathAnimation = Animation(836, Priority.HIGH)
    }

    override fun tick(self: NPC): Boolean {
        if (getWorldTicks() % 3 == 0 && !self.inCombat())
            findLocalNPCs(self, TROLL_IDS, 6).firstOrNull { it.isActive && !it.isInvisible }?.let { self.attack(it) }
        return true
    }
}
