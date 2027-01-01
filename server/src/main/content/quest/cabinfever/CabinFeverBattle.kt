package content.quest.cabinfever

import content.data.Quests
import content.quest.cabinfever.CabinFeverShip.rx
import content.quest.cabinfever.CabinFeverShip.ry
import core.api.*
import core.api.utils.CameraShakeType
import core.game.activity.Cutscene
import core.game.component.Component
import core.game.dialogue.FacialExpression
import core.game.node.entity.Entity
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.ZoneRestriction
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction
import org.rs09.consts.Components

/**
 * The sea battle: the Adventurous and the enemy ship side by side in region 7243 (1792,4800), copied for each player
 * who sails (rule M3), so the enemy crew, the restocking hold and the cannon fire are that player's alone. The ships'
 * own states live in the player's varbits and survive leaving; the copy, its pirates and the ship's tools do not.
 *
 * Tiles are region-local (see [CabinFeverShip]); every one was checked against the cache's clipping map: the decks
 * are plane 1, the holds plane 0, the sail platforms plane 2 (the Adventurous's at x 24-25 y 30, the enemy's at 31,35).
 */
object CabinFeverBattle {
    const val REGION = 7243
    const val ATTR_RUN = "cabinfever:run"
    const val ATTR_OWNER = "cabinfever:owner"
    const val LOGOUT = "cabinfever"
    const val ATTR_WHERE = "cabinfever:where"
    const val MUSIC_CABIN_FEVER = 545
    const val MUSIC_IN_THE_BRINE = 530

    const val BILL = 3158
    const val GULL = 3197
    val PIRATES = (3187..3196).toList().toIntArray()

    /** On the Adventurous at Port Phasmatys, by the gangplank; and the dock beside it. */
    val PORT_DECK: Location = Location.create(3712, 3496, 1)
    val PORT_DOCK: Location = Location.create(3709, 3496, 0)

    // region-local tiles
    val ARRIVE = intArrayOf(22, 34, 1)
    val BILL_SPOT = intArrayOf(22, 36, 1)
    val OWN_CANNON = intArrayOf(24, 33, 1)
    val ENEMY_CANNON = intArrayOf(30, 32, 1)
    val ENEMY_KEG = intArrayOf(30, 31, 1)
    val FUSE_END = intArrayOf(32, 31, 1)
    val OWN_SAIL_TOP = intArrayOf(25, 30, 2)
    val ENEMY_SAIL_TOP = intArrayOf(31, 35, 2)
    val OWN_NET_FOOT = intArrayOf(24, 32, 1)
    val ENEMY_NET_FOOT = intArrayOf(32, 34, 1)
    val LAND_ON_ENEMY = intArrayOf(32, 33, 1)
    val LAND_ON_OWN = intArrayOf(23, 33, 1)
    val ROPE_SPOT = intArrayOf(31, 27, 1)
    val TINDERBOX_SPOT = intArrayOf(22, 25, 0)

    /** The enemy crew: the OSRS spawns of FEVER_PIRATE_ENEMY_02..10, which are 3188..3196 in this cache. */
    val CREW = listOf(
        3188 to intArrayOf(31, 31, 0), 3189 to intArrayOf(32, 34, 0), 3190 to intArrayOf(33, 36, 0),
        3191 to intArrayOf(31, 33, 1), 3192 to intArrayOf(33, 30, 1), 3193 to intArrayOf(31, 27, 1),
        3194 to intArrayOf(33, 27, 1), 3195 to intArrayOf(30, 35, 1), 3196 to intArrayOf(33, 36, 1),
    )
    val GULLS = listOf(intArrayOf(15, 36, 1), intArrayOf(17, 39, 1), intArrayOf(26, 19, 1), intArrayOf(27, 44, 1), intArrayOf(38, 17, 1), intArrayOf(39, 20, 1))

    class Run(val region: DynamicRegion) {
        val base: Location = region.baseLocation
        val npcs = ArrayList<NPC>()
        var bill: NPC? = null
        var over = false
        fun at(t: IntArray): Location = base.transform(t[0], t[1], t[2])
        fun at(x: Int, y: Int, z: Int): Location = base.transform(x, y, z)
        fun contains(l: Location) = l.regionId == region.id
    }

    fun current(player: Player): Run? = getAttribute<Run?>(player, ATTR_RUN, null)

    private var zoneConfigured = false

    /** "Let's go Cap'n!": fade out on the dock, and come up on the Adventurous at sea. */
    fun sail(player: Player) {
        lock(player, 10)
        player.interfaceManager.openOverlay(Component(Components.FADE_TO_BLACK_120))
        runTask(player, 5) {
            val first = CabinFever.stage(player) < CabinFever.SAILED
            val run = open(player)
            teleport(player, run.at(ARRIVE))
            player.musicPlayer.unlock(MUSIC_CABIN_FEVER)
            removeAttribute(player, CabinFever.ATTR_RAN_AWAY)
            if (first) {
                CabinFever.setStage(player, CabinFever.SAILED)
                CabinFeverShip.resetForFirstSailing(player)
                runTask(player, 2) { SailingCutscene(player, run).start(false) }
            } else {
                CabinFeverShip.restock(player)
                runTask(player, 2) {
                    player.interfaceManager.closeOverlay()
                    player.interfaceManager.openOverlay(Component(Components.FADE_FROM_BLACK_170))
                    unlock(player)
                    run.bill?.let { DialogueLabellerOpen.open(player, BillBackAtSeaDialogue(), it) }
                }
            }
        }
    }

    private fun open(player: Player): Run {
        close(player)
        val region = DynamicRegion.create(REGION)
        if (!zoneConfigured) { ZoneBuilder.configure(BattleZone); zoneConfigured = true }
        BattleZone.registerRegion(region.id)
        region.toggleMulticombat()
        region.setMusicId(MUSIC_CABIN_FEVER)
        val run = Run(region)
        setAttribute(player, ATTR_RUN, run)
        registerLogoutListener(player, LOGOUT) { p -> close(p); p.location = PORT_DECK }

        val bill = NPC.create(BILL, run.at(BILL_SPOT))
        bill.isWalks = false
        bill.isNeverWalks = true
        bill.direction = Direction.SOUTH
        bill.init()
        setAttribute(bill, ATTR_OWNER, player.username)
        run.bill = bill
        run.npcs.add(bill)
        for ((id, t) in CREW) {
            val npc = NPC.create(id, run.at(t))
            npc.isRespawn = true
            npc.isAggressive = true
            npc.isWalks = true
            npc.walkRadius = 3
            npc.init()
            setAttribute(npc, ATTR_OWNER, player.username)
            run.npcs.add(npc)
        }
        for (t in GULLS) {
            val gull = NPC.create(GULL, run.at(t))
            gull.isWalks = true
            gull.walkRadius = 4
            gull.init()
            run.npcs.add(gull)
        }
        // the spare rope on the enemy deck and the tinderbox in the hold come back when taken
        GameWorld.Pulser.submit(object : Pulse(10) {
            override fun pulse(): Boolean {
                if (run.over || current(player) !== run || !player.isActive) return true
                for ((id, t) in arrayOf(CabinFeverItems.SHIP_ROPE to ROPE_SPOT, CabinFeverItems.SHIP_TINDERBOX to TINDERBOX_SPOT)) {
                    val l = run.at(t)
                    if (GroundItemManager.get(id, l, player) == null) GroundItemManager.create(Item(id), l, player)
                }
                return false
            }
        }.also { it.pulse() })
        return run
    }

    /** Ends the copy: its people go, and so do the ship's tools and any plunder not yet stored. */
    fun close(player: Player) {
        val run = current(player) ?: return
        run.over = true
        removeAttribute(player, ATTR_RUN)
        removeAttribute(player, ATTR_WHERE)
        clearLogoutListener(player, LOGOUT)
        for (npc in run.npcs) if (npc.isActive) npc.clear()
        run.npcs.clear()
        BattleZone.unregisterRegion(run.region.id)
        CabinFever.stripShipItems(player)
    }

    /** Bill's Return-Home, a death aboard, or a teleport away: back to port, where he waits. */
    fun backToPort(player: Player, message: String? = "You return to port.") {
        close(player)
        setAttribute(player, CabinFever.ATTR_RAN_AWAY, true)
        teleport(player, PORT_DECK)
        if (message != null) sendDialogue(player, message)
    }

    /** "No, I need to go back now.": the screen fades and the Adventurous is back at Port Phasmatys. */
    fun backToPortFaded(player: Player) {
        lock(player, 8)
        player.interfaceManager.openOverlay(Component(Components.FADE_TO_BLACK_120))
        runTask(player, 5) {
            backToPort(player)
            player.interfaceManager.closeOverlay()
            player.interfaceManager.openOverlay(Component(Components.FADE_FROM_BLACK_170))
            unlock(player)
        }
    }

    // ---- moving about the two ships ----

    private fun ownSide(l: Location) = rx(l) <= 27

    fun where(l: Location) = (if (ownSide(l)) 0 else 3) + minOf(l.z, 2) + 1

    fun climbNet(player: Player, net: Location) {
        val run = current(player) ?: return
        animate(player, CabinFeverShip.ANIM_CLIMB)
        sendMessage(player, "You climb up the net.")
        val top = if (ownSide(net)) OWN_SAIL_TOP else ENEMY_SAIL_TOP
        runTask(player, 1) { teleport(player, run.at(top)) }
    }

    fun climbDownNet(player: Player, net: Location) {
        val run = current(player)
        animate(player, 827)
        val foot = if (ownSide(net)) OWN_NET_FOOT else ENEMY_NET_FOOT
        runTask(player, 1) { teleport(player, run?.at(foot) ?: net.transform(0, 1, -1)) }
    }

    /** A rope on the hoisted sail: across to the other ship, by air or, failing that, by sea. */
    fun swing(player: Player, rope: Int) {
        val run = current(player) ?: return
        if (player.location.z != 2) return
        if (!removeItem(player, Item(rope, 1))) return
        val toEnemy = ownSide(player.location)
        lock(player, 5)
        sendMessage(player, "You attach a rope to the sails.")
        setVarbit(player, CabinFeverShip.VB_SWING, 1)
        animate(player, CabinFeverShip.ANIM_SWING)
        val fall = CabinFeverShip.swingFails(player)
        runTask(player, 2) {
            setVarbit(player, CabinFeverShip.VB_SWING, 0)
            if (current(player) !== run) return@runTask
            val land = run.at(if (toEnemy) LAND_ON_ENEMY else LAND_ON_OWN)
            if (fall) {
                sendGraphics(Graphics(CabinFeverShip.GFX_SPLASH), player.location.transform(if (toEnemy) 3 else -3, 0, -2))
                animate(player, CabinFeverShip.ANIM_SWIM)
                CabinFeverShip.fellIn(player)
            } else {
                sendMessage(player, "You make it across ok!")
                sendMessage(player, "The rope falls off the mast! Clearly your knots are sub-sailor standard.")
            }
            teleport(player, land)
            unlock(player)
        }
    }

    // ---- the enemy's keg ----

    fun burnFuse(player: Player) {
        val run = current(player) ?: return
        sendGraphics(Graphics(CabinFeverShip.GFX_FUSE_LIT), run.at(FUSE_END))
        // on the world's clock, not the player's: a player's own task is dropped by their next click or step, and the
        // fuse then burned without ever reaching the keg
        fun later(task: () -> Unit) = submitWorldPulse(object : core.game.system.task.Pulse(2) { override fun pulse(): Boolean { task(); return true } })
        later {
            if (current(player) !== run) return@later
            sendGraphics(Graphics(CabinFeverShip.GFX_KEG_LIT), run.at(ENEMY_KEG))
            later {
                if (current(player) !== run) return@later
                sendGraphics(Graphics(CabinFeverShip.GFX_KEG_BLOWS), run.at(ENEMY_KEG))
                sendGraphics(Graphics(CabinFeverShip.GFX_EXPLOSION), run.at(ENEMY_CANNON))
                CabinFeverShip.kegBlows(player)
            }
        }
    }

    fun restockLater(player: Player, stash: CabinFeverShip.Stash) {
        val run = current(player) ?: return
        // the world's pulse: a task on the player was replaced by their next walk or click, and the stash never came back
        submitWorldPulse(object : Pulse(stash.respawnTicks) {
            override fun pulse(): Boolean { if (current(player) === run) CabinFeverShip.restockStash(player, stash); return true }
        })
    }

    // ---- the Adventurous's cannon ----

    /** A pirate of the copy's crew standing on the enemy deck in the cannon's line: local x 30 to 34, y 32 to 35. */
    fun crewInFront(player: Player): NPC? {
        val run = current(player) ?: return null
        return run.npcs.firstOrNull { it.id in PIRATES && it.isActive && !it.isInvisible && it.skills.lifepoints > 0 &&
            it.location.z == 1 && rx(it.location) in 30..34 && ry(it.location) in 32..35 }
    }

    fun fire(player: Player) {
        val run = current(player) ?: return
        val target = crewInFront(player)
        val cannon = run.at(OWN_CANNON)
        val shot = CabinFeverShip.fire(player, target != null)
        when (shot) {
            CabinFeverShip.Shot.NONE -> {}
            CabinFeverShip.Shot.BURST -> sendGraphics(Graphics(CabinFeverShip.GFX_EXPLOSION), cannon)
            else -> {
                sendGraphics(Graphics(CabinFeverShip.GFX_EXPLOSION), cannon.transform(1, 0, 0))
                val crew = shot == CabinFeverShip.Shot.CREW || shot == CabinFeverShip.Shot.CREW_MISSED
                val dest = if (crew) (target?.location ?: run.at(32, 33, 1)) else run.at(30, 33, 0)
                Projectile.create(cannon.transform(1, 0, 0), dest, if (crew) CabinFeverShip.GFX_SHOT_CANISTER else CabinFeverShip.GFX_SHOT, 30, 20, 0, 40, 0, 0).send()
                if (shot == CabinFeverShip.Shot.CREW && target != null) {
                    runTask(player, 1) { if (target.isActive) target.impactHandler.manualHit(player, target.skills.lifepoints, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL) }
                }
                if (shot == CabinFeverShip.Shot.HULL) {
                    sendGraphics(Graphics(CabinFeverShip.GFX_EXPLOSION), dest)
                    if (getVarbit(player, CabinFeverShip.VB_ENEMY_HULL) >= CabinFeverShip.HOLES_TO_SINK) runTask(player, 2) { sunk(player) }
                }
            }
        }
    }

    // ---- the end of the voyage ----

    fun sunk(player: Player) {
        val run = current(player) ?: return
        val bill = run.bill ?: return
        DialogueLabellerOpen.open(player, BillSunkDialogue(), bill)
    }

    /** After "Let's head to the island!": the copy goes and Mos Le'Harmless's inn plays the last scene. */
    fun landAtMos(player: Player) {
        if (current(player) == null) return
        lock(player, 12)
        player.interfaceManager.openOverlay(Component(Components.FADE_TO_BLACK_120))
        runTask(player, 5) {
            close(player)
            MosLeHarmlessCutscene(player).start()
        }
    }

    object BattleZone : MapZone("cabin fever battle", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON) {
        /** A death aboard is safe: Bill fishes the player out and heads back to port. */
        override fun death(e: Entity, killer: Entity?): Boolean {
            val player = e as? Player ?: return false
            if (current(player) == null) return false
            player.fullRestore()
            backToPort(player, null)
            sendMessage(player, "It will probably not take Bill long to notice you have left the battle.")
            sendMessage(player, "He will no doubt return to Phasmatys and wait for you to come back.")
            return true
        }

        /** Where aboard the player stands, for the quest guide: 1-3 the Adventurous's hold, deck and rigging, 4-6 the enemy's. */
        override fun locationUpdate(e: Entity, last: Location?) {
            val player = e as? Player ?: return
            val run = current(player) ?: return
            if (run.contains(player.location)) setAttribute(player, ATTR_WHERE, where(player.location))
        }

        override fun leave(e: Entity, logout: Boolean): Boolean {
            val player = e as? Player ?: return true
            val run = current(player) ?: return true
            if (!logout) runTask(player, 1) {
                if (current(player) === run && !run.over && !run.contains(player.location)) {
                    close(player)
                    setAttribute(player, CabinFever.ATTR_RAN_AWAY, true)
                    sendMessage(player, "It will probably not take Bill long to notice you have left the battle.")
                    sendMessage(player, "He will no doubt return to Phasmatys and wait for you to come back.")
                }
            }
            return true
        }
    }
}

/** Opens a DialogueLabeller on an NPC (the companion's open, under a name that reads at the call site). */
object DialogueLabellerOpen {
    fun open(player: Player, file: core.game.dialogue.DialogueLabeller, npc: NPC) = core.game.dialogue.DialogueLabeller.open(player, file, npc)
}

/**
 * Setting sail (RS transcript: "A shot is fired and water starts leaking in through the hull. Another shot is fired.
 * Another shot is fired."), then the talk on deck from the OSRS transcript. Plays in the battle's copy.
 */
class SailingCutscene(player: Player, private val run: CabinFeverBattle.Run) : Cutscene(player) {
    private val bill = CabinFeverBattle.BILL
    private fun lad() = CabinFever.lad(player)

    override fun setup() {
        setExit(run.at(CabinFeverBattle.ARRIVE))
    }

    private fun shot(to: Location) {
        val from = run.at(CabinFeverBattle.ENEMY_CANNON)
        sendGraphics(Graphics(CabinFeverShip.GFX_EXPLOSION), from)
        Projectile.create(from, to, CabinFeverShip.GFX_SHOT, 30, 10, 0, 50, 0, 0).send()
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> {
                fadeFromBlack()
                moveCamera(27, 22, 900, 100)
                rotateCamera(30, 33, 300, 100)
                timedUpdate(5)
            }
            1 -> { shot(run.at(24, 34, 0)); timedUpdate(2) }
            2 -> {
                sendGraphics(Graphics(CabinFeverShip.GFX_EXPLOSION), run.at(24, 34, 1))
                shakeCamera(CameraShakeType.TRUCK, 4, 6, 20, 4)
                moveCamera(20, 26, 700, 100)
                rotateCamera(24, 32, 200, 100)
                timedUpdate(3)
            }
            3 -> { shot(run.at(24, 32, 0)); timedUpdate(2) }
            4 -> { sendGraphics(Graphics(CabinFeverShip.GFX_EXPLOSION), run.at(24, 32, 1)); shakeCamera(CameraShakeType.TRUCK, 4, 6, 20, 4); timedUpdate(3) }
            5 -> { shot(run.at(24, 33, 1)); timedUpdate(2) }
            6 -> {
                sendGraphics(Graphics(CabinFeverShip.GFX_EXPLOSION), run.at(CabinFeverBattle.OWN_CANNON))
                shakeCamera(CameraShakeType.PEDESTAL, 4, 6, 20, 4)
                timedUpdate(3)
            }
            7 -> { resetCamera(); playerDialogueUpdate(FacialExpression.WORRIED, "Well, it looks like they've found us Cap'n.") }
            8 -> dialogueUpdate(bill, FacialExpression.NEUTRAL, "Ye don't say ${lad()}.")
            9 -> dialogueUpdate(bill, FacialExpression.NEUTRAL, "Well, without anyone else te help ye'll have te do some hard work if we don't want to end up walkin' home on the sea bed.")
            10 -> playerDialogueUpdate(FacialExpression.ASKING, "What will you be doing?")
            11 -> dialogueUpdate(bill, FacialExpression.ANGRY, "Well if their first shot hadn't taken out the cannon I'd be firing that at them.")
            12 -> dialogueUpdate(bill, FacialExpression.ANGRY, "Arr! They seek te hole the ship! Go and take care of their cannon.")
            13 -> playerDialogueUpdate(FacialExpression.ASKING, "How?")
            14 -> dialogueUpdate(bill, FacialExpression.NEUTRAL, "If ye grab some fuse from the gun locker, and a rope from the repair locker, then ye can use the rope on the sails to swing over and deal with their cannon.")
            15 -> dialogueUpdate(bill, FacialExpression.NEUTRAL, "Just take the fuse, use it on the barrel of gunpowder next to the cannon, and then light it with something.")
            16 -> dialogueUpdate(bill, FacialExpression.NEUTRAL, "A lantern, a tinderbox, it doesn't matter.")
            17 -> dialogueUpdate(bill, FacialExpression.NEUTRAL, "End of problem.")
            18 -> playerDialogueUpdate(FacialExpression.ASKING, "How do I get back?")
            19 -> dialogueUpdate(bill, FacialExpression.ANNOYED, "They have masts as well don't they?")
            20 -> dialogueUpdate(bill, FacialExpression.NEUTRAL, "Just do the same trick using some rope on their sails and swing over.")
            21 -> playerDialogueUpdate(FacialExpression.HAPPY, "Arr! I'll hop to it Cap'n!")
            22 -> dialogueUpdate(bill, FacialExpression.ANGRY, "Stop doin' that!")
            23 -> dialogueUpdate(bill, FacialExpression.ANGRY, "Ye ain't a pirate yet by a long shot!")
            24 -> dialogueUpdate(bill, FacialExpression.NEUTRAL, "I'll be on deck if ye need me.")
            25 -> playerDialogueUpdate(FacialExpression.NEUTRAL, "Now to take care of that cannon!")
            26 -> end(false)
        }
    }
}

/**
 * The last scene, in The Other Inn on Mos Le'Harmless (region 14638's copy): Bill and Mama La'Fiette, then the book.
 * Dialogue is the OSRS transcript's end-of-quest cutscene.
 */
class MosLeHarmlessCutscene(player: Player) : Cutscene(player) {
    private val bill = 3156       // FEVER_CUTSCENE_TEACH
    private val mama = 3165       // FEVER_CUTSCENE_MAMA_LA_FIETTE
    private fun lad() = CabinFever.lad(player)

    override fun setup() {
        setExit(Location.create(3666, 2980, 0))
        loadRegion(14638)
        addNPC(mama, 15, 36, Direction.EAST)
        addNPC(bill, 19, 37, Direction.WEST)
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { teleport(player, 18, 36); timedUpdate(2) }
            1 -> {
                fadeFromBlack()
                moveCamera(17, 31, 500, 100)
                rotateCamera(17, 37, 200, 100)
                getNPC(bill)?.let { face(player, it) }
                timedUpdate(4)
            }
            2 -> dialogueUpdate(mama, FacialExpression.ASKING, "Bill? You look like you've been to Davey Jones' locker and back.")
            3 -> dialogueUpdate(bill, FacialExpression.SAD, "Oh, Miss La'Fiette, if only I were that lucky.")
            4 -> dialogueUpdate(bill, FacialExpression.SAD, "My crew deserted and I was stuck with an adventurer mannin' me ship.")
            5 -> dialogueUpdate(bill, FacialExpression.ANNOYED, "${if (player.isMale) "He" else "She"} was as piratical as a bunch of Dwellberries...")
            6 -> playerDialogueUpdate(FacialExpression.ANNOYED, "I am still here you know...")
            7 -> dialogueUpdate(bill, FacialExpression.NEUTRAL, "Aye ${lad()}, I remember.")
            8 -> dialogueUpdate(mama, FacialExpression.HAPPY, "I'll leave you two alone.")
            9 -> { getNPC(mama)?.let { move(it, 12, 36) }; dialogueUpdate(bill, FacialExpression.NEUTRAL, "All right...") }
            10 -> dialogueUpdate(bill, FacialExpression.NEUTRAL, "Ok ${player.username}, yer now a pirate, but...")
            11 -> playerDialogueUpdate(FacialExpression.HAPPY, "Arr!")
            12 -> dialogueUpdate(bill, FacialExpression.ANGRY, "BUT ye can't just go around talking like some pirate in a fancy play.")
            13 -> dialogueUpdate(bill, FacialExpression.ANGRY, "No self-respectin' pirate says 'Arr' that much!")
            14 -> dialogueUpdate(bill, FacialExpression.NEUTRAL, "Well, except for Fancy Dan, but that be another story.")
            15 -> dialogueUpdate(bill, FacialExpression.NEUTRAL, "Here, have this book. It'll learn ye how to be a pirate.")
            16 -> dialogueUpdate(bill, FacialExpression.NEUTRAL, "Or at least learn ye te talk proper like one.")
            17 -> playerDialogueUpdate(FacialExpression.ASKING, "So all I have to do is read this book and I'm a pirate?")
            18 -> dialogueUpdate(bill, FacialExpression.NEUTRAL, "Aye...that be all ye need te do.")
            19 -> dialogueUpdate(bill, FacialExpression.NEUTRAL, "Ye'll need that book if ye want te trade with some of the pirates round here.")
            20 -> dialogueUpdate(bill, FacialExpression.NEUTRAL, "Outsiders tend not te understand them if ye catch me drift.")
            21 -> dialogueUpdate(bill, FacialExpression.HAPPY, "Anyway, I'd have been shark bait without ye.")
            22 -> dialogueUpdate(bill, FacialExpression.HAPPY, "If ye get a moment come see me fer yer share of the loot.")
            23 -> dialogueUpdate(bill, FacialExpression.HAPPY, "I'm sure as soon as ye stop yellin' 'Arr!' ye'll make a great pirate.")
            24 -> dialogueUpdate(bill, FacialExpression.HAPPY, "Thanks ${player.username}. If ye need a lift back, just come see me.")
            25 -> end {
                if (!isQuestComplete(player, Quests.CABIN_FEVER)) finishQuest(player, Quests.CABIN_FEVER)
                player.musicPlayer.unlock(CabinFeverBattle.MUSIC_IN_THE_BRINE)
            }
        }
    }
}
