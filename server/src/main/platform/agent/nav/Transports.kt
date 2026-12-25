package platform.agent.nav

import content.data.Quests
import content.travel.Gliders
import content.travel.Ships
import core.ServerConstants
import core.cache.def.impl.ItemDefinition
import core.cache.def.impl.SceneryDefinition
import core.game.global.action.ClimbActionHandler
import core.game.global.action.SpecialLadders
import core.game.interaction.IntType
import core.game.interaction.InteractionListeners
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.system.config.DoorConfigLoader
import core.game.world.map.Location
import core.game.world.map.Region
import core.game.world.map.RegionManager
import java.io.File
import java.io.FileReader
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser

/** A tile as one int: plane, x and y (each under 16384). */
fun tileKey(x: Int, y: Int, z: Int) = (z shl 28) or (x shl 14) or y
fun keyX(k: Int) = (k shr 14) and 0x3fff
fun keyY(k: Int) = k and 0x3fff
fun keyZ(k: Int) = k ushr 28
fun keyLoc(k: Int) = Location(keyX(k), keyY(k), keyZ(k))
fun Location.key() = tileKey(x, y, z)

/** Tile keys of several sets read as one, each kept as it is (Collision.NeverWalked.safeKeys shares them between
 *  players' views) rather than copied together. */
class Tiles(parts: List<Set<Int>>) : AbstractSet<Int>() {
    // one set handed for two places (the Land of Snow's) is read once
    private val parts = parts.filterIndexed { i, s -> s.isNotEmpty() && (0 until i).none { parts[it] === s } }
    override val size: Int get() = parts.sumOf { it.size }
    override fun contains(element: Int) = parts.any { element in it }
    override fun iterator(): Iterator<Int> = parts.asSequence().flatten().iterator()
}

/** What the requirement checks read, copied from the player so a plan can run off the game thread. */
class PlayerView(val levels: IntArray, val quests: Map<Quests, Int>, val coins: Int, val carried: Set<Int>, val entrana: Boolean, val everything: Boolean = false, val combat: Int = 126, val varbits: Map<Int, Int> = emptyMap(), val floor: Set<Int> = emptySet(),
    /** The part of [floor] where a step is a slide in its direction (ice), so the answer's diagonal lines are stepped onto diagonally. */
    val slides: Set<Int> = emptySet(),
    /** Carries something that cuts a web: a weapon with a slashing style, or a knife (SlashWebPlugin). */
    val blade: Boolean = false,
    /** The teleports the player can start where they stand (the Construction cape's, the house's): a trip's first leg only. */
    val teleports: List<Teleport> = emptyList(),
    /** The rope tied in Lumbridge Swamp's dark hole (the player's global data), which its climb down needs. */
    val swampRope: Boolean = false,
    /** The part of [slides] on ice, where a step slides on to the next obstacle: [slideTo] (x, y, z, dx, dy) is the tile key it stops on. */
    val ice: Set<Int> = emptySet(),
    val slideTo: ((Int, Int, Int, Int, Int) -> Int)? = null,
    /** Carries or wears a lit light source (or a cape that glows): the dark caves' insects leave a lit player alone (DarkZone). */
    val lit: Boolean = true) {
    companion object {
        /** Nothing is met: a plan with this view uses only free crossings. */
        val NOBODY = PlayerView(IntArray(Skills.SKILL_NAME.size) { 1 }, emptyMap(), 0, emptySet(), true)
        /** Every requirement met: what a blocked route is planned with to name what blocks it. */
        val EVERYTHING = PlayerView(IntArray(Skills.SKILL_NAME.size) { 99 }, emptyMap(), Int.MAX_VALUE, emptySet(), true, true)

        /** All of the ice, not the answer's line alone (a player who slid off it, a verify run, still plans whole slides
         *  from where they stand): the same tiles for everyone, so made once. */
        private val ICE: Set<Int> by lazy {
            Collision.NEVER_WALKED.filter { it.slideTo != null }.flatMap { n -> (n.x1..n.x2).flatMap { x -> (n.y1..n.y2).map { y -> Location(x, y, n.z) } } }
                .filter { content.quest.myths.LandOfSnow.onIce(it) }.map { it.key() }.toSet()
        }

        fun of(player: Player): PlayerView {
            val carried = HashSet<Int>()
            player.inventory.toArray().forEach { if (it != null) carried.add(it.id) }
            player.equipment.toArray().forEach { if (it != null) carried.add(it.id) }
            // keys on a carried steel key ring open what the loose key opens (content.quest.KeyRing.hasKey)
            if (player.inventory.containsItem(core.game.node.item.Item(content.quest.KeyRing.RING))) carried.addAll(content.quest.KeyRing.onRing(player))
            // tools on the toolbelt count as carried, as they do for the game's own checks (content.item.Toolbelt.holds): a hammer
            // on the belt opened the Bandos stronghold's door, but travel_to said "needs a hammer"
            carried.addAll(content.skill.slayer.SlayerRewards.of(player).tools.filter { content.item.Toolbelt.holds(player, it) })
            return PlayerView(
                IntArray(Skills.SKILL_NAME.size) { player.skills.getStaticLevel(it) },
                Quests.values().associateWith { player.questRepository.getStage(it) },
                player.inventory.getAmount(995),
                carried,
                ItemDefinition.canEnterEntrana(player),
                combat = player.properties.currentCombatLevel,
                varbits = Req.Varbit.ids.associateWith { core.api.getVarbit(player, it) },
                floor = Tiles(Collision.NEVER_WALKED.map { it.safeKeys(player) }),
                slides = Tiles(Collision.NEVER_WALKED.filter { it.slide }.map { it.safeKeys(player) }),
                ice = ICE,
                slideTo = Collision.NEVER_WALKED.firstNotNullOfOrNull { it.slideTo }?.let { f -> { x, y, z, dx, dy -> f(player, x, y, z, dx, dy).key() } },
                blade = org.rs09.consts.Items.KNIFE_946 in carried || (listOfNotNull(player.equipment[core.game.container.impl.EquipmentContainer.SLOT_WEAPON]) +
                    player.inventory.toArray().filterNotNull().filter { it.definition.hasAction("wield") || it.definition.hasAction("equip") })
                    .any { w -> core.game.node.entity.combat.equipment.WeaponInterface.getWeaponInterface(w)?.attackStyles?.any { it.bonusType == core.game.node.entity.combat.equipment.WeaponInterface.BONUS_SLASH } == true },
                teleports = Teleports.of(player),
                swampRope = player.savedData.globalData.hasTiedLumbridgeRope(),
                lit = content.data.LightSource.hasActiveLightSource(player) ||
                    content.skill.skillcapes.SkillcapePerks.isActive(content.skill.skillcapes.SkillcapePerks.CONSTANT_GLOW, player),
            )
        }
    }
}

/** A requirement on a crossing, checked the way the content checks it; [text] is what a blocked route says. */
sealed class Req(val text: String) {
    abstract fun met(v: PlayerView): Boolean
    override fun toString() = text

    class Skill(val skill: Int, val level: Int) : Req("$level ${Skills.SKILL_NAME[skill]}") {
        override fun met(v: PlayerView) = v.levels[skill] >= level
    }
    class Quest(val quest: Quests, val stage: Int = 100) : Req(if (stage >= 100) quest.questName else "progress in ${quest.questName}") {
        override fun met(v: PlayerView) = (v.quests[quest] ?: 0) >= stage
    }
    class Coins(val amount: Int) : Req("$amount coins") {
        override fun met(v: PlayerView) = v.coins >= amount
    }
    class Item(val ids: Set<Int>, label: String) : Req(label) {
        override fun met(v: PlayerView) = ids.any { it in v.carried }
    }
    /** A RuneLite row's varbit check ("496=1", "487>10"), read from the player when the content sets the same varbit. */
    class Varbit(val id: Int, val op: Char, val value: Int) : Req("varbit $id $op $value (quest progress)") {
        init { ids.add(id) }
        override fun met(v: PlayerView): Boolean { val have = v.varbits[id] ?: 0; return when (op) { '>' -> have > value; '<' -> have < value; else -> have == value } }
        companion object { val ids: MutableSet<Int> = java.util.concurrent.ConcurrentHashMap.newKeySet() }
    }
    class Any(val of: List<Req>) : Req(of.joinToString(" or ") { it.text }) {
        override fun met(v: PlayerView) = of.any { it.met(v) }
    }
    object Blade : Req("a sharp blade to slash the web (a slashing weapon or a knife)") {
        override fun met(v: PlayerView) = v.blade
    }
    object NoWeapons : Req("no weapons or armour (Entrana)") {
        override fun met(v: PlayerView) = v.entrana
    }
    object SwampRope : Req("a rope tied in the dark hole (use a rope on it first)") {
        override fun met(v: PlayerView) = v.swampRope
    }
    /** A crossing the traveller never takes: the agent does it itself, and the planner's blocked reason says how. */
    class Manual(how: String) : Req(how) {
        override fun met(v: PlayerView) = false
    }
}

/** What to click: an object at its own tile, or an NPC by id near [x],[y] (never the nearest by name). */
data class Click(val npc: Boolean, val id: Int, val x: Int, val y: Int, val z: Int, val option: String)

enum class EdgeKind { DOOR, STAIRS, SHIP, GLIDER, SPIRIT_TREE, SHORTCUT, TELEPORT, OTHER }

/**
 * A crossing from tile [from] to tile [to] by one click. [answer] is set when the click opens a dialogue or interface
 * the agent has to answer itself (a destination to pick); the executor hands it back. [scripted] marks a crossing whose
 * option has its own content handler (often a quest or key lock), so a failure there is worth naming.
 */
class Edge(
    val kind: EdgeKind, val from: Int, val to: Int, val cost: Int, val click: Click, val name: String,
    val reqs: List<Req> = emptyList(), val answer: String? = null, val scripted: Boolean = false, val ticks: Int = 10,
    /** A second option on the same spot once the first has worked: a closed trapdoor is opened, then climbed down. */
    val then: String? = null,
    /** The button (interface, component) that picks this crossing's destination on the interface its click opens: the trip presses it. */
    val press: Pair<Int, Int>? = null,
    /** The option that picks this crossing's destination in the option menu its click opens (a spirit tree's list): the trip picks it. */
    val pick: String? = null,
    /** What the trip does for the player just before the click (buying the Shantay pass the gate takes). */
    val before: ((Player) -> Unit)? = null,
    /** A teleport from where the trip starts (kind TELEPORT): the trip runs its start, then its piece in the house. */
    val teleport: Teleport? = null,
) {
    /** The crossing's identity for failure memory: the click, not the tile it was reached from. */
    val crossing: String get() = if (teleport != null) "teleport:${teleport.name}" else "${click.option}@${click.x},${click.y},${click.z}#${click.id}${if (answer != null || press != null) ">" + keyX(to) + "," + keyY(to) else ""}"
    fun usable(v: PlayerView) = v.everything || reqs.all { it.met(v) }
    override fun toString() = "$name (${click.option}) ${keyX(from)},${keyY(from)},${keyZ(from)} -> ${keyX(to)},${keyY(to)},${keyZ(to)}"
}

class TransportGraph(val edges: List<Edge>, val notes: Map<String, Int>) {
    private val byFrom: Map<Int, List<Edge>> = edges.groupBy { it.from }
    fun from(k: Int): List<Edge> = byFrom[k] ?: emptyList()
    fun counts(): Map<EdgeKind, Int> = edges.groupingBy { it.kind }.eachCount()

    companion object {
        const val DOOR_COST = 4
        const val ANSWER_COST = 30
        const val CHAOS_PORTAL = 28779
        const val WILDERNESS_DITCH = 23271
        const val KBD_LEVER = 1816
        const val BRIMHAVEN_DUNGEON = 5083
        /** The Kalphite Lair's tunnel from the desert and the crack in it down to the Queen, untied (a rope tied: id + 1). */
        const val KALPHITE_TUNNEL = 3827
        const val KALPHITE_CRACK = 23609

        fun defaultRunelite() = File(ServerConstants.DATA_PATH ?: "data", "academy/transports.json")

        /** What a trip does for the player before a crossing's click ([Edge.before]), by name, so a saved graph (NavSnapshot) names it. */
        val BEFORE: Map<String, (Player) -> Unit> = mapOf(
            // the Shantay Pass's Quick-pass takes a pass: bought for Shantay's 5 coins when none is carried
            "shantay pass" to { p ->
                if (!p.inventory.contains(org.rs09.consts.Items.SHANTAY_PASS_1854, 1) && p.inventory.remove(core.game.node.item.Item(995, 5))) {
                    p.inventory.add(core.game.node.item.Item(org.rs09.consts.Items.SHANTAY_PASS_1854))
                    core.api.sendMessage(p, "You buy a Shantay pass from Shantay for 5 coins.")
                }
            },
            // the Kalphite tunnel and the crack down to the Queen are climbed down a rope tied to them (KalphiteEntranceHandler),
            // which unties itself after a while: the carried rope tied first when the one beside the player is untied
            "kalphite rope" to { p ->
                val l = p.location
                (-4..4).flatMap { dx -> (-4..4).map { dy -> dx to dy } }.firstNotNullOfOrNull { (dx, dy) ->
                    RegionManager.getObject(l.x + dx, l.y + dy, l.z, KALPHITE_TUNNEL) ?: RegionManager.getObject(l.x + dx, l.y + dy, l.z, KALPHITE_CRACK)
                }?.let { content.area.desert.KalphiteEntranceHandler.tie(p, it) }
            },
            // Brimhaven Dungeon's entrance lets in whoever paid Saniboch (BrimhavenDungeonListeners): paid as his Pay does
            "saniboch" to { p ->
                if (!p.getAttribute("saniboch:paid", false) && !p.achievementDiaryManager.getDiary(core.game.node.entity.player.link.diary.DiaryType.KARAMJA).isComplete &&
                    p.inventory.remove(core.game.node.item.Item(995, 875))) {
                    p.setAttribute("saniboch:paid", true)
                    core.api.sendMessage(p, "You pay Saniboch 875 coins.")
                }
            },
        )
    }

    /**
     * The graph, built alongside [Collision.build] where the engine's map may be touched (startup or the game thread):
     * [region] reads a region's doors, webs, reeds and ladders while the engine has it loaded (the build's visit), and
     * [finish] makes their edges once the map is whole, in the regions' order, as a door or ladder on a region's edge
     * is used from or lands in the next.
     */
    class Scan {
        private val b = Builder()
        private val found = HashMap<Int, List<() -> Unit>>()

        fun region(id: Int) { found[id] = b.scanRegion(id) }

        fun finish(map: Collision, regions: List<Int>, runelite: File? = defaultRunelite()): TransportGraph {
            b.map = map
            for (id in regions) found[id]?.forEach { it() }
            b.handTable()
            b.crossings(File(ServerConstants.DATA_PATH ?: "data", "academy/crossings.json"))
            if (runelite != null && runelite.exists()) b.runelite(runelite)
            return TransportGraph(b.edges, b.notes)
        }
    }

    private class Builder {
        lateinit var map: Collision
        val edges = ArrayList<Edge>()
        val notes = LinkedHashMap<String, Int>()
        fun note(k: String) { notes[k] = (notes[k] ?: 0) + 1 }

        fun options(s: Scenery): List<String> = s.definition.options?.map { it?.lowercase() ?: "" } ?: emptyList()
        fun scripted(id: Int, option: String) = InteractionListeners.get(id, IntType.SCENERY.ordinal, option) != null

        /**
         * The scanned regions' objects that have an option or a quest-state form, by tile, as [scanRegion] found them:
         * the hand table and the RuneLite rows look for their click among them ([nearObject]) after the regions are
         * given back.
         */
        val objects = HashMap<Int, ArrayList<Scenery>>()
        val scanned = HashSet<Int>()

        /** What the engine says of a region's objects, read while it is loaded; the edges come of it once [map] is whole. */
        fun scanRegion(id: Int): List<() -> Unit> {
            val later = ArrayList<() -> Unit>()
            val region = RegionManager.forId(id)
            if (!region.isLoaded) return later
            scanned.add(id)
            for (cx in 0 until 8) for (cy in 0 until 8) for (z in 0 until Region.PLANES) {
                val chunk = region.chunks[cx][cy][z] ?: continue
                for (ox in 0 until 8) for (oy in 0 until 8) {
                    for (s in chunk.getObjects(ox, oy)) {
                        if (s == null || !s.isRenderable) continue
                        // and the Kalphite Lair's untied tunnel and crack, which a rope is used on (they have no option of their own)
                        if (s.definition.options?.any { it != null } == true || s.definition.childrenIds?.isNotEmpty() == true || s.id == KALPHITE_TUNNEL || s.id == KALPHITE_CRACK)
                            objects.getOrPut(tileKey(((id shr 8) shl 6) + (cx shl 3) + ox, ((id and 0xff) shl 6) + (cy shl 3) + oy, z)) { ArrayList() }.add(s)
                        val opts = options(s)
                        if (opts.isEmpty()) continue
                        if ("open" in opts) when (s.id) {
                            org.rs09.consts.Scenery.WALL_3626 -> {} // the Maze's walls that don't open
                            in content.event.random.MazeInterface.OPENING_WALLS -> later.add { mazeWall(s) }
                            else -> later.add { door(s) }
                        }
                        if ("slash" in opts) later.add { web(s) }
                        if ("push through" in opts) later.add { reeds(s) }
                        if (s.id in JUNGLE_BUSHES) later.add { bush(s) }
                        if (s.id !in VINES) for (o in listOf("climb-up", "climb-down", "walk-up", "walk-down", "climb")) if (o in opts) later.add(ladder(s, o))
                    }
                }
            }
            return later
        }

        /**
         * A web across a passage (SlashWebPlugin): slashed with a blade, which may take a few tries, and gone for a
         * while after. A wall-like web is a door's shape; one that fills its tile is crossed between the two tiles
         * either side of it.
         */
        fun web(s: Scenery) {
            if (s.type == 0) return door(s, "Slash", listOf(Req.Blade), 30)
            val l = s.location
            val click = Click(false, s.id, l.x, l.y, l.z, "Slash")
            for ((dx, dy) in listOf(1 to 0, 0 to 1)) {
                if (!map.walkable(l.x - dx, l.y - dy, l.z) || !map.walkable(l.x + dx, l.y + dy, l.z)) continue
                val a = tileKey(l.x - dx, l.y - dy, l.z); val b = tileKey(l.x + dx, l.y + dy, l.z)
                edges.add(Edge(EdgeKind.DOOR, a, b, 2 * DOOR_COST, click, "Web", listOf(Req.Blade), ticks = 30))
                edges.add(Edge(EdgeKind.DOOR, b, a, 2 * DOOR_COST, click, "Web", listOf(Req.Blade), ticks = 30))
            }
        }

        /**
         * A jungle bush of Karamja's south (JungleBushHandler): chopped with a machete, the player is walked onto its
         * tile. The Kharazi Jungle's edge is several bushes deep, so each is entered from any side that is floor or
         * another bush.
         */
        fun bush(s: Scenery) {
            val l = s.location
            val to = tileKey(l.x, l.y, l.z)
            if (!bushes.add(to)) return
            val click = Click(false, s.id, l.x, l.y, l.z, "Chop-down")
            for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                val from = tileKey(l.x + dx, l.y + dy, l.z)
                if (!map.walkable(l.x + dx, l.y + dy, l.z) && objects[from]?.any { it.id in JUNGLE_BUSHES } != true) continue
                edges.add(Edge(EdgeKind.DOOR, from, to, 2 * DOOR_COST, click, "Jungle Bush", listOf(MACHETE), ticks = 10))
            }
        }
        val bushes = HashSet<Int>()

        /** Reeds across a path (the swamp below the cliffs of Ullek): pushed through from either side to the tile past them. */
        fun reeds(s: Scenery) {
            val l = s.location
            val click = Click(false, s.id, l.x, l.y, l.z, "Push through")
            for ((dx, dy) in listOf(1 to 0, 0 to 1)) {
                if (!map.walkable(l.x - dx, l.y - dy, l.z) || !map.walkable(l.x + dx, l.y + dy, l.z)) continue
                val a = tileKey(l.x - dx, l.y - dy, l.z); val b = tileKey(l.x + dx, l.y + dy, l.z)
                edges.add(Edge(EdgeKind.DOOR, a, b, 2 * DOOR_COST, click, "Reeds", ticks = 10))
                edges.add(Edge(EdgeKind.DOOR, b, a, 2 * DOOR_COST, click, "Reeds", ticks = 10))
            }
        }

        fun door(s: Scenery, option: String = "Open", need: List<Req> = emptyList(), ticks: Int = 8) {
            val l = s.location
            val a: Int; val b: Int
            when (s.type) {
                // a straight door: its own tile and the one it faces
                0 -> {
                    val (dx, dy) = when (s.rotation) { 0 -> -1 to 0; 1 -> 0 to 1; 2 -> 1 to 0; else -> 0 to -1 }
                    if (!map.walkable(l.x, l.y, l.z) || !map.walkable(l.x + dx, l.y + dy, l.z)) { note("doors with no floor on a side"); return }
                    a = tileKey(l.x, l.y, l.z); b = tileKey(l.x + dx, l.y + dy, l.z)
                }
                // a diagonal door blocks its own tile: the two tiles across it (the Wizards' Tower ladder room's, rotation 1)
                9 -> {
                    val dy = if (s.rotation % 2 == 1) 1 else -1
                    if (!map.walkable(l.x - 1, l.y - dy, l.z) || !map.walkable(l.x + 1, l.y + dy, l.z)) { note("diagonal doors with no floor on a side"); return }
                    a = tileKey(l.x - 1, l.y - dy, l.z); b = tileKey(l.x + 1, l.y + dy, l.z)
                }
                else -> return
            }
            val click = Click(false, s.id, l.x, l.y, l.z, option)
            val name = s.definition.name ?: "Door"
            val scripted = option == "Open" && (DoorConfigLoader.forId(s.id) == null || scripted(s.id, "open"))
            val reqs = need + (KEYED[s.id]?.let { listOf(it) } ?: emptyList())
            // the Black Knights' meeting room, from the west: its guard warns you off and the way in is to answer that
            // you're going in anyway (FortressGuardDialogue; the way to the cabbage hole, as 2009's)
            fun answer(from: Int, to: Int) = if (s.id == MEETING_ROOM_DOOR && keyX(from) < keyX(to)) "I don't care. I'm going in anyway." else null
            // a door that takes its key one way only: the Elemental Workshop's odd looking wall north into the workshop
            // (EWListeners: out again needs none)
            fun inward(from: Int, to: Int) = KEYED_NORTHWARD[s.id]?.takeIf { keyY(from) < keyY(to) }?.let { listOf(it) } ?: emptyList()
            // the Edgeville dungeon's gates north into the Wilderness warn first (382, EdgevilleNodePlugin): the trip presses "Enter Wilderness"
            fun press(from: Int, to: Int) = if (s.id in WILDERNESS_GATES && keyY(from) < keyY(to)) Pair(382, 18) else null
            for ((from, to) in listOf(a to b, b to a)) {
                if (s.id in NORTHWARD_ONLY && keyY(to) < keyY(from)) continue
                edges.add(Edge(EdgeKind.DOOR, from, to, DOOR_COST, click, name, reqs + inward(from, to), answer(from, to), scripted = scripted, ticks = ticks, press = press(from, to)))
            }
        }

        /**
         * A wall of the Maze random event that opens (MazeInterface): the player is walked through it, onto the tile it
         * faces even when that is the shrine's own (the last wall in, the shrine touched from where it stands); a
         * one-way wall is no crossing from the tiles it refuses.
         */
        fun mazeWall(s: Scenery) {
            if (s.type != 0) return door(s)
            val l = s.location
            val (dx, dy) = when (s.rotation) { 0 -> -1 to 0; 1 -> 0 to 1; 2 -> 1 to 0; else -> 0 to -1 }
            val refused = content.event.random.MazeInterface.ONE_WAY_WALL[l].orEmpty().map { it.key() }
            val click = Click(false, s.id, l.x, l.y, l.z, "Open")
            val a = tileKey(l.x, l.y, l.z); val b = tileKey(l.x + dx, l.y + dy, l.z)
            for ((from, to) in listOf(a to b, b to a)) {
                if (!map.walkable(keyX(from), keyY(from), l.z) || from in refused) continue
                edges.add(Edge(EdgeKind.DOOR, from, to, DOOR_COST, click, "Wall", scripted = true))
            }
        }

        /**
         * Doors and stairs whose handler lets a player through only with a key or a quest: Taverley dungeon's gate to
         * the blue dragons (TaverleyDungeonListeners, both ways), and the stairs down into the tunnel under White Wolf
         * Mountain, where Austri and Vestri turn away anyone who has not finished Fishing Contest (StairInteraction).
         */
        val MEETING_ROOM_DOOR = 2338
        val JUNGLE_BUSHES = setOf(2892, 2893)
        /** The Polypore Dungeon's vines: their handler lands beside the vine at the other end (Polypore.vineLanding), up to five tiles off the scan's ladder guess, so crossings.json holds their rows and the scan leaves them. */
        val VINES = content.area.polypore.Polypore.let { setOf(it.VINE_DOWN, it.VINE_DOWN_TOP, it.VINE_UP, it.VINE_UP_BOTTOM) }
        val MACHETE = Req.Item(setOf(org.rs09.consts.Items.MACHETE_975, org.rs09.consts.Items.JADE_MACHETE_6315, org.rs09.consts.Items.OPAL_MACHETE_6313,
            org.rs09.consts.Items.RED_TOPAZ_MACHETE_6317), "a machete")
        val WILDERNESS_GATES = intArrayOf(29319, 29320)
        /** The Corporeal Beast's cave passages: into his lair, and between the cave's first room and the second. */
        val CORP_PASSAGES = setOf(37929, 38811)
        /** Doors that open into a place only: Draynor Manor's front doors slam shut behind you and won't open from
         *  inside (DraynorManorPlugin), so the way out is another door. */
        val NORTHWARD_ONLY = setOf(134, 135)
        /** Stairs whose own handler lands elsewhere than the engine's ladder rule guesses: Draynor Manor's big staircase
         *  climbs to the landing north of it (DraynorManorPlugin), and a trip waiting at the guess never saw it get across. */
        val LANDS = mapOf(11498 to Location(3108, 3366, 1),
            // the Waterbirth Island dungeon's ladder down to the Dagannoth Kings and the lair's up (WaterBirthDungeonZone)
            10230 to Location(2899, 4450, 0), 10229 to Location(1912, 4367, 0))
        val KEYED_NORTHWARD: Map<Int, Req> = Req.Item(setOf(org.rs09.consts.Items.BATTERED_KEY_2887), "a battered key").let { key -> mapOf(26114 to key, 26115 to key) }

        val KEYED = mapOf(org.rs09.consts.Scenery.GATE_2623 to Req.Item(setOf(org.rs09.consts.Items.DUSTY_KEY_1590), "a dusty key"),
            55 to Req.Quest(Quests.FISHING_CONTEST), 57 to Req.Quest(Quests.FISHING_CONTEST),
            // the Dig Site's workmen's gates never open (TheDigSiteListeners): routes through them stopped at "for Dig Site workmen only"
            *intArrayOf(org.rs09.consts.Scenery.GATE_24560, org.rs09.consts.Scenery.GATE_24561).map { it to Req.Manual("the Dig Site's workmen's gate, which stays locked") }.toTypedArray(),
            // the Experiment Cave's entrance to the mausoleum ladder takes a cavern key each time (Creature of Fenkenstrain)
            // Trollheim's rocks are climbed in climbing boots (TrollheimPlugin "climb")
            *intArrayOf(3722, 3723, 3748, 3790, 3791, 3803, 3804, 9303, 9304, 9305, 9306, 9327).map { it to Req.Item(setOf(org.rs09.consts.Items.CLIMBING_BOOTS_3105), "climbing boots, worn") }.toTypedArray(),
            org.rs09.consts.Scenery.ENTRANCE_5170 to Req.Item(setOf(org.rs09.consts.Items.CAVERN_KEY_4184), "a cavern key (the level 51 Experiment drops it; the chest by the mausoleum ladder holds one)"),
            // the guilds' doors open only at the guild's level (FishingGuild, CraftingGuildListeners, ChefGuildDoorPlugin,
            // RangingGuildPlugin, WizardGuildPlugin): routes went through them and stopped (300-tick detours). The worn apron and chef's hat
            // the crafting and cooks' doors also ask for are not here: a route cannot put them on.
            2025 to Req.Skill(Skills.FISHING, 68), 2647 to Req.Skill(Skills.CRAFTING, 40), 2712 to Req.Skill(Skills.COOKING, 32),
            2514 to Req.Skill(Skills.RANGE, 40), 1600 to Req.Skill(Skills.MAGIC, 66), 1601 to Req.Skill(Skills.MAGIC, 66),
            // Lumbridge Swamp's dark hole is climbed down only on a rope tied there (LumbridgeSwampHoleListener)
            org.rs09.consts.Scenery.DARK_HOLE_5947 to Req.SwampRope,
            // the museum guards turn back anyone without The Dig Site at the cleaning area's gate and back doors (MuseumInteractionListener)
            *intArrayOf(org.rs09.consts.Scenery.GATE_24536, org.rs09.consts.Scenery.DOOR_24565, org.rs09.consts.Scenery.DOOR_24567)
                .map { it to Req.Quest(Quests.THE_DIG_SITE) }.toTypedArray(),
            // the Fremennik Isles' north bridges (IslesListeners Bridges.mended): the west and central once the quest is past
            // their mending, the runite isle's after the quest
            *intArrayOf(21310, 21311, 21312, 21313).map { it to Req.Quest(Quests.THE_FREMENNIK_ISLES, 12) }.toTypedArray(),
            21314 to Req.Quest(Quests.THE_FREMENNIK_ISLES), 21315 to Req.Quest(Quests.THE_FREMENNIK_ISLES),
            // Miscellania's courtyard ladder: the guard lets the regent down only with Vargas's scroll or after Royal Trouble
            // (RoyalTroubleListeners.mayEnterDungeon); routes from Etceteria went down it and stopped at him
            content.quest.royaltrouble.RoyalTroubleListeners.LADDER_DOWN to Req.Any(listOf(Req.Quest(Quests.ROYAL_TROUBLE),
                Req.Varbit(content.quest.royaltrouble.RoyalTrouble.VB_MISC, '>', content.quest.royaltrouble.RoyalTrouble.M_SCROLL - 1))))

        /** The walkable tiles an object is used from: beside its footprint, with no wall between. */
        fun useTiles(s: Scenery): List<Int> {
            val l = s.location
            var sx = s.definition.sizeX
            var sy = s.definition.sizeY
            if (s.rotation % 2 == 1) { val t = sx; sx = sy; sy = t }
            val out = ArrayList<Int>()
            for (i in 0 until sx) {
                if (map.walkable(l.x + i, l.y - 1, l.z) && map.at(l.x + i, l.y - 1, l.z) and 0x02 == 0) out.add(tileKey(l.x + i, l.y - 1, l.z))
                if (map.walkable(l.x + i, l.y + sy, l.z) && map.at(l.x + i, l.y + sy, l.z) and 0x20 == 0) out.add(tileKey(l.x + i, l.y + sy, l.z))
            }
            for (j in 0 until sy) {
                if (map.walkable(l.x - 1, l.y + j, l.z) && map.at(l.x - 1, l.y + j, l.z) and 0x08 == 0) out.add(tileKey(l.x - 1, l.y + j, l.z))
                if (map.walkable(l.x + sx, l.y + j, l.z) && map.at(l.x + sx, l.y + j, l.z) and 0x80 == 0) out.add(tileKey(l.x + sx, l.y + j, l.z))
            }
            // a ladder or trapdoor one stands on (no clip) is used from its own tile
            if (map.walkable(l.x, l.y, l.z)) out.add(tileKey(l.x, l.y, l.z))
            return out
        }

        /** Where the ladder leads, asked of the engine now (its far end is another object); its edges, once [map] is whole. */
        fun ladder(s: Scenery, option: String): () -> Unit {
            val l = s.location
            val special = SpecialLadders.getDestination(l) ?: LANDS[s.id]
            val dests: List<Pair<Location, String?>> = when {
                special != null -> listOf(special to null)
                option == "climb" -> {
                    val up = ClimbActionHandler.getLadder(s, false)?.let { ClimbActionHandler.getDestination(it) }
                    val down = ClimbActionHandler.getLadder(s, true)?.let { ClimbActionHandler.getDestination(it) }
                    when {
                        up != null && down != null -> listOf(up to "choose \"Climb up\"", down to "choose \"Climb down\"")
                        up != null -> listOf(up to null)
                        down != null -> listOf(down to null)
                        else -> emptyList()
                    }
                }
                else -> listOfNotNull(ClimbActionHandler.getLadder(s, option.endsWith("down"))?.let { ClimbActionHandler.getDestination(it) }?.let { it to null })
            }
            return fun() {
                if (dests.isEmpty()) { note("ladders leading nowhere"); return }
                val from = useTiles(s)
                if (from.isEmpty()) { note("ladders with no tile to use them from"); return }
                val name = s.definition.name ?: "Ladder"
                val scripted = special == null && scripted(s.id, option)
                for ((dest, answer) in dests) {
                    if (!map.walkable(dest.x, dest.y, dest.z)) { note("ladders landing on no floor"); continue }
                    val click = Click(false, s.id, l.x, l.y, l.z, option.replaceFirstChar { it.uppercase() })
                    for (f in from) edges.add(Edge(EdgeKind.STAIRS, f, dest.key(), if (answer != null) 3 + ANSWER_COST else 3, click, name, KEYED[s.id]?.let { listOf(it) } ?: emptyList(), answer = answer, scripted = scripted, ticks = 6))
                }
            }
        }

        /** NPC spawns by id from npc_spawns.json: where an NPC crossing's click exists on this map. */
        val spawns: Map<Int, List<Location>> by lazy {
            val out = HashMap<Int, MutableList<Location>>()
            val file = File(ServerConstants.CONFIG_PATH ?: "data/configs/", "npc_spawns.json")
            if (!file.exists()) return@lazy out
            for (e in JSONParser().parse(FileReader(file)) as JSONArray) {
                val o = e as JSONObject
                val id = o["npc_id"].toString().toInt()
                for (part in o["loc_data"].toString().split("-")) {
                    val n = part.trim('{', '}', ' ').split(",")
                    if (n.size >= 3) out.getOrPut(id) { ArrayList() }.add(Location(n[0].trim().toInt(), n[1].trim().toInt(), n[2].trim().toInt()))
                }
            }
            out
        }

        fun spawnNear(ids: IntArray, near: Location, radius: Int): Pair<Int, Location>? {
            for (id in ids) {
                val l = spawns[id]?.filter { it.z == near.z }?.minByOrNull { cheb(it, near) } ?: continue
                if (cheb(l, near) <= radius) return id to l
            }
            return null
        }

        /** A walkable tile near [l] on its plane (an NPC's spawn tile may be inside a counter or a boat's rail). */
        fun stand(l: Location): Int? {
            for (r in 0..3) for (dx in -r..r) for (dy in -r..r) if (map.walkable(l.x + dx, l.y + dy, l.z)) return tileKey(l.x + dx, l.y + dy, l.z)
            return null
        }

        /** A walkable tile next to [l] that reaches it with no wall between. */
        fun beside(l: Location): Int? {
            for (dx in -1..1) for (dy in -1..1) if ((dx != 0 || dy != 0) && map.walkable(l.x + dx, l.y + dy, l.z) && map.reaches(l.x + dx, l.y + dy, l.x, l.y, l.z)) return tileKey(l.x + dx, l.y + dy, l.z)
            return null
        }

        fun npcEdge(kind: EdgeKind, ids: IntArray, near: Location, option: String, to: Location, name: String, reqs: List<Req>, answer: String? = null, ticks: Int = 20, radius: Int = 12, press: Pair<Int, Int>? = null) {
            val (id, at) = spawnNear(ids, near, radius) ?: run { note("$kind clicks missing on this map"); return }
            // beside the NPC, not on its spawn tile: a player standing on an NPC has to step off before its option runs
            val from = beside(at) ?: stand(at) ?: run { note("$kind clicks missing on this map"); return }
            val dest = stand(to) ?: run { note("$kind landing on no floor"); return }
            edges.add(Edge(kind, from, dest, ticks + (if (answer != null) ANSWER_COST else 0), Click(true, id, at.x, at.y, at.z, option), name, reqs, answer, true, ticks, press = press))
        }

        /**
         * Crossings 2009scape's own content drives: ships (the Ships table and the NPC options that sail them),
         * gliders and spirit trees. Requirements are the ones those handlers check.
         */
        /**
         * The academy's own crossings, data/academy/crossings.json: content whose way across the scan can't read (a quest's rope
         * swing, pipe, lever or gate), one click from a tile to a tile. Each row: name, kind (shortcut|other), from and
         * to as [x, y, z], click {id, x, y, z, option, npc?}, both (adds the way back), ticks, then (a second option on
         * the spot once the first worked), answer (a dialogue the agent answers itself), pick (the option the trip
         * chooses in the dialogue the click opens, clicking on through its lines: Jarvald's YES), press ([interface,
         * button] the trip presses on the window the click opens: Waterbirth Island's cave warning), and reqs of the forms
         * {quest, stage}, {skill, level}, {item: [ids], label}, {coins} or {varbit, op, value}. Every row is scripted (its option
         * has its own handler); a row whose tiles have no floor is dropped with a note. A row with manual (how the
         * agent gets across by itself) needs no click: the traveller never takes it, and a trip that would cross there
         * comes back blocked with that text (the Underground Pass grid, whose inner stones [Collision.NEVER_WALKED]
         * keeps off the map).
         */
        fun crossings(file: File) {
            if (!file.exists()) return
            val questByName = Quests.values().associateBy { it.questName.lowercase() }
            fun tile(v: Any?): Location? = (v as? JSONArray)?.let { a -> Location((a[0] as Number).toInt(), (a[1] as Number).toInt(), (a.getOrNull(2) as? Number)?.toInt() ?: 0) }
            rows@ for (e in JSONParser().parse(FileReader(file)) as JSONArray) {
                val o = e as JSONObject
                val from = tile(o["from"]) ?: continue
                val to = tile(o["to"]) ?: continue
                val manual = o["manual"]?.toString()
                val c = o["click"] as? JSONObject
                if (c == null && manual == null) { note("crossings with no click"); continue }
                val click = if (c != null) Click(c["npc"] == true, (c["id"] as Number).toInt(), (c["x"] as Number).toInt(), (c["y"] as Number).toInt(), (c["z"] as? Number)?.toInt() ?: 0, c["option"].toString())
                    else Click(false, 0, from.x, from.y, from.z, "walk")
                val reqs = ArrayList<Req>()
                if (manual != null) reqs.add(Req.Manual(manual))
                for (r in (o["reqs"] as? JSONArray).orEmpty()) {
                    val q = r as JSONObject
                    when {
                        q["quest"] != null -> {
                            val quest = questByName[q["quest"].toString().lowercase()]
                            if (quest == null) { note("crossings naming no quest"); continue@rows }
                            reqs.add(Req.Quest(quest, (q["stage"] as? Number)?.toInt() ?: 100))
                        }
                        q["skill"] != null -> {
                            val skill = Skills.SKILL_NAME.indexOfFirst { it.equals(q["skill"].toString(), true) }
                            if (skill < 0) { note("crossings naming no skill"); continue@rows }
                            reqs.add(Req.Skill(skill, (q["level"] as Number).toInt()))
                        }
                        q["item"] != null -> reqs.add(Req.Item((q["item"] as JSONArray).map { (it as Number).toInt() }.toSet(), q["label"]?.toString() ?: "an item"))
                        q["coins"] != null -> reqs.add(Req.Coins((q["coins"] as Number).toInt()))
                        q["varbit"] != null -> reqs.add(Req.Varbit((q["varbit"] as Number).toInt(), (q["op"]?.toString() ?: "=")[0], (q["value"] as Number).toInt()))
                    }
                }
                // floor the planner keeps off the map (a trapped level walked on the player's own safe line) is still floor
                fun floor(l: Location) = map.walkable(l.x, l.y, l.z) || Collision.NEVER_WALKED.any { it.near(l.x, l.y, l.z, 0) }
                if (!floor(from) || !floor(to)) { note("crossings with no floor on a side"); continue }
                val kind = if (o["kind"] == "shortcut") EdgeKind.SHORTCUT else EdgeKind.OTHER
                val ticks = (o["ticks"] as? Number)?.toInt() ?: 10
                val name = o["name"].toString()
                val answer = o["answer"]?.toString()
                val then = o["then"]?.toString()
                val pick = o["pick"]?.toString()
                val press = (o["press"] as? JSONArray)?.let { (it[0] as Number).toInt() to (it[1] as Number).toInt() }
                edges.add(Edge(kind, from.key(), to.key(), 10, click, name, reqs, answer, true, ticks, then, press, pick))
                if (o["both"] == true) edges.add(Edge(kind, to.key(), from.key(), 10, click, name, reqs, answer, true, ticks, then, press, pick))
            }
        }

        fun handTable() {
            // Dragon Slayer's magic door under Ice Mountain (DragonSlayer.handleMagicDoor): opens both ways once the four
            // items are in, walking the player from one side to the other; a dead-end room, so only trips into or out of
            // it take it
            val magic = Click(false, 25115, 3050, 9839, 0, "Open")
            val onQuest = listOf(Req.Quest(Quests.DRAGON_SLAYER, 20))
            edges.add(Edge(EdgeKind.OTHER, tileKey(3049, 9840, 0), tileKey(3051, 9840, 0), 10, magic, "Magic door", onQuest, null, true, 12))
            edges.add(Edge(EdgeKind.OTHER, tileKey(3051, 9840, 0), tileKey(3049, 9840, 0), 10, magic, "Magic door", onQuest, null, true, 12))
            // the Temple of Ikov's stairs to its dark lower level (TempleOfIkovListeners): down with a lit light source to the
            // room of the boots of lightness (without one the dark landing is as far as anyone goes), and back up from both
            val lit = Req.Item(content.skill.crafting.LightSources.values().map { it.litID }.toSet(), "a lit light source (a lit candle or torch)")
            for ((from, to, click) in listOf(
                Triple(Location(2649, 9804, 0), Location(2641, 9763, 0), Click(false, 35121, 2650, 9804, 0, "Climb-down")),
                Triple(Location(2641, 9763, 0), Location(2649, 9804, 0), Click(false, 96, 2638, 9763, 0, "Climb-up")),
                Triple(Location(2641, 9740, 0), Location(2649, 9804, 0), Click(false, 33232, 2638, 9740, 0, "Climb-up")))) {
                if (!map.walkable(from.x, from.y, 0) || !map.walkable(to.x, to.y, 0)) { note("Temple of Ikov stairs with no floor on a side"); continue }
                edges.add(Edge(EdgeKind.STAIRS, from.key(), to.key(), 5, click, "Stairs", if (click.id == 35121) listOf(lit) else emptyList(), null, true, 8))
            }
            // Isafdar's leaf-trap pits (RegicideListeners): the rocks that fill each pit climb back up beside its leaves, the
            // only way out (a trip that fell in had no route from it)
            for ((pit, up) in content.quest.regicide.RegicideListeners.PITS) {
                val top = stand(up)
                if (top == null) { note("Isafdar pit with no floor above"); continue }
                for (dx in 0..1) for (dy in 0..1) edges.add(Edge(EdgeKind.OTHER, tileKey(pit.x + dx, pit.y + dy, 0), top, 5,
                    Click(false, 3927, pit.x + dx, pit.y + dy, 0, "Climb"), "Protruding rocks", emptyList(), null, true, 8))
            }
            val pirate = Req.Quest(Quests.PIRATES_TREASURE)
            val fare = Req.Coins(30)
            val sarimDock = Location(3027, 3218, 0)
            val karamjaDock = Location(2954, 3147, 0)
            // Port Sarim seamen: Pay-fare sails at once after Pirate's Treasure (SeamanDialoguePlugin); Talk-to asks for 30 coins in a dialogue
            npcEdge(EdgeKind.SHIP, intArrayOf(376, 377, 378), sarimDock, "Pay-fare", Ships.PORT_SARIM_TO_KARAMAJA.location, "ship to Karamja", listOf(pirate, fare))
            npcEdge(EdgeKind.SHIP, intArrayOf(376, 377, 378), sarimDock, "Talk-to", Ships.PORT_SARIM_TO_KARAMAJA.location, "ship to Karamja", listOf(fare), "answer the seaman: yes, pay 30 coins")
            // Karamja customs officer (CustomsOfficerDialogue): the same two ways back
            npcEdge(EdgeKind.SHIP, intArrayOf(380), karamjaDock, "Pay-fare", Ships.KARAMJAMA_TO_PORT_SARIM.location, "ship to Port Sarim", listOf(pirate, fare))
            npcEdge(EdgeKind.SHIP, intArrayOf(380), karamjaDock, "Talk-to", Ships.KARAMJAMA_TO_PORT_SARIM.location, "ship to Port Sarim", listOf(fare), "answer the customs officer: yes, pay 30 coins (and the search)")
            // Brimhaven customs officer to Ardougne, Captain Barnaby the other way (CaptainBarnabyListener)
            npcEdge(EdgeKind.SHIP, intArrayOf(380), Location(2772, 3227, 0), "Pay-fare", Ships.BRIMHAVEN_TO_ARDOUGNE.location, "ship to Ardougne", listOf(pirate, fare))
            npcEdge(EdgeKind.SHIP, intArrayOf(380), Location(2772, 3227, 0), "Talk-to", Ships.BRIMHAVEN_TO_ARDOUGNE.location, "ship to Ardougne", listOf(fare), "answer the customs officer: yes, pay 30 coins (and the search)")
            npcEdge(EdgeKind.SHIP, intArrayOf(4974), Location(2683, 3271, 0), "Pay-fare", Ships.ARDOUGNE_TO_BRIMHAVEN.location, "ship to Brimhaven", listOf(fare))
            // Monks of Entrana (EntranaListeners): Take-boat, no weapons or armour going out
            npcEdge(EdgeKind.SHIP, intArrayOf(2728, 657, 2729), Location(3045, 3236, 0), "Take-boat", Ships.PORT_SARIM_TO_ENTRANA.location, "ship to Entrana", listOf(Req.NoWeapons))
            npcEdge(EdgeKind.SHIP, intArrayOf(2730, 658, 2731), Location(2834, 3335, 0), "Take-boat", Ships.ENTRANA_TO_PORT_SARIM.location, "ship to Port Sarim", emptyList())
            content.stubs.EverydayStubs.MISCELLANIA_SAILORS.let { s -> for ((npc, from) in listOf(1304 to s.getValue(1385), 1385 to s.getValue(1304))) {
                npcEdge(EdgeKind.SHIP, intArrayOf(npc), from.second, "Travel", s.getValue(npc).second, "ship to ${s.getValue(npc).first}", listOf(Req.Quest(Quests.THE_FREMENNIK_TRIALS)))
            } }
            // gliders (GliderPlugin, which serves NPCs 3809-3813 alike): the Glider option opens the map interface (138), where
            // the trip presses the destination's button (GliderInterface); The Grand Tree first
            val grandTree = Req.Quest(Quests.THE_GRAND_TREE)
            for (g in Gliders.values()) {
                if (g.npc <= 0) continue
                for (d in Gliders.values()) {
                    if (d == g) continue
                    npcEdge(EdgeKind.GLIDER, intArrayOf(3809, 3810, 3811, 3812, 3813), g.location, "Glider", d.location, "glider to ${d.name}", if (d == Gliders.LEMANTOLLY_UNDRI) listOf(grandTree, Req.Quest(Quests.ONE_SMALL_FAVOUR)) else listOf(grandTree), null, 25, 30, 138 to d.button)
                }
            }
            // hot-air balloons (BalloonTravelInterface): Fly on Auguste or a route's assistant opens the map; a route flies
            // once its varbit is set (the Entrana flight that opens it is a puzzle, not a crossing), for one log of its kind
            val balloonQuest = Req.Quest(Quests.ENLIGHTENED_JOURNEY)
            val balloons = content.travel.BalloonTravelLocation.values()
            for (g in balloons) {
                for (d in balloons) {
                    if (d == g) continue
                    val reqs = mutableListOf(balloonQuest, Req.Varbit(d.varbit, '>', 0), Req.Skill(Skills.FIREMAKING, d.requiredFiremakingLevel),
                        Req.Item(setOf(d.log), core.cache.def.impl.ItemDefinition.forId(d.log).name.lowercase()))
                    if (d == content.travel.BalloonTravelLocation.ENTRANA) reqs.add(Req.NoWeapons)
                    npcEdge(EdgeKind.OTHER, intArrayOf(g.npc, 5049, 5053, 5054, 5055, 5056, 5057), g.destination, "Fly", d.destination, "balloon to ${d.name.lowercase().replace('_', ' ')}", reqs, "pick ${d.name.lowercase().replace('_', ' ')} on the balloon map", 12, 6)
                }
            }
            // the Shantay Pass (ShantayPassPlugin): south with Quick-pass, which hands a pass to the guard and walks through
            // (Go-through opens the desert warning and then the guard's dialogue); the trip buys the pass for Shantay's 5
            // coins when none is carried. North is free.
            val pass = Req.Any(listOf(Req.Item(setOf(org.rs09.consts.Items.SHANTAY_PASS_1854), "a Shantay pass"), Req.Coins(5)))
            for (x in 3302..3306) {
                val gate = nearObject(Location(x, 3116, 0), 0) { (it.definition.name ?: "").equals("Shantay Pass", true) } ?: continue
                if (!map.walkable(x, 3117, 0) || !map.walkable(x, 3115, 0)) continue
                val l = gate.location
                edges.add(Edge(EdgeKind.OTHER, tileKey(x, 3117, 0), tileKey(x, 3115, 0), 6, Click(false, gate.id, l.x, l.y, 0, "Quick-pass"), "Shantay Pass", listOf(pass), null, false, 8, before = BEFORE.getValue("shantay pass")))
                edges.add(Edge(EdgeKind.OTHER, tileKey(x, 3115, 0), tileKey(x, 3117, 0), 6, Click(false, gate.id, l.x, l.y, 0, "Go-through"), "Shantay Pass", emptyList(), null, false, 8))
            }
            // the Chaos Tunnels' portals (ChaosTunnelZone): Use on one lands on its pair. One stained with dark magic refuses
            // for a while and about one use in thirty lands anywhere, which a trip meets as a crossing that failed. The
            // pairs The Hunt for Surok keeps shut until it is done are left out
            for ((at, to) in content.area.wilderness.ChaosTunnelZone.landings()) {
                if (at in content.quest.huntforsurok.HuntForSurok.SHORTCUTS) continue
                val portal = nearObject(at, 0) { it.id == CHAOS_PORTAL }
                if (portal == null) { note("Chaos Tunnels portals missing on this map"); continue }
                val dest = stand(to) ?: continue
                val click = Click(false, portal.id, at.x, at.y, at.z, "Use")
                for (f in useTiles(portal)) edges.add(Edge(EdgeKind.OTHER, f, dest, 5, click, "Portal", emptyList(), null, true, 4))
            }
            // the Corporeal Beast's cave passages (WildernessPlugin): from the west, Go-through opens the warning (650), whose
            // button 17 puts the player four tiles east (CorporealBeastWarningInterface, Summer's End done); from the east the
            // passage puts them four tiles west. The lair was a closed-off area to the fight service's seats
            val summers = listOf(Req.Quest(Quests.SUMMERS_END))
            for (s in objects.values.flatten().filter { it.id in CORP_PASSAGES }.distinctBy { it.location }) {
                val l = s.location
                val (w, h) = if (s.rotation % 2 == 0) s.definition.sizeX to s.definition.sizeY else s.definition.sizeY to s.definition.sizeX
                val click = Click(false, s.id, l.x, l.y, l.z, "Go-through")
                for (y in l.y until l.y + h) for ((x, dx) in listOf(l.x - 1 to 4, l.x + w to -4)) {
                    if (!map.walkable(x, y, l.z) || !map.walkable(x + dx, y, l.z)) { note("Corporeal Beast passage sides with no floor"); continue }
                    edges.add(Edge(EdgeKind.OTHER, tileKey(x, y, l.z), tileKey(x + dx, y, l.z), 10, click, "Passage", if (dx > 0) summers else emptyList(),
                        null, true, 8, press = if (dx > 0) 650 to 17 else null))
                }
            }
            // the cave's mouth in the Wilderness (38815, open as 37749 while Summer's End's varbit leaves it standing) and its
            // exit (37928): WildernessPlugin's teleports, into the cave's first room and out to the Wilderness north of it
            val mouthOpen = Req.Varbit(content.quest.summersend.SummersEnd.VARBIT_CAVE, '=', 0)
            for (s in objects.values.flatten().filter { it.id == content.quest.summersend.BeastRealm.ENTRANCE_REAL || it.id == content.quest.summersend.BeastRealm.EXIT }.distinctBy { it.location }) {
                val mouth = s.id == content.quest.summersend.BeastRealm.ENTRANCE_REAL
                val to = if (mouth) Location(2885, 4372, 2) else Location(3214, 3782, 0)
                if (!map.walkable(to.x, to.y, to.z)) { note("Corporeal Beast cave doors landing on no floor"); continue }
                val l = s.location
                val click = Click(false, if (mouth) content.quest.summersend.BeastRealm.ENTRANCE_OPEN else s.id, l.x, l.y, l.z, "Go-through")
                for (f in useTiles(s)) edges.add(Edge(EdgeKind.OTHER, f, to.key(), 10, click, if (mouth) "Cave entrance" else "Cave exit", if (mouth) listOf(mouthOpen) else emptyList(), null, true, 8))
            }
            // the Kalphite Lair's tunnel and the Queen's crack (KalphiteEntranceHandler): a rope used on one ties it, and Climb-down
            // on the tied one goes down; the trip ties the carried rope first
            val rope = listOf(Req.Item(setOf(org.rs09.consts.Items.ROPE_954), "a rope"))
            for (s in objects.values.flatten().filter { it.id == KALPHITE_TUNNEL || it.id == KALPHITE_CRACK }.distinctBy { it.location }) {
                val to = if (s.id == KALPHITE_TUNNEL) Location(3483, 9509, 2) else Location(3508, 9493, 0)
                if (!map.walkable(to.x, to.y, to.z)) { note("Kalphite Lair ropes landing on no floor"); continue }
                val l = s.location
                val click = Click(false, s.id + 1, l.x, l.y, l.z, "Climb-down")
                for (f in useTiles(s)) edges.add(Edge(EdgeKind.OTHER, f, to.key(), 8, click, if (s.id == KALPHITE_TUNNEL) "Tunnel" else "Crack", rope, null, true, 8,
                    before = BEFORE.getValue("kalphite rope")))
            }
            // spirit trees (GnomeSpiritTreeListener): Teleport opens a destination list; Tree Gnome Village first
            val trees = listOf(Location(2542, 3170, 0), Location(2461, 3444, 0), Location(2556, 3259, 0), Location(3184, 3508, 0))
            val names = listOf("Tree Gnome Village", "Gnome Stronghold", "Battlefield of Khazard", "Grand Exchange")
            val options = listOf("Tree Gnome Village", "Tree Gnome Stronghold", "Battlefield of Khazard", "Grand Exchange") // the tree's menu, as it words them
            val village = Req.Quest(Quests.TREE_GNOME_VILLAGE)
            for ((i, t) in trees.withIndex()) {
                val tree = nearObject(t, 6) { it.id in intArrayOf(1317, 1293, 1294, 8355) }
                if (tree == null) { note("SPIRIT_TREE clicks missing on this map"); continue }
                val from = useTiles(tree)
                for ((j, d) in trees.withIndex()) {
                    if (i == j) continue
                    val dest = stand(d) ?: continue
                    val click = Click(false, tree.id, tree.location.x, tree.location.y, tree.location.z, "Teleport")
                    for (f in from) edges.add(Edge(EdgeKind.SPIRIT_TREE, f, dest, 5 + ANSWER_COST, click, "spirit tree to ${names[j]}", listOf(village), "pick ${names[j]} in the spirit tree's list", true, 8, pick = options[j]))
                }
            }
        }

        fun nearObject(l: Location, radius: Int, pred: (Scenery) -> Boolean): Scenery? {
            var best: Scenery? = null
            for (dx in -radius..radius) for (dy in -radius..radius) {
                val x = l.x + dx
                val y = l.y + dy
                val id = ((x shr 6) shl 8) or (y shr 6)
                val here = if (id in scanned) objects[tileKey(x, y, l.z)] ?: continue else {
                    val region = RegionManager.forId(id)
                    if (!region.isLoaded) continue
                    val chunk = region.chunks[(x and 63) shr 3][(y and 63) shr 3][l.z] ?: continue
                    chunk.getObjects(x and 7, y and 7).asList()
                }
                for (s in here) {
                    if (s != null && s.isRenderable && pred(s) && (best == null || cheb(s.location, l) < cheb(best.location, l))) best = s
                }
            }
            return best
        }

        /**
         * The RuneLite Shortest Path table (BSD-2, as LostCity imported it), kept where its click exists here: an
         * object with that name and option within 2 tiles of the row's tile (the row's own id first), or an NPC of that
         * name spawned within 12.
         * Doors and stairs come from the map scan instead; their rows are only counted against it.
         */
        fun runelite(file: File) {
            val root = JSONParser().parse(FileReader(file)) as JSONObject
            val groups = HashMap<String, Set<Int>>()
            for ((k, v) in root["itemGroups"] as JSONObject) groups[k as String] = (v as JSONArray).map { (it as Number).toInt() }.toSet()
            val questByName = Quests.values().associateBy { it.questName.lowercase() }
            val npcByName: Map<String, IntArray> by lazy {
                val m = HashMap<String, MutableList<Int>>()
                for (id in spawns.keys) {
                    val n = core.cache.def.impl.NPCDefinition.forId(id)?.name?.lowercase() ?: continue
                    m.getOrPut(n) { ArrayList() }.add(id)
                }
                m.mapValues { it.value.toIntArray() }
            }
            val imported = mapOf("transports" to EdgeKind.OTHER, "agility_shortcuts" to EdgeKind.SHORTCUT, "boats" to EdgeKind.SHIP,
                "minecarts" to EdgeKind.OTHER, "teleportation_levers" to EdgeKind.OTHER, "teleportation_portals" to EdgeKind.OTHER)
            // the doors and stairs the scan read with the engine's own rule (no handler of their own): where they lead is
            // where the engine puts the player, whatever OSRS's row says
            val engineRule = edges.filter { (it.kind == EdgeKind.DOOR || it.kind == EdgeKind.STAIRS) && !it.scripted && !it.click.npc }
                .map { Triple(it.click.id, tileKey(it.click.x, it.click.y, it.click.z), it.click.option.lowercase()) }.toSet()
            for ((group, rows) in root["transports"] as JSONObject) {
                val kind = imported[group]
                for (r in rows as JSONArray) {
                    val row = r as JSONArray
                    if (kind == null) { note("runelite $group rows not imported"); continue }
                    if (str(row.getOrNull(2))?.contains("Shantay pass", true) == true) { note("runelite rows dropped: the hand table has the Shantay Pass"); continue }
                    val from = loc(row[0]) ?: continue
                    val to = loc(row[1]) ?: continue
                    val menu = str(row.getOrNull(2)) ?: continue
                    // a "crossing" that is a punishment (Shantay's arrest sends you to Port Sarim's jail) is no way to travel
                    if (str(row.getOrNull(10))?.contains("arrest", true) == true) { note("runelite rows dropped: an arrest"); continue }
                    val action = menu.substringBefore(' ').lowercase()
                    val target = menu.substringAfter(' ', "").lowercase()
                    // doors and stairs come from the map scan; a row the scan missed (a scripted ladder, a diagonal door) is imported
                    var rowKind = kind
                    if (action in DOOR_ACTIONS || action in STAIR_ACTIONS) {
                        if (crossCheck(from, to, action) || action == "close") continue
                        rowKind = if (action in DOOR_ACTIONS) EdgeKind.DOOR else EdgeKind.STAIRS
                    }
                    if (str(row.getOrNull(8)) != null) { note("runelite rows dropped: varp checks"); continue }
                    val reqs = ArrayList<Req>()
                    var ok = true
                    // varbit checks: kept as requirements read from the player (OSRS's numbers; where this content sets
                    // the same varbit, as Zogre's barricade does, the crossing opens when the content says so)
                    str(row.getOrNull(7))?.let { s -> for (part in s.split(';', '&')) {
                        val m = Regex("^(\\d+)([=<>])(\\d+)$").find(part.trim())
                        // the Keldagrim carts run here from The Giant Dwarf's stage 10, not OSRS's 571 > 4 (KeldagrimCartMethods)
                        if (m != null && m.groupValues[1] == "571") reqs.add(Req.Quest(Quests.THE_GIANT_DWARF, 10))
                        else if (m == null) ok = false else reqs.add(Req.Varbit(m.groupValues[1].toInt(), m.groupValues[2][0], m.groupValues[3].toInt()))
                    } }
                    str(row.getOrNull(4))?.let { s -> Regex("(\\d+) ([A-Za-z]+)").findAll(s).forEach { m ->
                        val skill = Skills.SKILL_NAME.indexOfFirst { n -> n.equals(m.groupValues[2], true) }
                        if (skill >= 0) reqs.add(Req.Skill(skill, m.groupValues[1].toInt())) else if (!m.groupValues[2].equals("Combat", true)) ok = false
                    } }
                    str(row.getOrNull(5))?.let { s -> for (part in s.split('&')) {
                        val any = part.split('|').map { it.substringBefore('=') }
                        if (any.size == 1 && any[0] == "COINS") reqs.add(Req.Coins(part.substringAfter('=').toIntOrNull() ?: 1))
                        else reqs.add(Req.Item(any.flatMap { groups[it] ?: emptySet() }.toSet(), any.joinToString(" or ") { it.lowercase().replace('_', ' ') }))
                    } }
                    str(row.getOrNull(6))?.let { s -> for (q in s.split(';', '&')) {
                        val quest = questByName[q.trim().lowercase()]
                        if (quest == null) ok = false else reqs.add(Req.Quest(quest))
                    } }
                    if (!ok) { note("runelite rows dropped: a requirement this world does not have"); continue }
                    val ticks = (row.getOrNull(9) as? Number)?.toInt() ?: 0
                    val fromKey = stand(from)
                    if (fromKey == null) { note("runelite rows dropped: no floor at the start"); continue }
                    // a landing on an object's own tile (the Paterdomus trapdoor) is the floor beside it
                    val land = if (map.walkable(to.x, to.y, to.z)) to else stand(to)?.let { keyLoc(it) }
                    if (land == null) { note("runelite rows dropped: no floor at the end"); continue }
                    if (land != to) note("runelite rows landing beside an unwalkable tile")
                    // this world's own row for the same crossing wins whatever it clicks
                    if (ownEnds(from, land)) { note("runelite rows dropped: crossings.json has this crossing"); continue }
                    val span = cheb(from, to)
                    val cost = maxOf(1, ticks, if (span <= 1) DOOR_COST else 0)
                    // OSRS's menus hyphenate where this cache may not ("Climb-up" for the Observatory's "Climb up")
                    fun same(o: String?) = o != null && o.lowercase().replace('-', ' ') == action.replace('-', ' ')
                    // the object as the row names it: itself, or one of its quest-state forms (a varbit child: Zogre's
                    // Barricade becomes the Crushed barricade), which the player then sees and clicks
                    fun forms(s: Scenery) = listOf(s.definition) + (s.definition.childrenIds ?: IntArray(0)).filter { it >= 0 }.mapNotNull { SceneryDefinition.forId(it) }
                    fun form(s: Scenery) = forms(s).firstOrNull { d -> (d.name ?: "").lowercase() == target && d.options.any { same(it) } }
                    // the row's own object where this map has it, else the nearest of its name: the Lighthouse's basalt rocks
                    // stand a jump apart, each jumped to by clicking it, and the nearest is the one underfoot, which jumps back
                    val id = (row.getOrNull(3) as? Number)?.toInt()
                    val obj = id?.let { nearObject(from, 2) { s -> s.id == it && form(s) != null } } ?: nearObject(from, 2) { s -> form(s) != null }
                    if (obj != null) {
                        val click = Click(false, obj.id, obj.location.x, obj.location.y, obj.location.z, form(obj)!!.options.first { same(it) })
                        // this world's own row for the same click (data/academy/crossings.json) is where its handler lands: OSRS's
                        // row for the Underground Pass rockpile 3307 lands across a cavern this one does not cross
                        if (click in ownClicks) { note("runelite rows dropped: crossings.json has this click"); continue }
                        // a door or stair the scan already crossed by the engine's rule lands where the scan says: OSRS's row for
                        // Elena's staircase in East Ardougne lands west of her house, the engine at the stair's foot inside it
                        if ((rowKind == EdgeKind.DOOR || rowKind == EdgeKind.STAIRS) && Triple(click.id, tileKey(click.x, click.y, click.z), click.option.lowercase()) in engineRule) { note("runelite door and stair rows dropped: the scan has where the engine leads"); continue }
                        KEYED[obj.id]?.let { reqs.add(it) }
                        // the Wilderness ditch's warning (interface 382) until the player turns it off: the trip presses "Enter Wilderness"
                        val press = if (obj.id == WILDERNESS_DITCH) Pair(382, 18) else null
                        // Brimhaven Dungeon's entrance lets in whoever paid Saniboch beside it (BrimhavenDungeonListeners): the
                        // trip pays his 875 coins as his Pay does, or the entrance only says "You can't go in there without paying!"
                        val before = if (obj.id == BRIMHAVEN_DUNGEON) BEFORE.getValue("saniboch") else null
                        edges.add(Edge(rowKind, fromKey, land.key(), cost, click, form(obj)!!.name ?: obj.definition.name, reqs, null, scripted(obj.id, click.option.lowercase()), maxOf(ticks, 4) + 6, press = press, before = before))
                        note("runelite ${if (rowKind == kind) group else "${rowKind.name.lowercase()} rows the scan missed,"} rows kept")
                        continue
                    }
                    val npc = npcByName[target]?.let { spawnNear(it, from, 12) }
                    val npcOption = npc?.let { core.cache.def.impl.NPCDefinition.forId(it.first).options?.firstOrNull { o -> o != null && o.lowercase() == action } }
                    if (npc != null && npcOption != null) {
                        // the hand table's edge for the same NPC and option wins: it lands where this engine's handler
                        // sails (OSRS's Entrana boat docks at 3048,3231 on the deck; Ships here lands on the quay)
                        if (edges.any { it.kind == EdgeKind.SHIP && it.click.npc && it.click.id == npc.first && it.click.option.equals(npcOption, true) && it.click.x == npc.second.x && it.click.y == npc.second.y }) { note("runelite rows dropped: the hand table has this NPC's crossing"); continue }
                        edges.add(Edge(rowKind, fromKey, land.key(), cost, Click(true, npc.first, npc.second.x, npc.second.y, npc.second.z, npcOption), target, reqs, null, true, maxOf(ticks, 4) + 10))
                        note("runelite $group rows kept")
                        continue
                    }
                    // a closed trapdoor (or hatch): the row's climb is on its open form, which "Open" turns it into
                    val closed = nearObject(from, 2) { s -> (s.definition.name ?: "").lowercase() == target && s.definition.options.any { it.equals("open", true) } }
                    if (closed != null && action.startsWith("climb")) {
                        val click = Click(false, closed.id, closed.location.x, closed.location.y, closed.location.z, closed.definition.options.first { it.equals("open", true) })
                        edges.add(Edge(rowKind, fromKey, land.key(), cost + 2, click, closed.definition.name, reqs, null, true, maxOf(ticks, 4) + 10, then = menu.substringBefore(' ')))
                        note("runelite $group rows kept: opened, then climbed")
                        continue
                    }
                    note("runelite $group rows dropped: click not on this map")
                }
            }
        }

        private val ours: Map<Int, List<Edge>> by lazy { edges.groupBy { it.from } }
        /** The clicks of data/academy/crossings.json's rows (every edge the build has when the RuneLite table is read that is scripted and neither a door nor stairs). */
        private val ownClicks: Set<Click> by lazy { edges.filter { it.kind == EdgeKind.OTHER || it.kind == EdgeKind.SHORTCUT }.map { it.click }.toSet() }

        private val own: List<Edge> by lazy { edges.filter { (it.kind == EdgeKind.OTHER || it.kind == EdgeKind.SHORTCUT) && !it.click.npc } }
        /** Whether a crossings.json row starts within a tile of [from] and lands within a tile of [to]. */
        fun ownEnds(from: Location, to: Location) = own.any { e -> keyZ(e.from) == from.z && keyZ(e.to) == to.z && cheb(keyLoc(e.from), from) <= 1 && cheb(keyLoc(e.to), to) <= 1 }

        /** A RuneLite door or stair row counts as matched when the map scan has a crossing within a tile of both ends. */
        fun crossCheck(from: Location, to: Location, action: String): Boolean {
            val kind = if (action in DOOR_ACTIONS) "door" else "stair"
            var hit = false
            loop@ for (dx in -1..1) for (dy in -1..1) {
                for (e in ours[tileKey(from.x + dx, from.y + dy, from.z)] ?: continue) {
                    if (keyZ(e.to) == to.z && maxOf(Math.abs(keyX(e.to) - to.x), Math.abs(keyY(e.to) - to.y)) <= 1) { hit = true; break@loop }
                }
            }
            note("runelite $kind rows ${if (hit) "matched by the map scan" else "not in the map scan"}")
            return hit
        }

        fun loc(e: Any?): Location? = (e as? JSONArray)?.let { if (it.size >= 3) Location((it[0] as Number).toInt(), (it[1] as Number).toInt(), (it[2] as Number).toInt()) else null }
        fun str(e: Any?): String? = e?.toString()?.ifBlank { null }
    }
}

private val DOOR_ACTIONS = setOf("open", "close")
private val STAIR_ACTIONS = setOf("climb-up", "climb-down", "climb", "walk-up", "walk-down", "go-up", "go-down")

fun cheb(a: Location, b: Location) = maxOf(Math.abs(a.x - b.x), Math.abs(a.y - b.y))
