package content.quest.slugmenace

import content.interfaces.ScrollInterface
import content.interfaces.ScrollLine
import content.quest.kennith.KennithsConcernsListeners
import content.quest.slugmenace.SlugMenace.Companion.CHISEL
import content.quest.slugmenace.SlugMenace.Companion.COMMORB_V2
import content.quest.slugmenace.SlugMenace.Companion.DEAD_SLUG
import content.quest.slugmenace.SlugMenace.Companion.DOOR_SCANNED
import content.quest.slugmenace.SlugMenace.Companion.ESSENCE
import content.quest.slugmenace.SlugMenace.Companion.FIND_PAGES
import content.quest.slugmenace.SlugMenace.Companion.FRAGMENTS
import content.quest.slugmenace.SlugMenace.Companion.HAVE_GLUE
import content.quest.slugmenace.SlugMenace.Companion.HOBB
import content.quest.slugmenace.SlugMenace.Companion.MALEDICT
import content.quest.slugmenace.SlugMenace.Companion.MALEDICT_TAKEN
import content.quest.slugmenace.SlugMenace.Companion.MALEDICT_FAMILY
import content.quest.slugmenace.SlugMenace.Companion.MET_ONIALL
import content.quest.slugmenace.SlugMenace.Companion.MOTHER_MALLUM
import content.quest.slugmenace.SlugMenace.Companion.PAGE_1
import content.quest.slugmenace.SlugMenace.Companion.PAGE_2
import content.quest.slugmenace.SlugMenace.Companion.PAGE_3
import content.quest.slugmenace.SlugMenace.Companion.PRINCE_DEAD
import content.quest.slugmenace.SlugMenace.Companion.SEARCH_SHRINE
import content.quest.slugmenace.SlugMenace.Companion.SLUG_GLUE
import content.quest.slugmenace.SlugMenace.Companion.SLUG_PRINCE
import content.quest.slugmenace.SlugMenace.Companion.SWAMP_PASTE
import content.quest.slugmenace.SlugMenace.Companion.TRANSCRIPTION
import content.quest.slugmenace.SlugMenace.Companion.VB_DOORBIT
import content.quest.slugmenace.SlugMenace.Companion.VB_DOORSCAN
import content.quest.slugmenace.SlugMenace.Companion.VB_HAVESLUG
import content.quest.slugmenace.SlugMenace.Companion.VB_SCAN_MAYOR
import content.quest.slugmenace.SlugMenace.Companion.VB_TORN_PAGES
import content.quest.slugmenace.SlugMenace.Companion.VB_USED_RUNES
import content.quest.slugmenace.SlugMenace.Companion.hasOrb
import content.quest.slugmenace.SlugMenace.Companion.setStage
import content.quest.slugmenace.SlugMenace.Companion.setVb
import content.quest.slugmenace.SlugMenace.Companion.stage
import content.quest.slugmenace.SlugMenace.Companion.vb
import core.api.*
import core.game.activity.Cutscene
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.global.action.PickupHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.scenery.Scenery
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.ZoneBorders
import core.net.packet.PacketRepository
import core.net.packet.context.ChildPositionContext
import core.net.packet.out.RepositionChild
import core.tools.RandomFunction
import org.rs09.consts.Components

class SlugMenaceListeners : InteractionListener, InterfaceListener {

    companion object {
        // The old ruin west of Witchaven (OSRS's hobgoblin dungeon), and the shrine past its false wall
        const val RUIN_ENTRANCE = 18266
        const val RUIN_EXIT = 33246               // 2696,9682
        const val SHRINE_EXIT = 18427             // 2315,5098, the shrine side's copy of the room
        const val FALSE_WALL = 18463              // 2701,9688: varbit 2618 shows 18430 (Push) or 18431 (Enter)
        const val WALL_PUSH = 18430               // also placed on its own at 2320,5104, the shrine side
        const val WALL_ENTER = 18431
        const val PASSAGE = 18440                 // 2322,5104
        const val SHORTCUT = 18444                // 2331,5096
        val DOORS = intArrayOf(18441, 18442, 18443)
        const val MAYORS_DESK = 18221             // 2708,3294, the Mayor's study

        val RUIN_DOWN = Location(2696, 9684, 0)
        val RUIN_UP = Location(2697, 3283, 0)
        val INTO_SHRINE = Location(2323, 5104, 0) // tile: 2321,5104 is not a tile to stand on
        val OUT_OF_SHRINE = Location(2700, 9688, 0)
        val DOOR_AREA = ZoneBorders(2338, 5084, 2362, 5102)
        val SHRINE_AREA = ZoneBorders(2304, 5059, 2377, 5124)

        // Blank rune -> altar -> empowered rune, its USED varbit and its name
        data class Rune(val blank: Int, val altar: Int, val rune: Int, val used: Int, val name: String)
        val RUNES = arrayOf(
            Rune(9692, 2478, 9693, SlugMenace.VB_USED_AIR, "air"),
            Rune(9690, 2480, 9691, SlugMenace.VB_USED_WATER, "water"),
            Rune(9694, 2481, 9695, SlugMenace.VB_USED_EARTH, "earth"),
            Rune(9698, 2482, 9699, SlugMenace.VB_USED_FIRE, "fire"),
            Rune(9696, 2479, 9697, SlugMenace.VB_USED_MIND, "mind")
        )

        const val ATTR_PRINCE = "slug2:prince"
        const val ATTR_SEEN_HOBB = "/save:slug2:door-scene"

        fun blankFor(name: String) = RUNES.first { it.name == name }.blank

        /** Scan with the Commorb v2: the Mayor while O'Niall's three are being spoken to, the doors in the shrine. */
        fun scan(player: Player) {
            if (player.inCombat()) { sendMessage(player, "You can't use the orb while you're in combat!"); return }
            val stage = stage(player)
            when {
                stage == MET_ONIALL && vb(player, VB_SCAN_MAYOR) == 1 -> {
                    val hobb = findLocalNPC(player, HOBB)
                    if (hobb == null || !hobb.location.withinDistance(player.location, 6)) sendMessage(player, "You need to get closer for the scan to work.")
                    else SlugMenaceDialogues.savant(player, "scan_hobb")
                }
                stage == SEARCH_SHRINE || (stage == DOOR_SCANNED && !hasAnItem(player, TRANSCRIPTION, true).exists()) -> {
                    if (!inBorders(player, DOOR_AREA)) sendMessage(player, "You need to get closer to the doors for the scan to work.")
                    else SlugMenaceDialogues.savant(player, "scan_door")
                }
                else -> sendMessage(player, "You need to get closer for the scan to work.")
            }
        }

        /** The imposing doors with every rune in place: the Mayor's welcome, then the Prince. */
        fun openTheDoors(player: Player) {
            if (getAttribute<NPC?>(player, ATTR_PRINCE, null)?.isActive == true) return
            val first = !getAttribute(player, ATTR_SEEN_HOBB, false)
            val hobb = NPC.create(HOBB, RegionManager.getSpawnLocation(player, player) ?: player.location)
            hobb.isRespawn = false
            hobb.isWalks = false
            hobb.init()
            face(hobb, player)
            openDialogue(player, DoorSceneDialogue(first) { p ->
                setAttribute(p, ATTR_SEEN_HOBB, true)
                hobb.clear()
                spawnPrince(p)
            }, hobb)
        }

        fun spawnPrince(player: Player) {
            val prince = NPC.create(SLUG_PRINCE, RegionManager.getSpawnLocation(player, player) ?: player.location)
            prince.isRespawn = false
            setAttribute(prince, "slug2:owner", player)
            prince.init()
            setAttribute(player, ATTR_PRINCE, prince)
            prince.attack(player)
        }

        /** The Prince is dead: the Mayor gloats, the Mother Mallum comes for the player, Savant pulls them out. */
        fun princeDead(player: Player, at: Location) {
            removeAttribute(player, ATTR_PRINCE)
            val hobb = NPC.create(HOBB, at)
            val mallum = NPC.create(MOTHER_MALLUM, at.transform(0, 2, 0))
            for (n in arrayOf(hobb, mallum)) { n.isRespawn = false; n.isWalks = false; n.init(); face(n, player) }
            openDialogue(player, PrinceDeadDialogue { p ->
                hobb.clear(); mallum.clear()
                setStage(p, PRINCE_DEAD)
                teleport(p, RUIN_UP, core.game.node.entity.player.link.TeleportManager.TeleportType.NORMAL)
            }, hobb)
        }

        /** The Commorb's information logs. */
        fun dossier(player: Player, which: String) {
            val lines = when (which) {
                "witchaven" -> arrayOf(
                    "<col=ff0000>Witchaven</col>", "<col=0000ff>Pop:</col> 23.", "<col=0000ff>Location:</col> Southeast of Ardougne.",
                    "<col=0000ff>Demographics:</col>", "Fishing 20%, Cooking 5%, Smithing 5%, Theological 5%,", "Unemployment 65%",
                    "<col=0000ff>Area History:</col>", "Witchaven was once a prosperous fishing town on the",
                    "coast of Ardougne. With the construction of the Fishing", "Platform, most of this trade has been diverted to",
                    "Catherby, Brimhaven and Rimmington.", "Historically, this area has *CLASSIFIED* with *CLASSIFIED*.",
                    "It should also be noted that *CLASSIFIED* and under no", "circumstances should *CLASSIFIED*.", "End of Report.")
                else -> {
                    val revoked = stage(player) >= FIND_PAGES
                    arrayOf(
                        "<col=ff0000>Col O'Niall</col>", "<col=0000ff>Age:</col> 52.", "<col=0000ff>Place of Birth:</col> Draynor Village.",
                        "<col=0000ff>Clearance Level:</col> ${if (revoked) "Revoked" else "Violet"}", "<col=0000ff>Known History:</col>",
                        "Col. Jake O'Niall is one of the longest serving officers", "within the Temple Knights.",
                        "Recruited from the White Knights at the age of 15, he has", "served with distinction in over thirty separate campaigns.",
                        "Forced into retirement due to *CLASSIFIED* incident,", "he assists in an information gathering role.",
                        "Security clearance : ${if (revoked) "Revoked" else "Active"}", "", "End of Report.")
                }
            }
            ScrollInterface.scrollSetup(player, Components.MESSAGESCROLL_220, Array(lines.size) { ScrollLine(lines[it], it + 1) })
        }
    }

    override fun defineListeners() {
        // The Commorb v2
        on(COMMORB_V2, IntType.ITEM, "scan") { player, _ -> scan(player); return@on true }
        on(COMMORB_V2, IntType.ITEM, "contact") { player, _ ->
            if (stage(player) in SlugMenace.STARTED until SlugMenace.COMPLETE) SlugMenaceDialogues.savant(player, "contact")
            else sendMessage(player, "There is no answer.")
            return@on true
        }
        on(COMMORB_V2, IntType.ITEM, "playback") { player, _ ->
            openDialogue(player, PlaybackDialogue(), NPC(SlugMenace.SAVANT)); return@on true
        }

        // The old ruin west of Witchaven
        on(RUIN_ENTRANCE, IntType.SCENERY, "climb-down") { player, _ ->
            animate(player, 827); queueScript(player, 1) { teleport(player, RUIN_DOWN); return@queueScript stopExecuting(player) }; return@on true
        }
        on(intArrayOf(RUIN_EXIT, SHRINE_EXIT), IntType.SCENERY, "climb-up") { player, node ->
            if (node.id == RUIN_EXIT) KennithsConcernsListeners.shrineExit(player) // academy: Kennith's rockfall on the climb out
            animate(player, 828); queueScript(player, 1) { teleport(player, RUIN_UP); return@queueScript stopExecuting(player) }; return@on true
        }
        on(intArrayOf(FALSE_WALL, WALL_PUSH), IntType.SCENERY, "push") { player, node ->
            if (node.location.x < 2400) { teleport(player, OUT_OF_SHRINE); return@on true }  // the shrine side's copy of the wall
            if (stage(player) < SEARCH_SHRINE) {
                sendDialogue(player, "You push the wall. It looks a bit odd, but not immediately interesting.")
                return@on true
            }
            setVb(player, VB_DOORBIT, 1)
            sendDialogue(player, "The wall creaks open to reveal a hidden entrance!")
            if (!hasOrb(player)) sendPlayerDialogue(player, "I'd better carry my CommOrb so that Savant can see what's in there.")
            return@on true
        }
        on(intArrayOf(FALSE_WALL, WALL_ENTER), IntType.SCENERY, "enter") { player, _ ->
            if (KennithsConcernsListeners.shrineWall(player)) return@on true // academy: Kennith's guards turn you away or let you in
            if (!hasOrb(player) && stage(player) < SlugMenace.COMPLETE) sendPlayerDialogue(player, "I'd better carry my CommOrb so that Savant can see what's in there.")
            else teleport(player, INTO_SHRINE)
            return@on true
        }
        on(PASSAGE, IntType.SCENERY, "enter") { player, node ->
            teleport(player, if (player.location.x <= node.location.x) node.location.transform(1, 0, 0) else node.location.transform(-1, 0, 0))
            return@on true
        }
        on(SHORTCUT, IntType.SCENERY, "climb-through") { player, node ->
            if (RandomFunction.random(4) == 0) { sendMessage(player, "You slip and fail to climb through the hole."); return@on true }
            val across = if (player.location.x < node.location.x) node.location.transform(1, 0, 0) else node.location.transform(-1, 0, 0)
            teleport(player, across)
            return@on true
        }

        // The imposing doors
        on(DOORS, IntType.SCENERY, "open") { player, _ ->
            val stage = stage(player)
            when {
                !hasOrb(player) && stage == HAVE_GLUE && vb(player, VB_USED_RUNES) == 31 ->
                    sendPlayerDialogue(player, "I'd better carry my CommOrb so that Savant can see what's in there.")
                !hasOrb(player) && stage < SlugMenace.COMPLETE -> sendChat(player, "Savant needs to see this. I better get my Comm Orb.")
                stage == HAVE_GLUE && vb(player, VB_USED_RUNES) == 31 -> openTheDoors(player)
                else -> {
                    sendMessage(player, "A flash of light springs from the door, burning your hand.")
                    if (stage == SEARCH_SHRINE && vb(player, VB_DOORSCAN) == 0) SlugMenaceDialogues.savant(player, "door_prompt")
                }
            }
            return@on true
        }
        onUseWith(IntType.SCENERY, RUNES.map { it.rune }.toIntArray(), *DOORS) { player, used, _ ->
            val rune = RUNES.first { it.rune == used.id }
            if (stage(player) != HAVE_GLUE || vb(player, rune.used) == 1) return@onUseWith false
            if (!removeItem(player, rune.rune)) return@onUseWith true
            setVb(player, rune.used, 1)
            sendMessage(player, "You place the ${rune.name} rune into the door.")
            if (vb(player, VB_USED_RUNES) == 31 && hasOrb(player)) openTheDoors(player)
            return@onUseWith true
        }

        // The Mayor's desk: page one
        on(MAYORS_DESK, IntType.SCENERY, "search") { player, _ ->
            val stage = stage(player)
            val owed = stage == FIND_PAGES && !getAttribute(player, SlugMenace.ATTR_DESK, false)
            val lost = stage in FIND_PAGES..HAVE_GLUE && getAttribute(player, SlugMenace.ATTR_DESK, false) && !hasAnItem(player, PAGE_1, true).exists()
            if (owed || lost) {
                sendMessage(player, "You open the locked  drawer and find a page of Maledict's holy book.")
                if (freeSlots(player) == 0) sendMessage(player, "However, you have no inventory space to store it.")
                else { addItem(player, PAGE_1); setAttribute(player, SlugMenace.ATTR_DESK, true) }
            } else sendMessage(player, "The desk is empty.")
            return@on true
        }

        // The dead sea slug west of the doors
        on(DEAD_SLUG, IntType.GROUNDITEM, "take") { player, node ->
            PickupHandler.take(player, node as GroundItem)
            if (stage(player) == DOOR_SCANNED && vb(player, VB_HAVESLUG) == 0 && hasOrb(player)) SlugMenaceDialogues.savant(player, "slug")
            return@on true
        }

        // Swamp paste and the sea slug glue on the torn page
        val paste: (Player) -> Boolean = { player ->
            if (stage(player) >= FIND_PAGES && vb(player, VB_TORN_PAGES) == 1 && stage(player) <= SlugMenace.NEED_GLUE) {
                if (!hasOrb(player)) sendChat(player, "I really should get my commorb before trying that.")
                else SlugMenaceDialogues.savant(player, "paste")
                true
            } else false
        }
        onUseWith(IntType.ITEM, SWAMP_PASTE, *FRAGMENTS) { player, _, _ -> paste(player) }
        onUseWith(IntType.ITEM, FRAGMENTS, SWAMP_PASTE) { player, _, _ -> paste(player) }
        val glue: (Player) -> Boolean = { player ->
            if (FRAGMENTS.all { inInventory(player, it) }) FragmentPuzzle.open(player)
            else sendMessage(player, "You need all three fragments of the page.")
            true
        }
        onUseWith(IntType.ITEM, SLUG_GLUE, *FRAGMENTS) { player, _, _ -> glue(player) }
        onUseWith(IntType.ITEM, FRAGMENTS, SLUG_GLUE) { player, _, _ -> glue(player) }

        // The pages: reading them, and shaping essence into blank runes with a chisel
        on(intArrayOf(PAGE_1, PAGE_2, PAGE_3), IntType.ITEM, "read") { player, node ->
            val shapes = when (node.id) { PAGE_1 -> "earth and air"; PAGE_2 -> "fire and water"; else -> "mind" }
            sendDialogue(player, "The page shows how to shape rune essence into the $shapes runes of the Temple Knights' seal.")
            return@on true
        }
        on(PAGE_1, IntType.ITEM, "shape-earth") { player, _ -> shape(player, "earth"); return@on true }
        on(PAGE_1, IntType.ITEM, "shape-air") { player, _ -> shape(player, "air"); return@on true }
        on(PAGE_2, IntType.ITEM, "shape-fire") { player, _ -> shape(player, "fire"); return@on true }
        on(PAGE_2, IntType.ITEM, "shape-water") { player, _ -> shape(player, "water"); return@on true }
        on(PAGE_3, IntType.ITEM, "shape-mind") { player, _ -> shape(player, "mind"); return@on true }

        // A blank rune on its own altar
        for (rune in RUNES) {
            onUseWith(IntType.SCENERY, rune.blank, rune.altar) { player, _, _ ->
                if (!removeItem(player, rune.blank)) return@onUseWith true
                animate(player, 791)
                if (RandomFunction.random(100) < chance(player, Skills.RUNECRAFTING)) {
                    addItem(player, rune.rune)
                    sendMessage(player, "You manage to empower the required ${rune.name} rune.")
                } else sendMessage(player, "You attempt to empower the rune but fail, destroying the essence.")
                return@onUseWith true
            }
        }
    }

    override fun defineDestinationOverrides() {
        // the shrine side's wall stands where no tile touches it from inside: it is pushed from the tile it lets you in on
        setDest(IntType.SCENERY, intArrayOf(WALL_PUSH), "push") { e, node -> if (node.location.x < 2400) INTO_SHRINE else core.game.interaction.DestinationFlag.OBJECT.getDestination(e, node) }
    }

    override fun defineInterfaceListeners() {
        on(FragmentPuzzle.CONTROL) { player, _, _, buttonID, _, _ -> FragmentPuzzle.click(player, buttonID); return@on true }
        onClose(FragmentPuzzle.PAGE) { player, _ -> player.interfaceManager.closeSingleTab(); return@onClose true }
    }

    /** 2006's odds are not on record: the better the skill, the likelier, never certain (a guess, see the report). */
    private fun chance(player: Player, skill: Int) = minOf(95, 40 + getStatLevel(player, skill))

    private fun shape(player: Player, name: String) {
        if (!inInventory(player, CHISEL)) { sendMessage(player, "You need a chisel to be able to craft the rune"); return }
        val ess = ESSENCE.firstOrNull { inInventory(player, it) }
        if (ess == null) { sendMessage(player, "You need some rune essence to be able to craft the rune."); return }
        removeItem(player, ess)
        animate(player, 885)
        if (RandomFunction.random(100) < chance(player, Skills.CRAFTING)) {
            addItem(player, blankFor(name))
            sendMessage(player, "You managed to shape the rune essence into the desired shape.")
        } else sendMessage(player, "You attempt to craft the stone but fail, destroying the essence.")
    }
}

/** Only melee hurts the Slug Prince, and every hit it lands drains that much Prayer. */
class SlugPrinceBehavior : NPCBehavior(SLUG_PRINCE) {
    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        val owner = getAttribute<Player?>(self, "slug2:owner", null)
        if (owner != null && attacker != owner) return false
        if (style != CombatStyle.MELEE) {
            if (shouldSendMessage && attacker is Player) sendMessage(attacker, "Only melee attacks can hurt the Slug Prince.")
            return false
        }
        return true
    }

    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        val hit = state.estimatedHit
        if (hit > 0 && victim is Player) victim.skills.decrementPrayerPoints(hit.toDouble())
    }

    override fun tick(self: NPC): Boolean {
        val owner = getAttribute<Player?>(self, "slug2:owner", null) ?: return true
        if (!owner.isActive || owner.location.z != self.location.z || !owner.location.withinDistance(self.location, 24)) {
            removeAttribute(owner, SlugMenaceListeners.ATTR_PRINCE)
            self.clear()
            return false
        }
        return true
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val owner = getAttribute<Player?>(self, "slug2:owner", null) ?: return
        if (stage(owner) == HAVE_GLUE) SlugMenaceListeners.princeDead(owner, self.location)
    }
}

/**
 * Gluing the torn page (interface 460, the controls on 462 in place of the inventory): three fragments lie over the
 * page, each to be flipped, turned and slid until it fits. A fragment is a layer (13 to 15) holding a model (1 to 3)
 * with an outline (layer 16 to 18, model 4 to 6) shown while it is selected; the eight animations of base 1113
 * (4811 to 4818) are its four turns, then the same four flipped. The page is whole with every fragment at no offset,
 * unturned and unflipped.
 */
object FragmentPuzzle {
    const val PAGE = 460
    const val CONTROL = 462
    const val STEP = 5
    private const val ATTR = "slug2:puzzle"
    /** What to press next, for the quest guide ({attr:slug2:puzzle-next}) and whoever follows it. */
    const val ATTR_NEXT = "/save:slug2:puzzle-next"
    private val START = intArrayOf(-35, 20, 1, 1, 30, -25, 3, 0, 15, 30, 2, 1) // x, y, turn, flip of each fragment
    private val SELECT = intArrayOf(22, 23, 24)
    private val SHOW = intArrayOf(25, 26, 27)
    const val ROTATE = 28
    const val UP = 29
    const val RIGHT = 30
    const val LEFT = 31
    const val DOWN = 32
    const val FLIP = 33

    class State(val at: IntArray = START.clone(), val selected: BooleanArray = BooleanArray(3), val shown: BooleanArray = BooleanArray(3) { true })

    fun state(player: Player): State {
        var s = getAttribute<State?>(player, ATTR, null)
        if (s == null) { s = State(); setAttribute(player, ATTR, s) }
        return s
    }

    fun open(player: Player) {
        if (vb(player, SlugMenace.VB_FIXED_PAGE) == 1) return
        openInterface(player, PAGE)
        openSingleTab(player, CONTROL)
        draw(player)
    }

    fun solved(s: State) = s.at.all { it == 0 }

    /** The next press that brings the first unsolved fragment home. */
    fun next(s: State): String {
        val piece = (0..2).firstOrNull { p -> (0..3).any { s.at[p * 4 + it] != 0 } } ?: return "done"
        for (other in 0..2) if (other != piece && s.selected[other]) return "untick Select for Piece ${other + 1} (button ${SELECT[other]})"
        if (!s.selected[piece]) return "tick Select for Piece ${piece + 1} (button ${SELECT[piece]})"
        val (x, y) = s.at[piece * 4] to s.at[piece * 4 + 1]
        return when {
            s.at[piece * 4 + 3] != 0 -> "Flip Piece (button $FLIP)"
            s.at[piece * 4 + 2] != 0 -> "Rotate (button $ROTATE)"
            x < 0 -> "Move Right (button $RIGHT)"
            x > 0 -> "Move Left (button $LEFT)"
            y > 0 -> "Move Up (button $UP)"
            else -> "Move Down (button $DOWN)"
        }
    }

    /** For quest_helper: the control to press next, while the page is unsolved. */
    fun puzzleClicks(player: Player): List<Map<String, Any>>? {
        if (vb(player, SlugMenace.VB_FIXED_PAGE) == 1) return null
        val press = next(state(player))
        val button = Regex("button (\\d+)").find(press)?.groupValues?.get(1)?.toInt() ?: return null
        return listOf(linkedMapOf<String, Any>("interface" to CONTROL, "component" to button, "option" to press.substringBefore(" (")))
    }

    fun click(player: Player, button: Int) {
        if (vb(player, SlugMenace.VB_FIXED_PAGE) == 1) return
        val s = state(player)
        when (button) {
            in SELECT -> s.selected[button - SELECT[0]] = !s.selected[button - SELECT[0]]
            in SHOW -> s.shown[button - SHOW[0]] = !s.shown[button - SHOW[0]]
            else -> for (p in 0..2) if (s.selected[p]) when (button) {
                ROTATE -> s.at[p * 4 + 2] = (s.at[p * 4 + 2] + 1) % 4
                FLIP -> s.at[p * 4 + 3] = 1 - s.at[p * 4 + 3]
                UP -> s.at[p * 4 + 1] -= STEP
                DOWN -> s.at[p * 4 + 1] += STEP
                LEFT -> s.at[p * 4] -= STEP
                RIGHT -> s.at[p * 4] += STEP
            }
        }
        draw(player)
        if (solved(s)) finish(player)
    }

    private fun draw(player: Player) {
        val s = state(player)
        for (p in 0..2) {
            val (x, y) = s.at[p * 4] to s.at[p * 4 + 1]
            val anim = 4811 + s.at[p * 4 + 2] + 4 * s.at[p * 4 + 3]
            for (layer in intArrayOf(13 + p, 16 + p)) PacketRepository.send(RepositionChild::class.java, ChildPositionContext(player, PAGE, layer, x, y))
            for (model in intArrayOf(1 + p, 4 + p)) sendAnimationOnInterface(player, anim, PAGE, model)
            setComponentVisibility(player, PAGE, 13 + p, !s.shown[p])
            setComponentVisibility(player, PAGE, 16 + p, !(s.shown[p] && s.selected[p]))
        }
        setComponentVisibility(player, PAGE, 12, true)
        setComponentVisibility(player, PAGE, 19, true)
        setAttribute(player, ATTR_NEXT, next(s))
    }

    private fun finish(player: Player) {
        for (f in FRAGMENTS) removeItem(player, f)
        removeItem(player, SLUG_GLUE)
        addItemOrDrop(player, PAGE_3)
        setVb(player, SlugMenace.VB_FIXED_PAGE, 1)
        removeAttribute(player, ATTR)
        setAttribute(player, ATTR_NEXT, "done")
        for (layer in 13..18) setComponentVisibility(player, PAGE, layer, true)
        setComponentVisibility(player, PAGE, 12, false)
        setComponentVisibility(player, PAGE, 19, false)
        sendChat(player, "That's it, it all makes sense now!")
    }
}

/** The Commorb's Playback: the information logs of this assignment. */
class PlaybackDialogue : DialogueLabeller() {
    override fun addConversation() {
        options(
            DialogueOption("current", "Current Assignment", skipPlayer = true),
            DialogueOption("current", "Previous Assignments", skipPlayer = true),
            title = "Select Information"
        )
        label("current")
            options(
                DialogueOption("witchaven", "Witchaven", skipPlayer = true),
                DialogueOption("glyphs", "Receive Glyph Transcription", skipPlayer = true,
                    optionIf = { p, _ -> stage(p) == DOOR_SCANNED && !hasAnItem(p, TRANSCRIPTION, true).exists() }),
                DialogueOption("cancel", "Cancel", skipPlayer = true),
                title = "Choose information log."
            )
        label("witchaven")
            options(
                DialogueOption("dossier", "Dossier on Witchaven", skipPlayer = true),
                DialogueOption("related", "Related Information", skipPlayer = true, optionIf = { p, _ -> stage(p) >= MET_ONIALL }),
                DialogueOption("cancel", "Cancel", skipPlayer = true),
                title = "Select Information Log"
            )
        label("related")
            options(
                DialogueOption("oniall", "Col O'Niall", skipPlayer = true),
                DialogueOption("cancel", "Cancel", skipPlayer = true),
                title = "Select Dossier"
            )
        label("dossier")
            exec { player, _ -> closeDialogue(player); SlugMenaceListeners.dossier(player, "witchaven") }
        label("oniall")
            exec { player, _ -> closeDialogue(player); SlugMenaceListeners.dossier(player, "oniall") }
        label("glyphs")
            exec { player, _ ->
                closeDialogue(player)
                if (freeSlots(player) == 0) sendMessage(player, "You do not have enough space in your inventory.")
                else addItem(player, TRANSCRIPTION)
            }
        label("cancel")
            exec { player, _ -> closeDialogue(player) }
    }
}

/** At stage 7, talking to Maledict: the Mayor walks into the church and makes him one of the family. */
class MaledictCutscene(player: Player) : Cutscene(player) {
    private val church = Location(2726, 3283, 0)

    override fun setup() {
        setExit(player.location)
        loadRegion(church.regionId)
        val px = player.location.x - (church.x and 0x3f.inv())
        val py = player.location.y - (church.y and 0x3f.inv())
        teleport(player, px, py)
        addNPC(MALEDICT, church.localX, church.localY, Direction.WEST)
        addNPC(HOBB, church.localX - 8, church.localY, Direction.EAST)   // in at the church door, 2718,3283
    }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeFromBlack(); moveCamera(church.localX - 4, church.localY - 6, 500); rotateCamera(church.localX - 2, church.localY); timedUpdate(2) }
            1 -> { move(getNPC(HOBB)!!, church.localX - 1, church.localY); timedUpdate(8) }
            2 -> {
                val hobb = getNPC(HOBB)!!
                face(hobb, getNPC(MALEDICT)!!)
                sendChat(hobb, "Welcome to the family Brother Maledict")
                timedUpdate(3)
            }
            3 -> { transformNpc(getNPC(MALEDICT)!!, MALEDICT_FAMILY, 100); timedUpdate(3) }
            4 -> end { setStage(player, SlugMenace.MALEDICT_TAKEN) }
        }
    }
}
