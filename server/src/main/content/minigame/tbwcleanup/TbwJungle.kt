package content.minigame.tbwcleanup

import content.data.skill.SkillingTool
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.Node
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.tools.RandomFunction
import core.tools.prependArticle
import org.rs09.consts.Items

/**
 * The cleanup's work: hacking the three jungles (four sections each, a spar when the last falls), the events that jump
 * out while hacking (gout tuber, gem rock, spiders, tribesmen, snakes, mosquitoes, broodoo victims), mending the
 * village fence with spars, and what the spars and the jungle's spoils make.
 */
class TbwJungle : InteractionListener {

    /** A jungle type: its four standing stages (base..base+3), the cleared stub (base+4), and Mod Ash's numbers. */
    enum class Jungle(val base: Int, val level: Int, val xp: Double, val spar: Int, val favour: Int, val respawn: Int,
                      val gemRock: Int, val chances: Array<IntArray>) {
        LIGHT(9010, 10, 32.0, Items.THATCH_SPAR_LIGHT_6281, 3, 150, 9030,
            arrayOf(intArrayOf(49, 169), intArrayOf(54, 174), intArrayOf(70, 190), intArrayOf(85, 205))),
        MEDIUM(9015, 20, 55.0, Items.THATCH_SPAR_MED_6283, 5, 150, 9031,
            arrayOf(intArrayOf(34, 85), intArrayOf(39, 90), intArrayOf(54, 105), intArrayOf(70, 121))),
        DENSE(9020, 35, 80.0, Items.THATCH_SPAR_DENSE_6285, 10, 147, 9032,
            arrayOf(intArrayOf(16, 44), intArrayOf(21, 49), intArrayOf(36, 64), intArrayOf(52, 80)));

        val cleared get() = base + 4
        val standing get() = (base..base + 3).toList().toIntArray()

        companion object {
            fun forId(id: Int): Jungle? = values().firstOrNull { id in it.base..it.base + 4 || id == it.gemRock }
        }
    }

    /** Machetes, worst to best: their index picks the cut chance; hack and fence animations from the cache. */
    enum class Machete(val item: Int, val hackAnim: Int, val fenceAnim: Int) {
        PLAIN(Items.MACHETE_975, 2382, 2385),
        OPAL(Items.OPAL_MACHETE_6313, 6085, 2421),
        JADE(Items.JADE_MACHETE_6315, 6086, 2424),
        RED_TOPAZ(Items.RED_TOPAZ_MACHETE_6317, 6087, 2427);

        companion object {
            fun best(player: Player): Machete? = values().reversed().firstOrNull { inInventory(player, it.item) || inEquipment(player, it.item) }
        }
    }

    override fun defineListeners() {
        val standing = Jungle.values().flatMap { it.standing.toList() }.toIntArray()
        defineInteraction(IntType.SCENERY, standing, "hack", persistent = true, allowedDistance = 1, handler = ::hack)

        on(FENCES_TO_REPAIR, IntType.SCENERY, "repair") { player, node -> repairFence(player, node.asScenery(), null); true }
        on(VILLAGE_FENCE, IntType.SCENERY, "reinforce") { player, node -> repairFence(player, node.asScenery(), null); true }
        onUseWith(IntType.SCENERY, SPARS, *(FENCES_TO_REPAIR + VILLAGE_FENCE)) { player, used, with ->
            repairFence(player, with.asScenery(), used.id); true
        }

        on(GEM_ROCKS, IntType.SCENERY, "mine") { player, node -> mineGemRock(player, node.asScenery()); true }
        on(GEM_ROCKS, IntType.SCENERY, "prospect") { player, _ ->
            sendMessage(player, "You examine the rock for ores...")
            queueScript(player, 3) { sendMessage(player, "This rock contains gems."); stopExecuting(player) }
            true
        }

        onUseWith(IntType.SCENERY, Items.SPADE_952, GOUT_TUBER_PLANT) { player, _, with -> digGoutTuber(player, with.asScenery()); true }

        // A machete carves a spar into 3 to 6 skewer sticks.
        onUseWith(IntType.ITEM, Machete.values().map { it.item }.toIntArray(), *SPARS) { player, _, with ->
            if (removeItem(player, with.asItem().id)) {
                val n = RandomFunction.random(3, 7)
                addItemOrDrop(player, Items.SKEWER_STICK_6305, n)
                sendMessage(player, "You carve the thatch spar into ${n} skewer sticks.")
            }
            true
        }
        // A spider carcass on a skewer stick or arrow shaft is content.diary.DiaryContent's.

        // A hammer on a tribal mask, with two snakeskins and eight nails, makes a broodoo shield (35 Crafting).
        onUseWith(IntType.ITEM, Items.HAMMER_2347, *TbwCleanup.TRIBAL_MASKS) { player, _, with -> makeShield(player, with.id); true }

        on(Items.GOUT_TUBER_6311, IntType.ITEM, "eat") { player, node ->
            if (removeItem(player, node.asItem())) {
                animate(player, 829)
                player.settings.updateRunEnergy(-100.0)
                sendMessage(player, "You eat the gout tuber. You feel full of energy!")
            }
            true
        }
    }

    // --- hacking -----------------------------------------------------------------------------------------------

    private fun hack(player: Player, node: Node, state: Int): Boolean {
        val current = getScenery(node.location) ?: return clearScripts(player)
        val jungle = Jungle.forId(current.id) ?: return clearScripts(player)
        if (current.id !in jungle.standing) return clearScripts(player)
        if (!finishedMoving(player)) return restartScript(player)
        val machete = Machete.best(player)

        if (state == 0) {
            if (!canHack(player, jungle, machete)) return clearScripts(player)
            sendMessage(player, "You swing your machete at the jungle.")
            setAttribute(player, ATTR_TICK, 0)
        }
        machete ?: return clearScripts(player)

        val cycle = cycleLength(getDynLevel(player, Skills.WOODCUTTING))
        val tick = getAttribute(player, ATTR_TICK, 0) + 1
        setAttribute(player, ATTR_TICK, if (tick >= cycle) 0 else tick)

        if (tick == 1) {
            animate(player, machete.hackAnim)
            playAudio(player, WOODCUT_SOUNDS.random())
        }
        // Events roll every tick between the swing and the skill tick, at (counter)/101; the counter rises per swing.
        if (tick in 2..cycle - 4) {
            val counter = getAttribute(player, TbwCleanup.ATTR_EVENT_COUNTER, 0)
            if (RandomFunction.random(101) < counter) {
                setAttribute(player, TbwCleanup.ATTR_EVENT_COUNTER, 0)
                rollEvent(player, current, jungle)
                return clearScripts(player)
            }
        }
        if (tick == cycle - 3) {
            setAttribute(player, TbwCleanup.ATTR_EVENT_COUNTER, minOf(7, getAttribute(player, TbwCleanup.ATTR_EVENT_COUNTER, 0) + 1))
            val (low, high) = jungle.chances[machete.ordinal].let { it[0] to it[1] }
            if (!success(getDynLevel(player, Skills.WOODCUTTING), low, high)) {
                rewardXP(player, Skills.WOODCUTTING, 1.0) // the breather after a miss
                return keepRunning(player)
            }
            animate(player, 2387)
            playAudio(player, 1288)
            if (current.id < jungle.base + 3) {
                swap(current, current.id + 1)
                return keepRunning(player)
            }
            clearJungle(player, current, jungle)
            return clearScripts(player)
        }
        return keepRunning(player)
    }

    private fun canHack(player: Player, jungle: Jungle, machete: Machete?): Boolean {
        if (!TbwCleanup.started(player)) {
            sendMessage(player, "I should probably talk to someone like Murcaily before I start hacking away at this.")
            return false
        }
        if (getDynLevel(player, Skills.WOODCUTTING) < jungle.level) {
            sendMessage(player, "You need a Woodcutting level of ${jungle.level} to hack this jungle.")
            return false
        }
        if (machete == null) {
            sendMessage(player, "You need a machete to hack away at the jungle.")
            return false
        }
        if (freeSlots(player) < 1) {
            sendMessage(player, "You don't have enough inventory space to hold a thatch spar.")
            return false
        }
        return true
    }

    private fun clearJungle(player: Player, scenery: Scenery, jungle: Jungle) {
        cleared(scenery, jungle)
        addItemOrDrop(player, jungle.spar)
        rewardXP(player, Skills.WOODCUTTING, jungle.xp)
        TbwCleanup.award(player, jungle.favour)
        setAttribute(player, TbwCleanup.ATTR_HACKED, true)
        sendMessage(player, "You hack away the jungle and find a thatch spar.")
    }

    // --- events ------------------------------------------------------------------------------------------------

    private fun rollEvent(player: Player, scenery: Scenery, jungle: Jungle) {
        if (RandomFunction.random(100) == 0) {
            playAudio(player, 1282)
            animateScenery(scenery, 2383)
            val plant = swap(scenery, GOUT_TUBER_PLANT) ?: return
            revertLater(plant.location, GOUT_TUBER_PLANT, jungle.base, 200)
            sendMessage(player, "You find a gout tuber plant.")
            return
        }
        var roll = RandomFunction.random(99)
        for ((what, weight) in EVENTS) {
            if (roll < weight) {
                when (what) {
                    GEM_ROCK_EVENT -> {
                        playAudio(player, 1270)
                        val rock = swap(scenery, jungle.gemRock) ?: return
                        revertLater(rock.location, jungle.gemRock, jungle.base, 200)
                        sendMessage(player, "You uncover a rock that seems to be impregnated with gems.")
                    }
                    else -> spawnThreat(player, scenery, what)
                }
                return
            }
            roll -= weight
        }
    }

    private fun spawnThreat(player: Player, scenery: Scenery, npcId: Int) {
        animateScenery(scenery, 2383)
        playAudio(player, 1287)
        val start = player.location
        val dx = Integer.signum(start.x - scenery.location.x)
        val dy = Integer.signum(start.y - scenery.location.y)
        val back = start.transform(dx, dy, 0)
        if (RegionManager.isTeleportPermitted(back) && (dx != 0 || dy != 0)) {
            forceMove(player, start, back, 0, 10, Direction.getDirection(-dx, -dy), 2390)
        }
        val npc = NPC(npcId, start)
        npc.isRespawn = false
        npc.isWalks = true
        npc.walkRadius = 10
        setAttribute(npc, TbwThreats.ATTR_SPAWNED, true)
        setAttribute(npc, TbwThreats.ATTR_SPAWNED_AT, getWorldTicks())
        npc.init()
        sendMessage(player, "${prependArticle(npc.name.lowercase())} jumps out of the jungle!")
        npc.attack(player)
    }

    // --- gem rocks and gout tubers -----------------------------------------------------------------------------

    private fun mineGemRock(player: Player, rock: Scenery) {
        val jungle = Jungle.forId(rock.id) ?: return
        val pick = SkillingTool.getPickaxe(player)
        if (pick == null) { sendMessage(player, "You need a pickaxe to mine this rock."); return }
        if (getDynLevel(player, Skills.MINING) < 40) { sendMessage(player, "You need a Mining level of 40 to mine this rock."); return }
        if (freeSlots(player) < 1) { sendMessage(player, "Your inventory is too full to hold any more gems."); return }
        sendMessage(player, "You swing your pick at the rock.")
        animate(player, pick.animation)
        val loc = rock.location
        queueScript(player, 4) {
            val now = getScenery(loc)
            if (now?.id != rock.id || player.location.getDistance(loc) > 1.5) return@queueScript stopExecuting(player)
            if (RandomFunction.random(100) >= 35 + getDynLevel(player, Skills.MINING) / 4) {
                animate(player, pick.animation)
                return@queueScript delayScript(player, 4)
            }
            val gem = GEMS.random()
            addItemOrDrop(player, gem)
            rewardXP(player, Skills.MINING, 65.0)
            sendMessage(player, "You just mined ${prependArticle(getItemName(gem).replace("Uncut ", "").lowercase())}!")
            val mined = (gemsMined[loc] ?: 0) + 1
            if (mined >= 3 || freeSlots(player) < 1) {
                gemsMined.remove(loc)
                if (mined >= 3) cleared(now, jungle)
                return@queueScript stopExecuting(player)
            }
            gemsMined[loc] = mined
            animate(player, pick.animation)
            delayScript(player, 4)
        }
    }

    private fun digGoutTuber(player: Player, plant: Scenery) {
        val jungle = jungleAt[plant.location] ?: Jungle.LIGHT
        val loc = plant.location
        animate(player, 830)
        playAudio(player, 1470)
        sendMessage(player, "You start digging up the plant.")
        queueScript(player, RandomFunction.random(2, 6)) {
            val now = getScenery(loc)
            if (now?.id != GOUT_TUBER_PLANT) return@queueScript stopExecuting(player)
            animate(player, 2697)
            addItemOrDrop(player, Items.GOUT_TUBER_6311)
            sendMessage(player, "You dig up the plant and find a gout tuber.")
            cleared(now, jungle)
            stopExecuting(player)
        }
    }

    // --- the fence ---------------------------------------------------------------------------------------------

    private fun repairFence(player: Player, fence: Scenery, spar: Int?) {
        if (!TbwCleanup.started(player)) {
            sendMessage(player, "I should probably talk to someone like Murcaily before I start repairing this.")
            return
        }
        val machete = Machete.best(player)
        if (machete == null) { sendMessage(player, "You need a machete to repair the fence."); return }
        val use = spar ?: SPARS.reversed().firstOrNull { inInventory(player, it) }
        if (use == null || !inInventory(player, use)) { sendMessage(player, "You need some thatch spars to repair the fence."); return }
        val loc = fence.location
        val start = player.location
        val ticks = RandomFunction.random(2, 36)
        animate(player, machete.fenceAnim)
        playAudio(player, 1275)
        queueScript(player, ticks) {
            val now = getScenery(loc)
            if (player.location != start || now == null || now.id !in FENCES_TO_REPAIR + VILLAGE_FENCE) return@queueScript stopExecuting(player)
            if (!removeItem(player, use)) return@queueScript stopExecuting(player)
            animate(player, 2386)
            val (stages, favour, xp, word) = when (use) {
                Items.THATCH_SPAR_DENSE_6285 -> Quad(4, 5, 65.1, "dense")
                Items.THATCH_SPAR_MED_6283 -> Quad(2, 3, 42.1, "medium")
                else -> Quad(1, 1, 28.1, "light")
            }
            rewardXP(player, Skills.WOODCUTTING, xp)
            setAttribute(player, TbwCleanup.ATTR_FENCE, true)
            TbwCleanup.award(player, favour)
            sendMessage(player, "You use some $word thatch spar to ${if (now.id == VILLAGE_FENCE[0]) "reinforce" else "repair"} the fence.")
            val target = minOf(VILLAGE_FENCE[0], now.id + stages)
            val built = if (target != now.id) swap(now, target) else now
            val generation = (fenceGeneration[loc] ?: 0) + 1
            fenceGeneration[loc] = generation
            if (built != null) later(FENCE_DECAY) {
                if (fenceGeneration[loc] == generation) getScenery(loc)?.let { if (it.id != FENCES_TO_REPAIR[0]) swap(it, FENCES_TO_REPAIR[0]) }
            }
            TbwCleanup.refresh(player)
            stopExecuting(player)
        }
    }

    // --- the broodoo shield ------------------------------------------------------------------------------------

    private fun makeShield(player: Player, mask: Int) {
        val nails = NAILS.firstOrNull { amountInInventory(player, it) >= 8 }
        when {
            getDynLevel(player, Skills.CRAFTING) < 35 -> sendMessage(player, "You need a Crafting level of 35 to make a broodoo shield.")
            amountInInventory(player, Items.SNAKESKIN_6289) < 2 -> sendMessage(player, "You need two snakeskins to make a broodoo shield.")
            nails == null -> sendMessage(player, "You need eight nails to make a broodoo shield.")
            else -> {
                animate(player, 898)
                if (removeItem(player, mask) && removeItem(player, Item(Items.SNAKESKIN_6289, 2)) && removeItem(player, Item(nails, 8))) {
                    addItem(player, SHIELDS.getValue(mask))
                    rewardXP(player, Skills.CRAFTING, 100.0)
                    sendMessage(player, "You make a broodoo shield.")
                }
            }
        }
    }

    // --- scenery helpers ---------------------------------------------------------------------------------------

    private data class Quad(val stages: Int, val favour: Int, val xp: Double, val word: String)

    companion object {
        private const val ATTR_TICK = "tbwcu:hacktick"
        const val GOUT_TUBER_PLANT = 9033
        val GEM_ROCKS = intArrayOf(9030, 9031, 9032)
        val FENCES_TO_REPAIR = intArrayOf(9025, 9026, 9027, 9028)
        val VILLAGE_FENCE = intArrayOf(9029)
        val SPARS = intArrayOf(Items.THATCH_SPAR_LIGHT_6281, Items.THATCH_SPAR_MED_6283, Items.THATCH_SPAR_DENSE_6285)
        private const val FENCE_DECAY = 500
        private val WOODCUT_SOUNDS = intArrayOf(3038, 3039, 3040, 3041, 3042)
        private val NAILS = intArrayOf(Items.BRONZE_NAILS_4819, Items.IRON_NAILS_4820, Items.STEEL_NAILS_1539, Items.BLACK_NAILS_4821,
            Items.MITHRIL_NAILS_4822, Items.ADAMANTITE_NAILS_4823, Items.RUNE_NAILS_4824)
        val SHIELDS = mapOf(
            Items.TRIBAL_MASK_6335 to Items.BROODOO_SHIELD_10_6215,
            Items.TRIBAL_MASK_6337 to Items.BROODOO_SHIELD_10_6237,
            Items.TRIBAL_MASK_6339 to Items.BROODOO_SHIELD_10_6259,
        )
        /** Uncut opal to diamond, weighted towards the semi-precious stones as a gem rock is. */
        private val GEMS = (List(60) { Items.UNCUT_OPAL_1625 } + List(30) { Items.UNCUT_JADE_1627 } + List(15) { Items.UNCUT_RED_TOPAZ_1629 } +
            List(9) { 1623 } + List(5) { 1621 } + List(5) { 1619 } + List(4) { 1617 })

        private const val GEM_ROCK_EVENT = -1
        /** Mod Ash's event table, out of 99, rolled when the 1/100 gout tuber roll misses. */
        val EVENTS = listOf(
            2491 to 22,           // jungle spider
            2497 to 21,           // tribesman
            2489 to 21,           // bush snake
            2493 to 8,            // large mosquito
            2494 to 7,            // mosquito swarm (17)
            2495 to 6,            // mosquito swarm (20)
            GEM_ROCK_EVENT to 5,
            TbwThreats.BROODOO_WHITE to 4,
            TbwThreats.BROODOO_GREEN to 3,
            TbwThreats.BROODOO_YELLOW to 2,
        )

        private val fenceGeneration = HashMap<Location, Int>()
        private val gemsMined = HashMap<Location, Int>()
        private val jungleAt = HashMap<Location, Jungle>()

        /** 16 ticks a cycle at level 10, one fewer per ten levels, 8 at 90 and above. */
        fun cycleLength(level: Int): Int = (17 - level / 10).coerceIn(8, 16)

        /** The skilling success roll: low at level 1 to high at level 99, out of 256. */
        fun success(level: Int, low: Int, high: Int): Boolean {
            val l = level.coerceIn(1, 99)
            val chance = (low * (99 - l) / 98 + high * (l - 1) / 98 + 1)
            return RandomFunction.random(256) < chance
        }

        fun swap(current: Scenery, to: Int): Scenery? {
            val loc = current.location
            SceneryBuilder.replace(current, current.transform(to))
            return getScenery(loc)
        }

        fun later(ticks: Int, block: () -> Unit) {
            GameWorld.Pulser.submit(object : Pulse(ticks) {
                override fun pulse(): Boolean { block(); return true }
            })
        }

        /** Sets a cleared stub where the jungle stood, growing back as fresh jungle. */
        fun cleared(current: Scenery, jungle: Jungle) {
            val stub = swap(current, jungle.cleared) ?: return
            revertLater(stub.location, jungle.cleared, jungle.base, jungle.respawn)
        }

        /** Puts the jungle back after [ticks] if [expect] still stands there. */
        fun revertLater(loc: Location, expect: Int, base: Int, ticks: Int) {
            Jungle.forId(base)?.let { jungleAt[loc] = it }
            later(ticks) {
                getScenery(loc)?.let { if (it.id == expect) { swap(it, base); jungleAt.remove(loc) } }
            }
        }
    }
}
