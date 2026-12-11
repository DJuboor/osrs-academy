package content.quest.wanted

import content.data.Quests
import content.quest.wanted.Wanted.Companion.ATTR_CALLED
import content.quest.wanted.Wanted.Companion.ATTR_CLUE
import content.quest.wanted.Wanted.Companion.ATTR_DAQ
import content.quest.wanted.Wanted.Companion.ATTR_KILLS
import content.quest.wanted.Wanted.Companion.ATTR_SCANS
import content.quest.wanted.Wanted.Companion.ATTR_TARGET
import content.quest.wanted.Wanted.Companion.ATTR_USED
import content.quest.wanted.Wanted.Companion.COMMORB
import content.quest.wanted.Wanted.Companion.HAT
import core.api.*
import core.game.component.Component
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.diary.DiaryLevel
import core.game.event.EventHook
import core.game.event.NPCKillEvent
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.diary.DiaryType
import core.game.shops.Shops
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.ZoneRestriction
import core.game.world.update.flag.context.Graphics
import core.tools.END_DIALOGUE
import org.rs09.consts.Components
import org.rs09.consts.NPCs

/** The Commorb's three options, and Lord Daquarius (nobody else talks for him). */
class WantedListeners : InteractionListener {
    override fun defineListeners() {
        on(COMMORB, IntType.ITEM, "scan") { player, _ -> WantedHunt.scan(player); return@on true }
        on(COMMORB, IntType.ITEM, "contact") { player, _ -> WantedRules.contact(player); return@on true }
        on(COMMORB, IntType.ITEM, "playback") { player, _ -> WantedRules.playback(player); return@on true }
        on(NPCs.LORD_DAQUARIUS_200, IntType.NPC, "talk-to") { player, node -> WantedRules.daquarius(player, node as NPC); return@on true }
        registerMapZone(CanifisRoad, ZoneBorders(3457, 3464, 3520, 3521))
    }

    /** The roads into Canifis, where Savant calls once the mage has pointed east. */
    object CanifisRoad : MapZone("wanted canifis road", true) {
        override fun configure() {}
        override fun enter(e: Entity): Boolean {
            if (e is Player && Wanted.stage(e) == Wanted.HUNT && !getAttribute(e, ATTR_CALLED, false))
                runTask(e, 1) { WantedRules.approachCanifis(e) }
            return true
        }
    }
}

/** Kills: White Knight reputation, the Black Knight before Lord Daquarius, the summoned knight, and Solus. */
class WantedLogin : LoginListener {
    override fun login(player: Player) { player.hook(Event.NPCKilled, WantedKills) }
}

object WantedKills : EventHook<NPCKillEvent> {
    override fun process(entity: Entity, event: NPCKillEvent) {
        val player = entity as? Player ?: return
        val npc = event.npc
        val name = npc.name ?: ""
        if (isQuestComplete(player, Quests.RECRUITMENT_DRIVE)) {
            if (name.equals("Black Knight", true)) {
                setAttribute(player, ATTR_KILLS, Wanted.kills(player) + 1)
                finishTask(player, DiaryType.FALADOR, DiaryLevel.MEDIUM, 3) // Increase your reputation with the White Knights
                val rank = Wanted.rank(player)
                if (Wanted.kills(player) == Wanted.RANKS[rank].first && rank > 0)
                    sendMessage(player, "Your White Knight rank is now ${Wanted.rankName(player)}.")
            } else if (name.equals("White Knight", true) && Wanted.kills(player) > 0) {
                setAttribute(player, ATTR_KILLS, Wanted.kills(player) - 1)
            }
        }
        when {
            npc.id == NPCs.BLACK_KNIGHT_2777 && getAttribute(npc, WantedHunt.ATTR_OWNER, "") == player.username -> WantedHunt.knightDone(player)
            npc.id == NPCs.SOLUS_DELLAGAR_2780 && getAttribute(npc, WantedHunt.ATTR_OWNER, "") == player.username -> WantedHunt.solusDefeated(player, npc)
            name.equals("Black Knight", true) && Wanted.stage(player) == Wanted.INVESTIGATE && getAttribute(player, ATTR_DAQ, 0) == 1 &&
                    Wanted.BLACK_KNIGHTS_BASE.insideBorder(player) && findLocalNPC(player, NPCs.LORD_DAQUARIUS_200) != null -> {
                setAttribute(player, ATTR_DAQ, 2)
                val daq = findLocalNPC(player, NPCs.LORD_DAQUARIUS_200)
                runTask(player, 2) { WantedRules.scene(player, daq, WantedRules.Scene(), WantedScript.L820()) }
            }
        }
    }
}

/** The hunt: scanning, Solus's appearances and what he does, and the last fight in a copy of the essence mine. */
object WantedHunt {
    const val ATTR_OWNER = "wanted:owner"
    private const val ATTR_RUN = "wanted:run"
    private const val LOGOUT = "wanted"
    const val SCAN_ANIM = 2721
    const val SCAN_GFX = 454
    const val SOLUS_TELEPORT_GFX = 455
    private val CAMELOT = Location(2757, 3477, 0)
    private val FALADOR = Location(2971, 3340, 0)       // the White Knights' Castle, where Saradomin's favoured wake
    private val AUBURY = Location(3253, 3401, 0)
    private const val MINE_REGION = 11595
    private val MINE_ARRIVE = intArrayOf(31, 32)          // 2911,4832: the first of the essence teleport's tiles
    private val MINE_SOLUS = intArrayOf(31, 37)

    fun scan(player: Player) {
        animate(player, SCAN_ANIM)
        player.graphics(Graphics(SCAN_GFX))
        if (Wanted.stage(player) != Wanted.HUNT || !getAttribute(player, ATTR_CALLED, false)) { WantedRules.failedScan(player); return }
        val n = Wanted.scans(player)
        val place = Place.values()[getAttribute(player, ATTR_TARGET, 0)]
        if (n >= 6 || !place.contains(player) || getAttribute<NPC?>(player, "wanted:knight", null)?.isActive == true) { WantedRules.failedScan(player); return }
        lock(player, 2)
        runTask(player, 2) { appear(player, n) }
    }

    /** Solus shows himself at the n-th place (0-based) and the transcript's scene for it plays. */
    private fun appear(player: Player, n: Int) {
        val solus = NPC.create(NPCs.SOLUS_DELLAGAR_2750, nextTo(player, 2))
        solus.isWalks = false
        solus.isRespawn = false
        solus.init()
        solus.graphics(Graphics(SOLUS_TELEPORT_GFX))
        solus.faceTemporary(player, 3)
        face(player, solus, 3)
        val scene = WantedRules.Scene(solus)
        scene.after = { p -> for (x in listOf(scene.solus) + scene.extra) if (x != null && x.isActive && x.id != NPCs.BLACK_KNIGHT_2777) x.clear(); setAttribute(p, ATTR_SCANS, maxOf(Wanted.scans(p), minOf(n + 1, 5))) }
        when (n) {
            0 -> { drawClue(player); WantedRules.scene(player, null, scene, WantedScript.L999()) }
            1 -> { setClue(player, Clue.BLUE_CAPE); WantedRules.scene(player, null, scene, WantedScript.L1174()) }
            2 -> WantedRules.scene(player, null, scene, WantedScript.L1196())
            3 -> { setClue(player, Clue.BONE_SPEAR); WantedRules.scene(player, null, scene, WantedScript.L1210()) }
            4 -> {
                val woman = NPC.create(NPCs.WOMAN_2776, nextTo(player, -2))
                woman.isWalks = false; woman.isRespawn = false; woman.init()
                scene.extra.add(woman)
                WantedRules.scene(player, null, scene, WantedScript.L1244())
            }
            5 -> {
                scene.after = { _ -> if (scene.solus?.isActive == true) scene.solus!!.clear() }
                WantedRules.scene(player, null, scene, WantedScript.L1272())
            }
        }
    }

    private fun nextTo(player: Player, dx: Int): Location {
        val l = player.location.transform(dx, 0, 0)
        return if (core.game.world.map.RegionManager.isTeleportPermitted(l)) l else player.location.transform(0, dx, 0)
    }

    /** A random clue, never twice at the same place. */
    fun drawClue(player: Player) {
        val used = getAttribute(player, ATTR_USED, 0)
        val pool = Clue.RANDOM.filter { used and (1 shl it.place.ordinal) == 0 }.ifEmpty { Clue.RANDOM }
        val c = pool.random()
        setAttribute(player, ATTR_USED, used or (1 shl c.place.ordinal))
        setClue(player, c)
    }

    fun setClue(player: Player, c: Clue) {
        setAttribute(player, ATTR_CLUE, c.ordinal)
        setAttribute(player, ATTR_TARGET, c.place.ordinal)
    }

    /** The Canifis scan's per-item branches: the item box and Savant's reading of it. */
    fun clueBranches(): List<N> = WantedScript.L999().filterIsInstance<C>()

    fun solusVanishes(scene: WantedRules.Scene?) {
        val s = scene?.solus ?: return
        s.graphics(Graphics(SOLUS_TELEPORT_GFX))
        GameWorld.Pulser.submit(object : Pulse(2) { override fun pulse(): Boolean { if (s.isActive) s.clear(); return true } })
    }

    fun toCamelot(player: Player, scene: WantedRules.Scene?) {
        scene?.solus?.let { animate(it, 1818); it.graphics(Graphics(343)) } // teleport other
        player.graphics(Graphics(342))
        teleport(player, CAMELOT)
        solusVanishes(scene)
    }

    fun blackout(player: Player, scene: WantedRules.Scene?) {
        player.interfaceManager.openOverlay(Component(Components.FADE_TO_BLACK_120))
        solusVanishes(scene)
        runTask(player, 6) {
            player.interfaceManager.closeOverlay()
            player.interfaceManager.openOverlay(Component(Components.FADE_FROM_BLACK_170))
        }
    }

    /** Flames of Zamorak at the fourth place: most of what the player has left, typeless, never fatal. */
    fun flames(player: Player, scene: WantedRules.Scene?) {
        scene?.solus?.let { animate(it, 811) }
        player.graphics(Graphics(78))
        val hp = player.skills.lifepoints
        val dmg = minOf((hp * 0.97).toInt(), hp - 1)
        if (dmg > 0) impact(player, dmg)
    }

    fun wakeInFalador(player: Player, scene: WantedRules.Scene?) {
        scene?.solus?.let { if (it.isActive) it.clear() }
        teleport(player, FALADOR)
    }

    fun stunAndEscape(player: Player, scene: WantedRules.Scene?) {
        player.graphics(Graphics(80, 96))
        animate(player, 848)
        lock(player, 4)
        solusVanishes(scene)
    }

    /** Solus's parting gift at the sixth place: a level 32 Black Knight that fights the player. */
    fun summonKnight(player: Player, scene: WantedRules.Scene?) {
        val knight = NPC.create(NPCs.BLACK_KNIGHT_2777, nextTo(player, 1))
        knight.isRespawn = false
        knight.init()
        setAttribute(knight, ATTR_OWNER, player.username)
        scene?.extra?.add(knight)
        setAttribute(player, "wanted:knight", knight)
        solusVanishes(scene)
        runTask(knight, 1) { knight.attack(player) }
        // running away is allowed: once the player is well away (or a few minutes pass) the knight goes and Savant reads the scan
        GameWorld.Pulser.submit(object : Pulse(5) {
            var ticks = 0
            override fun pulse(): Boolean {
                ticks += 5
                if (!knight.isActive) return true
                if (!player.isActive || player.location.getDistance(knight.location) > 20 || ticks > 300) {
                    knight.clear()
                    if (player.isActive) knightDone(player)
                    return true
                }
                return false
            }
        })
    }

    fun knightDone(player: Player) {
        removeAttribute(player, "wanted:knight")
        if (Wanted.stage(player) != Wanted.HUNT || Wanted.scans(player) >= 6) return
        setAttribute(player, ATTR_SCANS, 6)
        setClue(player, Clue.ESSENCE)
        runTask(player, 2) { WantedRules.scene(player, null, WantedRules.Scene(), WantedScript.L1281()) }
    }

    class Run(val region: DynamicRegion) {
        val base: Location = region.baseLocation
        val npcs = ArrayList<NPC>()
        fun at(t: IntArray): Location = base.transform(t[0], t[1], 0)
    }

    private var zoneConfigured = false

    /** An essence teleport with Solus run to ground there: Savant closes the mine and the last scene plays in a copy. */
    @JvmStatic fun essenceTeleport(player: Player): Boolean {
        if (Wanted.stage(player) != Wanted.HUNT || Wanted.scans(player) < 6 || !WantedRules.hasOrb(player)) return false
        close(player)
        val region = DynamicRegion.create(MINE_REGION)
        if (!zoneConfigured) { ZoneBuilder.configure(MineZone); zoneConfigured = true }
        MineZone.registerRegion(region.id)
        region.toggleMulticombat()
        val run = Run(region)
        setAttribute(player, ATTR_RUN, run)
        registerLogoutListener(player, LOGOUT) { p -> close(p); p.location = AUBURY }
        teleport(player, run.at(MINE_ARRIVE))
        val solus = NPC.create(NPCs.SOLUS_DELLAGAR_2750, run.at(MINE_SOLUS))
        solus.isWalks = false; solus.isRespawn = false; solus.init()
        run.npcs.add(solus)
        val scene = WantedRules.Scene(solus)
        scene.after = { p -> fight(p, run, solus) }
        runTask(player, 3) { face(player, solus, 3); WantedRules.scene(player, null, scene, WantedScript.L1291()) }
        return true
    }

    fun rangers(player: Player, scene: WantedRules.Scene?) {
        val s = scene?.solus ?: return
        val run = getAttribute<Run?>(player, ATTR_RUN, null)
        for (i in 0 until 15) {
            val angle = i * (2 * Math.PI / 15)
            val l = s.location.transform((Math.cos(angle) * 4).toInt(), (Math.sin(angle) * 4).toInt(), 0)
            val r = NPC.create(NPCs.RANGER_2779, l)
            r.isWalks = false; r.isRespawn = false; r.init()
            r.graphics(Graphics(SOLUS_TELEPORT_GFX))
            r.faceTemporary(s, 5)
            scene.extra.add(r)
            run?.npcs?.add(r)
        }
    }

    fun barrage(player: Player, scene: WantedRules.Scene?) {
        val s = scene?.solus ?: return
        animate(s, 1979)
        val rangers = scene.extra.filter { it.id == NPCs.RANGER_2779 }
        for (r in rangers) {
            r.graphics(Graphics(369))
            runWorldTask(2) { animate(r, 836) }
            runWorldTask(4) { if (r.isActive) r.clear() }
        }
    }

    /** After the rangers fall: the weakened Solus fights. */
    private fun fight(player: Player, run: Run, cutscene: NPC) {
        val at = cutscene.location
        if (cutscene.isActive) cutscene.clear()
        val solus = NPC.create(NPCs.SOLUS_DELLAGAR_2780, at)
        solus.isRespawn = false
        solus.init()
        setAttribute(solus, ATTR_OWNER, player.username)
        run.npcs.add(solus)
        runTask(solus, 1) { solus.attack(player) }
    }

    /** Solus falls: his hat (lost with a full pack, as in 2009: Savant sends a duplicate), Savant's word, and out. */
    fun solusDefeated(player: Player, npc: NPC) {
        if (freeSlots(player) > 0) addItem(player, HAT) else sendMessage(player, "You have no room for Solus's hat.")
        Wanted.setStage(player, Wanted.DEFEATED)
        val scene = WantedRules.Scene()
        scene.after = { p -> close(p); teleport(p, Location(2911, 4832, 0)) }
        runTask(player, 3) { WantedRules.scene(player, null, scene, WantedScript.L1312()) }
    }

    fun close(player: Player) {
        val run = getAttribute<Run?>(player, ATTR_RUN, null) ?: return
        removeAttribute(player, ATTR_RUN)
        clearLogoutListener(player, LOGOUT)
        for (n in run.npcs) if (n.isActive) n.clear()
        MineZone.unregisterRegion(run.region.id)
    }

    /** The copy of the essence mine: a death here is safe (back to Aubury, nothing lost, the hunt still at its end). */
    object MineZone : MapZone("wanted essence mine", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON) {
        override fun configure() {}
        override fun death(e: Entity, killer: Entity?): Boolean {
            val player = e as? Player ?: return false
            if (getAttribute<Run?>(player, ATTR_RUN, null) == null) return false
            player.fullRestore()
            close(player)
            teleport(player, AUBURY)
            sendMessage(player, "Savant pulls you out of the mine just in time.")
            return true
        }

        override fun leave(e: Entity, logout: Boolean): Boolean {
            val player = e as? Player ?: return true
            if (!logout) runTask(player, 1) {
                val run = getAttribute<Run?>(player, ATTR_RUN, null)
                if (run != null && player.location.regionId != run.region.id) close(player)
            }
            return true
        }
    }
}

/**
 * The White Knight armoury: Sir Vyvin sells White equipment by rank (Black Knights killed) to anyone who finished
 * Wanted!. Sir Vyvin's own lines for this are not in any local source
 * (Transcript:Sir Vyvin was not fetchable); his greeting is his existing one, the rest says what Sir Amik says he does.
 */
object WantedArmoury {
    const val SHOP_ID = 290
    /** Item -> the rank (index in [Wanted.RANKS]) that may buy it. */
    val RANK_OF: Map<Int, Int> = mapOf(
        6615 to 1, 6625 to 1,
        6591 to 2, 6605 to 2,
        6621 to 3, 6627 to 3, 6631 to 3,
        6601 to 4, 6603 to 4, 6607 to 4,
        6623 to 5, 6617 to 5, 6633 to 5, 6619 to 5, 6629 to 5,
        6609 to 6, 6599 to 6, 6611 to 6, 6613 to 6, 6589 to 6, 6587 to 6,
    )

    fun talk(player: Player, npc: NPC?): Boolean {
        if (!Wanted.armouryOpen(player)) return false
        openDialogue(player, VyvinDialogue(), npc ?: return false)
        return true
    }

    fun openShop(player: Player) {
        val rank = Wanted.rank(player)
        Shops.shopsById[SHOP_ID]?.openFor(player) { _, item -> if ((RANK_OF[item.id] ?: 99) <= rank) item else null }
    }

    class VyvinDialogue : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            val p = player!!
            when (stage) {
                0 -> { player(FacialExpression.HALF_GUILTY, "Hello."); stage++ }
                1 -> { npc(FacialExpression.HALF_GUILTY, "Greetings traveller."); stage++ }
                2 -> { options("Can I buy some White Knight equipment?", "Goodbye."); stage++ }
                3 -> when (buttonID) {
                    1 -> {
                        if (Wanted.rank(p) == 0) {
                            npc("Your White Knight rank is Unrated: you have killed ${Wanted.kills(p)} Black Knights.", "Come back when you have killed ${Wanted.RANKS[1].first}.")
                            stage = END_DIALOGUE
                        } else {
                            npc("Your White Knight rank is ${Wanted.rankName(p)}: you have killed ${Wanted.kills(p)} Black Knights.", "Here is what I may sell you.")
                            stage = 10
                        }
                    }
                    else -> { player("Goodbye."); stage = END_DIALOGUE }
                }
                10 -> { end(); WantedArmoury.openShop(p) }
                else -> end()
            }
        }
    }
}
