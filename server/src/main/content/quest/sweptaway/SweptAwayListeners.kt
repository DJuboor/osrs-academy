package content.quest.sweptaway

import content.quest.sweptaway.SweptAway.Companion.ATTR_BOWLS
import content.quest.sweptaway.SweptAway.Companion.ATTR_GUS
import content.quest.sweptaway.SweptAway.Companion.ATTR_PICKED
import content.quest.sweptaway.SweptAway.Companion.BROOM
import content.quest.sweptaway.SweptAway.Companion.CLEARING_AGGIE
import content.quest.sweptaway.SweptAway.Companion.COMPLETE
import content.quest.sweptaway.SweptAway.Companion.DRAYNOR_RETURN
import content.quest.sweptaway.SweptAway.Companion.ENCHANT_AGGIE
import content.quest.sweptaway.SweptAway.Companion.ENCHANT_BETTY
import content.quest.sweptaway.SweptAway.Companion.ENCHANT_HETTY
import content.quest.sweptaway.SweptAway.Companion.GOULASH
import content.quest.sweptaway.SweptAway.Companion.LABELS
import content.quest.sweptaway.SweptAway.Companion.NEWT
import content.quest.sweptaway.SweptAway.Companion.OINTMENT
import content.quest.sweptaway.SweptAway.Companion.SLATE
import content.quest.sweptaway.SweptAway.Companion.STIR
import content.quest.sweptaway.SweptAway.Companion.STIRRED
import content.quest.sweptaway.SweptAway.Companion.VARBIT_EMPTY
import content.quest.sweptaway.SweptAway.Companion.VB_BETTY_TRAPDOOR
import content.quest.sweptaway.SweptAway.Companion.VB_CHEST
import content.quest.sweptaway.SweptAway.Companion.VB_CRATES
import content.quest.sweptaway.SweptAway.Companion.VB_HETTY_TRAPDOOR
import content.quest.sweptaway.SweptAway.Companion.VB_PENS
import content.quest.sweptaway.SweptAway.Companion.WAND
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.TeleportManager
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.ZoneRestriction
import core.tools.RandomFunction
import org.rs09.consts.Components
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Swept Away's places and puzzles: Maggie's cauldron, the witches' clearing and its sand pattern (Aggie), the
 * menagerie in Betty's cellar (Lottie) and the mislabelled crates in Hetty's cellar (Gus).
 */
class SweptAwayListeners : InteractionListener {

    companion object {
        // ---- Maggie's camp ----
        const val CAULDRON_STIR = 39234
        const val CAULDRON_FILL = 39236
        const val CAULDRON = 39441          // the placed multiloc (varbit 5448)
        const val SWEEP_ANIM = 10532        // the broom's sweep (a player animation of the quest's month; not confirmed)
        const val DRINK_ANIM = 1327

        // ---- Betty's cellar (region 12870) ----
        const val BETTY_TRAPDOOR = 39274
        const val BETTY_TRAPDOOR_OPEN = 39275
        const val BETTY_LADDER = 39273
        val BETTY_UP = Location(3016, 3257, 0)
        val BETTY_DOWN = Location(3221, 4522, 0)
        const val CHEST = 39278
        const val CHEST_OPEN = 39279
        /** Pens in the varbit order of [VB_PENS]: holding, bat, blackbird, rat, snail, spider, lizard. */
        val PENS = intArrayOf(39314, 39287, 39281, 39309, 39292, 39297, 39303)
        val PEN_TILES = arrayOf(Location(3230, 4522, 0), Location(3221, 4512, 0), Location(3230, 4512, 0), Location(3239, 4512, 0),
            Location(3221, 4503, 0), Location(3230, 4503, 0), Location(3239, 4503, 0))
        /** A pen varbit's value is its creature: 1 bat, 2 blackbird, 3 lizard, 4 spider, 5 snail, 6 rat. */
        val CREATURE_ITEMS = intArrayOf(0, Items.BAT_14072, Items.BLACKBIRD_14071, Items.REPTILE_14070, Items.SPIDER_14073, Items.SNAIL_14075, Items.RAT_14074)
        val CREATURE_NAMES = arrayOf("", "bat", "blackbird", "lizard", "spider", "snail", "rat")
        val INITIAL = intArrayOf(0, 1, 2, 3, 5, 6, 4)
        val TARGET = intArrayOf(0, 1, 2, 6, 5, 4, 3)
        /** Each pen's chamber; the holding pen stands in the open cellar. West, middle and east; top row then bottom. */
        val CHAMBERS: Array<ZoneBorders?> = arrayOf(null,
            ZoneBorders(3218, 4509, 3225, 4516), ZoneBorders(3227, 4509, 3234, 4516), ZoneBorders(3236, 4509, 3244, 4516),
            ZoneBorders(3218, 4500, 3225, 4507), ZoneBorders(3227, 4500, 3234, 4507), ZoneBorders(3236, 4500, 3244, 4507))
        /** The chambers' doors (0 the cellar): the blackbird's chamber opens on the cellar, the rest on their neighbours. */
        val DOORS = listOf(0 to 2, 1 to 2, 2 to 3, 1 to 4, 2 to 5, 3 to 6, 4 to 5, 5 to 6)

        // ---- Hetty's cellar (region 12614) ----
        const val HETTY_TRAPDOOR = 39330
        const val HETTY_TRAPDOOR_OPEN = 39331
        const val HETTY_LADDER = 39329
        val HETTY_UP = Location(2969, 3201, 0)
        val HETTY_DOWN = Location(3165, 4515, 0)
        /** Every id the three crates show; which crate is told by its x (3163, 3167, 3171: west, middle, east). */
        val CRATE_IDS = intArrayOf(39334, 39335, 39336, 39337, 39338, 39339, 39340, 39341, 39342)
        val CRATE_X = intArrayOf(3163, 3167, 3171)
        /** A use-with on a multiloc arrives with the placed (wrapper) id. */
        val CRATE_WRAPPERS = intArrayOf(39445, 39446, 39447)
        val CRATE_TILES = arrayOf(Location(3163, 4520, 0), Location(3167, 4520, 0), Location(3171, 4520, 0))
        /** The labels Gus put on wrongly: newts, toads, newts and toads (the crates' own names). */
        val WRONG = intArrayOf(1, 2, 3)
        /** What the crates really hold for each of the two ways every label can be wrong: 1 newts, 2 toads, 3 both. */
        val MIXUPS = arrayOf(intArrayOf(2, 3, 1), intArrayOf(3, 1, 2))
        val CRATE_NAMES = arrayOf("western-most", "middle", "eastern-most")

        // ---- the witches' clearing (region 13126, entered as the player's own copy) ----
        const val CLEARING_REGION = 13126
        val CLEARING_ARRIVE = Location(3294, 4507, 0)
        val CLEARING_AGGIE_TILE = Location(3296, 4507, 0)
        /**
         * The sand pattern: a rhombus of eight small triangles drawn with sixteen lines (two strips of four). The cache
         * gives the 27 ground pieces in order (blank ends, lines, joints); their tiles here are this world's layout.
         */
        val PATTERN: List<Triple<Int, Int, Int>> = listOf(
            // the top edge: two lines
            Triple(39363, 3293, 4515), Triple(39364, 3294, 4515), Triple(39365, 3295, 4515), Triple(39366, 3296, 4515),
            // the middle edge
            Triple(39367, 3292, 4513), Triple(39368, 3293, 4513), Triple(39369, 3294, 4513), Triple(39370, 3295, 4513),
            // the upper strip's five slanting lines and their joints
            Triple(39371, 3291, 4514), Triple(39372, 3292, 4514), Triple(39373, 3293, 4514), Triple(39374, 3294, 4514),
            Triple(39375, 3295, 4514), Triple(39376, 3296, 4514), Triple(39377, 3297, 4514),
            // the lower strip's
            Triple(39378, 3290, 4512), Triple(39379, 3291, 4512), Triple(39380, 3292, 4512), Triple(39381, 3293, 4512),
            Triple(39382, 3294, 4512), Triple(39383, 3295, 4512), Triple(39384, 3296, 4512), Triple(39385, 3297, 4512),
            // the bottom edge
            Triple(39386, 3291, 4511), Triple(39387, 3292, 4511), Triple(39388, 3293, 4511), Triple(39389, 3294, 4511))
        /** The sixteen lines: top edge 0-1, middle edge 2-3, bottom edge 4-5, upper slants 6-10, lower slants 11-15. */
        val LINES = intArrayOf(39364, 39365, 39368, 39369, 39387, 39388, 39371, 39373, 39374, 39376, 39377, 39379, 39380, 39382, 39383, 39385)
        /** The eight small triangles, as line indices. */
        val TRIANGLES = arrayOf(intArrayOf(2, 6, 7), intArrayOf(0, 7, 8), intArrayOf(3, 8, 9), intArrayOf(1, 9, 10),
            intArrayOf(4, 11, 12), intArrayOf(2, 12, 13), intArrayOf(5, 13, 14), intArrayOf(3, 14, 15))

        private const val ATTR_RUN = "swept:clearing"
        /** A plain flag beside the run, for the guide's conditions. */
        const val ATTR_IN_CLEARING = "swept:in-clearing"
        private const val LOGOUT = "swept-clearing"

        class Run(val base: Location, val regionId: Int) {
            var aggie: NPC? = null
            val swept = HashSet<Int>()
            val pieces = HashMap<Int, Scenery>()
            fun local(x: Int, y: Int): Location = base.transform(x - 3264, y - 4480, 0)
            fun local(source: Location): Location = local(source.x, source.y)
        }

        fun run(player: Player): Run? = getAttribute<Run?>(player, ATTR_RUN, null)
        fun inClearing(player: Player) = run(player) != null

        /** Whether these four swept lines leave exactly four small triangles and nothing else. */
        fun solves(swept: Set<Int>): Boolean {
            val left = (0 until 16).filter { it !in swept }.toSet()
            val whole = TRIANGLES.filter { t -> t.all { it in left } }
            return whole.size == 4 && whole.flatMap { it.toList() }.toSet() == left
        }

        /** The two answers, for the helper. */
        val SOLUTIONS: List<Set<Int>> by lazy {
            val out = ArrayList<Set<Int>>()
            for (a in 0 until 16) for (b in a + 1 until 16) for (c in b + 1 until 16) for (d in c + 1 until 16) {
                val s = setOf(a, b, c, d); if (solves(s)) out.add(s)
            }
            out
        }

        private var zonesConfigured = false

        fun enterClearing(player: Player) {
            leaveClearing(player, false)
            if (!zonesConfigured) configureZones()
            val region = DynamicRegion.create(CLEARING_REGION)
            ClearingZone.registerRegion(region.id)
            val run = Run(region.baseLocation, region.id)
            setAttribute(player, ATTR_RUN, run)
            setAttribute(player, ATTR_IN_CLEARING, true)
            registerLogoutListener(player, LOGOUT) { p -> removeAttribute(p, ATTR_RUN); removeAttribute(p, ATTR_IN_CLEARING); p.location = DRAYNOR_RETURN }
            teleport(player, run.local(CLEARING_ARRIVE), TeleportManager.TeleportType.NORMAL)
            runTask(player, 5) {
                if (run(player) !== run) return@runTask
                val aggie = NPC.create(CLEARING_AGGIE, run.local(CLEARING_AGGIE_TILE))
                aggie.setRespawn(false); aggie.setWalks(false); aggie.init()
                run.aggie = aggie
                layPattern(run)
                face(player, aggie)
                DialogueLabeller.open(player, AggieClearingDialogue("arrive"), aggie)
            }
        }

        fun layPattern(run: Run) {
            run.pieces.values.forEach { if (it.isActive) removeScenery(it) }
            run.pieces.clear(); run.swept.clear()
            for ((id, x, y) in PATTERN) run.pieces[id] = addScenery(id, run.local(x, y), 0, 22)
        }

        fun leaveClearing(player: Player, toDraynor: Boolean) {
            val run = run(player)
            if (run != null) {
                removeAttribute(player, ATTR_RUN)
                removeAttribute(player, ATTR_IN_CLEARING)
                clearLogoutListener(player, LOGOUT)
                run.aggie?.let { if (it.isActive) it.clear() }
                run.pieces.values.forEach { if (it.isActive) removeScenery(it) }
            }
            if (toDraynor) teleport(player, DRAYNOR_RETURN, TeleportManager.TeleportType.NORMAL)
        }

        fun sweep(player: Player, node: Scenery) {
            val run = run(player) ?: return
            val line = LINES.indexOf(node.id)
            if (line < 0) return
            if (!SweptAway.hasBroom(player)) { sendMessage(player, "You need a broom to sweep away the sand."); return }
            val aggie = run.aggie ?: return
            if (SweptAway.enchanted(player, ENCHANT_AGGIE) && run.swept.size >= 4) return
            if (run.swept.size >= 4) { DialogueLabeller.open(player, AggieClearingDialogue("too_many"), aggie); return }
            lock(player, 2)
            animate(player, SWEEP_ANIM)
            removeScenery(node)
            run.swept.add(line)
            if (run.swept.size < 4) return
            if (solves(run.swept)) {
                SweptAway.enchant(player, ENCHANT_AGGIE)
                runTask(player, 2) { DialogueLabeller.open(player, AggieClearingDialogue("solved"), aggie) }
            } else {
                runTask(player, 2) { DialogueLabeller.open(player, AggieClearingDialogue("wrong"), aggie) }
            }
        }

        object ClearingZone : MapZone("swept away clearing", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON, ZoneRestriction.FOLLOWERS) {
            override fun death(e: Entity, killer: Entity?): Boolean {
                val player = e as? Player ?: return false
                if (!inClearing(player)) return false
                leaveClearing(player, false)
                player.properties.teleportLocation = DRAYNOR_RETURN
                return true
            }

            override fun leave(e: Entity, logout: Boolean): Boolean {
                val player = e as? Player ?: return true
                val run = run(player) ?: return true
                if (!logout) runTask(player, 1) {
                    if (run(player) === run && player.location.regionId != run.regionId) leaveClearing(player, false)
                }
                return true
            }
        }

        // ---- the menagerie ----
        fun pens(player: Player) = IntArray(7) { getVarbit(player, VB_PENS[it]) }
        fun menagerieSolved(player: Player) = pens(player).contentEquals(TARGET)
        fun resetMenagerie(player: Player) {
            for (item in CREATURE_ITEMS) if (item != 0) while (removeItem(player, item)) {}
            for (i in 0 until 7) setVarbit(player, VB_PENS[i], INITIAL[i], true)
        }
        fun carried(player: Player): Int = (1..6).firstOrNull { inInventory(player, CREATURE_ITEMS[it]) } ?: 0
        fun chamberOf(loc: Location): Int = (1..6).firstOrNull { CHAMBERS[it]!!.insideBorder(loc) } ?: 0

        object MenagerieZone : MapZone("betty's menagerie", true) {
            override fun enter(e: Entity): Boolean {
                (e as? Player)?.let { sync(it) }
                return true
            }

            /** Lottie's rule: no creature is carried through the door of a chamber that holds another. */
            override fun move(e: Entity, from: Location, to: Location): Boolean {
                val player = e as? Player ?: return true
                val c = chamberOf(to)
                if (c == 0 || c == chamberOf(from) || carried(player) == 0) return true
                if (getVarbit(player, VB_PENS[c]) == 0) return true
                sendMessage(player, "The creatures don't like each other: you can't take one into a chamber with another in it.")
                return false
            }
        }

        // ---- the crates ----
        fun crateOf(node: Scenery): Int = CRATE_X.indexOf(node.location.x)
        fun mixup(player: Player): IntArray = MIXUPS[getAttribute(player, SweptAway.ATTR_CRATES, 0)]
        fun labelsRight(player: Player): Boolean { val m = mixup(player); return (0..2).all { getVarbit(player, VB_CRATES[it]) == m[it] } }
        fun allLabelled(player: Player) = (0..2).all { getVarbit(player, VB_CRATES[it]) != 0 }
        fun resetCrates(player: Player) {
            for (l in LABELS) while (removeItem(player, l)) {}
            for (v in VB_CRATES) setVarbit(player, v, 0, true)
            setAttribute(player, ATTR_PICKED, -1)
            for (l in LABELS) addItemOrDrop(player, l)
        }

        private fun configureZones() {
            zonesConfigured = true
            ZoneBuilder.configure(ClearingZone)
            ZoneBuilder.configure(MenagerieZone)
            MenagerieZone.register(ZoneBorders(3214, 4498, 3246, 4528))
        }

        /** Varbits the cache reads that are this quest's state but not its stage: called from updateVarps. */
        fun sync(player: Player) {
            if (pens(player).all { it == 0 }) {
                val start = if (SweptAway.enchanted(player, ENCHANT_BETTY)) TARGET else INITIAL
                for (i in 0 until 7) setVarbit(player, VB_PENS[i], start[i], true)
            }
        }

        // ---- the helper: the answers the server already holds ----
        fun puzzleClicks(player: Player, puzzle: String): List<Map<String, Any>>? = when (puzzle) {
            "swept-sand" -> sandClicks(player)
            "swept-menagerie" -> menagerieClicks(player)
            "swept-crates" -> crateClicks(player)
            else -> null
        }

        private fun sandClicks(player: Player): List<Map<String, Any>>? {
            if (SweptAway.enchanted(player, ENCHANT_AGGIE)) return null
            val run = run(player) ?: return null
            val answer = SOLUTIONS.firstOrNull { it.containsAll(run.swept) }
                ?: return listOf(linkedMapOf("npc" to CLEARING_AGGIE, "option" to "Talk-to", "say" to "Could you return it to the original sand pattern, please?"))
            return (answer - run.swept).sorted().map { i ->
                val (_, x, y) = PATTERN.first { it.first == LINES[i] }
                val l = run.local(x, y)
                linkedMapOf<String, Any>("scenery" to LINES[i], "x" to l.x, "y" to l.y, "z" to l.z, "option" to "Sweep-away")
            }
        }

        /** Breadth-first over the seven pens: a creature moves to an empty pen along chambers that are all empty. */
        private fun menagerieClicks(player: Player): List<Map<String, Any>>? {
            if (SweptAway.enchanted(player, ENCHANT_BETTY) || menagerieSolved(player)) return null
            val start = pens(player).toList()
            val held = carried(player)
            if (held != 0) {
                val to = (0 until 7).firstOrNull { start[it] == 0 && (TARGET[it] == held || it == 0) } ?: (0 until 7).first { start[it] == 0 }
                return listOf(penClick(to))
            }
            val prev = HashMap<List<Int>, Pair<List<Int>, Pair<Int, Int>>>()
            val queue = ArrayDeque<List<Int>>(); queue.add(start); prev[start] = start to (-1 to -1)
            var goal: List<Int>? = null
            while (queue.isNotEmpty()) {
                val s = queue.removeFirst()
                if (s == TARGET.toList()) { goal = s; break }
                for (a in 0 until 7) if (s[a] != 0) for (b in 0 until 7) if (b != a && s[b] == 0 && reachable(s, a, b)) {
                    val n = s.toMutableList(); n[b] = s[a]; n[a] = 0
                    if (n !in prev) { prev[n] = s to (a to b); queue.add(n) }
                }
            }
            val moves = ArrayList<Pair<Int, Int>>()
            var s = goal ?: return null
            while (s != start) { val (p, m) = prev[s]!!; moves.add(0, m); s = p }
            return moves.flatMap { (a, b) -> listOf(penClick(a), penClick(b)) }
        }

        private fun reachable(s: List<Int>, from: Int, to: Int): Boolean {
            val seen = HashSet<Int>(); val q = ArrayDeque<Int>(); q.add(from); seen.add(from)
            while (q.isNotEmpty()) {
                val c = q.removeFirst()
                if (c == to) return true
                for ((x, y) in DOORS) {
                    val n = if (x == c) y else if (y == c) x else continue
                    if (n in seen) continue
                    if (n != 0 && s[n] != 0) continue   // an occupied chamber cannot be entered with a creature
                    seen.add(n); q.add(n)
                }
            }
            return false
        }

        private fun penClick(pen: Int): Map<String, Any> {
            val t = PEN_TILES[pen]
            return linkedMapOf("scenery" to PENS[pen], "x" to t.x, "y" to t.y, "z" to 0, "option" to "Move-creature")
        }

        private fun crateClicks(player: Player): List<Map<String, Any>>? {
            if (SweptAway.enchanted(player, ENCHANT_HETTY) || inInventory(player, NEWT) || inInventory(player, OINTMENT)) return null
            val gus = getAttribute(player, ATTR_GUS, 0)
            if (gus == 0) return listOf(linkedMapOf("npc" to NPCs.GUS_8205, "option" to "Talk-to", "say" to "It's a deal"))
            val m = mixup(player)
            if (gus == 2) {
                val newts = m.indexOf(1)
                return listOf(crateClick(newts, "Extract-creature"))
            }
            val out = ArrayList<Map<String, Any>>()
            if (getAttribute(player, ATTR_PICKED, -1) < 0) out.add(crateClick(2, "Extract-creature"))
            for (c in 0..2) {
                val now = getVarbit(player, VB_CRATES[c])
                if (now == m[c]) continue
                if (now != 0) out.add(crateClick(c, "Remove-label"))
                val t = CRATE_TILES[c]
                out.add(linkedMapOf("item" to LABELS[m[c] - 1], "x" to t.x, "y" to t.y, "z" to 0, "option" to "Use"))
            }
            return out
        }

        private fun crateClick(c: Int, option: String): Map<String, Any> {
            val t = CRATE_TILES[c]
            return linkedMapOf("x" to t.x, "y" to t.y, "z" to 0, "option" to option)
        }
    }

    override fun defineListeners() {
        if (!zonesConfigured) configureZones()

        // ---- people ----
        on(intArrayOf(SweptAway.MAGGIE, NPCs.GUS_8205, NPCs.LOTTIE_8206, CLEARING_AGGIE, NPCs.BABE_8204, NPCs.NORMAN_8203), IntType.NPC, "talk-to") { player, node ->
            val npc = node as NPC
            when (npc.id) {
                SweptAway.MAGGIE -> DialogueLabeller.open(player, MaggieDialogue(), npc)
                NPCs.GUS_8205 -> DialogueLabeller.open(player, GusDialogue(), npc)
                NPCs.LOTTIE_8206 -> DialogueLabeller.open(player, LottieDialogue(), npc)
                CLEARING_AGGIE -> DialogueLabeller.open(player, AggieClearingDialogue(), npc)
                NPCs.BABE_8204 -> sendNPCDialogue(player, npc.id, "*Sniffle* Mooo...", FacialExpression.SAD)
                NPCs.NORMAN_8203 -> sendNPCDialogue(player, npc.id, "Mooo.", FacialExpression.NEUTRAL)
            }
            return@on true
        }

        onUseWith(IntType.NPC, BROOM, NPCs.AGGIE_922) { player, _, with ->
            sendNPCDialogue(player, (with as NPC).id, "What a stunning broom you have there. You know, talking to someone is often a more effective way to start a conversation than waving a broom in their face.")
            return@onUseWith true
        }

        // ---- the broom, the ointment, the slate, the goulash's bowl ----
        on(BROOM, IntType.ITEM, "sweep") { player, _ ->
            animate(player, SWEEP_ANIM)
            return@on true
        }

        onUseWith(IntType.ITEM, OINTMENT, BROOM) { player, used, _ ->
            if (!SweptAway.active(player) || SweptAway.enchanted(player, ENCHANT_HETTY)) {
                sendMessage(player, "The broom has already soaked up Hetty's ointment.")
                return@onUseWith true
            }
            if (!removeItem(player, used.asItem())) return@onUseWith false
            SweptAway.enchant(player, ENCHANT_HETTY)
            sendItemDialogue(player, BROOM, "You rub Hetty's theurgical ointment into Maggie's broom. It tingles with magic.")
            return@onUseWith true
        }

        on(OINTMENT, IntType.ITEM, "empty") { player, node ->
            if (removeItem(player, node.asItem())) sendMessage(player, "You pour the ointment away.")
            return@on true
        }

        on(SLATE, IntType.ITEM, "view") { player, _ ->
            sync(player)
            openInterface(player, 799)
            return@on true
        }

        // ---- Maggie's cauldron ----
        on(CAULDRON_STIR, IntType.SCENERY, "stir") { player, _ ->
            if (SweptAway.stage(player) != STIR) return@on true
            if (!SweptAway.hasBroom(player)) {
                sendMessage(player, "You need Maggie's enchanted broom to stir the cauldron.")
                return@on true
            }
            lock(player, 3)
            animate(player, SWEEP_ANIM)
            runTask(player, 3) {
                SweptAway.setStage(player, STIRRED)
                sendPlayerDialogue(player, "There, that should do it.", FacialExpression.HAPPY)
            }
            return@on true
        }

        on(CAULDRON_FILL, IntType.SCENERY, "fill-bowl") { player, _ ->
            fillBowl(player)
            return@on true
        }
        onUseWith(IntType.SCENERY, Items.BOWL_1923, CAULDRON_FILL, CAULDRON) { player, _, _ ->
            fillBowl(player)
            return@onUseWith true
        }

        // ---- Betty's cellar ----
        on(BETTY_TRAPDOOR, IntType.SCENERY, "open") { player, _ ->
            setVarbit(player, VB_BETTY_TRAPDOOR, 1, true)
            return@on true
        }
        on(BETTY_TRAPDOOR_OPEN, IntType.SCENERY, "close") { player, _ ->
            setVarbit(player, VB_BETTY_TRAPDOOR, 0, true)
            return@on true
        }
        on(BETTY_TRAPDOOR_OPEN, IntType.SCENERY, "climb-down") { player, _ ->
            climb(player, BETTY_DOWN, down = true)
            return@on true
        }
        on(BETTY_LADDER, IntType.SCENERY, "climb-up") { player, _ ->
            if (carried(player) != 0) {
                sendMessage(player, "You'd better put the ${CREATURE_NAMES[carried(player)]} back in a pen before you go.")
                return@on true
            }
            climb(player, BETTY_UP, down = false)
            return@on true
        }

        on(PENS, IntType.SCENERY, "move-creature") { player, node ->
            movePen(player, PENS.indexOf(node.id))
            return@on true
        }

        on(CHEST, IntType.SCENERY, "open") { player, _ ->
            if (!menagerieSolved(player)) {
                sendMessage(player, "The chest is sealed by magic. It won't budge.")
                return@on true
            }
            animate(player, 536)
            setVarbit(player, VB_CHEST, 1, true)
            return@on true
        }
        on(CHEST_OPEN, IntType.SCENERY, "close") { player, _ ->
            animate(player, 535)
            setVarbit(player, VB_CHEST, 0, true)
            return@on true
        }
        on(CHEST_OPEN, IntType.SCENERY, "search") { player, _ ->
            if (SweptAway.active(player) && !SweptAway.enchanted(player, ENCHANT_BETTY) && !hasAnItem(player, WAND).exists()) {
                if (!addItem(player, WAND)) { sendMessage(player, "You don't have room to carry the wand."); return@on true }
                sendItemDialogue(player, WAND, "You find Betty's wand in the chest.")
            } else {
                sendMessage(player, "The chest is empty.")
            }
            return@on true
        }

        // ---- Hetty's cellar ----
        on(HETTY_TRAPDOOR, IntType.SCENERY, "open") { player, _ ->
            setVarbit(player, VB_HETTY_TRAPDOOR, 1, true)
            return@on true
        }
        on(HETTY_TRAPDOOR_OPEN, IntType.SCENERY, "close") { player, _ ->
            setVarbit(player, VB_HETTY_TRAPDOOR, 0, true)
            return@on true
        }
        on(HETTY_TRAPDOOR_OPEN, IntType.SCENERY, "climb-down") { player, _ ->
            climb(player, HETTY_DOWN, down = true)
            return@on true
        }
        on(HETTY_LADDER, IntType.SCENERY, "climb-up") { player, _ ->
            climb(player, HETTY_UP, down = false)
            return@on true
        }

        on(CRATE_IDS, IntType.SCENERY, "extract-creature") { player, node ->
            extract(player, crateOf(node as Scenery))
            return@on true
        }
        on(CRATE_IDS, IntType.SCENERY, "remove-label") { player, node ->
            val c = crateOf(node as Scenery)
            if (c < 0) return@on true
            val now = getVarbit(player, VB_CRATES[c])
            if (now == 0 || getAttribute(player, ATTR_GUS, 0) == 2) return@on true
            if (!addItem(player, LABELS[now - 1])) { sendMessage(player, "You don't have room for the label."); return@on true }
            setVarbit(player, VB_CRATES[c], 0, true)
            sendMessage(player, "You peel the label off the crate.")
            return@on true
        }
        onUseWith(IntType.SCENERY, LABELS, *CRATE_IDS, *CRATE_WRAPPERS) { player, used, with ->
            label(player, crateOf(with as Scenery), LABELS.indexOf(used.id) + 1)
            return@onUseWith true
        }

        // ---- the witches' clearing ----
        on(LINES, IntType.SCENERY, "sweep-away") { player, node ->
            sweep(player, node as Scenery)
            return@on true
        }
    }

    private fun climb(player: Player, to: Location, down: Boolean) {
        lock(player, 2)
        animate(player, if (down) 827 else 828)
        runTask(player, 1) { teleport(player, to) }
    }

    private fun fillBowl(player: Player) {
        if (!SweptAway.done(player) || SweptAway.bowlsTaken(player) >= VARBIT_EMPTY - SweptAway.VARBIT_COMPLETE) return
        if (!inInventory(player, Items.BOWL_1923)) {
            sendMessage(player, "You need a bowl to take some goulash.")
            return
        }
        if (!removeItem(player, Items.BOWL_1923)) return
        addItem(player, GOULASH)
        setAttribute(player, ATTR_BOWLS, SweptAway.bowlsTaken(player) + 1)
        SweptAway.refresh(player)
        val left = VARBIT_EMPTY - SweptAway.VARBIT_COMPLETE - SweptAway.bowlsTaken(player)
        sendMessage(player, if (left > 0) "You fill the bowl with goulash. There's enough left for $left more." else "You scrape the last of the goulash into your bowl.")
    }

    private fun movePen(player: Player, pen: Int) {
        if (pen < 0) return
        if (SweptAway.enchanted(player, ENCHANT_BETTY) || menagerieSolved(player)) {
            sendMessage(player, "Every creature is already where it belongs.")
            return
        }
        val inPen = getVarbit(player, VB_PENS[pen])
        val held = carried(player)
        if (held == 0) {
            if (inPen == 0) { sendMessage(player, "This pen is empty."); return }
            if (!addItem(player, CREATURE_ITEMS[inPen])) { sendMessage(player, "You need a free hand to carry the ${CREATURE_NAMES[inPen]}."); return }
            setVarbit(player, VB_PENS[pen], 0, true)
            sendMessage(player, "You carefully pick up the ${CREATURE_NAMES[inPen]}.")
            return
        }
        if (inPen != 0) {
            sendMessage(player, "You can't carry more than one creature at a time, and the ${CREATURE_NAMES[inPen]} won't share its pen.")
            return
        }
        if (!removeItem(player, CREATURE_ITEMS[held])) return
        setVarbit(player, VB_PENS[pen], held, true)
        sendMessage(player, "You put the ${CREATURE_NAMES[held]} in the pen.")
        if (menagerieSolved(player)) {
            sendPlayerDialogue(player, "It looks like everyone is in their correct place now. Perhaps I should see if I can open that chest.", FacialExpression.HAPPY)
        }
    }

    private fun extract(player: Player, c: Int) {
        if (c < 0) return
        val gus = getAttribute(player, ATTR_GUS, 0)
        val m = mixup(player)
        if (gus == 2) {
            if (m[c] != 1) {
                sendNPCDialogue(player, NPCs.GUS_8205, "Feel free to take one from the newts-only crate – the others aren't appropriate for ointments and potions.")
                return
            }
            if (SweptAway.enchanted(player, ENCHANT_HETTY) || getAttribute(player, SweptAway.ATTR_NEWT_GIVEN, false) || inInventory(player, NEWT)) {
                sendMessage(player, "You already have all the newt you need.")
                return
            }
            if (!addItem(player, NEWT)) { sendMessage(player, "You don't have room for the newt."); return }
            sendItemDialogue(player, NEWT, "You take a newt from the newts-only crate.")
            return
        }
        if (gus == 0 || getAttribute(player, ATTR_PICKED, -1) >= 0) {
            sendNPCDialogue(player, NPCs.GUS_8205, "No! Remember what I said: We can't waste the stock. One look should be enough. We wouldn't want to get Ms. Hetty annoyed.")
            return
        }
        val creature = if (m[c] == 3) RandomFunction.random(1, 3) else m[c]
        setAttribute(player, ATTR_PICKED, c * 4 + creature)
        animate(player, 832)
        if (creature == 1) sendPlayerDialogue(player, "Bleh! A newt!", FacialExpression.DISGUSTED)
        else sendPlayerDialogue(player, "Yuk! A toad!", FacialExpression.DISGUSTED)
    }

    private fun label(player: Player, c: Int, label: Int) {
        if (c < 0) return
        if (getAttribute(player, ATTR_GUS, 0) != 1) return
        if (getVarbit(player, VB_CRATES[c]) != 0) {
            sendMessage(player, "That crate already has one of the new labels on it.")
            return
        }
        if (!removeItem(player, LABELS[label - 1])) return
        setVarbit(player, VB_CRATES[c], label, true)
        sendMessage(player, "You paste the label onto the ${CRATE_NAMES[c]} crate.")
        if (!allLabelled(player)) return
        val gus = findLocalNPC(player, NPCs.GUS_8205) ?: NPC(NPCs.GUS_8205)
        if (labelsRight(player)) {
            setAttribute(player, ATTR_GUS, 2)
            DialogueLabeller.open(player, GusDialogue("solved"), gus)
        } else {
            DialogueLabeller.open(player, GusDialogue("wrong"), gus)
        }
    }
}
