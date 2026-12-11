package content.minigame.templetrekking

import content.data.Quests
import content.minigame.templetrekking.TempleTrekking.Instance
import content.minigame.templetrekking.TempleTrekking.Trek
import core.api.*
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction
import org.rs09.consts.Items

/**
 * The trek's events. Every event is played in its own private copy of its region; the tiles below are the template's
 * own (local to the region), read from the cache's placements of the event paths and props.
 */
object TrekEvents {
    enum class Kind(val weight: Int) {
        SNAKES(10), SNAILS(10), GHASTS(10), JUVINATES(10), NAIL_BEASTS(4), SHADES(6), VYREWATCH(6),
        BRIDGE(8), RIVER(6), BOG(6), TENTACLE(6), ABIDOR(4)
    }

    /** A combat plot: the escape path's tile, the continue path's tile, and whether evade paths flank it. */
    class Plot(val region: Int, val ex: Int, val ey: Int, val cx: Int, val cy: Int, val evadePaths: Boolean)

    private val COMBAT_PLOTS = listOf(
        Plot(8014, 15, 36, 15, 59, true), Plot(8014, 29, 12, 29, 29, false), Plot(8014, 44, 36, 56, 56, true),
        Plot(9038, 15, 36, 15, 59, true), Plot(9038, 29, 12, 29, 29, false), Plot(9038, 43, 36, 56, 56, true),
        Plot(9294, 15, 35, 15, 59, true), Plot(9294, 29, 10, 29, 29, false), Plot(9294, 44, 35, 56, 56, true),
        Plot(9550, 15, 33, 15, 60, true), Plot(9550, 29, 10, 29, 31, false), Plot(9550, 44, 34, 56, 58, true),
        Plot(10830, 15, 36, 15, 59, true), Plot(10830, 29, 12, 29, 29, false), Plot(10830, 44, 36, 56, 56, true),
    )
    private val SHADE_PLOT = Plot(10574, 31, 7, 22, 40, true)
    const val PUZZLES = 10318

    fun pick(trek: Trek): Kind {
        val kinds = Kind.values().filter {
            when (it) {
                Kind.TENTACLE -> trek.route == 3
                Kind.VYREWATCH -> isQuestComplete(trek.player, Quests.LEGACY_OF_SEERGAZE)
                else -> true
            }
        }
        var roll = RandomFunction.random(kinds.sumOf { it.weight })
        for (k in kinds) { roll -= k.weight; if (roll < 0) return k }
        return kinds.last()
    }

    // ---- the start area: the signpost between the paths ----

    fun startArea(trek: Trek) {
        val inst = TempleTrekking.instance(PUZZLES, false)
        val ev = StartArea(trek, inst)
        trek.event = ev
        ev.place(3, 51, 3, 52)
    }

    fun begin(trek: Trek, kind: Kind) {
        val ev: TrekEvent = when (kind) {
            Kind.BRIDGE -> Bridge(trek, TempleTrekking.instance(PUZZLES, true))
            Kind.RIVER -> River(trek, TempleTrekking.instance(PUZZLES, false))
            Kind.BOG -> Bog(trek, TempleTrekking.instance(PUZZLES, false))
            Kind.TENTACLE -> Boat(trek, TempleTrekking.instance(PUZZLES, true))
            Kind.SHADES -> Combat(trek, kind, SHADE_PLOT, TempleTrekking.instance(SHADE_PLOT.region, true))
            Kind.ABIDOR -> {
                val plot = COMBAT_PLOTS.filter { !it.evadePaths }.random()
                Abidor(trek, plot, TempleTrekking.instance(plot.region, false))
            }
            else -> {
                val plot = (if (trek.route == 3) COMBAT_PLOTS else COMBAT_PLOTS.filter { it.evadePaths }).random()
                Combat(trek, kind, plot, TempleTrekking.instance(plot.region, true))
            }
        }
        trek.event = ev
        ev.start()
    }

    // ---- the events ----

    abstract class TrekEvent(val trek: Trek, val inst: Instance) {
        val npcs = ArrayList<NPC>()
        val props = ArrayList<Scenery>()
        var cleared = false
        open val counts = true
        val player: Player get() = trek.player
        val r get() = trek.route - 1

        abstract fun start()
        open fun earned(): Double = 0.0
        open fun tick(monster: TrekMonster) {}
        open fun died(monster: TrekMonster, at: Location, onFollower: Boolean) {}
        /** The evade paths: route one any time, route two once half the monsters are down, route three never. */
        open fun canEvade(): Boolean = false
        open fun canContinue(): Boolean = cleared

        fun place(px: Int, py: Int, fx: Int, fy: Int) {
            teleport(player, inst.at(px, py))
            val f = trek.follower
            val settle = core.game.world.GameWorld.ticks + 3
            if (f == null || !f.isActive) {
                val nf = TrekFollower(trek, inst.at(fx, fy))
                nf.settle = settle
                nf.init()
                trek.follower = nf
            } else {
                f.properties.combatPulse.stop()
                f.pulseManager.clear()
                f.isInvisible = false
                f.settle = settle
                teleport(f, inst.at(fx, fy))
            }
        }

        fun spawn(npc: NPC): NPC { npc.init(); npcs.add(npc); return npc }

        fun prop(id: Int, x: Int, y: Int, rot: Int = 0, type: Int = 10): Scenery {
            val s = Scenery(id, inst.at(x, y), type, rot)
            SceneryBuilder.add(s)
            props.add(s)
            return s
        }

        fun followerSays(line: String) { trek.follower?.let { if (it.isActive) sendChat(it, line) } }

        open fun leave() {
            npcs.forEach { if (it.isActive) it.clear() }
            npcs.clear()
        }
    }

    class StartArea(trek: Trek, inst: Instance) : TrekEvent(trek, inst) {
        override val counts = false
        override fun start() {}
        override fun canContinue() = true
    }

    /** Monsters by the follower's count, their level by the route. */
    class Combat(trek: Trek, val kind: Kind, val plot: Plot, inst: Instance) : TrekEvent(trek, inst) {
        var spawned = 0
        var killed = 0

        override fun start() {
            val dx = Integer.signum(plot.cx - plot.ex); val dy = Integer.signum(plot.cy - plot.ey)
            val px = plot.ex + dx; val py = plot.ey + 2 * dy
            place(px, py, px + (if (dy != 0) 1 else 0), py + (if (dx != 0) 1 else 0))
            val count = trek.def.diff.monsters + (if (trek.def.diff == TempleTrekking.Diff.HARD && RandomFunction.random(2) == 0) 1 else 0)
            val mx = plot.ex + (plot.cx - plot.ex) * 7 / 10; val my = plot.ey + (plot.cy - plot.ey) * 7 / 10
            val spacing = if (kind == Kind.SNAKES || kind == Kind.SNAILS) 4 else 2
            for (i in 0 until count) {
                val at = inst.at(mx + ((i % 3) - 1) * spacing, my + (i / 3) * spacing)
                val m = when (kind) {
                    Kind.SNAKES -> TrekMonster(TrekFoe.SNAKE.ids[r], at, trek, TrekFoe.SNAKE, r, this)
                    Kind.SNAILS -> TrekMonster(TrekFoe.SNAIL.ids[r], at, trek, TrekFoe.SNAIL, r, this)
                    Kind.GHASTS -> HiddenGhast(if (i % 2 == 0) TrekFoe.HIDDEN_GHASTS[r] else TrekFoe.GHAST.ids[r], at, trek, r, this)
                    Kind.JUVINATES -> TrekMonster(TrekFoe.JUVINATE.ids[r], at, trek, TrekFoe.JUVINATE, r, this)
                    Kind.NAIL_BEASTS -> TrekMonster(TrekFoe.NAIL_BEAST.ids[r], at, trek, TrekFoe.NAIL_BEAST, r, this)
                    Kind.SHADES -> TrekMonster(TrekFoe.SHADE.ids[r], at, trek, TrekFoe.SHADE, r, this, graceTicks = 1)
                    else -> TrekMonster(TrekFoe.VYREWATCH.ids[r], at, trek, TrekFoe.VYREWATCH, r, this)
                }
                spawn(m)
                spawned++
            }
        }

        override fun canEvade() = when (trek.route) {
            1 -> true
            2 -> killed * 2 >= spawned
            else -> false
        }

        /** The 2009 trek-rating table: per completed combat event, by route and follower. */
        override fun earned(): Double = if (!cleared) 0.0 else
            arrayOf(intArrayOf(12, 16, 20), intArrayOf(23, 31, 39), intArrayOf(42, 56, 70))[r][trek.diffIndex].toDouble()

        override fun died(monster: TrekMonster, at: Location, onFollower: Boolean) {
            npcs.remove(monster)
            killed++
            drops(monster, at, onFollower)
            if (npcs.none { it is TrekMonster && it.isActive && !core.game.node.entity.combat.DeathTask.isDead(it) }) {
                cleared = true
                sendMessage(player, "You have dealt with the danger. You can continue the trek.")
            }
        }

        private fun drops(monster: TrekMonster, at: Location, onFollower: Boolean) {
            when (monster.foe) {
                TrekFoe.SNAKE -> if (onFollower) produceGroundItem(player, Items.BONES_526, 1, at) else {
                    val corpse = NPC(3602, at); corpse.isRespawn = false; corpse.isWalks = false; corpse.init()
                    npcs.add(corpse)
                }
                TrekFoe.SNAIL -> produceGroundItem(player, if (RandomFunction.random(20) == 0) Items.PERFECT_SNAIL_SHELL_10996 else Items.SNAIL_SHELL_7800, 1, at)
                TrekFoe.NAIL_BEAST -> {
                    produceGroundItem(player, Items.NAIL_BEAST_NAILS_10937, RandomFunction.random(1, 4), at)
                    produceGroundItem(player, Items.BIG_BONES_532, 1, at)
                }
                TrekFoe.SHADE -> produceGroundItem(player, intArrayOf(3400, 3402, 3404)[r], 1, at)
                TrekFoe.VYREWATCH -> produceGroundItem(player, 13157, 1, at)
                TrekFoe.GHAST -> if (RandomFunction.random(4) == 0) produceGroundItem(player, Items.ROTTEN_FOOD_2959, 1, at)
                TrekFoe.JUVINATE -> {
                    sendChat(monster, "Ha, ha, ha, time to disappear and re-juvinate!")
                }
                else -> {}
            }
        }

        /** A Guthix balance potion on a weakened juvinate turns it back into the villager it was. */
        fun cure(player: Player, juvinate: TrekMonster, potion: Int): Boolean {
            if (juvinate.foe != TrekFoe.JUVINATE || core.game.node.entity.combat.DeathTask.isDead(juvinate)) return false
            val dose = intArrayOf(Items.GUTHIX_BALANCE4_7660, Items.GUTHIX_BALANCE3_7662, Items.GUTHIX_BALANCE2_7664, Items.GUTHIX_BALANCE1_7666)
            val i = dose.indexOf(potion)
            if (i < 0 || !removeItem(player, potion)) return false
            addItem(player, if (i == 3) Items.VIAL_229 else dose[i + 1])
            animate(player, 829)
            if (juvinate.skills.lifepoints * 2 > juvinate.skills.maximumLifepoints) {
                sendMessage(player, "The vampyre is too strong for the potion to take hold, and it only makes it angrier!")
                juvinate.transform(TrekFoe.ANGRY_JUVINATES[r])
                return true
            }
            sendMessage(player, "The potion takes hold and the vampyre juvinate is cured!")
            juvinate.properties.combatPulse.stop()
            juvinate.transform(TrekFoe.CURED.random())
            sendChat(juvinate, "Thank you! Thank you so much!")
            produceGroundItem(player, CURE_DROPS.random(), 1, juvinate.location)
            if (RandomFunction.random(3) == 0) produceGroundItem(player, Items.COINS_995, RandomFunction.random(200, 2000), juvinate.location)
            val at = juvinate.location
            npcs.remove(juvinate)
            killed++
            TrekClock.later(4) { if (juvinate.isActive) juvinate.clear() }
            if (npcs.none { it is TrekMonster && it.isActive }) { cleared = true; sendMessage(player, "You have dealt with the danger. You can continue the trek.") }
            return true
        }
    }

    /** What a cured juvinate leaves (steel to adamant, as Mort'ton's chests). */
    private val CURE_DROPS = intArrayOf(1119, 1069, 1159, 1109, 1121, 1199, 1183, 1161, 1317, 1331)

    /** Abidor Crank: talk to him for his blessing; the path on is open at once. */
    class Abidor(trek: Trek, val plot: Plot, inst: Instance) : TrekEvent(trek, inst) {
        var blessed = false
        override val counts = false
        override fun start() {
            place(plot.ex, plot.ey + 2, plot.ex + 1, plot.ey + 2)
            val crank = NPC(3635, inst.at(plot.ex, plot.ey + 6)); crank.isRespawn = false; crank.isWalks = false
            spawn(crank)
            cleared = true
        }

        fun bless(player: Player) {
            blessed = true
            val crank = npcs.firstOrNull()
            crank?.animate(Animation(3745))
            val def = getStatLevel(player, Skills.DEFENCE)
            setTempLevel(player, Skills.DEFENCE, getDynLevel(player, Skills.DEFENCE) + minOf(12, 2 + def / 10))
            player.skills.lifepoints = minOf(player.skills.lifepoints + 15, player.skills.maximumLifepoints + 15)
            trek.follower?.let { it.skills.lifepoints = minOf(it.skills.lifepoints + 15, it.skills.maximumLifepoints + 15) }
            while (inInventory(player, Items.ROTTEN_FOOD_2959)) { removeItem(player, Items.ROTTEN_FOOD_2959); addItem(player, Items.STEW_2003) }
        }
    }

    /** The broken bridge: logs from the trees, or planks from the Undead Lumberjacks out of the river. */
    class Bridge(trek: Trek, inst: Instance) : TrekEvent(trek, inst) {
        val trees = RandomFunction.random(2) == 0
        var state = 0
        var crossed = false
        var lastClothing = -1
        var nextWave = 0
        val bridgeAt get() = inst.at(42, 47)

        override fun start() {
            place(33, 49, 33, 50)
            script()?.bridge?.forEach { if (it.player) sendPlayerDialogue(player, it.text) else followerSays(it.text) }
            val zombie = TrekMonster(TrekFoe.ZOMBIE.ids[0], inst.at(37, 50), trek, TrekFoe.ZOMBIE, 0, this, graceTicks = 6)
            spawn(zombie)
            if (!trees) {
                for ((x, y) in listOf(33 to 44, 34 to 46, 35 to 43)) getScenery(inst.at(x, y))?.let { SceneryBuilder.remove(it) }
                nextWave = core.game.world.GameWorld.ticks + 8
                waves()
            }
        }

        private fun waves() {
            TrekClock.later(5) {
                if (trek.event !== this || state >= 3) return@later
                pulse()
                waves()
            }
        }

        private fun script() = TrekScripts.BY_NPC[trek.def.id]

        override fun earned() = if (cleared && trees) 6.5 else 0.0
        override fun canEvade() = false
        override fun canContinue() = crossed

        override fun tick(monster: TrekMonster) {}

        /** Waves of lumberjacks, one batch at a time, until the bridge stands. */
        fun pulse() {
            if (trees || state >= 3) return
            if (core.game.world.GameWorld.ticks < nextWave) return
            if (npcs.any { it is TrekMonster && it.foe == TrekFoe.LUMBERJACK && it.isActive }) return
            val level = r * 3 + trek.diffIndex
            val ids = TrekFoe.lumberjacks(level)
            for (i in 0 until trek.def.diff.monsters) {
                val m = TrekMonster(ids.random(), inst.at(40 + i % 3, 44 + i / 3 * 2), trek, TrekFoe.LUMBERJACK, r, this, graceTicks = 3)
                m.lumberLevel = level
                spawn(m)
            }
            sendMessage(player, "Undead Lumberjacks rise out of the river!")
            nextWave = core.game.world.GameWorld.ticks + 30
        }

        override fun died(monster: TrekMonster, at: Location, onFollower: Boolean) {
            npcs.remove(monster)
            when (monster.foe) {
                TrekFoe.ZOMBIE -> produceGroundItem(player, Items.BRONZE_AXE_1351, 1, at)
                TrekFoe.LUMBERJACK -> {
                    produceGroundItem(player, Items.PLANK_960, 1, at)
                    val now = core.game.world.GameWorld.ticks
                    if ((lastClothing < 0 || lastClothing == now) && RandomFunction.random(6) == 0) {
                        val missing = CLOTHING.filter { !inInventory(player, it) && !inEquipment(player, it) && !inBank(player, it) }
                        if (missing.isNotEmpty()) { produceGroundItem(player, missing.random(), 1, at); lastClothing = now }
                    }
                }
                else -> {}
            }
        }

        /** Logs or a plank on the bridge, with a hammer to hand or an axe in hand. */
        fun repair(player: Player, used: Int, bridge: Scenery): Boolean {
            if (!inInventory(player, Items.HAMMER_2347) && !axeWielded(player)) {
                sendMessage(player, "You need a hammer, or to be wielding an axe, to repair the bridge."); return true
            }
            if (!removeItem(player, used)) return true
            animate(player, 3741)
            state++
            val next = intArrayOf(13835, 13836, 13837)[state - 1]
            SceneryBuilder.replace(bridge, bridge.transform(next))
            sendMessage(player, if (state < 3) "You fix part of the bridge." else "You finish repairing the bridge.")
            if (state >= 3) cleared = true
            return true
        }

        fun cross(player: Player) {
            if (state < 3) return
            val over = inst.at(48, 47)
            forceWalk(player, over, "smart")
            crossed = true
            trek.follower?.let { TrekClock.later(3) { if (it.isActive) teleport(it, over.transform(0, 1, 0)) } }
        }
    }

    /** No bridge: three vines cut from the small tree, wound into a long one, thrown over the big tree's branch. */
    class River(trek: Trek, inst: Instance) : TrekEvent(trek, inst) {
        var vinesCut = 0
        var swung = false
        override fun start() {
            place(44, 12, 45, 12)
            prop(13872, 47, 12)
            TrekScripts.BY_NPC[trek.def.id]?.river?.forEach { if (it.player) sendPlayerDialogue(player, it.text) else followerSays(it.text) }
        }
        override fun earned() = if (swung) 6.5 else 0.0
        override fun canContinue() = swung

        fun cutVine(player: Player, tree: Scenery) {
            if (!inInventory(player, Items.KNIFE_946)) { sendMessage(player, "You need a knife to cut the vines."); return }
            if (vinesCut >= 3) { sendMessage(player, "There are no vines left on this tree."); return }
            animate(player, 5249)
            vinesCut++
            addItemOrDrop(player, Items.SHORT_VINE_7778)
            SceneryBuilder.replace(tree, tree.transform(intArrayOf(13848, 13849, 13850)[vinesCut - 1]))
            sendMessage(player, "You cut a vine from the tree.")
        }

        fun throwVine(player: Player, branch: Scenery) {
            if (!removeItem(player, Items.LONG_VINE_7777)) return
            animate(player, 3739)
            TrekClock.later(2) {
                SceneryBuilder.replace(branch, branch.transform(13846))
                sendMessage(player, "You throw the vine over the branch.")
            }
        }

        fun swing(player: Player) {
            val land = inst.at(44, 28)
            animate(player, 751)
            lock(player, 3)
            TrekClock.later(2) {
                teleport(player, land)
                swung = true
                cleared = true
                val lines = TrekScripts.BY_NPC[trek.def.id]?.riverDone ?: emptyList()
                lines.firstOrNull()?.let { followerSays(it) }
                trek.follower?.let { f -> TrekClock.later(3) { if (f.isActive) { teleport(f, land.transform(1, 0, 0)); lines.drop(1).firstOrNull()?.let { followerSays(it) } } } }
            }
        }
    }

    /** The bog: one firm tile a row; the branch tells firm from soft, a soft step sinks the trekker back to the bank. */
    class Bog(trek: Trek, inst: Instance) : TrekEvent(trek, inst) {
        val x0 = 9; val x1 = 14; val y0 = 12; val y1 = 20
        val firm = IntArray(y1 - y0 + 1)
        var across = false
        override fun start() {
            place(12, 10, 13, 10)
            var c = RandomFunction.random(x0, x1 + 1)
            for (row in firm.indices) { firm[row] = c; c = (c + RandomFunction.random(-1, 2)).coerceIn(x0, x1) }
            for (y in y0..y1) for (x in x0..x1) prop(13838, x, y, 0, 22)
            prop(13872, 10, 9)
            TrekScripts.BY_NPC[trek.def.id]?.bog?.forEach { if (it.player) sendPlayerDialogue(player, it.text) else followerSays(it.text) }
        }
        override fun earned() = if (across) 6.5 else 0.0
        override fun canContinue() = across

        fun inBog(l: Location): Boolean { val p = inst.local(l); return p[0] in x0..x1 && p[1] in y0..y1 }
        fun isFirm(l: Location): Boolean { val p = inst.local(l); return firm[p[1] - y0] == p[0] }

        fun probe(player: Player, at: Location) {
            animate(player, 3734)
            if (RandomFunction.random(8) == 0) {
                removeItem(player, Items.BRANCH_7773)
                sendMessage(player, "Your branch gets stuck in the bog."); return
            }
            sendMessage(player, if (isFirm(at)) "The ground seems firm enough." else "The ground feels very soft and boggy.")
        }

        /** Every step onto the bog: a firm tile holds; anything else sinks. */
        fun stepped(player: Player, to: Location) {
            if (!inBog(to)) {
                if (inst.local(to)[1] > y1 && !across) {
                    across = true; cleared = true
                    val lines = TrekScripts.BY_NPC[trek.def.id]?.bogDone ?: emptyList()
                    trek.follower?.let { f -> teleport(f, to.transform(1, 0, 0)) }
                    lines.forEachIndexed { i, l -> TrekClock.later(2 + i * 3) { followerSays(l) } }
                }
                return
            }
            if (isFirm(to)) return
            lock(player, 5)
            animate(player, 3735)
            sendMessage(player, "You sink into the bog!")
            TrekClock.later(3) {
                teleport(player, inst.at(12, 10))
                animate(player, -1)
                sendMessage(player, "You eventually climb out, back where you started.")
            }
        }
    }

    /** Route three's boat to Mort'ton and the swamp creature: a head and four tentacles. */
    class Boat(trek: Trek, inst: Instance) : TrekEvent(trek, inst) {
        override fun start() {
            place(14, 42, 14, 43)
            val lines = TrekScripts.BY_NPC[trek.def.id]?.tentacle ?: emptyList()
            lines.forEachIndexed { i, l -> TrekClock.later(2 + i * 2) { followerSays(l) } }
            val spots = listOf(11 to 41, 17 to 41, 11 to 45, 17 to 45)
            spots.forEachIndexed { i, (x, y) ->
                TrekClock.later(6 + i * 2) {
                    if (trek.event !== this) return@later
                    val t = TrekMonster(3618, inst.at(x, y), trek, TrekFoe.TENTACLE, 2, this, graceTicks = 2)
                    spawn(t); t.isWalks = false; t.animate(Animation(3729))
                }
            }
            TrekClock.later(16) {
                if (trek.event !== this) return@later
                val head = TrekMonster(3619, inst.at(14, 47), trek, TrekFoe.HEAD, 2, this, graceTicks = 3)
                spawn(head); head.isWalks = false; head.animate(Animation(3728))
            }
        }
        override fun earned() = if (cleared) 50.0 else 0.0

        override fun tick(monster: TrekMonster) {
            // a head near death comes back while a tentacle still lives; poison on one part reaches them all
            val parts = npcs.filterIsInstance<TrekMonster>().filter { it.isActive }
            if (monster.foe == TrekFoe.HEAD && monster.skills.lifepoints * 10 < monster.skills.maximumLifepoints && parts.any { it.foe == TrekFoe.TENTACLE }) {
                monster.skills.lifepoints = monster.skills.maximumLifepoints
            }
            if (isPoisoned(monster)) parts.filter { it !== monster && !isPoisoned(it) }.forEach { applyPoison(it, player, 6) }
        }

        override fun died(monster: TrekMonster, at: Location, onFollower: Boolean) {
            npcs.remove(monster)
            if (npcs.none { it is TrekMonster && it.isActive } && core.game.world.GameWorld.ticks > 0) {
                cleared = true
                sendMessage(player, "The swamp creature sinks back beneath the water.")
            }
        }
    }

    val CLOTHING = intArrayOf(Items.LUMBERJACK_HAT_10941, Items.LUMBERJACK_TOP_10939, Items.LUMBERJACK_LEGS_10940, Items.LUMBERJACK_BOOTS_10933)

    fun axeWielded(player: Player): Boolean {
        val w = getItemFromEquipment(player, EquipmentSlot.WEAPON) ?: return false
        val n = w.name.lowercase()
        return (n.endsWith(" axe") && !n.contains("battleaxe") && !n.contains("throwing")) || n.contains("adze")
    }
}
