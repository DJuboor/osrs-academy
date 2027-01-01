package content.quest.tearsofguthix

import content.data.Quests
import core.api.*
import core.game.component.Component
import core.game.event.EventHook
import core.game.event.TickEvent
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.SceneryBuilder
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.path.Pathfinder
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneRestriction
import core.game.world.update.flag.context.Animation
import org.rs09.consts.Components
import org.rs09.consts.Items
import org.rs09.consts.Scenery
import org.rs09.consts.Sounds

/**
 * The Tears of Guthix minigame.
 *
 * varbit 454 (varp 449 bits 7-11): the time bar, 0 empty to 10 full
 * varbit 455 (varp 449 bits 12-20): the tears in the bowl
 *
 * Jagex's own names, from OSRS's cache: anims 2040 tog_ready_bowl, 2041 tog_walk_bowl, 2042 tog_run_bowl,
 * 2043 tog_lean_forward_bowl, 2044 tog_lean_back_bowl, 2045 tog_drink_bowl (render set 357 holds the first three),
 * 2055 tog_snake_openclose, 2056 tog_snake_sleep, 2057 tog_snake_ready; sounds 1793 collect_bad_tear,
 * 1794 collect_good_tear, 1796 drink_and_magic, 1797 juna_hiss.
 */
class TearsOfGuthixMinigame : InteractionListener, EventHook<TickEvent>, MapArea, LoginListener {
    companion object {

        const val varbitTimeBar = 454
        const val varbitPoints = 455
        const val attributeTicksRemaining = "minigame:tearsofguthix-ticksremaining"
        const val attributeTearsCollected = "minigame:tearsofguthix-tearscollected"
        const val attributeIsCollecting = "minigame:tearsofguthix-iscollecting"
        /** Set from the moment the player is let loose in the cave until the time is up: the clock runs, the walls give. */
        const val attributeInCave = "minigame:tearsofguthix-incave"
        private const val attributeTicksTotal = "minigame:tearsofguthix-tickstotal"
        private const val LOGOUT = "tears-of-guthix"

        /** Before Juna, and behind her: her tail lies across [JUNA]. */
        val OUTSIDE: Location = Location.create(3251, 9516, 2)
        val INSIDE: Location = Location.create(3253, 9517, 2)
        private val JUNA: Location = Location.create(3252, 9516, 2)

        const val BOWL_STANCE = 357
        const val LEAN_IN = 2043
        const val LEAN_BACK = 2044
        const val DRINK = 2045
        const val TAIL = 2055
        /** The client cycles of Juna's tail going up are 54 of 20 ms: the player sets off on the second tick. */
        private const val TAIL_UP = 2

        // In order specified by RS
        private val rewardArray = arrayOf(
                Skills.COOKING,
                Skills.CRAFTING,
                Skills.FIREMAKING,
                Skills.FISHING,
                Skills.MAGIC,
                Skills.MINING,
                Skills.PRAYER,
                Skills.RANGE,
                Skills.RUNECRAFTING,
                Skills.SMITHING,
                Skills.WOODCUTTING,
                Skills.AGILITY,
                Skills.HERBLORE,
                Skills.FLETCHING,
                Skills.THIEVING,
                Skills.SLAYER,
                Skills.ATTACK,
                Skills.DEFENCE,
                Skills.STRENGTH,
                Skills.HITPOINTS,
                Skills.FARMING,
                Skills.CONSTRUCTION,
                Skills.HUNTER,
                Skills.SUMMONING, // This isn't but lmao.
                Skills.DUNGEONEERING, // since 28 April 2010
        )
        // In order specified by RS
        val rewardText = arrayOf(
                "You have a brief urge to cook some food.",
                "Your fingers feel nimble and suited to delicate work.",
                "You have a brief urge to set light to something.",
                "You gain a deep understanding of the creatures of the sea.",
                "You feel the power of the runes surging through you. ",
                "You gain a deep understanding of the stones of the earth.",
                "You suddenly feel very close to the gods.",
                "Your aim improves.",
                "You gain a deep understanding of runes.",
                "You gain a deep understanding of all types of metal.",
                "You gain a deep understanding of the trees in the wood.",
                "You feel very nimble.",
                "You gain a deep understanding of all kinds of strange plants.",
                "You gain a deep understanding of wooden sticks.",
                "You feel your respect for others' property slipping away.",
                "You gain a deep understanding of many strange creatures.",
                "You feel a brief surge of aggression.",
                "You feel more able to defend yourself.",
                "Your muscles bulge.",
                "You feel very healthy.",
                "You gain a deep understanding of the cycles of nature.",
                "You feel homesick.",
                "You briefly experience the joy of the hunt.",
                "You feel at one with nature.",
                "You feel the mysteries of Daemonheim unravel.",
        )

        /** Calculates the XP to reward. */
        fun rewardTears(player: Player) {
            val lowestSkill = rewardArray.reduce{ acc, curr ->
                // If you don't have construction, you cannot earn xp on it.
                if (curr == Skills.CONSTRUCTION && !hasHouse(player)) {
                    acc
                }
                // If you don't have Druidic Ritual completed, you cannot earn xp on it.
                else if (curr == Skills.HERBLORE && !isQuestComplete(player, Quests.DRUIDIC_RITUAL)) {
                    acc
                }
                // If you don't have Rune Mysteries, you cannot earn xp on it.
                else if (curr == Skills.RUNECRAFTING && !isQuestComplete(player, Quests.RUNE_MYSTERIES)) {
                    acc
                }
                // If you don't have Wolf Whistle, you cannot earn xp on it.
                else if (curr == Skills.SUMMONING && !isQuestComplete(player, Quests.WOLF_WHISTLE)) {
                    acc
                }
                else if (player.skills.getExperience(acc) <= player.skills.getExperience(curr)) {
                    acc
                } else {
                    curr
                }
            }

            sendMessage(player, rewardText[rewardArray.indexOf(lowestSkill)])

            val tearsCollected = getAttribute(player, attributeTearsCollected, 0)
            rewardXP(player, lowestSkill, xpPerTear(player.skills.getExperience(lowestSkill)) * tearsCollected)
        }

        /** OSRS's rule: 10 XP a tear and a tenth more for every 27 XP in the skill, 60 at most (level 30). */
        fun xpPerTear(xp: Double): Double = minOf(60.0, 10 + (xp / 27).toInt() / 10.0)

        /** How full the time bar is: 10 at the start, and never empty while a tick is left. */
        fun timeBar(left: Int, total: Int): Int = if (left <= 0 || total <= 0) 0 else ((left * 10 + total - 1) / total).coerceIn(1, 10)

        private fun show(player: Player, varbit: Int, value: Int) {
            if (getVarbit(player, varbit) != value) setVarbit(player, varbit, value)
        }

        /** Hands over the bowl; the player walks in under Juna's tail, and the time starts behind her. */
        fun startGame(player: Player) {
            lock(player, 60)
            player.interfaceManager.openSingleTab(Component(Components.TOG_WATER_BOWL_4))
            setAttribute(player, attributeTicksRemaining, getQuestPoints(player)) // a tick for each quest point
            setAttribute(player, attributeTearsCollected, 0)
            setAttribute(player, attributeIsCollecting, 0)
            setVarbit(player, varbitTimeBar, 10)
            setVarbit(player, varbitPoints, 0)

            replaceSlot(player, EquipmentSlot.WEAPON.ordinal, Item(Items.STONE_BOWL_4704), null, Container.EQUIPMENT)
            player.appearance.setAnimations(Animation(BOWL_STANCE))
            player.walkingQueue.isRunDisabled = true // a full bowl is walked with
            registerLogoutListener(player, LOGOUT) { p -> tidy(p); p.location = OUTSIDE }

            walkTo(player, OUTSIDE)
            steps(player, 1) { stage ->
                when (stage) {
                    0 -> {
                        if (!arrived(player, OUTSIDE)) return@steps STAY
                        raiseTail(player)
                        return@steps TAIL_UP
                    }
                    1 -> {
                        walkUnderTail(player, INSIDE)
                        return@steps 1
                    }
                    else -> {
                        if (!arrived(player, INSIDE)) return@steps STAY
                        setAttribute(player, attributeInCave, true)
                        unlock(player)
                        return@steps DONE
                    }
                }
            }
        }

        /** The time is up: out past Juna, and the bowl is drunk. */
        fun endGame(player: Player) {
            lock(player, 60)
            val leaning = getAttribute(player, attributeIsCollecting, 0) != 0
            removeAttribute(player, attributeTicksRemaining)
            removeAttribute(player, attributeInCave)
            setAttribute(player, attributeIsCollecting, 0)
            show(player, varbitTimeBar, 0)
            closeDialogue(player)
            player.walkingQueue.reset()
            if (leaning) animate(player, LEAN_BACK)
            steps(player, if (leaning) 2 else 1) { stage ->
                when (stage) {
                    0 -> {
                        walkTo(player, INSIDE)
                        return@steps 1
                    }
                    1 -> {
                        if (!arrived(player, INSIDE)) return@steps STAY
                        raiseTail(player)
                        return@steps TAIL_UP
                    }
                    2 -> {
                        walkUnderTail(player, OUTSIDE)
                        return@steps 1
                    }
                    3 -> {
                        if (!arrived(player, OUTSIDE)) return@steps STAY
                        if (content.quest.deathtothedorgeshuun.DttdTears.collecting(player)) { // academy: Zanik's tears are not the player's to drink
                            cleanUp(player)
                            unlock(player)
                            return@steps DONE
                        }
                        return@steps ARRIVE
                    }
                    4 -> {
                        sendMessage(player, "You drink the liquid...")
                        animate(player, DRINK)
                        playAudio(player, Sounds.DRINK_AND_MAGIC_1796)
                        return@steps 3
                    }
                    else -> {
                        rewardTears(player)
                        setAttribute(player, TearsOfGuthix.attributePreviousDate, platform.clock.GameClock.wallMillis()) // academy: game clock
                        setAttribute(player, TearsOfGuthix.attributePreviousXPAmount, player.skills.totalXp)
                        setAttribute(player, TearsOfGuthix.attributePreviousQuestPoints, getQuestPoints(player))
                        cleanUp(player)
                        unlock(player)
                        return@steps DONE
                    }
                }
            }
        }

        /** Takes back the bowl and all that came with it. */
        fun cleanUp(player: Player) {
            tidy(player)
            clearLogoutListener(player, LOGOUT)
            if (player.interfaceManager.singleTab?.id == Components.TOG_WATER_BOWL_4) player.interfaceManager.closeSingleTab()
            player.interfaceManager.restoreTabs()
            player.appearance.setAnimations()
            player.appearance.sync()
        }

        private fun tidy(player: Player) {
            removeItem(player, Items.STONE_BOWL_4704, Container.EQUIPMENT)
            player.walkingQueue.isRunDisabled = false
            for (key in arrayOf(attributeTicksRemaining, attributeTicksTotal, attributeTearsCollected, attributeIsCollecting, attributeInCave))
                removeAttribute(player, key)
        }

        private fun raiseTail(player: Player) {
            face(player, JUNA)
            getScenery(JUNA)?.let { animateScenery(it, TAIL) }
            playAudio(player, Sounds.JUNA_HISS_1797)
        }

        private fun walkTo(player: Player, to: Location) {
            player.walkingQueue.reset(false)
            Pathfinder.find(player, to).points.forEach { player.walkingQueue.addPath(it.x, it.y) }
        }

        /** Past Juna to [to], where no path is found: she bars it. */
        private fun walkUnderTail(player: Player, to: Location) {
            player.walkingQueue.reset(false)
            player.walkingQueue.addPath(JUNA.x, JUNA.y)
            player.walkingQueue.addPath(to.x, to.y)
        }

        /** Is the walk to [to] over? One that ended elsewhere (its way was barred) is put right. */
        private fun arrived(player: Player, to: Location): Boolean {
            if (player.location == to) return true
            if (!player.walkingQueue.hasPath() && player.properties.teleportLocation == null) teleport(player, to)
            return false
        }
    }

    /** A bowl kept on by a save made in the cave (a restart) is taken back. */
    override fun login(player: Player) {
        if (getItemFromEquipment(player, EquipmentSlot.WEAPON)?.id == Items.STONE_BOWL_4704) removeItem(player, Items.STONE_BOWL_4704, Container.EQUIPMENT)
    }

    override fun defineListeners() {
        on(Scenery.WEEPING_WALL_6660, SCENERY, "collect-from") { player, node ->
            val wall = TearsOfGuthixGlobalTick.allWalls.indexOf(node.location)
            if (wall < 1 || !getAttribute(player, attributeInCave, false)) return@on true
            if (getAttribute(player, attributeIsCollecting, 0) == wall) return@on true // already leaning in to it
            val leanIn = {
                animate(player, LEAN_IN)
                setAttribute(player, attributeIsCollecting, wall)
            }
            if (finishedMoving(player)) leanIn()
            else queueScript(player, ARRIVE) { if (getAttribute(player, attributeInCave, false)) leanIn(); return@queueScript stopExecuting(player) }
            return@on true
        }
    }

    /** Each tick in the cave: the time runs, and the wall leant in to gives a tear or takes one. */
    override fun process(entity: Entity, event: TickEvent) {
        if (entity !is Player || !getAttribute(entity, attributeInCave, false)) return
        val before = getAttribute(entity, attributeTicksRemaining, 0)
        val total = maxOf(before, getAttribute(entity, attributeTicksTotal, 0))
        setAttribute(entity, attributeTicksTotal, total)
        setAttribute(entity, attributeTicksRemaining, before - 1)
        show(entity, varbitTimeBar, timeBar(before - 1, total))

        val wall = getAttribute(entity, attributeIsCollecting, 0)
        if (wall != 0) {
            val tears = getAttribute(entity, attributeTearsCollected, 0)
            val now = when (TearsOfGuthixGlobalTick.globalWallState[wall]) {
                TearsOfGuthixGlobalTick.BLUE -> { playAudio(entity, Sounds.COLLECT_GOOD_TEAR_1794); tears + 1 }
                TearsOfGuthixGlobalTick.GREEN -> { playAudio(entity, Sounds.COLLECT_BAD_TEAR_1793); maxOf(0, tears - 1) }
                else -> tears
            }
            setAttribute(entity, attributeTearsCollected, now)
            show(entity, varbitPoints, now)
            if (content.quest.deathtothedorgeshuun.DttdTears.collected(entity)) return // academy: Zanik's twenty tears
        }
        if (before - 1 <= 0) {
            sendMessage(entity, "Your time in the cave is up.")
            endGame(entity)
        }
    }

    override fun defineAreaBorders(): Array<ZoneBorders> {
        return arrayOf(ZoneBorders(3253, 9513, 3262, 9522, 2))
    }

    override fun getRestrictions(): Array<ZoneRestriction> {
        return arrayOf(ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON, ZoneRestriction.FOLLOWERS, ZoneRestriction.TELEPORT)
    }

    override fun areaEnter(entity: Entity) {
        if (entity is Player) {
            if (getAttribute(entity, attributeTicksRemaining, 0) <= 0) {
                removeItem(entity, Items.STONE_BOWL_4704, Container.EQUIPMENT)
                teleport(entity, OUTSIDE)
            } else {
                entity.hook(Event.Tick, this)
            }
        }
    }

    override fun areaLeave(entity: Entity, logout: Boolean) {
        if (entity is Player) {
            entity.unhook(this)
            // taken out before the time was up (endGame clears this first): the bowl stays behind. A logout has its own listener
            if (!logout && getAttribute(entity, attributeInCave, false)) cleanUp(entity)
        }
    }

    override fun entityStep(entity: Entity, location: Location, lastLocation: Location) {
        if (entity is Player && location != lastLocation) setAttribute(entity, attributeIsCollecting, 0) // If you move, you ain't collecting
    }
}

/**
 * The streams on the cave's nine walls, the same for everyone: three blue and three green. They move one after another,
 * a tick apart, each to one of the three dry walls, and then all rest until the first has run its [CYCLE]. Their order
 * is the world's own, drawn when it starts. This is OSRS's: 16 ticks a stream (its wiki; 5 steps of one tick and a pause
 * of 11 as the Tears of Guthix Crowdsourcing plugin measures them).
 */
class TearsOfGuthixGlobalTick : TickListener {
    companion object {
        const val DRY = 0
        const val BLUE = 1
        const val GREEN = 2
        const val CYCLE = 16
        private const val REGION = 12948

        val allWalls = arrayOf(
                // Blank
                Location(0, 0, 0),
                // Left Walls
                Location(3258, 9520, 2),
                Location(3261, 9516, 2),
                Location(3261, 9518, 2),
                Location(3257, 9514, 2),
                Location(3259, 9514, 2),
                // Right Walls
                Location(3257, 9520, 2),
                Location(3259, 9520, 2),
                Location(3261, 9517, 2),
                Location(3258, 9514, 2),
        )
        /** What runs down each of [allWalls]; the map's own streams to begin with. */
        val globalWallState = intArrayOf(DRY, BLUE, DRY, DRY, GREEN, GREEN, BLUE, BLUE, DRY, GREEN)
        /** The walls the streams are on, in the order they move. */
        val streams: IntArray = globalWallState.indices.filter { globalWallState[it] != DRY }.shuffled().toIntArray()
        private var clock = 0

        /** One tick of the streams; true when one moved. */
        fun step(): Boolean {
            val turn = clock
            clock = (clock + 1) % CYCLE
            if (turn >= streams.size) return false
            val from = streams[turn]
            val to = (1 until allWalls.size).filter { globalWallState[it] == DRY }.random()
            globalWallState[to] = globalWallState[from]
            globalWallState[from] = DRY
            streams[turn] = to
            return true
        }

        fun sceneryFor(wall: Int, state: Int): Int = when (state) {
            GREEN -> if (wall <= 5) Scenery.GREEN_TEARS_6662 else Scenery.GREEN_TEARS_6666
            BLUE -> if (wall <= 5) Scenery.BLUE_TEARS_6661 else Scenery.BLUE_TEARS_6665
            else -> if (wall <= 5) Scenery.ABSENCE_OF_TEARS_6663 else Scenery.ABSENCE_OF_TEARS_6667
        }

        /**
         * Shows the streams. A wall is two objects: 6660 (type 0), which has no model but the option, and the stream
         * (type 4), which is swapped here.
         */
        fun show() {
            for (wall in 1 until allWalls.size) {
                val at = allWalls[wall]
                val stream = RegionManager.getObject(at.x, at.y, at.z, -1, 4) ?: continue
                val id = sceneryFor(wall, globalWallState[wall])
                if (stream.id != id) SceneryBuilder.replace(stream, stream.transform(id))
            }
        }
    }

    override fun tick() {
        if (!RegionManager.forId(REGION).isActive) return // nobody is there to see them
        if (step()) show()
    }
}
