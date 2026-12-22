package content.quest.mountaindaughter

import content.data.Quests
import content.data.skill.SkillingTool
import content.skill.agility.AgilityHandler
import content.quest.mountaindaughter.MountainDaughter.Companion.BEAR_KILLED
import content.quest.mountaindaughter.MountainDaughter.Companion.BEAR_REVEALED
import content.quest.mountaindaughter.MountainDaughter.Companion.BURIAL
import content.quest.mountaindaughter.MountainDaughter.Companion.COMPLETE
import content.quest.mountaindaughter.MountainDaughter.Companion.FOOD_ASKED_JOKUL
import content.quest.mountaindaughter.MountainDaughter.Companion.LAST_REQUEST
import content.quest.mountaindaughter.MountainDaughter.Companion.REL_ASKED_BRUNDT
import content.quest.mountaindaughter.MountainDaughter.Companion.REL_MINED_ROCK
import content.quest.mountaindaughter.MountainDaughter.Companion.REL_GOT_GUARANTEE
import content.quest.mountaindaughter.MountainDaughter.Companion.STARTED
import content.quest.mountaindaughter.MountainDaughter.Companion.VB_BEAR_HIDDEN
import content.quest.mountaindaughter.MountainDaughter.Companion.VB_BURIAL
import content.quest.mountaindaughter.MountainDaughter.Companion.VB_MUD
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.DialogueLabeller
import core.game.global.action.PickupHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.QueueStrength
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import org.rs09.consts.Components

/**
 * Mountain Daughter's objects, items and people: the rope down the cliff and the rockslide's guard, the tall tree, the
 * clump of rocks and the flat stones out to the island in the shining pool, the mud, the ancient rock's tent, the white
 * pearl bushes on White Wolf Mountain, the dead trees and the Kendal's cave, the corpse, the burial and the cairn. The
 * messages are the transcripts' (MountainDaughterDialogues.kt says which).
 */
class MountainDaughterListeners : InteractionListener {

    companion object {
        // NPCs
        const val GUARD_ROCKSLIDE = 1805
        const val GUARD_ROCK = 1806
        const val HAMAL = 1807
        const val RAGNAR = 1808
        const val SVIDI = 1809
        const val JOKUL = 1810
        const val KENDAL = 1811          // the cache's wrapper: shows 1812 while varbit 269 is 0
        const val KENDAL_SHOWN = 1812
        const val KENDAL_FIGHTER = 1813
        val DWELLERS = intArrayOf(1814, 1815, 1816, 1817, 1818)

        // Items
        const val ROPE = 954
        const val SAFETY_GUARANTEE = 4484
        const val WHITE_PEARL = 4485
        const val WHITE_PEARL_SEED = 4486
        const val HALF_ROCK = 4487
        const val CORPSE = 4488
        const val NECKLACE = 4489
        const val MUD = 4490
        const val MUDDY_ROCK = 4492
        const val POLE = 4494
        const val BROKEN_POLE = 4496
        const val BEARHEAD = 4502
        const val SWAMP_PASTE = 1941
        const val BONES = 526
        val PLANKS = intArrayOf(960, 8778, 8780, 8782)
        /** What vaults the clump of rocks: the pole, and the staves of 2009 (the dramen staff was still a staff then). */
        val STAVES = intArrayOf(POLE, 4500, 772, 1379, 1381, 1383, 1385, 1387, 1389, 1391, 1393, 1395, 1397, 1399, 1401,
            1403, 1405, 1407, 1409, 2415, 2416, 2417, 3053, 3054, 4170, 4675, 6562, 6563, 9084)

        // Objects
        const val BOULDER = 5842
        const val BOULDER_ROPED = 5843
        const val CLIFF_ROCK = 5844
        const val CLIFF_ROCK_ROPED = 5845
        const val ROCKSLIDE = 5847
        const val TALL_TREE = 5848
        const val CLUMP = 5849
        const val STONE_1 = 5850
        const val STONE_2 = 5851
        const val PLANK_STONE_1 = 5853
        const val PLANK_STONE_2 = 5854
        const val BUSHES = 5856
        const val CAVE_ENTRANCE = 5857
        const val CAVE_EXIT = 5858
        const val SKELETON_TUNNEL = 34963
        const val MOUND = 5861           // the cache's wrapper: 5862 mound, 5863 cairn from varbit 273
        const val MOUND_SHOWN = 5862
        const val SWAMP = 5883
        val ROOTS = intArrayOf(5885, 5886)
        val ROCK_TENT_DOORS = intArrayOf(5891, 5893)
        /** The rock's tent: its doors stand on this row, on its north edge, so a player at them from within stands on it too. */
        const val ROCK_TENT_ROW = 3665
        private val ROCK_TENT_DOORWAY = listOf(Location.create(2799, ROCK_TENT_ROW, 0), Location.create(2800, ROCK_TENT_ROW, 0))
        const val ANCIENT_ROCK = 5895
        const val ANCIENT_ROCK_SPLIT = 5896
        const val POOL = 5897
        const val DEAD_TREE_PASSABLE = 5904
        const val STUMP = 5905

        // Animations (the cache's MDAUGHTER_* sequences)
        const val ANIM_TREE = 1765
        const val ANIM_VAULT = 1766
        const val ANIM_PLANK = 1767
        const val ANIM_BURY = 1768
        const val ANIM_ABSEIL = 1772
        const val ANIM_CLIMB_ROCKS = 839
        const val ANIM_PICK = 2282
        const val ANIM_EAT = 829
        const val ANIM_DIG = 830

        /** The jingle "Echo of Beauty": Asleif's singing, at the pool and in place of the quest-complete fanfare. */
        const val ECHO_OF_BEAUTY = 166

        // Tiles
        val ABOVE_CLIFF: Location = Location.create(2764, 3666, 0)
        val BELOW_CLIFF: Location = Location.create(2765, 3663, 0)
        val TREE_SHORE: Location = Location.create(2773, 3678, 0)
        val ISLAND_1: Location = Location.create(2772, 3685, 0)
        val ISLAND_2: Location = Location.create(2773, 3691, 0)
        val ISLAND_3: Location = Location.create(2778, 3691, 0)
        val NORTH_SHORE: Location = Location.create(2772, 3698, 0)
        val GRAVE: Location = Location.create(2782, 3694, 0)
        val CAVE_OUTSIDE: Location = Location.create(2808, 3703, 0)
        val CAVE_INSIDE: Location = Location.create(2808, 10104, 0)
        val KENDAL_SPOT: Location = Location.create(2786, 10081, 0)

        /** The camp below the cliff (the quest helper's three zones) and the pool's shore and islands. */
        fun inCamp(player: Player) = inBorders(player, 2758, 3660, 2821, 3664) || inBorders(player, 2767, 3653, 2821, 3712) ||
            inBorders(player, 2751, 3671, 2767, 3712) || (inBorders(player, 2760, 3660, 2766, 3666) && player.location.y >= 3660 && player.location != ABOVE_CLIFF)
        fun onIsland2(player: Player) = inBorders(player, 2770, 3689, 2776, 3694) && player.location.x <= 2775
        fun onIsland3(player: Player) = inBorders(player, 2776, 3688, 2787, 3698)
        fun inCave(player: Player) = inBorders(player, 2746, 10047, 2828, 10118)

        /** Gloves that guard against the thorns: any but the ones the OSRS quest page excludes. */
        fun wearingGloves(player: Player): Boolean {
            val name = getItemFromEquipment(player, EquipmentSlot.HANDS)?.name?.lowercase() ?: return false
            if (!(name.contains("glove") || name.contains("gauntlet"))) return false
            return listOf("slayer", "ranger", "moonclan", "lunar", "mystic", "vambrace").none { name.contains(it) }
        }

        /** One climber at a time on the rockslide. */
        private var rockslideBusyUntil = 0

        /** Over the rockslide, one way or the other (the old RellekkaZone climb, with the transcript's messages). */
        fun climbRockslide(player: Player) {
            rockslideBusyUntil = getWorldTicks() + 3
            val down = player.location.y <= 3657
            sendMessage(player, "You climb onto the rock...")
            AgilityHandler.forceWalk(player, -1, player.location, player.location.transform(0, if (down) 3 else -3, 0),
                Animation.create(ANIM_CLIMB_ROCKS), 20, 0.0, "...and step down the other side.")
        }

        /**
         * The rockslide (RellekkaZone hands every climb here). Before the quest the guard stops you coming in, and anyone
         * may leave.
         */
        fun rockslide(player: Player, node: Node) {
            val entering = player.location.y <= 3657
            if (getWorldTicks() < rockslideBusyUntil) {
                sendMessage(player, "The rocks are being climbed by someone else.")
                return
            }
            val guard = findLocalNPC(player, GUARD_ROCKSLIDE)
            if (guard != null) DialogueLabeller.open(player, RockslideClimbDialogue(entering), guard)
            else openDialogue(player, RockslideClimbDialogue(entering), NPC(GUARD_ROCKSLIDE))
        }

        /** Out of the ancient rock's tent, the way you came. */
        fun leaveRockTent(player: Player) = passRockTentDoor(player, ROCK_TENT_ROW + 1)

        /** Through the tent's flaps to row [y]: both stand open (the cache's 5892 and 5894, on the same tiles) while the player walks through. */
        private fun passRockTentDoor(player: Player, y: Int) {
            for (tile in ROCK_TENT_DOORWAY) getScenery(tile)?.let { if (it.id in ROCK_TENT_DOORS) replaceScenery(it, it.id + 1, 3) }
            lock(player, 3)
            player.walkingQueue.reset()
            player.walkingQueue.addPath(player.location.x, y)
        }

        /** The screen goes dark and comes back on another tile: the transcripts' "screen fades out and in". */
        fun fadeTo(player: Player, dest: Location, message: String?) {
            lock(player, 4)
            queueScript(player, 0, QueueStrength.SOFT) { stage: Int ->
                when (stage) {
                    0 -> { openOverlay(player, Components.FADE_TO_BLACK_120); return@queueScript delayScript(player, 2) }
                    1 -> {
                        teleport(player, dest)
                        closeOverlay(player)
                        openOverlay(player, Components.FADE_FROM_BLACK_170)
                        if (message != null) sendMessage(player, message)
                        return@queueScript stopExecuting(player)
                    }
                }
                return@queueScript stopExecuting(player)
            }
        }

        /** Into the pool and back to a shore. */
        fun fall(player: Player, shore: Location, hint: Boolean) {
            sendMessage(player, if (hint) "You slip and fall into the water! Perhaps you can find something to help you cross." else "You slip and fall into the water!")
            fadeTo(player, shore, "You only just manage to get to shore!")
        }

        /** A short scripted move: lock, animate, messages in order, then land on [dest]. */
        fun cross(player: Player, anim: Int, first: String, last: String, dest: Location, ticks: Int = 3) {
            lock(player, ticks + 1)
            face(player, dest)
            animate(player, anim)
            sendMessage(player, first)
            queueScript(player, ticks, QueueStrength.SOFT) {
                teleport(player, dest)
                sendMessage(player, last)
                return@queueScript stopExecuting(player)
            }
        }
    }

    override fun defineListeners() {
        // Down the cliff with a rope, the way in before Hamal lets you over the rockslide
        on(BOULDER, IntType.SCENERY, "push") { player, _ ->
            sendMessage(player, "The boulder is far too heavy to ever be moved, there's no point in even trying.")
            return@on true
        }
        onUseWith(IntType.SCENERY, PLANKS, BOULDER) { player, _, _ ->
            sendMessage(player, "Nice try, but the boulder still isn't going to budge.")
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, ROPE, BOULDER) { player, _, with ->
            if (getStatLevel(player, Skills.AGILITY) < 10) {
                sendMessage(player, "You need an Agility level of 10 to climb down the rope.")
                return@onUseWith true
            }
            lock(player, 7)
            sendMessage(player, "You tie the rope around the boulder and prepare to climb down.")
            replaceScenery(with.asScenery(), BOULDER_ROPED, 8)
            getScenery(2766, 3665, 0)?.let { if (it.id == CLIFF_ROCK) replaceScenery(it, CLIFF_ROCK_ROPED, 8) }
            animate(player, ANIM_ABSEIL)
            queueScript(player, 5, QueueStrength.SOFT) {
                teleport(player, BELOW_CLIFF)
                sendMessage(player, "You pull on the rope and miraculously, it comes loose.")
                return@queueScript stopExecuting(player)
            }
            return@onUseWith true
        }

        // The pool: the tall tree, the clump of rocks, the flat stones
        on(TALL_TREE, IntType.SCENERY, "climb") { player, _ ->
            when {
                MountainDaughter.stage(player) == 0 -> sendMessage(player, "You have better things to do than playing in trees... right?")
                MountainDaughter.vb(player, VB_MUD) == 0 -> {
                    sendMessage(player, "The bark has become slippery with water, you fail to find a suitable hold.")
                    sendMessage(player, "Perhaps you could find something to apply to it to make it less slippery.")
                }
                else -> {
                    lock(player, 6)
                    animate(player, ANIM_TREE)
                    sendMessage(player, "You jump up to grab the bark of the tree...")
                    queueScript(player, 2, QueueStrength.SOFT) { stage: Int ->
                        if (stage == 0) { sendMessage(player, "...crawl along the branch..."); return@queueScript delayScript(player, 2) }
                        teleport(player, ISLAND_1)
                        sendMessage(player, "...and jump down to the little island!")
                        return@queueScript stopExecuting(player)
                    }
                }
            }
            return@on true
        }
        onUseWith(IntType.SCENERY, intArrayOf(MUD, SWAMP_PASTE), TALL_TREE) { player, used, _ ->
            if (MountainDaughter.vb(player, VB_MUD) == 1) {
                sendMessage(player, "There's no need. The bark isn't slippery anymore.")
            } else if (removeItem(player, used.id)) {
                MountainDaughter.setVb(player, VB_MUD, 1)
                sendMessage(player, "Great, now the tree bar isn't slippery anymore!")
            }
            return@onUseWith true
        }

        // the clump of rocks stands two tiles off each island's edge
        setDest(IntType.SCENERY, CLUMP) { e, _ -> if (e.location.y < 3688) Location.create(2773, 3686, 0) else ISLAND_2 }
        // an item used on it looks its tile up under "use"; without this the walk stops short with "I can't reach that."
        setDest(IntType.SCENERY, intArrayOf(CLUMP), "use") { e, _ -> if (e.location.y < 3688) Location.create(2773, 3686, 0) else ISLAND_2 }
        on(CLUMP, IntType.SCENERY, "jump-across") { player, _ ->
            fall(player, TREE_SHORE, true)
            return@on true
        }
        onUseAnyWith(IntType.SCENERY, CLUMP) { player, used, _ ->
            when (used.id) {
                BROKEN_POLE -> sendMessage(player, "That would be a good idea... if the pole wasn't broken, that is.")
                in STAVES -> cross(player, ANIM_VAULT, "You plant your staff into the clump of rocks...", "...then successfully jump across!",
                    if (onIsland2(player)) ISLAND_1 else ISLAND_2)
                else -> {
                    sendMessage(player, "You slip and fall into the water!")
                    fadeTo(player, TREE_SHORE, "You only just manage to get to shore!")
                }
            }
            return@onUseAnyWith true
        }
        on(STONE_1, IntType.SCENERY, "jump-across") { player, _ ->
            fall(player, TREE_SHORE, true)
            return@on true
        }
        onUseWith(IntType.SCENERY, PLANKS, STONE_1) { player, _, with ->
            val stone2 = getScenery(2777, 3691, 0)
            replaceScenery(with.asScenery(), PLANK_STONE_1, 4)
            if (stone2 != null && stone2.id == STONE_2) replaceScenery(stone2, PLANK_STONE_2, 4)
            cross(player, ANIM_PLANK, "You place the plank on the two flat stones...", "...then successfully walk across!",
                if (onIsland3(player)) ISLAND_2 else ISLAND_3)
            return@onUseWith true
        }
        on(STONE_2, IntType.SCENERY, "jump-across") { player, _ ->
            fall(player, NORTH_SHORE, true)
            return@on true
        }
        onUseWith(IntType.SCENERY, PLANKS, STONE_2) { player, _, _ ->
            openDialogue(player, ReturnToShoreDialogue())
            return@onUseWith true
        }

        // Asleif's voice: plain singing from the shore, her words on the island at the centre
        setDest(IntType.SCENERY, intArrayOf(POOL), "listen-to") { e, _ -> e.location }
        on(POOL, IntType.SCENERY, "listen-to") { player, _ ->
            val stage = MountainDaughter.stage(player)
            if (stage < COMPLETE) playJingle(player, ECHO_OF_BEAUTY) // Asleif's song
            when {
                stage >= COMPLETE -> sendMessage(player, "You only hear some very faint singing...")
                onIsland3(player) && stage >= STARTED -> openDialogue(player, AsleifDialogue(), NPC(KENDAL))
                else -> {
                    sendMessage(player, "You think you can hear soft singing!")
                    sendMessage(player, "The sound seems to be coming from the center of the pool.")
                }
            }
            return@on true
        }

        // Mud, from the bubbling pond south of Hamal's tent
        on(SWAMP, IntType.SCENERY, "dig-up") { player, _ -> digMud(player) }
        on(ROOTS, IntType.SCENERY, "dig-below") { player, _ -> digMud(player) }

        // The ancient rock's tent and its guard
        on(ROCK_TENT_DOORS, IntType.SCENERY, "go-through") { player, _ ->
            val inside = player.location.y <= ROCK_TENT_ROW
            when {
                inside && inInventory(player, HALF_ROCK) -> {
                    val guard = findLocalNPC(player, GUARD_ROCK)
                    if (guard != null) DialogueLabeller.open(player, RockGuardExitDialogue(), guard)
                    else openDialogue(player, RockGuardExitDialogue(), NPC(GUARD_ROCK))
                }
                inside -> leaveRockTent(player)
                MountainDaughter.relations(player) >= REL_GOT_GUARANTEE || MountainDaughter.stage(player) >= COMPLETE ->
                    sendMessage(player, "You don't really need to go into there again.")
                inInventory(player, HALF_ROCK) -> sendMessage(player, "You already have a piece of the ancient rock, you don't need another.")
                MountainDaughter.stage(player) == 0 -> {
                    val guard = findLocalNPC(player, GUARD_ROCK)
                    if (guard != null) DialogueLabeller.open(player, RockGuardDialogue(), guard)
                    else sendNPCDialogue(player, GUARD_ROCK, "There is nothing for you here, outerlander.")
                }
                else -> {
                    sendMessage(player, "You go into the peculiar looking tent.")
                    passRockTentDoor(player, ROCK_TENT_ROW)
                }
            }
            return@on true
        }
        val pickaxes = SkillingTool.values().filter { it.name.contains("PICKAXE") }.map { it.id }.toIntArray()
        onUseWith(IntType.SCENERY, pickaxes, ANCIENT_ROCK, ANCIENT_ROCK_SPLIT) { player, _, with ->
            val rel = MountainDaughter.relations(player)
            when {
                with.id == ANCIENT_ROCK_SPLIT -> sendMessage(player, "Someone else just had the same idea!")
                rel < REL_ASKED_BRUNDT || rel > REL_MINED_ROCK -> sendMessage(player, "That's a dangerous thing to do, especially when you have no reason for it.")
                hasAnItem(player, HALF_ROCK).exists() -> sendMessage(player, "While two halves make one whole, it's better to just have half a rock.")
                freeSlots(player) < 1 -> sendMessage(player, "You can't carry more, so you decide not to split off a piece from the rock.")
                else -> {
                    lock(player, 4)
                    SkillingTool.getPickaxe(player)?.animation?.let { animate(player, it) }
                    replaceScenery(with.asScenery(), ANCIENT_ROCK_SPLIT, 4)
                    sendDialogue(player, "You take a look around and see none of the camp dwellers about...")
                    queueScript(player, 3, QueueStrength.SOFT) {
                        if (addItem(player, HALF_ROCK)) {
                            MountainDaughter.raise(player, MountainDaughter.VB_RELATIONS, REL_MINED_ROCK)
                            sendItemDialogue(player, HALF_ROCK, "With a few swings of your pick, you split off a part of the rock and sneakily put it in your pocket.")
                        }
                        return@queueScript stopExecuting(player)
                    }
                }
            }
            return@onUseWith true
        }

        // The White Pearl, on White Wolf Mountain
        on(BUSHES, IntType.SCENERY, "pick-from") { player, _ ->
            val stage = MountainDaughter.stage(player)
            when {
                stage >= COMPLETE || MountainDaughter.foodDone(player) ->
                    sendMessage(player, "You don't have to go through all this fruit picking business anymore.")
                stage < MountainDaughter.HEARD_SPIRIT || MountainDaughter.food(player) < FOOD_ASKED_JOKUL ->
                    sendMessage(player, "These thorns look dangerous and you see no reason to pick the fruit anyway.")
                hasAnItem(player, WHITE_PEARL_SEED).exists() -> sendMessage(player, "You're content with having the seed of the fruit.")
                hasAnItem(player, WHITE_PEARL).exists() -> sendMessage(player, "No need, you already have one of these.")
                !wearingGloves(player) -> {
                    sendMessage(player, "Ouch! You just stuck your hand into some very sharp thorns.")
                    impact(player, 4)
                }
                freeSlots(player) < 1 -> sendMessage(player, "You suddenly realise you can't carry anything else.")
                else -> {
                    animate(player, ANIM_PICK)
                    addItem(player, WHITE_PEARL)
                    sendItemDialogue(player, WHITE_PEARL, "Your gloves protect you from the thorns as you pick the White Pearl fruit.")
                }
            }
            return@on true
        }
        on(WHITE_PEARL, IntType.ITEM, "eat") { player, node ->
            if (!removeItem(player, node.asItem())) return@on true
            animate(player, ANIM_EAT)
            heal(player, 2)
            addItemOrDrop(player, WHITE_PEARL_SEED)
            sendMessage(player, "You eat the White Pearl and spit out the seed when you're done. Mmm, tasty.")
            return@on true
        }

        // One of each is enough
        on(WHITE_PEARL_SEED, IntType.GROUNDITEM, "take") { player, node -> takeOne(player, node, WHITE_PEARL_SEED, "One seed should be enough.") }
        on(WHITE_PEARL, IntType.GROUNDITEM, "take") { player, node -> takeOne(player, node, WHITE_PEARL, "One piece of the White Pearl fruit is enough for you.") }
        on(HALF_ROCK, IntType.GROUNDITEM, "take") { player, node -> takeOne(player, node, HALF_ROCK, "While two halves make one whole, it's better to just have half a rock.") }
        on(NECKLACE, IntType.GROUNDITEM, "take") { player, node -> takeOne(player, node, NECKLACE, "You only need one piece of jewellery.") }

        // The Kendal's cave, behind the dead trees north-east of the pool
        on(STUMP, IntType.SCENERY, "step-over") { player, node ->
            val stump = node.asScenery()
            val dest = if (player.location.x < stump.location.x) stump.location.transform(1, 0, 0) else stump.location.transform(-1, 0, 0)
            AgilityHandler.forceWalk(player, -1, player.location, dest, Animation.create(819), 10, 0.0, null)
            return@on true
        }
        on(CAVE_ENTRANCE, IntType.SCENERY, "enter") { player, _ ->
            val stage = MountainDaughter.stage(player)
            when {
                stage < LAST_REQUEST -> sendMessage(player, "What a terrible stench! No one can live there, so you decide not to go either.")
                stage >= COMPLETE || (stage >= BEAR_KILLED && hasAnItem(player, CORPSE).exists()) || MountainDaughter.vb(player, VB_BURIAL) > 0 ->
                    sendMessage(player, "You really don't want to go back in there again, now that you don't need to.")
                else -> {
                    sendMessage(player, "You take a very deep breath...")
                    teleport(player, CAVE_INSIDE)
                }
            }
            return@on true
        }
        on(CAVE_EXIT, IntType.SCENERY, "exit") { player, _ ->
            KendalFight.clear(player)
            teleport(player, CAVE_OUTSIDE)
            sendMessage(player, "You welcome the fresh air.")
            return@on true
        }
        on(SKELETON_TUNNEL, IntType.SCENERY, "exit") { player, _ ->
            sendMessage(player, "You can't go into that tunnel, it's filled with skeletons.")
            return@on true
        }

        // The Kendal
        on(intArrayOf(KENDAL, KENDAL_SHOWN), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, KendalDialogue(), node.asNpc())
            return@on true
        }
        on(intArrayOf(KENDAL, KENDAL_SHOWN), IntType.NPC, "attack") { player, node ->
            val stage = MountainDaughter.stage(player)
            when {
                stage == BEAR_REVEALED -> KendalFight.start(player)
                stage < BEAR_REVEALED -> sendChat(node.asNpc(), "Do not attack me, puny mortal ${MountainDaughter.name(player)}!")
            }
            return@on true
        }
        on(KENDAL_FIGHTER, IntType.NPC, "talk-to") { player, _ ->
            sendMessage(player, "The time for talk is over!")
            return@on true
        }
        on(CORPSE, IntType.GROUNDITEM, "take") { player, node ->
            val stage = MountainDaughter.stage(player)
            when {
                inInventory(player, CORPSE) -> sendMessage(player, "This must be someone else's corpse, you already have Asleif's corpse.")
                stage < BEAR_REVEALED -> sendNPCDialogue(player, KENDAL_SHOWN, "I did not give you permission to touch that, mortal!", core.game.dialogue.FacialExpression.ANGRY)
                stage == BEAR_REVEALED -> sendNPCDialogue(player, KENDAL_SHOWN, "Stay away from there!", core.game.dialogue.FacialExpression.ANGRY)
                stage >= COMPLETE || MountainDaughter.vb(player, VB_BURIAL) > 0 -> sendMessage(player, "This must be someone else's corpse.")
                else -> PickupHandler.take(player, node as GroundItem)
            }
            return@on true
        }

        // Asleif's burial: the corpse and her necklace on the island, then five muddy rocks for the cairn
        on(CORPSE, IntType.ITEM, "bury") { player, _ ->
            val stage = MountainDaughter.stage(player)
            when {
                stage >= COMPLETE -> if (removeItem(player, CORPSE)) sendMessage(player, "You suddenly realize you don't even have the corpse.")
                stage < BURIAL -> sendMessage(player, "You'd better bring this back to the chieftain instead.")
                !onIsland3(player) -> sendMessage(player, "You should take her to the island at the centre of the pool.")
                !inInventory(player, NECKLACE) -> sendMessage(player, "She needs to be buried with some of her possessions, like jewellery.")
                else -> bury(player)
            }
            return@on true
        }
        onUseWith(IntType.SCENERY, MUDDY_ROCK, MOUND, MOUND_SHOWN) { player, _, _ ->
            if (MountainDaughter.stage(player) != BURIAL || MountainDaughter.vb(player, VB_BURIAL) != 1) {
                sendMessage(player, "Nothing interesting happens.")
                return@onUseWith true
            }
            val have = amountInInventory(player, MUDDY_ROCK)
            if (have < 5) {
                val need = 5 - have
                sendMessage(player, "You don't have enough rocks to build a cairn. You need $need more rock${if (need == 1) "" else "s"}.")
                return@onUseWith true
            }
            if (!removeItem(player, Item(MUDDY_ROCK, 5))) return@onUseWith true
            lock(player, 4)
            animate(player, ANIM_PLANK)
            MountainDaughter.setVb(player, VB_BURIAL, 2)
            sendMessage(player, "You think you can hear a soft 'thank you' as the singing quietens down.")
            queueScript(player, 3, QueueStrength.SOFT) {
                finishQuest(player, Quests.MOUNTAIN_DAUGHTER)
                return@queueScript stopExecuting(player)
            }
            return@onUseWith true
        }

        // The quest's people
        on(HAMAL, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, HamalDialogue(), node.asNpc()); true }
        on(RAGNAR, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, RagnarDialogue(), node.asNpc()); true }
        on(JOKUL, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, JokulDialogue(), node.asNpc()); true }
        on(SVIDI, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, SvidiDialogue(), node.asNpc()); true }
        on(GUARD_ROCKSLIDE, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, RockslideGuardDialogue(), node.asNpc()); true }
        on(GUARD_ROCK, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, RockGuardDialogue(), node.asNpc()); true }
        on(DWELLERS, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, CampDwellerDialogue(), node.asNpc()); true }
    }

    private fun digMud(player: Player): Boolean {
        if (!addItem(player, MUD)) {
            sendMessage(player, "You don't have enough inventory space.")
            return true
        }
        animate(player, ANIM_DIG)
        sendMessage(player, "You dig up some mud with your bare hands. Yuck, now they're all sticky.")
        return true
    }

    private fun takeOne(player: Player, node: Node, id: Int, already: String): Boolean {
        if (inInventory(player, id)) sendMessage(player, already)
        else PickupHandler.take(player, node as GroundItem)
        return true
    }

    /** To the burial place on the island, then into the ground with her necklace. */
    private fun bury(player: Player) {
        lock(player, 6)
        forceWalk(player, GRAVE, "smart")
        queueScript(player, 2, QueueStrength.SOFT) { stage: Int ->
            if (stage == 0) {
                face(player, Location.create(2783, 3694, 0))
                animate(player, ANIM_BURY)
                return@queueScript delayScript(player, 3)
            }
            if (removeItem(player, CORPSE) && removeItem(player, NECKLACE)) {
                MountainDaughter.setVb(player, VB_BURIAL, 1)
                sendItemDialogue(player, CORPSE, "You dig a hole in the ground, then carefully lay down the skeleton of the chieftain's daughter, together with her necklace. You then close the hole, creating a small burial mound. Now all you need to do is build a cairn on top.")
            }
            return@queueScript stopExecuting(player)
        }
    }
}

/** The plank on the far flat stone: back to shore by the tall tree. */
class ReturnToShoreDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> options("Yes.", "No.", title = "Do you wish to return to shore?").also { stage++ }
            1 -> {
                end()
                if (buttonID == 1) MountainDaughterListeners.fadeTo(player!!, MountainDaughterListeners.TREE_SHORE, "With a lot of effort you manage to get back to shore.")
            }
        }
    }
}

/** Caught between the dead trees with no axe: rush through them. */
class RushTreesDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> dialogue("Oops, you seem to be stuck behind the trees with no axe! Do you wish to", "desperately try to rush your way out?").also { stage++ }
            1 -> options("Yes.", "No.").also { stage++ }
            2 -> {
                end()
                if (buttonID != 1) return
                val p = player!!
                sendMessage(p, "You close your eyes and start running!")
                impact(p, 2)
                AgilityHandler.forceWalk(p, -1, p.location, Location.create(2801, 3703, 0), Animation.create(819), 20, 0.0, "You eventually end up on the other side of trees.")
            }
        }
    }
}

/**
 * The dead trees that hide the Kendal's cave (WoodcuttingListener and AxeOnTree hand them here). Only the two in the
 * path (5904) can be cut: the wood splinters, a stump stands for a few seconds and you step over it. No logs, no XP.
 */
object KendalTrees {
    fun owns(id: Int) = id in 5902..5904

    fun chop(player: Player, tree: Scenery) {
        val axe = SkillingTool.getHatchet(player)
        val betweenTrees = player.location.x in 2803..2808 && player.location.y in 3700..3708
        when {
            axe == null && betweenTrees -> openDialogue(player, RushTreesDialogue())
            axe == null -> sendMessage(player, "You do not have an axe to use.")
            tree.id != MountainDaughterListeners.DEAD_TREE_PASSABLE -> sendMessage(player, "There is nothing to gain from chopping down this tree.")
            else -> {
                lock(player, 4)
                animate(player, axe.animation)
                queueScript(player, 2, QueueStrength.SOFT) {
                    sendMessage(player, "The dead wood splinters into useless pieces.")
                    replaceScenery(tree, MountainDaughterListeners.STUMP, 8)
                    val dest = if (player.location.x < tree.location.x) tree.location.transform(1, 0, 0) else tree.location.transform(-1, 0, 0)
                    AgilityHandler.forceWalk(player, -1, player.location, dest, Animation.create(819), 10, 0.0, null)
                    return@queueScript stopExecuting(player)
                }
            }
        }
    }
}

/**
 * The fight: the talking Kendal hides (varbit 269) and his fighting form comes out for this player alone, growling;
 * leaving the cave or dying ends it and he is back to talk. His death leaves the bearhead and his bones.
 */
object KendalFight {
    private const val ATTR = "mdaughter:kendal"

    fun start(player: Player) {
        if (MountainDaughter.stage(player) != BEAR_REVEALED) return
        val current = getAttribute<NPC?>(player, ATTR, null)
        if (current != null && current.isActive) { current.attack(player); return }
        val talker = findLocalNPC(player, MountainDaughterListeners.KENDAL)
        val spot = talker?.location ?: MountainDaughterListeners.KENDAL_SPOT
        setVarbit(player, VB_BEAR_HIDDEN, 1, true)
        val fighter = KendalFighterNPC(player, spot)
        fighter.init()
        setAttribute(player, ATTR, fighter)
        sendChat(fighter, "Grrrr.")
        fighter.attack(player)
        registerLogoutListener(player, ATTR) { p -> clear(p) }
    }

    fun clear(player: Player) {
        val fighter = getAttribute<NPC?>(player, ATTR, null)
        if (fighter != null && fighter.isActive) fighter.clear()
        removeAttribute(player, ATTR)
        if (MountainDaughter.stage(player) < BEAR_KILLED) setVarbit(player, VB_BEAR_HIDDEN, 0, true)
    }

    fun killed(player: Player, fighter: NPC) {
        removeAttribute(player, ATTR)
        MountainDaughter.setStage(player, BEAR_KILLED)
        produceGroundItem(player, MountainDaughterListeners.BONES, 1, fighter.location)
        if (hasAnItem(player, MountainDaughterListeners.BEARHEAD).exists()) return
        if (addItem(player, MountainDaughterListeners.BEARHEAD)) {
            sendMessage(player, "You collect the helmet from the corpse of the 'bear' as a trophy.")
        } else {
            produceGroundItem(player, MountainDaughterListeners.BEARHEAD, 1, fighter.location)
            sendMessage(player, "You leave the helmet of the 'bear' on the floor since you can't carry it.")
        }
    }
}

/** The Kendal's fighting form, seen and fought by one player. */
class KendalFighterNPC(val owner: Player, spot: Location) : NPC(MountainDaughterListeners.KENDAL_FIGHTER, spot) {
    init {
        isRespawn = false
        isWalks = false
    }

    override fun isHidden(player: Player): Boolean = super.isHidden(player) || player !== owner
}

class KendalFighterBehavior : NPCBehavior(MountainDaughterListeners.KENDAL_FIGHTER) {
    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (attacker is Player && self is KendalFighterNPC && attacker !== self.owner) {
            if (shouldSendMessage) sendMessage(attacker, "This bear has no quarrel with you.")
            return false
        }
        return true
    }

    override fun tick(self: NPC): Boolean {
        if (self !is KendalFighterNPC) return true
        val owner = self.owner
        if (!owner.isActive || !MountainDaughterListeners.inCave(owner) || owner.location.getDistance(self.location) > 24) {
            KendalFight.clear(owner)
            if (self.isActive) self.clear()
        }
        return true
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        if (self !is KendalFighterNPC) return
        KendalFight.killed(self.owner, self)
    }
}
