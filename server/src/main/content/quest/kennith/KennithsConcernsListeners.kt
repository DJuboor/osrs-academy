package content.quest.kennith

import content.quest.kennith.KennithsConcerns.Companion.ATTR_ROCKFALL
import content.quest.kennith.KennithsConcerns.Companion.AT_KENNITH
import content.quest.kennith.KennithsConcerns.Companion.FIND_TRAIN
import content.quest.kennith.KennithsConcerns.Companion.LURE_ONE
import content.quest.kennith.KennithsConcerns.Companion.LURE_TWO
import content.quest.kennith.KennithsConcerns.Companion.RUBIUM
import content.quest.kennith.KennithsConcerns.Companion.SPOKEN_GUARD
import content.quest.kennith.KennithsConcerns.Companion.SPOKEN_KENT
import content.quest.kennith.KennithsConcerns.Companion.TO_EZEKIAL
import content.quest.kennith.KennithsConcerns.Companion.TRAIN
import content.quest.kennith.KennithsConcerns.Companion.setStage
import content.quest.kennith.KennithsConcerns.Companion.stage
import content.data.Quests
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction
import org.rs09.consts.Items

class KennithsConcernsListeners : InteractionListener {
    override fun defineListeners() {
        // People
        on(KENNITH, IntType.NPC, "talk-to") { player, npc -> DialogueLabeller.open(player, KennithDialogue(), npc as NPC); true }
        on(intArrayOf(KIMBERLY_HOME, KIMBERLY), IntType.NPC, "talk-to") { player, npc -> DialogueLabeller.open(player, KimberlyDialogue(), npc as NPC); true }
        on(KENT, IntType.NPC, "talk-to") { player, node ->
            val npc = node as NPC
            DialogueLabeller.open(player, when {
                KennithMine.inMine(player) -> ParentsMineDialogue()
                KennithsConcernsDialogues.nearChurch(npc.location) -> ParentsChurchDialogue()
                else -> KentGuildDialogue()
            }, npc)
            true
        }
        on(EZEKIAL, IntType.NPC, "talk-to") { player, npc -> DialogueLabeller.open(player, EzekialMineDialogue(), npc as NPC); true }
        on(intArrayOf(CLIVE, KATHERINE), IntType.NPC, "talk-to") { player, npc -> DialogueLabeller.open(player, KimberlysParentsDialogue(), npc as NPC); true }
        on(KENNITH_LAIR, IntType.NPC, "talk-to") { player, npc -> DialogueLabeller.open(player, KennithLairDialogue(), npc as NPC); true }
        on(KIMBERLY_BUBBLE, IntType.NPC, "talk-to") { player, npc -> DialogueLabeller.open(player, KimberlyBubbleDialogue(), npc as NPC); true }
        onUseWith(IntType.NPC, TRAIN, KENNITH_LAIR) { player, _, with ->
            if (!KennithMine.openTrain(player, with as NPC)) sendMessage(player, "Nothing interesting happens.")
            true
        }
        // Ezekial buys rubium once the quest is done (10 coins each, the 2009 price)
        onUseWith(IntType.NPC, RUBIUM, EZEKIAL_SHOP) { player, _, _ ->
            if (!KennithsConcerns.complete(player)) { sendMessage(player, "Ezekial doesn't seem interested."); return@onUseWith true }
            val n = amountInInventory(player, RUBIUM)
            if (n > 0 && removeItem(player, Item(RUBIUM, n))) {
                platform.market.CoinFlow.pay(player, "quests", n * 10)
                sendMessage(player, "Ezekial buys your rubium for ${n * 10} coins.")
            }
            true
        }

        // Kent's note
        on(KennithsConcerns.NOTE, IntType.ITEM, "read") { player, _ ->
            sendDialogueLines(player, "Meet me at the entrance of the Legends' Guild, north of", "Witchaven. I can't talk openly here.", "- Kent")
            true
        }

        // The mines
        on(intArrayOf(29775, 29776, 29777, 29778), IntType.SCENERY, "open") { player, node -> KennithMine.door(player, node) }
        on(29740, IntType.SCENERY, "crouch") { player, node -> KennithMine.crouch(player, node) }
        on(intArrayOf(29747, 29748, 29749), IntType.SCENERY, "prospect") { player, node -> KennithMine.prospectWall(player, node) }
        on(29749, IntType.SCENERY, "mine") { player, node -> KennithMine.mineWall(player, node) }
        on(29750, IntType.SCENERY, "enter") { player, node -> KennithMine.enterHole(player, node) }
        on(29744, IntType.SCENERY, "use") { player, node -> KennithMine.lever(player, node) }
        on(29745, IntType.SCENERY, "break") { player, node -> KennithMine.breakRocks(player, node) }
        on(29741, IntType.SCENERY, "use") { player, node -> KennithMine.vent(player, node) }
        onUseWith(IntType.SCENERY, RUBIUM, 29741) { player, _, with -> KennithMine.vent(player, with) }

        // The toy train, at one of its three spots (varbit 4513)
        on(intArrayOf(29808, 29812, 29813, 29814), IntType.SCENERY, "pick-up") { player, _ ->
            if (stage(player) != FIND_TRAIN || hasAnItem(player, TRAIN).container != null) {
                sendMessage(player, "You already have Kennith's toy train.")
                return@on true
            }
            animate(player, Animation(832))
            addItemOrDrop(player, TRAIN)
            sendMessage(player, "You pick up the tiny toy train.")
            true
        }
    }
    companion object {
        /**
         * The shrine's ladder up (33246), asked by its owner, The Slug Menace's listener, before it climbs: the first
         * climb after a guard turned you away brings the rockfall down behind you. Never consumes the climb.
         */
        @JvmStatic
        fun shrineExit(player: Player) {
            if (stage(player) != SPOKEN_GUARD || getAttribute(player, ATTR_ROCKFALL, false)) return
            setAttribute(player, ATTR_ROCKFALL, true)
            runTask(player, 2) {
                sendMessage(player, "Rocks crash down behind you as you climb!")
                sendPlayerDialogue(player, "That was close!")
            }
        }

        /**
         * The shrine's wall opening (18463/18431 "Enter"), asked by its owner, The Slug Menace's listener: true when this
         * quest owns the step (the guards turn you away, or let you and Ezekial into the mines).
         */
        @JvmStatic
        fun shrineWall(player: Player): Boolean {
            if (stage(player) == 0) return false
            val guard = findLocalNPC(player, GUARD)
            if (guard == null) { if (stage(player) >= KennithsConcerns.IN_MINES) KennithMine.enter(player) else return false; return true }
            DialogueLabeller.open(player, GuardDialogue(), guard)
            return true
        }
    }
}

/**
 * Kimberly's walk round Witchaven: four possessed villagers chant at her walls until you lure them into the church;
 * then she goes to Kennith's house, the villagers come back, and once they are locked in again she takes you to
 * Ezekial. In 2009 this was an instanced Witchaven; here the villagers are spawned for you alone, and leaving town or
 * logging out sends Kimberly home scared, as it did.
 */
object WitchavenLure {
    const val ATTR_ASKED = "kennith:asked"
    const val ATTR_RAN_HOME = "/save:kennith:ran-home"
    private const val LOGOUT = "kennith:lure"

    val KIMBERLY_AT_KENNITH: Location = Location.create(2712, 3281, 0)
    const val KIMBERLY_WALK_TICKS = 40
    val KIMBERLY_AT_EZEKIAL: Location = Location.create(2731, 3290, 0)
    /** The church (its altar is at 2728,3282); tiles guessed from the map. */
    val CHURCH = ZoneBorders(2723, 3277, 2734, 3288)
    private val KIMBERLY_HOUSE = ZoneBorders(2710, 3305, 2718, 3312)
    private val TOWN = ZoneBorders(2688, 3255, 2752, 3325)
    private val AT_HOUSE = listOf(Location.create(2712, 3313, 0), Location.create(2717, 3313, 0), Location.create(2709, 3308, 0), Location.create(2719, 3307, 0))
    private val AT_KENNITHS = listOf(Location.create(2708, 3280, 0), Location.create(2715, 3279, 0), Location.create(2708, 3286, 0), Location.create(2715, 3286, 0))
    private val VILLAGERS = intArrayOf(7165, 7166, 7167, 7165)

    private val CHANT = arrayOf("Let us in, Kimberly...", "Kimberly... Kimberly... Kimberly...", "Come out to play, Kimberly...", "Let's have some fun...", "Nobody can protect you...")
    private val TAUNT = arrayOf("Leave this place!", "We'll get you!", "We will hurt you!", "This isn't your fight!", "You're not wanted!")

    class Session(val player: Player) {
        val villagers = ArrayList<NPC>()
        val following = HashSet<NPC>()
        val trapped = HashSet<NPC>()
        var kimberly: NPC? = null
        var pulse: Pulse? = null
    }

    private val sessions = HashMap<String, Session>()

    fun begin(player: Player, @Suppress("UNUSED_PARAMETER") kimberly: NPC) {
        setStage(player, LURE_ONE)
        val s = open(player)
        spawnVillagers(s, AT_HOUSE)
    }

    /**
     * Kimberly waiting at Kennith's house for a player at that stage with no lure going on (a save from before a restart,
     * or a talk after the session was lost): the stage needs her there, and the one at her own house only says "Come on!".
     */
    fun ensureAtKennith(player: Player) = ensureAt(player, AT_KENNITH, KIMBERLY_AT_KENNITH)

    /**
     * Kimberly in Ezekial's shop for a player who followed her there, the same way (a save from before a restart, or a
     * lost session): without her Ezekial only ever said to wait for her.
     */
    fun ensureAtEzekial(player: Player) = ensureAt(player, TO_EZEKIAL, KIMBERLY_AT_EZEKIAL)

    private fun ensureAt(player: Player, stage: Int, at: Location) {
        if (stage(player) != stage) return
        val s = sessions[player.username] ?: open(player)
        if (s.kimberly?.isActive != true) s.kimberly = kimberly(at)
    }

    /** The Kimberly who goes with you round town (from her house to Kennith's and on to Ezekial's). */
    private fun kimberly(at: Location) = NPC(KIMBERLY, at).also { it.setWalks(false); it.setRespawn(false); it.init() }

    private fun open(player: Player): Session {
        val s = Session(player)
        sessions[player.username]?.let { end(it) }
        sessions[player.username] = s
        registerLogoutListener(player, LOGOUT) { p -> sessions[p.username]?.let { end(it) }; runHome(p, false) }
        s.pulse = object : Pulse(1) {
            override fun pulse(): Boolean {
                if (sessions[player.username] !== s || !player.isActive) { end(s); return true }
                if (!TOWN.insideBorder(player.location) && stage(player) in LURE_ONE..TO_EZEKIAL) { end(s); runHome(player, true); return true }
                tick(s)
                return false
            }
        }
        GameWorld.Pulser.submit(s.pulse!!)
        return s
    }

    private fun spawnVillagers(s: Session, at: List<Location>) {
        for (n in s.villagers) if (n.isActive) n.clear()
        s.villagers.clear(); s.following.clear(); s.trapped.clear()
        at.forEachIndexed { i, l ->
            val npc = NPC(VILLAGERS[i], l)
            npc.setWalks(false)
            npc.setRespawn(false)
            npc.init()
            s.villagers.add(npc)
        }
    }

    private fun tick(s: Session) {
        val p = s.player
        // academy: through the second lure Kimberly waits at Kennith's house for the player's word; if she is gone (on the dev world
        // she was, and the lure could not be finished) she is back there
        if (stage(p) == LURE_TWO && s.kimberly?.takeIf { it.isActive }?.location?.withinDistance(KIMBERLY_AT_KENNITH, 4) != true) {
            s.kimberly?.takeIf { it.isActive }?.let { it.properties.teleportLocation = KIMBERLY_AT_KENNITH }
                ?: kimberly(KIMBERLY_AT_KENNITH).also { s.kimberly = it }
        }
        for (v in s.villagers) {
            if (!v.isActive || v in s.trapped) continue
            if (CHURCH.insideBorder(v.location) && !CHURCH.insideBorder(p.location)) {
                s.trapped.add(v); s.following.remove(v)
                v.walkingQueue.reset()
                v.faceLocation(Location.create(2728, 3282, 0))
                continue
            }
            if (v !in s.following && v.location.withinDistance(p.location, 4)) s.following.add(v)
            if (v in s.following) {
                // academy: the church's doors stop a follower's walk; one stuck outside while you are in comes in after you
                val stuck = if (CHURCH.insideBorder(p.location) && !CHURCH.insideBorder(v.location)) v.getAttribute("kc:stuck", 0) + 1 else 0
                v.setAttribute("kc:stuck", stuck)
                if (stuck >= STUCK_TICKS) { v.properties.teleportLocation = IN_CHURCH.transform(-1 - s.villagers.indexOf(v), 0, 0); v.setAttribute("kc:stuck", 0); continue }
                if (!v.location.withinDistance(p.location, 1) && !v.walkingQueue.isMoving) forceWalk(v, p.location, "smart")
                if (RandomFunction.random(12) == 0) sendChat(v, TAUNT.random())
            } else {
                v.faceLocation(KennithsConcerns.KIMBERLY_HOUSE)
                if (RandomFunction.random(10) == 0) sendChat(v, CHANT.random())
            }
        }
    }

    private fun end(s: Session) {
        s.pulse?.stop()
        for (n in s.villagers) if (n.isActive) n.clear()
        s.kimberly?.let { if (it.isActive) it.clear() }
        sessions.remove(s.player.username)
        clearLogoutListener(s.player, LOGOUT)
    }

    private fun runHome(player: Player, tell: Boolean) {
        if (stage(player) !in LURE_ONE..TO_EZEKIAL) return
        setQuestStage(player, Quests.KENNITHS_CONCERNS, SPOKEN_KENT)
        setAttribute(player, ATTR_RAN_HOME, true)
        removeAttribute(player, ATTR_ASKED)
        if (tell) sendMessage(player, "Kimberly has run home scared! You will need to go back and rescue her again...")
    }

    private val IN_CHURCH = Location.create(2728, 3284, 0)
    private const val STUCK_TICKS = 8
    private val OUT_OF_CHURCH = Location.create(2728, 3276, 0) // south of the church, by its doors

    /**
     * The quest helper's next move for the lure: walk to a villager that is not yet following (within 4 tiles it
     * follows), then into the church once all four do, wait there for any still outside it, and step out so they are
     * shut in. Null once all four are trapped, or with no lure going: the step's own talk to Kimberly.
     */
    fun move(player: Player): Map<String, Any>? {
        val s = sessions[player.username] ?: return null
        if (allTrapped(player)) return null
        fun walk(l: Location) = mapOf("action" to mapOf("travel" to true), "target" to mapOf("name" to "Witchaven", "x" to l.x, "y" to l.y, "z" to l.z, "exact" to true))
        val loose = s.villagers.filter { it.isActive && it !in s.trapped }
        loose.firstOrNull { it !in s.following }?.let { return walk(it.location) }
        if (!CHURCH.insideBorder(player.location)) return walk(IN_CHURCH)
        if (loose.any { !CHURCH.insideBorder(it.location) }) return mapOf("action" to mapOf("wait" to true), "target" to mapOf("name" to "Witchaven", "x" to player.location.x, "y" to player.location.y, "z" to 0, "exact" to true))
        return walk(OUT_OF_CHURCH)
    }

    fun allTrapped(player: Player): Boolean {
        val s = sessions[player.username] ?: return false
        return s.villagers.isNotEmpty() && s.trapped.size == s.villagers.size
    }

    fun villagerInHouse(player: Player): Boolean =
        sessions[player.username]?.villagers?.any { it.isActive && KIMBERLY_HOUSE.insideBorder(it.location) } == true

    fun walkKimberly(player: Player, to: Location) {
        val s = sessions[player.username] ?: return
        val k = s.kimberly?.takeIf { it.isActive } ?: kimberly(player.location).also { s.kimberly = it }
        forceWalk(k, to, "smart")
        // academy: a shut door on her way (her own house's) stops the walk; given the time it takes, she is at the spot
        submitWorldPulse(object : Pulse(KIMBERLY_WALK_TICKS) {
            override fun pulse(): Boolean {
                if (k.isActive && s.kimberly === k && !k.location.withinDistance(to, 4)) k.properties.teleportLocation = to
                return true
            }
        })
    }

    private fun kimberlyNear(player: Player, at: Location): Boolean {
        val k = sessions[player.username]?.kimberly ?: return false
        return k.isActive && k.location.withinDistance(at, 4) && player.location.withinDistance(at, 8)
    }

    fun kimberlyHere(player: Player) = stage(player) == AT_KENNITH && kimberlyNear(player, KIMBERLY_AT_KENNITH)
    fun kimberlyAtKennith(player: Player) = kimberlyNear(player, KIMBERLY_AT_KENNITH)
    fun kimberlyAtEzekial(player: Player) = kimberlyNear(player, KIMBERLY_AT_EZEKIAL)

    /** Kennith's question is answered by the villagers coming back round his house. */
    fun villagersReturn(player: Player) {
        val s = sessions[player.username] ?: return
        setStage(player, LURE_TWO)
        spawnVillagers(s, AT_KENNITHS)
    }

    fun openEzekialTalk(player: Player) {
        val ezekial = findLocalNPC(player, EZEKIAL_SHOP) ?: return
        runTask(player, 1) { DialogueLabeller.open(player, EzekialExplainDialogue(), ezekial) }
    }

    /** Ezekial goes ahead to the shrine; Kimberly stays in his shop until you leave town. */
    fun ezekialLeaves(player: Player) {
        val s = sessions[player.username] ?: return
        for (n in s.villagers) if (n.isActive) n.clear()
        s.villagers.clear()
        s.pulse?.stop()
        clearLogoutListener(player, LOGOUT)
        val k = s.kimberly
        sessions.remove(player.username)
        if (k != null) runWorldTask(200) { if (k.isActive) k.clear() }
    }
}
