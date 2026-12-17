package content.quest.whileguthixsleeps

import content.quest.whileguthixsleeps.WhileGuthixSleeps.Companion as Q
import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.world.map.Location

/** The White Knights' Castle, Draynor's spy and Betty's counter: the teleorb, the serum, the seed and the sketch. */
object WgsCastle {
    private const val SPY = "Forming a fellowship/Capturing a spy"
    private const val SER = "Forming a fellowship/Making a replacement serum"
    private const val USE = "Forming a fellowship/Using the serum"

    /** The cell north of Thaerisk: the spy is kept here from his capture to the end of the quest. */
    fun cellDoor(p: Player) {
        val s = Q.stage(p)
        val inside = p.location.y >= 3344
        when {
            inside -> teleport(p, W.CELL_OUTSIDE)
            s == Q.MAKE_SERUM && inInventory(p, W.SUPER_SERUM) || s == Q.SKETCH -> teleport(p, W.CELL_INSIDE)
            s == Q.SQUALL_DISGUISE && WgsTalk.wearingSquall(p) -> squallTrip(p)
            else -> sendDialogue(p, WgsTranscript.box("$SPY/Trying to open the cell gate").ifEmpty { "The gate is securely locked." })
        }
    }

    fun drawers(p: Player) {
        if (freeSlots(p) < 2) { sendMessage(p, "You need two free spaces."); return }
        if (!inInventory(p, W.CHARCOAL)) addItemOrDrop(p, W.CHARCOAL)
        if (!inInventory(p, W.PAPYRUS)) addItemOrDrop(p, W.PAPYRUS)
        sendDialogue(p, WgsTranscript.box("$USE/Searching the drawer for papyrus and charcoal").ifEmpty { "You find some charcoal and papyrus." })
    }

    fun plantOrb(p: Player, npc: NPC) {
        if (Q.stage(p) != Q.PLANT_TELEORB) { sendMessage(p, "You have no reason to do that."); return }
        if (npc.id == W.OUTSIDER) {
            WgsTalk.play(p, "$SPY/Talking to a suspicious outsider/Planting a teleorb on him", W.OUTSIDER); return
        }
        WgsTalk.play(p, "$SPY/Talking to a shady stranger/Planting a teleorb on him", W.SPY_DRAYNOR)
        removeItem(p, W.TELEORB)
        Q.setStage(p, Q.SERUM_BROKE)
        runTask(p, 3) { sendMessage(p, "The teleorb pulls the stranger away. You should return to the castle.") }
    }

    /** The druid's juice breaks; the cutscene is the transcript's group conversation. */
    private const val VB_COUNTER = 1537 // Betty's counter: 2 the seed on it, 3 enriched (1 is The Hand in the Sand's vial)
    private const val VB_PATCH = 5533   // the herb patch on the castle's top floor: 1 growing, 2 ready

    /** Betty's counter and the castle's herb patch, as this player has left them. */
    fun show(p: Player) {
        val s = Q.stage(p)
        if (s == Q.ENRICHED_SEED) setVarbit(p, VB_COUNTER, when {
            Q.flag(p, "seed-enriched") != 0 -> if (inInventory(p, W.ENRICHED_SEED)) 0 else 3
            Q.flag(p, "seed-on-counter") != 0 -> 2
            else -> 0
        }, true)
        setVarbit(p, VB_PATCH, when (s) { Q.RECRUIT_ONE -> 1; Q.HARVEST, Q.MAKE_SERUM -> 2; else -> 0 }, true)
    }

    fun lensOnCounter(p: Player) {
        if (Q.flag(p, "seed-on-counter") == 0) { sendMessage(p, "There's nothing on the counter to focus the light on."); return }
        if (p.location != W.BETTY_DOORWAY) { sendMessage(p, "You need to stand in the doorway so the sunlight passes through the lens."); return }
        Q.setFlag(p, "seed-enriched")
        show(p)
        sendDialogue(p, WgsTranscript.box("$SER/Creating the enriched seed").ifEmpty { "You focus the light through the lens onto the seed." })
    }

    fun takeSeed(p: Player) {
        if (Q.flag(p, "seed-enriched") == 0) { sendMessage(p, "You find nothing of interest."); return }
        if (!inInventory(p, W.ENRICHED_SEED)) addItemOrDrop(p, W.ENRICHED_SEED)
        show(p)
        sendDialogue(p, WgsTranscript.box("$SER/Taking the enriched seed").ifEmpty { "You take the enriched seed." })
    }

    fun plant(p: Player) {
        if (Q.stage(p) != Q.PLANT_SEED || !removeItem(p, W.ENRICHED_SEED)) { sendMessage(p, "You have no reason to plant that here."); return }
        if (!hasLevelStat(p, Skills.FARMING, 65)) { addItemOrDrop(p, W.ENRICHED_SEED); sendMessage(p, "You need a Farming level of 65 to plant this."); return }
        animate(p, 2291)
        rewardXP(p, Skills.FARMING, 50.0)
        sendDialogue(p, WgsTranscript.box("$SER/Planting the seed").ifEmpty { "You plant the enriched snapdragon seed." })
        Q.setStage(p, Q.RECRUIT_ONE)
    }

    fun harvest(p: Player) {
        if (Q.stage(p) != Q.HARVEST && Q.stage(p) != Q.MAKE_SERUM) { sendMessage(p, "It isn't ready yet."); return }
        if (inInventory(p, W.ENRICHED_SNAPDRAGON) || inInventory(p, W.SUPER_SERUM)) { sendMessage(p, "You have all you need of it."); return }
        if (p.spellBookManager.spellBook != core.game.node.entity.player.link.SpellBookManager.SpellBook.MODERN.getInterfaceId()) {
            sendMessage(p, "The herb withers at your touch. Perhaps the druid's magic only answers a standard spellbook."); return
        }
        animate(p, 2282)
        addItemOrDrop(p, W.ENRICHED_SNAPDRAGON)
        sendDialogue(p, WgsTranscript.box("$USE/Harvesting the enriched snapdragon").ifEmpty { "You pick the enriched snapdragon." })
    }

    fun mixSerum(p: Player) {
        if (!hasLevelStat(p, Skills.HERBLORE, 65)) { sendMessage(p, "You need a Herblore level of 65 to make that."); return }
        if (!removeItem(p, W.ENRICHED_SNAPDRAGON) || !removeItem(p, W.TRUTH_SERUM)) return
        addItemOrDrop(p, W.SUPER_SERUM)
        rewardXP(p, Skills.HERBLORE, 100.0)
        sendDialogue(p, WgsTranscript.box("$USE/Mixing the truth serum").ifEmpty { "You mix the enriched snapdragon into the truth serum." })
    }

    fun serumOnSpy(p: Player) {
        if (Q.stage(p) != Q.MAKE_SERUM || !removeItem(p, W.SUPER_SERUM)) { sendMessage(p, "Nothing interesting happens."); return }
        Q.setStage(p, Q.SKETCH)
        WgsTalk.play(p, "$USE/Talking to the shady stranger while inside the cell with the serum", W.SPY_CELL_TALK)
    }

    /** Charcoal on papyrus is this quest's sketch now: asked by Darkness of Hallowvale's listener, which owns the pair. */
    fun sketching(p: Player) = Q.stage(p) == Q.SKETCH && p.location.y >= 3344

    fun sketch(p: Player) {
        if (!sketching(p)) { sendMessage(p, "You have nothing to sketch."); return }
        if (!removeItem(p, W.PAPYRUS)) return
        addItemOrDrop(p, W.SKETCH)
        Q.setStage(p, Q.SKETCH_TO_IDRIA)
        sendItemDialogue(p, W.SKETCH, "You sketch the suspect from the stranger's description.")
    }

    /**
     * Dressed as the Dark Squall, through the cell: the teleswitch takes the player to Lucien's camp, where the roof of
     * the Chaos Temple overlooks the heroes' last stand ([WgsCatacombs.ledge]).
     */
    fun squallTrip(p: Player) {
        teleport(p, W.LUCIEN_CAMP, TeleportManager.TeleportType.NORMAL)
        sendMessage(p, "The teleorb's magic wrenches you north, into Lucien's camp.")
    }
}

/** Under the Black Knights' Fortress: the carved tile, the catacombs, Silif's cell and the Dark Squall's rooms. */
object WgsCatacombs {
    private const val SQ = "The Dark Squall"
    private val CHARGE_SPELLS = setOf(63, 65, 67, 70) // charge water, earth, fire, air orb (modern spellbook buttons)

    fun searchTile(p: Player) {
        if (Q.stage(p) < Q.CHARGE_TILE && Q.stage(p) < Q.COMPLETE) { sendMessage(p, "You find nothing of interest."); return }
        if (Q.flag(p, "tile-open") != 0 || Q.stage(p) >= Q.COMPLETE) { enter(p); return }
        sendMessage(p, "The carved orb on the tile looks as though it could hold a charge. Perhaps a charge orb spell, cast on it...")
    }

    /** Called by the charge orb spells when cast on the carved tile (see the `// academy:` line in the spell). */
    @JvmStatic
    fun charged(p: Player): Boolean {
        if (Q.stage(p) != Q.CHARGE_TILE) return false
        Q.setFlag(p, "tile-open")
        Q.setStage(p, Q.CATACOMBS)
        sendDialogue(p, WgsTranscript.box("$SQ/Opening the trapdoor to the Black Knight Catacombs"))
        return true
    }

    fun enter(p: Player) {
        if (Q.stage(p) < Q.CATACOMBS && Q.stage(p) < Q.COMPLETE) { sendMessage(p, "The tile won't budge."); return }
        teleport(p, W.CATACOMBS_ARRIVAL)
        sendMessage(p, "You climb down into the catacombs.")
    }

    fun leave(p: Player) {
        teleport(p, Location.create(1868, 4237, 0))
    }

    fun cell(p: Player) {
        // the door is the cell's west side; from within it opens to anyone
        if (p.location.x >= 3044) { teleport(p, Location.create(3043, 10039, 2)); return }
        if (Q.stage(p) != Q.CATACOMBS || !inInventory(p, W.CELL_KEY)) { sendMessage(p, "The cell door is locked."); return }
        Q.setFlag(p, "silif-cell")
        teleport(p, Location.create(3044, 10039, 2))
        sendMessage(p, "You unlock the cell door.")
    }

    fun hqDoor(p: Player, door: Scenery) {
        val inside = p.location.y >= 10090 && p.location.z == 1
        if (!inside && Q.stage(p) < Q.CATACOMBS) { sendMessage(p, "The door is locked from the other side."); return }
        teleport(p, if (inside) Location.create(3016, 10046, 2) else W.HQ_ENTRY)
        if (!inside) WgsSilif.atTheMaps(p)
    }

    /** The middle of the rope bridge is gone: it is jumped, either way. */
    fun bridge(p: Player, end: Scenery) {
        val to = Location.create(end.location.x, if (end.location.y == 9945) 9950 else 9945, 1)
        forceMove(p, p.location, to, 0, 60)
    }

    /** The northern wardrobe's suit, the second of the two the player needs: the first comes off the knights. */
    fun eliteWardrobe(p: Player) {
        if (Q.stage(p) != Q.CATACOMBS || Q.flag(p, "hq-armour") != 0) { sendMessage(p, "The wardrobe is empty."); return }
        if (freeSlots(p) < 3) { sendMessage(p, "You need three free spaces for what is in here."); return }
        Q.setFlag(p, "hq-armour")
        for (piece in W.ELITE) addItem(p, piece)
        sendDialogue(p, "You find some elite black armour.")
    }

    /** The southern wardrobe's robes of the Dark Squall: the pieces the player lacks. */
    fun squallWardrobe(p: Player) {
        val lacking = intArrayOf(W.SQUALL_HAT, W.SQUALL_TOP, W.SQUALL_BOTTOM).count { !inInventory(p, it) && !inEquipment(p, it) }
        if (!noRoom(p, lacking)) WgsTalk.play(p, "$SQ/Searching the southern wardrobe in the Dark Squall inner base", W.SILIF_JAIL)
    }

    fun keyRack(p: Player) {
        if (Q.stage(p) != Q.CATACOMBS || inInventory(p, W.CELL_KEY)) { sendMessage(p, "There's nothing here you need."); return }
        if (noRoom(p, 1)) return
        addItem(p, W.CELL_KEY)
        sendDialogue(p, "You search the key rack and find a tiny key.")
    }

    fun desk(p: Player, desk: Scenery) {
        when {
            desk.location.x <= 3029 && take(p, "hq-runes", "You take the runes from the table.", W.LAW, W.DEATH) -> return
            desk.location.x >= 3035 && take(p, "hq-food", "You take the food and potion from the desk.", W.LOBSTER, W.RESTORE) -> return
            desk.location.x in 3030..3034 && Q.stage(p) == Q.SQUALL_DISGUISE && !inInventory(p, W.STRANGE_TELEORB) -> {
                addItemOrDrop(p, W.STRANGE_TELEORB); Q.setFlag(p, "strange-orb")
                sendDialogue(p, "You find a strange orb-like object, similar to the commorb.")
            }
            else -> sendMessage(p, "You search the desk, but find nothing of use.")
        }
    }

    /** What lies on a table, once: false when it is taken already. */
    private fun take(p: Player, flag: String, text: String, vararg items: Int): Boolean {
        if (Q.flag(p, flag) != 0) return false
        if (noRoom(p, items.size)) return true
        Q.setFlag(p, flag)
        for (item in items) addItem(p, item)
        sendDialogue(p, text)
        return true
    }

    private fun noRoom(p: Player, slots: Int): Boolean {
        if (freeSlots(p) >= slots) return false
        sendMessage(p, "You don't have enough inventory space to take what is here.")
        return true
    }

    fun useOnSilif(p: Player, item: Int) {
        if (Q.flag(p, "silif-cell") == 0) { sendMessage(p, "You can't reach him through the bars."); return }
        if (item in W.RESTORES) WgsTalk.play(p, "$SQ/Using the restoration potion on Silif directly", W.SILIF_JAIL)
        else WgsTalk.play(p, "$SQ/Using food on Silif directly", W.SILIF_JAIL)
    }

    /** The Dark Squall's room, up the ladder: Silif must be by the map and the player disguised. */
    fun ladderUp(p: Player) {
        val s = Q.stage(p)
        when {
            s >= Q.COMPLETE -> teleport(p, W.SQUALL_ROOM)
            s == Q.SUROK_CAUGHT -> WgsTalk.play(p, "$SQ/Attempting to climb the ladder to Surok after defeating him", W.SILIF_ARMOUR)
            // beaten but not yet tagged: he is still where he fell
            s == Q.CATACOMBS && Q.flag(p, "surok-beaten") != 0 -> { teleport(p, W.SQUALL_ROOM); WgsFights.fallen(p) }
            s == Q.CATACOMBS && Q.flag(p, "silif-map") != 0 && WgsTalk.wearingElite(p) -> {
                teleport(p, W.SQUALL_ROOM)
                WgsTalk.play(p, "$SQ/Climbing up the ladder in the inner base", W.DARK_SQUALL)
                // the fight begins when the talk is heard out (WgsTalk.ended), or here when it was closed
                submitWorldPulse(object : core.game.system.task.Pulse(2) {
                    override fun pulse(): Boolean {
                        if (!p.isActive || !p.location.withinDistance(W.SQUALL_ROOM, 16)) return true
                        if (p.dialogueInterpreter.dialogue != null) return false
                        WgsFights.surok(p)
                        return true
                    }
                })
            }
            s == Q.CATACOMBS -> WgsTalk.play(p, "$SQ/Talking to the Elite Black Knight by the ladder", W.ELITE_KNIGHT_LADDER)
            s == Q.SQUALL_DISGUISE && inInventory(p, W.STRANGE_TELEORB) -> strangeOrb(p)
            else -> sendMessage(p, "An elite black knight blocks the way.")
        }
    }

    fun strangeOrb(p: Player) {
        if (Q.stage(p) != Q.SQUALL_DISGUISE) { sendMessage(p, "The orb is dark."); return }
        if (!WgsTalk.wearingSquall(p)) { sendMessage(p, "You had better be wearing the Dark Squall's robes when this takes you wherever it goes."); return }
        removeItem(p, W.STRANGE_TELEORB)
        WgsCastle.squallTrip(p)
    }

    /** The roof of the Chaos Temple: the heroes' last stand plays out below (the transcript's "Lucien's wrath"). */
    fun ledge(p: Player) {
        teleport(p, W.TEMPLE_ROOF)
        if (Q.stage(p) != Q.SQUALL_DISGUISE) return
        lock(p, 6)
        val heroes = W.UNDEAD_HEROES.mapIndexed { i, id -> WgsFights.spawn(p, id, Location.create(2944 + i, 3812, 0), attack = false) }
        val lucien = WgsFights.spawn(p, W.LUCIEN, Location.create(2946, 3815, 0), attack = false)
        runTask(p, 2) { WgsTalk.play(p, "$SQ/Lucien's wrath", W.LUCIEN) }
        runWorldTask(40) {
            (heroes + lucien).forEach { if (it.isActive) it.clear() }
            Q.setStage(p, Q.AFTER_TEMPLE)
        }
    }
}
