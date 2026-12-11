package content.minigame.shadesofmortton

import content.area.morytania.ShadeNPCBehavior
import content.quest.shadesofmortton.ShadesOfMortton
import content.quest.shadesofmortton.ShadesOfMorttonListeners.Companion.statRandom
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneBuilder
import core.plugin.Initializable
import core.plugin.Plugin
import core.tools.RandomFunction
import org.rs09.consts.Components
import org.rs09.consts.NPCs
import kotlin.math.max
import kotlin.math.min

/**
 * The Flamtaer temple north of Mort'ton, translated from the 2004 script (`game_mortton/flamtaer_temple.rs2`).
 *
 * Three numbers, as on the temple's overlay. The repair state is the world's: every repair adds to one shared build
 * total, a wall section gains a stage when the total is high enough for it, and Loar shades drawn to the builders
 * knock the total and the walls back down. Resources and sanctity are each player's own: a timber beam (or plank), a
 * limestone brick and five swamp paste become 800 resource points, each repair spends some and earns as much
 * sanctity, and sanctity drains by one percent every 100 ticks. With every wall whole the fire altar can be lit, and
 * olive oil (or Serum 207) sanctified in its flame.
 */
class MorttonTemple : InteractionListener, TickListener {

    companion object {
        // Objects, each confirmed by tile: eleven wall sections (4068 to 4078 by stage), four corners (4079 to 4089)
        const val WALL = 4068
        const val CORNER = 4079
        const val ALTAR_LIT = 4090
        const val ALTAR_UNLIT = 4091
        const val ALTAR_BROKEN = 4092
        val WALLS = (WALL..WALL + 10).toList().toIntArray() + (CORNER..CORNER + 10).toList().toIntArray()
        const val SECTIONS = 15

        val ALTAR: Location = Location.create(3506, 3316, 0)
        val ZONE = ZoneBorders(3492, 3308, 3518, 3323)

        const val VARP_REPAIRED = 343
        const val VARP_RESOURCES = 344
        const val VARP_SANCTITY = 345

        const val MAX_BUILD = 17000
        const val MAX_RESOURCES = 15000   // 100%
        const val MAX_SANCTITY = 3000     // 100%

        /** The world's repair total, and how stirred up the shades are. */
        var build = 0
        var aggro = 0

        /** Every wall section someone has worked on, by tile. */
        val walls = HashMap<Location, Scenery>()

        fun level(wall: Scenery) = if (wall.id >= CORNER) wall.id - CORNER else wall.id - WALL

        private fun setLevel(wall: Scenery, level: Int) {
            val next = wall.transform((if (wall.id >= CORNER) CORNER else WALL) + level)
            SceneryBuilder.replace(wall, next)
            walls[wall.location] = next
        }

        /** The quest helper's next wall (puzzle mortton-walls): the section in the temple not yet whole nearest the player,
         *  with whichever of Repair or Reinforce it offers. Null when every section is whole. */
        fun nextWall(player: Player): List<Map<String, Any>>? {
            val low = (ZONE.southWestX..ZONE.northEastX).flatMap { x -> (ZONE.southWestY..ZONE.northEastY).mapNotNull { y -> getScenery(Location.create(x, y, 0)) } }
                .filter { it.id in WALLS && level(it) < 10 }.minByOrNull { it.location.getDistance(player.location) } ?: return null
            val option = low.definition.options?.filterNotNull()?.firstOrNull { it.equals("repair", true) || it.equals("reinforce", true) } ?: "Repair"
            return listOf(linkedMapOf("object" to low.id, "x" to low.location.x, "y" to low.location.y, "z" to 0, "option" to option.replaceFirstChar { it.uppercase() }))
        }

        /** The quest helper's altar (puzzle mortton-altar): Light while it is unlit, then a carried olive oil used on its
         *  flame, by the name the lit altar has. Null while it is broken or with no olive oil to sanctify. */
        fun altarMove(player: Player): Map<String, Any>? {
            val a = altar() ?: return null
            val tile = mapOf("name" to a.definition.name, "x" to a.location.x, "y" to a.location.y, "z" to a.location.z)
            return when (a.id) {
                ALTAR_UNLIT -> mapOf("target" to tile, "action" to mapOf("option" to "Light"))
                ALTAR_LIT -> ShadesOfMortton.OLIVE_OIL.firstOrNull { inInventory(player, it) }?.let { mapOf("target" to tile, "action" to mapOf("use" to getItemName(it))) }
                else -> null
            }
        }

        /** Whole sections count 30% for the first and 5% each after; before any is whole, the build total counts up to 25%. */
        fun repaired(): Int {
            val whole = walls.values.count { level(it) == 10 }
            return if (whole > 0) min(100, 30 + (whole - 1) * 5) else min(25, build / 150)
        }

        fun resources(player: Player): Int = getAttribute(player, "/save:mortton:resources", 0)
        private fun setResources(player: Player, value: Int) = setAttribute(player, "/save:mortton:resources", value)

        /** Sanctity now: what was last stored, less 30 for every 100 ticks since. */
        fun sanctity(player: Player): Int {
            val stored: Int = getAttribute(player, "/save:mortton:sanctity", 0)
            val since: Int = getAttribute(player, "mortton:sanctity-tick", GameWorld.ticks)
            return max(0, stored - max(0, GameWorld.ticks - since) / 100 * 30)
        }

        fun setSanctity(player: Player, value: Int) {
            setAttribute(player, "/save:mortton:sanctity", value.coerceIn(0, MAX_SANCTITY))
            setAttribute(player, "mortton:sanctity-tick", GameWorld.ticks)
            refresh(player)
        }

        fun addSanctity(player: Player, amount: Int) = setSanctity(player, sanctity(player) + amount)

        fun refresh(player: Player) {
            setVarp(player, VARP_REPAIRED, repaired())
            setVarp(player, VARP_RESOURCES, resources(player) / 150)
            setVarp(player, VARP_SANCTITY, sanctity(player) / 30)
        }

        private fun altar(): Scenery? = getScenery(ALTAR)

        private fun hasMaterials(player: Player) =
            (inInventory(player, ShadesOfMortton.TIMBER_BEAM) || inInventory(player, ShadesOfMortton.PLANK)) &&
                inInventory(player, ShadesOfMortton.SWAMP_PASTE, 5) && inInventory(player, ShadesOfMortton.LIMESTONE_BRICK)

        private fun notEnough(player: Player) {
            sendDialogueLines(
                player,
                "To repair the temple you need to increase your material resource",
                "pool by bringing limestone bricks, timber beams and swamp paste",
                "in your inventory (one brick, one beam and five paste at a time)."
            )
        }

        /** Clicking a wall: the checks, then a repair attempt every three ticks until the pool runs dry. */
        fun startRepair(player: Player, wall: Scenery) {
            when {
                ShadesOfMortton.stage(player) < ShadesOfMortton.ULSQUIRE_TEMPLE ->
                    sendDialogue(player, "You're not sure how you would go about fixing this.")
                getDynLevel(player, Skills.CRAFTING) < 20 ->
                    sendDialogue(player, "You need a crafting skill level of at least 20 to repair the temple.")
                !inInventory(player, ShadesOfMortton.HAMMER) && !inInventory(player, ShadesOfMortton.FLAMTAER_HAMMER) ->
                    sendItemDialogue(player, ShadesOfMortton.HAMMER, "You need a hammer to repair this temple.")
                resources(player) <= 100 && !hasMaterials(player) -> notEnough(player)
                else -> {
                    walls[wall.location] = wall
                    openOverlay(player, Components.TEMPLE_SCREEN_328)
                    animate(player, 832)
                    player.pulseManager.run(object : Pulse(3, player) {
                        override fun pulse(): Boolean = !repair(player, wall.location)
                    })
                }
            }
        }

        /** One repair attempt on the section at [tile]. False when the player cannot go on. */
        fun repair(player: Player, tile: Location): Boolean {
            val wall = walls[tile] ?: getScenery(tile)?.takeIf { it.id in WALLS }?.also { walls[tile] = it } ?: return false
            animate(player, 832)
            if (!statRandom(getDynLevel(player, Skills.CRAFTING), 85, 175)) return true
            if (hasMaterials(player) && resources(player) < MAX_RESOURCES) {
                if (!removeItem(player, Item(ShadesOfMortton.TIMBER_BEAM))) removeItem(player, Item(ShadesOfMortton.PLANK))
                removeItem(player, Item(ShadesOfMortton.SWAMP_PASTE, 5))
                removeItem(player, Item(ShadesOfMortton.LIMESTONE_BRICK))
                setResources(player, resources(player) + 800)
            }
            if (resources(player) < 100) {
                notEnough(player)
                refresh(player)
                return false
            }
            if (resources(player) >= MAX_RESOURCES && !getAttribute(player, "mortton:pool-warned", false)) {
                sendMessage(player, "Your temple repair resource pool is full.")
                setAttribute(player, "mortton:pool-warned", true)
            }
            if (ShadesOfMortton.stage(player) == ShadesOfMortton.ULSQUIRE_TEMPLE) ShadesOfMortton.setStage(player, ShadesOfMortton.REBUILD_TEMPLE)

            val crafting = getStatLevel(player, Skills.CRAFTING) + if (inInventory(player, ShadesOfMortton.FLAMTAER_HAMMER)) 40 else 0
            val dyn = getDynLevel(player, Skills.CRAFTING)
            var amount = RandomFunction.random(7, 10)
            if (crafting > 98 && statRandom(dyn, 5, 65)) amount = RandomFunction.random(60, 71)
            if (amount < 10 && crafting > 49 && statRandom(dyn, 5, 65)) amount = RandomFunction.random(35, 60)
            if (amount < 10 && statRandom(dyn, 5, 65)) amount = RandomFunction.random(10, 36)

            setResources(player, resources(player) - amount)
            build = min(MAX_BUILD, build + amount * 5)
            aggro = min(10, max(5, aggro + 1))
            rewardXP(player, Skills.CRAFTING, amount / 2.0)
            val level = level(wall)
            if (level < 10 && build > 300 + 400 * level) setLevel(wall, level + 1)
            addSanctity(player, amount)

            if (repaired() == 100) {
                if (ShadesOfMortton.stage(player) == ShadesOfMortton.REBUILD_TEMPLE) {
                    sendMessage(player, "You are now allowed to light the holy fire altar.")
                    ShadesOfMortton.setStage(player, ShadesOfMortton.CAN_LIGHT_ALTAR)
                }
                altar()?.takeIf { it.id == ALTAR_BROKEN }?.let {
                    SceneryBuilder.replace(it, it.transform(ALTAR_UNLIT))
                    RegionManager.getLocalPlayers(ALTAR, 3).forEach { p -> sendMessage(p, "The holy fire appears sanctified, it can now be lit!") }
                }
            }
            return true
        }

        /** A shade's blow on the temple: 20 off the build total, and the first section the total no longer holds up loses a stage. */
        fun shadeAttack() {
            build = max(0, build - 20)
            val percent = build / 150
            val supported = if (percent >= 5) min((percent - 3) / 2, 10) else 0
            val wall = walls.values.firstOrNull { level(it) > supported } ?: return
            val level = level(wall)
            setLevel(wall, level - 1)
            if (level == 10) altar()?.takeIf { it.id != ALTAR_BROKEN }?.let { SceneryBuilder.replace(it, it.transform(ALTAR_BROKEN)) }
        }

        /** Lighting the fire altar: the checks, then an attempt every three ticks. */
        fun startLighting(player: Player) {
            when {
                !inInventory(player, ShadesOfMortton.TINDERBOX) -> sendMessage(player, "You need a tinderbox to light the fire altar.")
                ShadesOfMortton.stage(player) < ShadesOfMortton.CAN_LIGHT_ALTAR ->
                    sendDialogue(player, "You need to have repaired or reinforced the walls of the temple before you can light the sacred flame.")
                sanctity(player) < 300 ->
                    sendDialogue(player, "You haven't sanctified enough of the temple to allow you to light the fire. Repair or reinforce the wall to increase your sanctity. You need at least 10% Sanctity to attempt to light the fire.")
                else -> {
                    sendMessage(player, "You attempt to light the fire altar.")
                    animate(player, 832)
                    player.pulseManager.run(object : Pulse(3, player) {
                        override fun pulse(): Boolean {
                            val altar = altar()?.takeIf { it.id == ALTAR_UNLIT } ?: return true
                            animate(player, 832)
                            if (!statRandom(getDynLevel(player, Skills.FIREMAKING), 100, 250)) {
                                sendMessage(player, "You don't manage to light the fire this time.")
                                return false
                            }
                            sendMessage(player, "You light the temple fire.")
                            SceneryBuilder.replace(altar, altar.transform(ALTAR_LIT), 99)
                            rewardXP(player, Skills.FIREMAKING, 160.0)
                            return true
                        }
                    })
                }
            }
        }

        /** Olive oil in the sacred flame: sacred oil, dose for dose, for 0.9% sanctity a dose. */
        fun sanctifyOil(player: Player, oil: Item) {
            when {
                ShadesOfMortton.stage(player) < ShadesOfMortton.CAN_LIGHT_ALTAR ->
                    sendDialogue(player, "You need to have repaired or reinforced the walls of the temple before you can use the sacred flame.")
                sanctity(player) < 300 ->
                    sendDialogue(player, "You need to increase your sanctity to at least 10% before you can use the sacred flame. Using the sacred flame reduces your sanctity.")
                else -> {
                    val i = ShadesOfMortton.OLIVE_OIL.indexOf(oil.id)
                    addSanctity(player, -27 * (4 - i))
                    player.inventory.replace(Item(ShadesOfMortton.SACRED_OIL[i]), oil.slot)
                    animate(player, 832)
                    sendMessage(player, "You carefully sanctify the oil in the sacred flame.")
                    if (ShadesOfMortton.stage(player) == ShadesOfMortton.CAN_LIGHT_ALTAR) ShadesOfMortton.setStage(player, ShadesOfMortton.CREATED_SACRED_OIL)
                }
            }
        }

        /** Serum 207 in the sacred flame: Serum 208, which cures for good, for 20% sanctity. */
        fun sanctifySerum(player: Player, serum: Item) {
            when {
                ShadesOfMortton.stage(player) < ShadesOfMortton.CAN_LIGHT_ALTAR ->
                    sendDialogue(player, "You need to have repaired or reinforced the walls of the temple before you can use the sacred flame.")
                sanctity(player) < 600 ->
                    sendDialogue(player, "You need to increase your sanctity to 20% before you can use the sacred flame for this purpose. Using the sacred flame reduces your sanctity.")
                else -> {
                    val made = ShadesOfMortton.SERUM_208[ShadesOfMortton.SERUM_207.indexOf(serum.id)]
                    addSanctity(player, -600)
                    player.inventory.replace(Item(made), serum.slot)
                    animate(player, 832)
                    sendMessage(player, "You carefully sanctify the oil in the sacred flame.")
                    if (!ShadesOfMortton.flag(player, "made-208")) {
                        ShadesOfMortton.setFlag(player, "made-208")
                        sendItemDialogue(player, made, "You sanctify serum 207 in the sacred flame and rename it to serum 207(p).")
                    }
                }
            }
        }

        /** A Loar shade killed inside the temple by someone rebuilding it: 2% sanctity. */
        fun shadeKilled(player: Player) {
            if (inBorders(player, ZONE) && ShadesOfMortton.stage(player) > ShadesOfMortton.SHADES_TO_ULSQUIRE) {
                openOverlay(player, Components.TEMPLE_SCREEN_328)
                addSanctity(player, 60)
            }
        }
    }

    override fun defineListeners() {
        on(WALLS, IntType.SCENERY, "repair", "reinforce") { player, node ->
            startRepair(player, node as Scenery)
            return@on true
        }
        on(ALTAR_UNLIT, IntType.SCENERY, "light") { player, _ ->
            startLighting(player)
            return@on true
        }
        onUseWith(IntType.SCENERY, ShadesOfMortton.TINDERBOX, ALTAR_UNLIT) { player, _, _ ->
            startLighting(player)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, ShadesOfMortton.OLIVE_OIL, ALTAR_LIT) { player, used, _ ->
            sanctifyOil(player, used as Item)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, ShadesOfMortton.SERUM_207, ALTAR_LIT) { player, used, _ ->
            sanctifySerum(player, used as Item)
            return@onUseWith true
        }
    }

    /**
     * Every ten ticks while the shades are stirred up: Loar shades within thirty tiles that are not fighting walk to
     * the temple, and each one within five tiles of its altar rises and strikes the walls once. The shades settle
     * only once the temple is flat again, as in 2004.
     */
    override fun tick() {
        if (GameWorld.ticks % 10 != 0 || (build == 0 && aggro == 0)) return
        if (build == 0) {
            aggro--
            return
        }
        if (aggro == 0) return
        for (npc in RegionManager.getLocalNPCs(ALTAR, 30)) {
            if ((npc.id != NPCs.LOAR_SHADOW_1240 && npc.id != NPCs.LOAR_SHADE_1241) || npc.inCombat() || !npc.isActive) continue
            if (npc.location.getDistance(ALTAR) > 5) {
                Pathfinder.find(npc, ALTAR.transform(RandomFunction.random(-3, 4), RandomFunction.random(-3, 4), 0), true, Pathfinder.SMART).walk(npc)
            } else {
                ShadeNPCBehavior.shadowToShade(npc)
                animate(npc, 1284)
                shadeAttack()
            }
        }
        RegionManager.getLocalPlayers(ALTAR, 16).filter { inBorders(it, ZONE) }.forEach { refresh(it) }
    }
}

/** The temple's overlay (repair state, resources, sanctity) shows while a player stands in or beside the temple. */
@Initializable
class MorttonTempleZone : MapZone("Flamtaer temple", true), Plugin<Any?> {
    override fun newInstance(arg: Any?): Plugin<Any?> {
        ZoneBuilder.configure(this)
        return this
    }

    override fun configure() {
        register(MorttonTemple.ZONE)
    }

    override fun enter(e: Entity): Boolean {
        if (e is Player) {
            openOverlay(e, Components.TEMPLE_SCREEN_328)
            MorttonTemple.refresh(e)
        }
        return super.enter(e)
    }

    override fun leave(e: Entity, logout: Boolean): Boolean {
        if (e is Player && !logout) closeOverlay(e)
        return super.leave(e, logout)
    }

    override fun fireEvent(identifier: String?, vararg args: Any?): Any? = null
}
