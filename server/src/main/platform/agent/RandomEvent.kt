package platform.agent

import content.event.random.RandomEvents
import content.event.random.CandlelightInterface
import content.event.random.DrillDemonUtils
import content.event.random.EvilBobUtils
import content.event.random.FreakUtils
import content.event.random.MazeInterface
import content.event.random.MimeActivity
import content.event.random.PilloryInterface
import content.event.random.SurpriseExamUtils
import core.api.LoginListener
import core.api.getAttribute
import core.api.log
import core.api.queueScript
import core.api.stopExecuting
import core.game.interaction.QueueStrength
import core.tools.Log
import core.api.getVarbit
import core.game.node.entity.player.Player
import core.game.system.timer.impl.AntiMacro
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.ZoneBorders

/**
 * The random event the player is in, for observe: its name, how to finish it, and what a player with a screen would
 * see that an agent cannot (signs on mats, tail feathers, the mime's act, pictures on a panel). Kidnapping events are
 * known by the area the player is in; the rest by the event NPC the engine assigned (AntiMacro's "re-npc").
 */
object RandomEvent {
    private const val IGNORED = "Ignoring it for about 3 minutes notes your inventory and teleports you to Lumbridge."
    private const val FIGHT = "It attacks you: fight it, or run more than 8 tiles away and it vanishes."

    private val HOW = mapOf(
        "maze" to "Reach the centre of the maze and Touch the Strange shrine at (2911, 4575); that returns you, with a reward that grows with the time left. No key is needed. Walls in the way open with interact {target: \"Wall\", option: \"Open\"}; a few only open from one side (\"I don't think that's the right way\"). Chests on the way (Open) hold small rewards.",
        "drill demon" to "Sergeant Damien calls an exercise. Use the exercise mat whose sign shows it (interact {target: \"Exercise mat\", option: \"Use\", x, y}, mats in see.mats); the signs reshuffle after every exercise. Four right returns you with a camouflage piece.",
        "freaky forester" to "Talk to the Freaky Forester: he names a pheasant by its tail feathers (see.pheasant, with where they are). Attack that pheasant, Take the raw pheasant, Talk-to him to hand it over, then Enter the Portal.",
        "surprise exam" to "Talk to Mr. Mordaut. He shows three items (see.pattern) and four answers (see.answers): pick the one that belongs with them with press_button {interface: 103, component: 10-13} (10 is the first answer). Three right, and he names a door (see.door); Open that door to leave with a Book of knowledge.",
        "candlelight" to "Light every tall candle and none of the short ones (see.candles), then Talk-to Pious Pete. A candle: interact {target: \"Candle\", option: \"Light\", x, y} opens the candle panel aimed at it, press_button {interface: 178, component: 3} lights it, component 9 closes the panel.",
        "quiz master" to "The Quiz Master shows three pictures: dialogue_choose the odd one out. Four right returns you with a reward.",
        "mime" to "Copy the mime. After he performs (see.mimeDid), an emote panel opens: press_button {interface: 188, component} for the same emote: Think 2, Cry 3, Laugh 4, Dance 5, Climb rope 6, Lean 7, Glass box 8, Glass wall 9. Three right returns you.",
        "pillory" to "Unlock the cage (interact {target: \"Cage\", option: \"Unlock\"}). The panel shows a spinning lock and three swinging keys (see.lock, see.keys): press the key whose shape matches the lock, press_button {interface: 189, component: 8, 9 or 10}. Get the needed number right in a row (3, one more after each mistake, up to 6).",
        "evil bob" to "Talk to a Servant: they point at the fishing spot Evil Bob likes (see.spot). Take a Small fishing net from the beach, Net at a fishing spot in that area, use the fishlike thing on the Uncooking pot, then use the raw fishlike thing on Evil Bob. When he falls asleep, Enter the Portal.",
        "sandwich lady" to "Talk-to her: she says which food to take (\"Have a ...\"). Pick it on the panel with press_button {interface: 297, component}: baguette 7, triangle sandwich 8, square sandwich 9, roll 10, meat pie 11, kebab 12, chocolate bar 13. $IGNORED",
        "genie" to "Talk-to the Genie: he gives a lamp; rub it (inventory_option Rub) and pick a skill for experience. $IGNORED",
        "certer" to "Talk-to Giles: he shows a picture (see.picture) and three names; press the line naming it with press_button {interface: 184, component: 8, 9 or 10} (first, second, third line). $IGNORED",
        "drunken dwarf" to "Talk-to the Drunken Dwarf: he gives you food. Ignore him and he attacks.",
        "rick turpentine" to "Talk-to Rick Turpentine: he gives you a reward. Ignore him and he attacks.",
        "strange plant" to "Pick the fruit (interact {target: \"Strange plant\", option: \"Pick\"}) within a minute, once it has grown; otherwise it attacks.",
        "evil chicken" to FIGHT, "rock golem" to FIGHT, "river troll" to FIGHT, "shade" to FIGHT, "zombie" to FIGHT, "tree spirit" to FIGHT,
        "swarm" to "A swarm attacks you: run more than 10 tiles away and it vanishes.",
    )

    /** Kidnapping events, by the area they hold the player in. */
    private val AREAS = listOf(
        "maze" to ZoneBorders.forRegion(11591),
        "drill demon" to DrillDemonUtils.DD_AREA,
        "freaky forester" to FreakUtils.freakArea,
        "surprise exam" to ZoneBorders.forRegion(7502),
        "candlelight" to ZoneBorders.forRegion(7758),
        "quiz master" to ZoneBorders.forRegion(7754),
        "mime" to ZoneBorders.forRegion(8010),
        "evil bob" to ZoneBorders(3400, 4762, 3443, 4793),
    )

    /** The kidnapping event holding [p], by the area it stands in. */
    private fun holding(p: Player): String? = AREAS.firstOrNull { it.second.insideBorder(p.location) }?.first
        ?: (if (getAttribute<Location?>(p, "/save:original-loc", null) != null && p.location in PilloryInterface.LOCATIONS) "pillory" else null)

    /** Ends a running event as finishing it would: the event NPC goes, a kidnapped player goes back, its dialogue closes. */
    fun end(p: Player) {
        AntiMacro.terminateEventNpc(p)
        if (getAttribute<Location?>(p, "/save:original-loc", null) != null) content.event.random.returnPlayer(p)
        // the event's dialogue is unclosable (its chatbox refuses to close); drop that guard, then close it
        p.interfaceManager.chatbox?.closeEvent = null
        p.dialogueInterpreter.close()
        p.interfaceManager.closeChatbox()
    }

    /**
     * With world.random_events off, a player who logs in held by an event (saved inside one) is returned, unless they
     * turned random events on for themself; the client's toggle is told which it is.
     */
    class ReturnAtLogin : LoginListener {
        override fun login(player: Player) {
            // two ticks on, once the save's attributes are in place
            queueScript(player, 2, QueueStrength.SOFT) {
                core.game.system.timer.impl.AntiMacro.sendOptIn(player)
                val held = holding(player)
                if (held != null && !core.game.system.timer.impl.AntiMacro.rolls(player)) { end(player); log(this::class.java, Log.INFO, "returned ${player.username} from the $held random event (world.random_events is off)") }
                stopExecuting(player)
            }
        }
    }

    fun active(a: Agent, p: Player): Map<String, Any?>? {
        val name = holding(p)
            ?: AntiMacro.getEventNpc(p)?.takeIf { it.isActive }?.let { npc ->
                RandomEvents.values().firstOrNull { it.npc::class == npc::class }?.name?.lowercase()?.replace('_', ' ')
            }
            ?: return null
        val see = try { see(a, p, name) } catch (e: Exception) { emptyMap() }
        val npc = AntiMacro.getEventNpc(p)?.takeIf { it.isActive }
        return linkedMapOf<String, Any?>("name" to name, "how" to (if (npc != null && npc.quiet && npc.ask != null && holding(p) == null) "It asks you to come with it: Talk-to it and answer. Ignored, it leaves within a minute, with no harm done." else HOW[name] ?: "Talk to the event's character and follow what it says.")) +
            (if (npc != null) mapOf("npc" to mapOf("name" to npc.name, "x" to npc.location.x, "y" to npc.location.y)) else emptyMap()) +
            (if (see.isNotEmpty()) mapOf("see" to see) else emptyMap())
    }

    private fun tiles(b: ZoneBorders, z: Int, ids: Collection<Int>): List<Pair<Int, Location>> {
        val out = ArrayList<Pair<Int, Location>>()
        for (x in b.southWestX..b.northEastX) for (y in b.southWestY..b.northEastY) {
            val o = RegionManager.getObject(x, y, z) ?: continue
            if (o.id in ids) out.add(o.id to o.location)
        }
        return out
    }

    private fun at(l: Location) = mapOf("x" to l.x, "y" to l.y)

    private fun see(a: Agent, p: Player, name: String): Map<String, Any?> = when (name) {
        "maze" -> mapOf("shrine" to mapOf("x" to 2911, "y" to 4575), "ticksLeft" to getAttribute(p, MazeInterface.MAZE_ATTRIBUTE_TICKS_LEFT, 0))
        "drill demon" -> {
            val signs = mapOf(DrillDemonUtils.DD_SIGN_JOG to "jog", DrillDemonUtils.DD_SIGN_SITUP to "sit ups", DrillDemonUtils.DD_SIGN_PUSHUP to "push ups", DrillDemonUtils.DD_SIGN_JUMP to "star jumps")
            mapOf(
                "called" to signs[getAttribute(p, DrillDemonUtils.DD_KEY_TASK, -1)],
                "correct" to getAttribute(p, DrillDemonUtils.DD_CORRECT_COUNTER, 0),
                "mats" to tiles(ZoneBorders(3155, 4815, 3170, 4825), 0, (10076..10079).toList()).map { (id, l) ->
                    at(l) + mapOf("sign" to signs[getVarbit(p, DrillDemonUtils.getVarbitForId(id))])
                })
        }
        "freaky forester" -> {
            val want = getAttribute(p, FreakUtils.freakTask, -1)
            val tails = mapOf(2459 to 1, 2460 to 2, 2461 to 3, 2462 to 4)
            val near = RegionManager.getLocalNPCs(p.location, 30).filter { it.id == want && it.isActive }.sortedBy { it.location.getDistance(p.location) }
            mapOf("pheasant" to tails[want]?.let { "the $it-tailed pheasant" }, "pheasantsLikeIt" to near.take(3).map { at(it.location) },
                "done" to getAttribute(p, FreakUtils.freakComplete, false))
        }
        "surprise exam" -> {
            val items = a.session.models[SurpriseExamUtils.INTERFACE].orEmpty()
            val itemName = { c: Int -> items[c]?.let { core.cache.def.impl.ItemDefinition.forId(it.second).name } }
            val doors = mapOf(2188 to "red cross", 2189 to "blue star", 2192 to "purple circle", 2193 to "green square")
            val door = getAttribute(p, SurpriseExamUtils.SE_DOOR_KEY, -1)
            mapOf("pattern" to SurpriseExamUtils.INTER_PATTERN_CHILDS.map(itemName), "answers" to SurpriseExamUtils.INTER_OPTION_CHILDS.map(itemName),
                "correct" to getAttribute(p, SurpriseExamUtils.SE_KEY_CORRECT, 0),
                "door" to doors[door]?.let { d -> mapOf("name" to d) + (tiles(ZoneBorders.forRegion(7502), 0, listOf(door)).firstOrNull()?.let { at(it.second) } ?: emptyMap()) })
        }
        "candlelight" -> {
            val c = getAttribute(p, CandlelightInterface.CANDLELIGHT_CANDLE_ARRAY, IntArray(11))
            mapOf("candles" to CandlelightInterface.CANDLE_LOC_ARRAY.mapIndexed { i, l ->
                at(l) + mapOf("candle" to when (c[i]) { 0 -> "tall, unlit"; 1 -> "tall, lit"; else -> "short" })
            })
        }
        "mime" -> mapOf("mimeDid" to MimeActivity.MimeEmote.values().firstOrNull { it.anim == content.event.random.lastEmote }?.name?.lowercase()?.replace('_', ' '))
        "pillory" -> {
            val m = a.session.models[PilloryInterface.PILLORY_LOCK_INTERFACE].orEmpty()
            val shape = { c: Int, base: Int -> m[c]?.second?.let { "shape ${it - base + 1}" } }
            mapOf("lock" to shape(4, 9753), "keys" to mapOf("8" to shape(5, 9749), "9" to shape(6, 9749), "10" to shape(7, 9749)))
        }
        "evil bob" -> {
            val zone = getAttribute(p, EvilBobUtils.assignedFishingZone, "")
            val spots = mapOf(EvilBobUtils.northFishingZone to "north", EvilBobUtils.southFishingZone to "south", EvilBobUtils.eastFishingZone to "east", EvilBobUtils.westFishingZone to "west")
            spots.entries.firstOrNull { it.key.toString() == zone }?.let { (b, side) ->
                mapOf("spot" to mapOf("side" to side, "x" to (b.southWestX + b.northEastX) / 2, "y" to (b.southWestY + b.northEastY) / 2))
            } ?: emptyMap()
        }
        "certer" -> {
            val model = a.session.models[184]?.get(7)?.second
            val pictures = mapOf(1923 to "A bowl.", 6189 to "A fish.", 6190 to "A bass.", 6191 to "A sword.", 6192 to "A battleaxe.", 6193 to "A helmet.",
                6194 to "A kiteshield.", 6195 to "A pair of shears.", 6196 to "A shovel.", 6197 to "A ring.", 6198 to "A necklace.")
            val picture = pictures.entries.firstOrNull { core.cache.def.impl.ItemDefinition.forId(it.key).interfaceModelId == model }?.value
            val lines = a.session.texts[184].orEmpty()
            mapOf("picture" to picture, "lines" to listOf(1, 2, 3).map { lines[it] })
        }
        else -> emptyMap()
    }
}
