package content.quest.watchtower

import content.data.LightSource
import content.data.Quests
import content.data.skill.SkillingTool
import content.quest.watchtower.Watchtower.Companion.ATTR_AR
import content.quest.watchtower.Watchtower.Companion.ATTR_CAKE
import content.quest.watchtower.Watchtower.Companion.ATTR_CUR
import content.quest.watchtower.Watchtower.Companion.ATTR_GOLD
import content.quest.watchtower.Watchtower.Companion.ATTR_GREW
import content.quest.watchtower.Watchtower.Companion.ATTR_IG
import content.quest.watchtower.Watchtower.Companion.ATTR_NOD
import content.quest.watchtower.Watchtower.Companion.ATTR_OG
import content.quest.watchtower.Watchtower.Companion.ATTR_SCROLL
import content.quest.watchtower.Watchtower.Companion.ATTR_TOBAN
import content.quest.watchtower.Watchtower.Companion.COMPLETE
import content.quest.watchtower.Watchtower.Companion.CRYSTALS
import content.quest.watchtower.Watchtower.Companion.CRYSTAL_GREW
import content.quest.watchtower.Watchtower.Companion.CRYSTAL_ROCK
import content.quest.watchtower.Watchtower.Companion.CRYSTAL_SHAMAN
import content.quest.watchtower.Watchtower.Companion.CRYSTAL_SKAVID
import content.quest.watchtower.Watchtower.Companion.FOUND_ALL_CRYSTALS
import content.quest.watchtower.Watchtower.Companion.GIVEN_FINGERNAILS
import content.quest.watchtower.Watchtower.Companion.GIVEN_RELIC
import content.quest.watchtower.Watchtower.Companion.GIVEN_RIDDLE
import content.quest.watchtower.Watchtower.Companion.GUAM_JANGER_VIAL
import content.quest.watchtower.Watchtower.Companion.JANGER_VIAL
import content.quest.watchtower.Watchtower.Companion.LEARNED_POTION
import content.quest.watchtower.Watchtower.Companion.MADE_RELIC
import content.quest.watchtower.Watchtower.Companion.OGRE_POTION
import content.quest.watchtower.Watchtower.Companion.PILLAR_VARBITS
import content.quest.watchtower.Watchtower.Companion.SHAMAN_VARBITS
import content.quest.watchtower.Watchtower.Companion.STARTED
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.global.action.ClimbActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery as SceneryObj

/**
 * Watchtower's objects and items, translated from the 2004 script: the tower's trellis, ladders, bushes, pillars and
 * lever; Toban's island; Gu'Tanoth's gates, battlement, rock cake stall, chests and bridge; the skavid caves; the
 * shamans' enclave, the ogre potion and the Rock of Dalgroth. The talk-to listeners for the quest's people are here
 * too; their lines are in [WatchtowerDialogues.kt].
 */
class WatchtowerListeners : InteractionListener {

    companion object {
        const val OGRE = NPCs.OGRE_115
        val GOLD_GUARD = NPCs.OGRE_GUARD_858        // the gate to the mad skavid's cave
        val RELIC_GUARD = NPCs.OGRE_GUARD_859       // the north-west city gate
        val BATTLEMENT_GUARD = NPCs.OGRE_GUARD_860
        val BRIDGE_GUARD = NPCs.OGRE_GUARD_861

        /** Where the guards throw you, and where their gates let you in. */
        val HILL: Location = Location.create(2546, 3065, 0)
        val HILL_LOWER: Location = Location.create(2523, 2998, 0)
        val INSIDE_CITY_GATE: Location = Location.create(2503, 3062, 0)
        val INSIDE_GOLD_GATE: Location = Location.create(2549, 3027, 0)
        val ENCLAVE: Location = Location.create(2588, 9410, 0)
        val OUTSIDE_ENCLAVE: Location = Location.create(2540, 3054, 0)
        val TOBAN_ISLAND: Location = Location.create(2576, 3029, 0)
        val TOBAN_CAVE: Location = Location.create(2500, 2988, 0)
        val ACROSS_BRIDGE: Location = Location.create(2530, 3029, 0)
        val BACK_OVER_BRIDGE: Location = Location.create(2531, 3026, 0)
        val YANILLE_HOLE: Location = Location.create(2585, 3108, 0)

        /** The ogre shamans are six NPCs the cache hides one by one (varbits 3131-3136); these show as 5176 and so on. */
        val SHAMANS = intArrayOf(5175, 5180, 5183, 5186, 5189, 5192)
        val SHAMANS_SHOWN = intArrayOf(5176, 5181, 5184, 5187, 5190, 5193)
        const val VARBIT_ROCK_MINED = 3124
        const val VARBIT_NIGHTSHADE_USED = 3125

        /** Each crystal has its pillar on the top floor: the pillar's ids (the varbit object and its three looks). */
        val PILLARS: Map<Int, Pair<Int, IntArray>> = mapOf(
            CRYSTAL_GREW to (3128 to intArrayOf(20029, 20026, 20027, 20028)),
            CRYSTAL_SKAVID to (3129 to intArrayOf(20033, 20030, 20031, 20032)),
            CRYSTAL_SHAMAN to (3127 to intArrayOf(20025, 20022, 20023, 20024)),
            CRYSTAL_ROCK to (3130 to intArrayOf(21549, 21546, 21547, 21548)),
        )

        /** Skavid cave mouths: the entrance, where it leads, the exit and where that comes out. */
        private class Cave(val entrance: Int, val inside: Location, val exit: Int, val outside: Location)
        private val CAVES = listOf(
            Cave(SceneryObj.CAVE_ENTRANCE_2805, Location.create(2498, 9418, 0), SceneryObj.CAVE_EXIT_2817, Location.create(2562, 3024, 0)),
            Cave(SceneryObj.CAVE_ENTRANCE_2806, Location.create(2532, 9469, 0), SceneryObj.CAVE_EXIT_2818, Location.create(2524, 3070, 0)),
            Cave(SceneryObj.CAVE_ENTRANCE_2807, Location.create(2518, 9455, 0), SceneryObj.CAVE_EXIT_2819, Location.create(2540, 3054, 0)),
            Cave(SceneryObj.CAVE_ENTRANCE_2808, Location.create(2498, 9451, 0), SceneryObj.CAVE_EXIT_2820, Location.create(2553, 3054, 0)),
            Cave(SceneryObj.CAVE_ENTRANCE_2809, Location.create(2504, 9441, 0), SceneryObj.CAVE_EXIT_2821, Location.create(2552, 3034, 0)),
            Cave(SceneryObj.CAVE_ENTRANCE_2810, Location.create(2522, 9411, 0), SceneryObj.CAVE_EXIT_2822, Location.create(2529, 3013, 0)),
        )

        fun push(player: Player, dest: Location, message: String?) {
            message?.let { sendMessage(player, it) }
            teleport(player, dest)
        }

        fun enterEnclave(player: Player, message: String) {
            sendMessage(player, message)
            setVarbit(player, VARBIT_NIGHTSHADE_USED, 1, true)
            lock(player, 3)
            queueScript(player, 2) {
                teleport(player, ENCLAVE)
                return@queueScript stopExecuting(player)
            }
        }

        fun jumpBridge(player: Player) {
            sendMessage(player, "You daringly jump across the chasm.")
            rewardXP(player, Skills.AGILITY, 5.0)
            teleport(player, ACROSS_BRIDGE)
        }

        /** A wrongly mixed potion blows up in your hands. */
        private fun explode(player: Player, ingredient: Int, solvent: Int, message: String) {
            if (!removeItem(player, ingredient) || !removeItem(player, solvent)) return
            sendMessage(player, message)
            sendMessage(player, "You mixed the ingredients incorrectly and the mixture exploded.")
            addItemOrDrop(player, Items.VIAL_229)
            impact(player, 5)
        }

        /** Jangerberries into a vial of water or a guam potion: the ogre potion's first step (the potion mixer calls it for the guam pair). */
        fun jangerMix(player: Player, water: Boolean) {
            if (!canMix(player)) return
            val solvent = if (water) Items.VIAL_OF_WATER_227 else Items.GUAM_POTIONUNF_91
            if (removeItem(player, Items.JANGERBERRIES_247) && removeItem(player, solvent)) {
                addItemOrDrop(player, if (water) JANGER_VIAL else GUAM_JANGER_VIAL)
                rewardXP(player, Skills.HERBLORE, 10.0)
                sendMessage(player, if (water) "You mix the jangerberries into the water." else "You mix the jangerberries into your potion.")
            }
        }

        /** The Ogre Enclave's way out (region 10387); false for any other cave exit of that id. */
        fun enclaveExit(player: Player, exit: core.game.node.Node): Boolean {
            if (exit.location.regionId != 10387) return false
            teleport(player, OUTSIDE_ENCLAVE)
            return true
        }

        private fun canMix(player: Player): Boolean {
            if (Watchtower.stage(player) < LEARNED_POTION) {
                sendPlayerDialogue(player, "Hmm, perhaps I shouldn't mix these together. It might have unpredictable results...", FacialExpression.THINKING)
                return false
            }
            if (getStatLevel(player, Skills.HERBLORE) < 14) {
                sendMessage(player, "You need a Herblore level of 14 or above to make this potion.")
                return false
            }
            return true
        }

        /** The magic ogre potion on a shaman: it dissolves, for this player; the sixth drops the third crystal. */
        fun dissolveShaman(player: Player, index: Int) {
            if (getStatLevel(player, Skills.MAGIC) < 14) {
                sendMessage(player, "You need a Magic level of 14 or over to use this potion.")
                return
            }
            if (getVarbit(player, SHAMAN_VARBITS[index]) == 1) return
            sendMessage(player, "There is a bright flash!")
            sendMessage(player, "The ogre dissolves into spirit form.")
            setVarbit(player, SHAMAN_VARBITS[index], 1, true)
            when (Watchtower.shamansKilled(player)) {
                1 -> sendPlayerDialogue(player, "That's one destroyed...", FacialExpression.HAPPY)
                2 -> sendPlayerDialogue(player, "That's the second one gone...", FacialExpression.HAPPY)
                3 -> sendPlayerDialogue(player, "That's the next one dealt with...", FacialExpression.HAPPY)
                4 -> sendPlayerDialogue(player, "There goes another one...", FacialExpression.HAPPY)
                5 -> sendPlayerDialogue(player, "Thats five, only one more left now...", FacialExpression.HAPPY)
                else -> {
                    sendMessage(player, "You hear a scream...")
                    sendMessage(player, "The shaman dissolves before your eyes!")
                    sendMessage(player, "A crystal drops from the hand of the dissappearing ogre!")
                    sendMessage(player, "You snatch it up quickly.")
                    if (removeItem(player, Items.MAGIC_OGRE_POTION_2395)) addItemOrDrop(player, Items.VIAL_229)
                    addItemOrDrop(player, CRYSTAL_SHAMAN)
                }
            }
        }

        /** The lever on the top floor: with every crystal on its pillar (or still in hand) the shield starts. */
        fun pullLever(player: Player) {
            sendMessage(player, "You pull the lever...")
            val ready = Watchtower.stage(player) == FOUND_ALL_CRYSTALS && CRYSTALS.all { getVarbit(player, PILLARS.getValue(it).first) >= 1 || inInventory(player, it) }
            if (!ready) {
                sendMessage(player, "It had no effect.")
                return
            }
            sendMessage(player, "The magic forcefield activates.")
            for (crystal in CRYSTALS) {
                removeAll(player, crystal, Container.INVENTORY)
                removeAll(player, crystal, Container.BANK)
            }
            PILLAR_VARBITS.forEach { setVarbit(player, it, 2, true) }
            finishQuest(player, Quests.WATCHTOWER)
            sendNPCDialogue(player, NPCs.WATCHTOWER_WIZARD_872, "Marvellous! It works! The town will now be safe. Your help was invaluable. Take this payment as a token of my gratitude, and this scroll: read it and you will be able to teleport yourself here magically...", FacialExpression.HAPPY)
        }
    }

    override fun defineListeners() {
        defineTower()
        defineOgres()
        defineCity()
        defineCaves()
        defineEnclave()
        definePotion()
        definePeople()
    }

    private fun defineTower() {
        on(SceneryObj.TRELLIS_20056, IntType.SCENERY, "climb-up") { player, _ ->
            if (getStatLevel(player, Skills.AGILITY) < 18) {
                sendDialogue(player, "You need an Agility level of 18 to climb this wall.")
                return@on true
            }
            sendMessage(player, "You climb up the wall...")
            ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_UP, Location.create(2548, 3117, 1), "...and squeeze in through the window.")
            return@on true
        }
        on(SceneryObj.LADDER_2833, IntType.SCENERY, "climb-up") { player, _ ->
            if (Watchtower.stage(player) == 0) {
                sendNPCDialogue(player, NPCs.TOWER_GUARD_877, "You can't go up there. That's private that is.", FacialExpression.ANGRY)
                return@on true
            }
            sendMessage(player, "The guard says: It is the wizards' helping hand - let 'em up.")
            ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_UP, player.location.transform(0, 0, 1))
            return@on true
        }
        on(SceneryObj.LADDER_2796, IntType.SCENERY, "climb-up") { player, _ ->
            ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_UP, Location.create(2549, 3112, 2))
            return@on true
        }
        on(SceneryObj.LADDER_2797, IntType.SCENERY, "climb-down") { player, _ ->
            ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_DOWN, Location.create(2549, 3112, 1))
            return@on true
        }

        on(SceneryObj.BUSH_2798, IntType.SCENERY, "search") { player, _ ->
            sendPlayerDialogue(player, if (Watchtower.stage(player) == 0) "I am not sure why I am searching this bush." else "Hmmm, nothing here.")
            return@on true
        }
        val finds = mapOf(
            SceneryObj.BUSH_2799 to (Items.FINGERNAILS_2384 to "What's this? Disgusting! Some fingernails. They may be a clue though... I'd better take them."),
            SceneryObj.BUSH_2800 to (Items.DAMAGED_DAGGER_2387 to "Aha a dagger! I wonder if this is evidence..."),
            SceneryObj.BUSH_2801 to (Items.TATTERED_EYE_PATCH_2388 to "I've found an eye patch; I had better show this to the Watchtower Wizard."),
            SceneryObj.BUSH_2802 to (Items.OLD_ROBE_2385 to "Aha! A robe. This could be a clue..."),
            SceneryObj.BUSH_2803 to (Items.UNUSUAL_ARMOUR_2386 to "Here's some armour; it could be evidence..."),
        )
        for ((bush, find) in finds) on(bush, IntType.SCENERY, "search") { player, _ ->
            val (item, words) = find
            when {
                Watchtower.stage(player) == 0 -> sendPlayerDialogue(player, "I am not sure why I am searching this bush.", FacialExpression.THINKING)
                Watchtower.stage(player) != STARTED || inInventory(player, item) -> sendPlayerDialogue(player, "I have already searched this place.")
                !addItem(player, item) -> sendMessage(player, "You don't have room for what is in the bush.")
                else -> sendPlayerDialogue(player, words, FacialExpression.HAPPY)
            }
            return@on true
        }

        for ((crystal, pillar) in PILLARS) {
            onUseWith(IntType.SCENERY, CRYSTALS, *pillar.second) { player, used, _ ->
                when {
                    Watchtower.stage(player) != FOUND_ALL_CRYSTALS -> sendMessage(player, "The wizard should see all four crystals first.")
                    used.id != crystal -> sendMessage(player, "This crystal does not fit this pillar.")
                    getVarbit(player, pillar.first) >= 1 -> sendMessage(player, "This pillar already holds its crystal.")
                    removeItem(player, crystal) -> {
                        setVarbit(player, pillar.first, 1, true)
                        sendMessage(player, "You put the crystal on the pillar.")
                    }
                }
                return@onUseWith true
            }
        }
        on(SceneryObj.LEVER_2794, IntType.SCENERY, "pull") { player, _ ->
            pullLever(player)
            return@on true
        }
        on(Items.SPELL_SCROLL_2396, IntType.ITEM, "read") { player, node ->
            if (!removeItem(player, node as Item)) return@on true
            if (isQuestComplete(player, Quests.WATCHTOWER)) {
                setAttribute(player, ATTR_SCROLL, true)
                player.questRepository.getQuest(Quests.WATCHTOWER).updateVarps(player)
            }
            sendDialogueLines(player, "You memorise what is written on the scroll.", "You can now cast the Watchtower Teleport spell...", "...providing you have the required runes and magic level.")
            sendMessage(player, "The scroll crumbles to dust.")
            return@on true
        }
    }

    private fun defineOgres() {
        val parts = intArrayOf(Items.RELIC_PART_1_2373, Items.RELIC_PART_2_2374, Items.RELIC_PART_3_2375)
        onUseWith(IntType.ITEM, parts, *parts) { player, _, _ ->
            sendMessage(player, "I think these fit together, but I can't seem to make them fit.")
            sendMessage(player, "I am going to need someone with experience to help me with this.")
            return@onUseWith true
        }

        on(SceneryObj.CAVE_ENTRANCE_2811, IntType.SCENERY, "enter") { player, _ ->
            sendMessage(player, "You enter the cave.")
            teleport(player, TOBAN_ISLAND)
            sendPlayerDialogue(player, "Wow! That tunnel went a long way.", FacialExpression.AMAZED)
            return@on true
        }
        on(SceneryObj.LADDER_2812, IntType.SCENERY, "climb-down") { player, _ ->
            ClimbActionHandler.climb(player, ClimbActionHandler.CLIMB_DOWN, TOBAN_CAVE, "You climb down the ladder.")
            return@on true
        }
        on(SceneryObj.BROKEN_BRIDGE_2834, IntType.SCENERY, "cross") { player, _ ->
            sendPlayerDialogue(player, "What's this? The bridge is out - I'll need to find another way in. I can see a ladder up there coming out of a hole; there must be a tunnel that leads here...", FacialExpression.THINKING)
            return@on true
        }

        fun openTobanChest(player: Player, chest: core.game.node.scenery.Scenery) {
            when {
                !inInventory(player, Items.TOBANS_KEY_2378) -> {
                    sendMessage(player, "The chest is locked.")
                    sendPlayerDialogue(player, "I think I need a key of some sort.", FacialExpression.ASKING)
                }
                hasAnItem(player, Items.TOBANS_GOLD_2393).exists() -> sendMessage(player, "You have already got the stolen gold.")
                freeSlots(player) == 0 -> sendDialogue(player, "There is something in there. But you don't have the free space to hold it.")
                else -> {
                    sendMessage(player, "You use the key Og gave you.")
                    removeItem(player, Items.TOBANS_KEY_2378)
                    replaceScenery(chest, SceneryObj.OPEN_CHEST_378, 20)
                    addItem(player, Items.TOBANS_GOLD_2393)
                    sendItemDialogue(player, Items.TOBANS_GOLD_2393, "You find a stash of gold inside.")
                }
            }
        }
        on(SceneryObj.CHEST_2790, IntType.SCENERY, "open") { player, node ->
            openTobanChest(player, node.asScenery())
            return@on true
        }
        onUseWith(IntType.SCENERY, Items.TOBANS_KEY_2378, SceneryObj.CHEST_2790) { player, _, with ->
            openTobanChest(player, with.asScenery())
            return@onUseWith true
        }
    }

    private fun defineCity() {
        // The north-west gate (the relic) and the gate to the mad skavid's cave (a gold bar); walking out is free
        on(intArrayOf(SceneryObj.CITY_GATE_2788, SceneryObj.CITY_GATE_2789), IntType.SCENERY, "open") { player, node ->
            if (Watchtower.stage(player) >= GIVEN_RELIC || player.location.x < 2504) handleAutowalkDoor(player, node.asScenery())
            else findLocalNPC(player, RELIC_GUARD)?.let { DialogueLabeller.open(player, RelicGuardDialogue(), it) } ?: sendMessage(player, "The gate is guarded.")
            return@on true
        }
        on(intArrayOf(SceneryObj.CITY_GATE_2786, SceneryObj.CITY_GATE_2787), IntType.SCENERY, "open") { player, node ->
            if (Watchtower.count(player, ATTR_GOLD) == 2 || player.location.y < 3028) handleAutowalkDoor(player, node.asScenery())
            else findLocalNPC(player, GOLD_GUARD)?.let { DialogueLabeller.open(player, GoldGuardDialogue(), it) } ?: sendMessage(player, "The gate is guarded.")
            return@on true
        }
        on(SceneryObj.BATTLEMENT_2832, IntType.SCENERY, "climb-over") { player, node ->
            if (Watchtower.count(player, ATTR_CAKE) < 2) {
                findLocalNPC(player, BATTLEMENT_GUARD)?.let { DialogueLabeller.open(player, BattlementGuardDialogue(), it) } ?: sendMessage(player, "The guards will not let you over.")
                return@on true
            }
            sendMessage(player, "You climb over the low wall.")
            teleport(player, node.location.transform(if (player.location.x > node.location.x) -1 else 1, 0, 0))
            return@on true
        }

        on(SceneryObj.COUNTER_2793, IntType.SCENERY, "steal-from") { player, node ->
            val trader = findLocalNPCs(player, intArrayOf(NPCs.OGRE_TRADER_875), 2).firstOrNull()
            when {
                getStatLevel(player, Skills.THIEVING) < 15 -> sendDialogue(player, "You need a Thieving level of 15 to steal from this stall.")
                trader != null -> {
                    sendNPCDialogue(player, NPCs.OGRE_TRADER_875, "Grr! Get your hands off those cakes!", FacialExpression.ANGRY)
                    trader.attack(player)
                }
                !addItem(player, Items.ROCK_CAKE_2379) -> sendMessage(player, "You don't have enough inventory space to take a rockcake.")
                else -> {
                    sendMessage(player, "You cautiously grab a cake from the stall.")
                    replaceScenery(node.asScenery(), SceneryObj.COUNTER_2792, 12)
                    rewardXP(player, Skills.THIEVING, 6.5)
                }
            }
            return@on true
        }
        on(Items.ROCK_CAKE_2379, IntType.ITEM, "eat") { player, node ->
            if (!removeItem(player, node as Item)) return@on true
            sendMessage(player, "You feel strangely heavier...")
            impact(player, minOf(4, maxOf(1, player.skills.lifepoints / 2)))
            sendPlayerDialogue(player, "Ow! I nearly broke a tooth!", FacialExpression.AMAZED)
            return@on true
        }
        on(Items.CAVE_NIGHTSHADE_2398, IntType.ITEM, "eat") { player, node ->
            if (!removeItem(player, node as Item)) return@on true
            sendMessage(player, "You eat the nightshade...")
            sendMessage(player, "The nightshade was highly poisonous.")
            impact(player, minOf(15, maxOf(1, player.skills.lifepoints - 1)))
            sendPlayerDialogue(player, "Ahhhh! What have I done!", FacialExpression.ANGRY)
            return@on true
        }

        on(SceneryObj.CHEST_2826, IntType.SCENERY, "open") { player, node ->
            replaceScenery(node.asScenery(), SceneryObj.OPEN_CHEST_378, 300)
            sendMessage(player, "Ahh! There is a spider inside.")
            sendMessage(player, "Someone's idea of a joke...")
            val spider = core.game.node.entity.npc.NPC.create(NPCs.POISON_SPIDER_134, player.location)
            spider.isRespawn = false
            spider.init()
            spider.attack(player)
            return@on true
        }

        on(SceneryObj.GAP_2830, IntType.SCENERY, "jump-over") { player, _ ->
            if (getStatLevel(player, Skills.AGILITY) < 25) {
                sendMessage(player, "You need an Agility level of 25 to attempt this jump.")
                return@on true
            }
            val guard = findLocalNPC(player, BRIDGE_GUARD)
            if (guard != null) DialogueLabeller.open(player, BridgeGuardDialogue(), guard) else jumpBridge(player)
            return@on true
        }
        on(SceneryObj.GAP_2831, IntType.SCENERY, "jump-over") { player, _ ->
            teleport(player, BACK_OVER_BRIDGE)
            sendPlayerDialogue(player, "I'm glad that was easier on the way back!", FacialExpression.HAPPY)
            return@on true
        }
    }

    private fun defineCaves() {
        for (cave in CAVES) {
            on(cave.entrance, IntType.SCENERY, "enter") { player, _ ->
                when {
                    !inInventory(player, Items.SKAVID_MAP_2376) -> sendMessage(player, "There's no way I can find my way through without a map of some kind.")
                    // 2004 dropped you in a dark cave to hunt for a rope; that rope has no option in this cache, so the cave stays shut
                    !LightSource.hasActiveLightSource(player) -> sendMessage(player, "It is pitch dark in there. You will need a lit light source to go in.")
                    else -> {
                        sendMessage(player, "You enter the cave...")
                        teleport(player, cave.inside)
                    }
                }
                return@on true
            }
            on(cave.exit, IntType.SCENERY, "leave") { player, _ ->
                teleport(player, cave.outside)
                return@on true
            }
        }
        on(SceneryObj.ROCK_2835, IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "You search the rock.")
            sendMessage(player, "There's nothing here.")
            return@on true
        }
        on(SceneryObj.HOLE_2823, IntType.SCENERY, "climb-down") { player, _ ->
            sendMessage(player, "You enter the tunnel.")
            sendMessage(player, "So that's how the skavids are getting into Yanille!")
            teleport(player, YANILLE_HOLE)
            rewardXP(player, Skills.AGILITY, 4.0)
            return@on true
        }
    }

    private fun defineEnclave() {
        on(SceneryObj.CAVE_ENTRANCE_2804, IntType.SCENERY, "enter") { player, _ ->
            val guard = findLocalNPC(player, NPCs.ENCLAVE_GUARD_870)
            if (guard != null) {
                sendNPCDialogue(player, NPCs.ENCLAVE_GUARD_870, "No you don't!", FacialExpression.ANGRY)
                guard.attack(player)
            } else sendMessage(player, "The enclave is guarded.")
            return@on true
        }
        // the enclave's Cave Exit (32494) shares its id with Ungadulu's cave: LegendsCaves owns the listener and calls [enclaveExit]

        val shamans = SHAMANS + SHAMANS_SHOWN
        fun indexOf(id: Int) = maxOf(SHAMANS.indexOf(id), SHAMANS_SHOWN.indexOf(id))
        on(shamans, IntType.NPC, "talk-to") { player, _ ->
            sendMessage(player, "A magic blast comes from the shaman.")
            sendMessage(player, "You are badly injured by the blast.")
            impact(player, minOf(20, maxOf(1, player.skills.lifepoints - 1)))
            sendNPCDialogue(player, SHAMANS_SHOWN[0], "Grr! How dare you talk to us. We will destroy you!", FacialExpression.ANGRY)
            return@on true
        }
        onUseWith(IntType.NPC, Items.MAGIC_OGRE_POTION_2395, *shamans) { player, _, with ->
            dissolveShaman(player, indexOf(with.id))
            return@onUseWith true
        }
        onUseWith(IntType.NPC, OGRE_POTION, *shamans) { player, _, _ ->
            sendMessage(player, "There is a small flash...")
            sendMessage(player, "...but the potion was ineffective.")
            sendPlayerDialogue(player, "Oh no! I better go back to the wizards about this!", FacialExpression.AMAZED)
            return@onUseWith true
        }

        on(SceneryObj.ROCK_OF_DALGROTH_2816, IntType.SCENERY, "prospect") { player, _ ->
            sendMessage(player, "You examine the rock for ores...")
            queueScript(player, 3) {
                sendMessage(player, "The rock contains a crystal!")
                return@queueScript stopExecuting(player)
            }
            return@on true
        }
        on(SceneryObj.ROCK_OF_DALGROTH_2816, IntType.SCENERY, "mine") { player, _ ->
            val pickaxe = SkillingTool.getPickaxe(player)
            when {
                Watchtower.shamansKilled(player) < 6 || Watchtower.stage(player) >= FOUND_ALL_CRYSTALS ->
                    sendPlayerDialogue(player, "I can't touch it... Perhaps it is linked with the shamans in some strange way?", FacialExpression.THINKING)
                inInventory(player, CRYSTAL_ROCK) -> sendPlayerDialogue(player, "I already have this crystal. There is no benefit to getting another.", FacialExpression.THINKING)
                hasAnItem(player, CRYSTAL_ROCK).exists() -> sendPlayerDialogue(player, "I already have this crystal in the bank.", FacialExpression.THINKING)
                getStatLevel(player, Skills.MINING) < 40 -> sendMessage(player, "You need at least level 40 Mining to mine this rock.")
                pickaxe == null -> sendMessage(player, "You do not have a pickaxe that you can use with your current Mining level.")
                else -> {
                    animate(player, pickaxe.animation)
                    sendMessage(player, "You swing your pick at the rock...")
                    lock(player, 3)
                    queueScript(player, 3) {
                        resetAnimator(player)
                        sendMessage(player, "A crack appears in the rock and you prize a crystal out.")
                        addItemOrDrop(player, CRYSTAL_ROCK)
                        setVarbit(player, VARBIT_ROCK_MINED, 1, true)
                        return@queueScript stopExecuting(player)
                    }
                }
            }
            return@on true
        }
        on(Items.SHAMAN_ROBE_2397, IntType.ITEM, "search") { player, _ ->
            sendMessage(player, "You search the robe.")
            when {
                Watchtower.shamansKilled(player) < 6 || Watchtower.stage(player) >= FOUND_ALL_CRYSTALS || inInventory(player, CRYSTAL_SHAMAN) -> sendMessage(player, "You find nothing.")
                hasAnItem(player, CRYSTAL_SHAMAN).exists() -> sendPlayerDialogue(player, "I already have this in my bank.")
                else -> {
                    sendMessage(player, "You find a crystal wrapped in the folds of the material.")
                    addItemOrDrop(player, CRYSTAL_SHAMAN)
                }
            }
            return@on true
        }
    }

    private fun definePotion() {
        // jangerberries on a guam potion is the potion mixer's pair (every unfinished potion with every secondary), so it
        // reaches here through PotionMixingListener; water is ours
        onUseWith(IntType.ITEM, Items.JANGERBERRIES_247, Items.VIAL_OF_WATER_227) { player, _, _ ->
            jangerMix(player, true)
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.GROUND_BAT_BONES_2391, GUAM_JANGER_VIAL) { player, _, _ ->
            if (!canMix(player)) return@onUseWith true
            if (removeItem(player, Items.GROUND_BAT_BONES_2391) && removeItem(player, GUAM_JANGER_VIAL)) {
                addItemOrDrop(player, OGRE_POTION)
                rewardXP(player, Skills.HERBLORE, 10.0)
                sendMessage(player, "You mix the ground bones into the liquid.")
                sendMessage(player, "You produce a strong potion.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.BAT_BONES_530, GUAM_JANGER_VIAL) { player, _, _ ->
            sendMessage(player, "The bat bones are too bulky to fit into the vial.")
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.GROUND_BAT_BONES_2391, Items.VIAL_OF_WATER_227) { player, _, _ ->
            if (!canMix(player)) return@onUseWith true
            if (removeItem(player, Items.GROUND_BAT_BONES_2391) && removeItem(player, Items.VIAL_OF_WATER_227)) {
                addItemOrDrop(player, Items.VIAL_229)
                sendPlayerDialogue(player, "Oh dear, the mixture has evaporated.", FacialExpression.SAD)
            }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.GROUND_BAT_BONES_2391, Items.GUAM_POTIONUNF_91, JANGER_VIAL) { player, used, with ->
            if (!canMix(player)) return@onUseWith true
            explode(player, Items.GROUND_BAT_BONES_2391, if (used.id == Items.GROUND_BAT_BONES_2391) with.id else used.id, "You mix the ground bones into the liquid.")
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.CLEAN_GUAM_249, JANGER_VIAL) { player, _, _ ->
            if (!canMix(player)) return@onUseWith true
            explode(player, Items.CLEAN_GUAM_249, JANGER_VIAL, "You mix the guam leaf into the liquid.")
            return@onUseWith true
        }
    }

    private fun definePeople() {
        on(NPCs.WATCHTOWER_WIZARD_872, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, WatchtowerWizardDialogue(), node as NPC)
            return@on true
        }
        val shown = intArrayOf(Items.OGRE_RELIC_2372, *CRYSTALS, Items.RELIC_PART_1_2373, Items.RELIC_PART_2_2374, Items.RELIC_PART_3_2375,
            Items.SKAVID_MAP_2376, JANGER_VIAL, GUAM_JANGER_VIAL, OGRE_POTION, Items.MAGIC_OGRE_POTION_2395, Items.VIAL_OF_WATER_227)
        onUseWith(IntType.NPC, shown, NPCs.WATCHTOWER_WIZARD_872) { player, used, with ->
            DialogueLabeller.open(player, WatchtowerWizardItemDialogue(used.id), with as NPC)
            return@onUseWith true
        }
        val evidence = intArrayOf(Items.FINGERNAILS_2384, Items.OLD_ROBE_2385, Items.UNUSUAL_ARMOUR_2386, Items.DAMAGED_DAGGER_2387, Items.TATTERED_EYE_PATCH_2388)
        onUseWith(IntType.NPC, evidence, NPCs.WATCHTOWER_WIZARD_872) { player, _, with ->
            if (Watchtower.stage(player) != STARTED) sendMessage(player, "The wizard has no more need for evidence.")
            else DialogueLabeller.open(player, WatchtowerWizardDialogue(), with as NPC)
            return@onUseWith true
        }

        on(NPCs.OG_853, IntType.NPC, "talk-to") { player, node ->
            val stage = Watchtower.stage(player)
            if (stage < GIVEN_FINGERNAILS || stage >= MADE_RELIC) sendMessage(player, "He's busy; try him another time.")
            else DialogueLabeller.open(player, OgDialogue(), node as NPC)
            return@on true
        }
        onUseWith(IntType.NPC, Items.TOBANS_GOLD_2393, NPCs.OG_853) { player, _, with ->
            if (Watchtower.count(player, ATTR_OG) == 1) DialogueLabeller.open(player, OgDialogue(), with as NPC) else sendMessage(player, "Nothing interesting happens.")
            return@onUseWith true
        }
        on(NPCs.GREW_854, IntType.NPC, "talk-to") { player, node ->
            val stage = Watchtower.stage(player)
            when {
                stage >= COMPLETE -> sendMessage(player, "The ogre is not interested in you anymore.")
                stage < GIVEN_FINGERNAILS -> sendMessage(player, "The ogre has nothing to say to you at the moment.")
                else -> DialogueLabeller.open(player, GrewDialogue(), node as NPC)
            }
            return@on true
        }
        onUseWith(IntType.NPC, Items.OGRE_TOOTH_2377, NPCs.GREW_854) { player, _, with ->
            if (Watchtower.count(player, ATTR_GREW) == 1) DialogueLabeller.open(player, GrewDialogue(), with as NPC)
            return@onUseWith true
        }
        on(NPCs.TOBAN_855, IntType.NPC, "talk-to") { player, node ->
            val stage = Watchtower.stage(player)
            when {
                stage >= MADE_RELIC -> sendMessage(player, "The ogre is not interested in you anymore.")
                stage < GIVEN_FINGERNAILS -> sendMessage(player, "He is busy at the moment.")
                else -> DialogueLabeller.open(player, TobanDialogue(), node as NPC)
            }
            return@on true
        }
        onUseWith(IntType.NPC, Items.DRAGON_BONES_536, NPCs.TOBAN_855) { player, _, with ->
            if (Watchtower.count(player, ATTR_TOBAN) == 1) DialogueLabeller.open(player, TobanDialogue(), with as NPC) else sendMessage(player, "Nothing interesting happens.")
            return@onUseWith true
        }
        on(NPCs.GORAD_856, IntType.NPC, "talk-to") { player, node ->
            if (Watchtower.stage(player) < GIVEN_FINGERNAILS) sendMessage(player, "Gorad is busy; try again later.")
            else DialogueLabeller.open(player, GoradDialogue(), node as NPC)
            return@on true
        }

        on(GOLD_GUARD, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, GoldGuardDialogue(), node as NPC)
            return@on true
        }
        onUseWith(IntType.NPC, Items.GOLD_BAR_2357, GOLD_GUARD) { player, _, with ->
            DialogueLabeller.open(player, GoldGuardDialogue(), with as NPC)
            return@onUseWith true
        }
        on(RELIC_GUARD, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, RelicGuardDialogue(), node as NPC)
            return@on true
        }
        onUseWith(IntType.NPC, intArrayOf(Items.OGRE_RELIC_2372, Items.RELIC_PART_1_2373, Items.RELIC_PART_2_2374, Items.RELIC_PART_3_2375), RELIC_GUARD) { player, used, with ->
            DialogueLabeller.open(player, RelicGuardDialogue(used.id), with as NPC)
            return@onUseWith true
        }
        on(BATTLEMENT_GUARD, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, BattlementGuardDialogue(), node as NPC)
            return@on true
        }
        onUseAnyWith(IntType.NPC, BATTLEMENT_GUARD) { player, used, with ->
            DialogueLabeller.open(player, BattlementGuardDialogue(used.id), with as NPC)
            return@onUseAnyWith true
        }
        on(BRIDGE_GUARD, IntType.NPC, "talk-to") { player, _ ->
            sendNPCDialogue(player, BRIDGE_GUARD, "What do you want, small thing? Leave us alone!", FacialExpression.ANGRY)
            return@on true
        }
        on(NPCs.CITY_GUARD_862, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, CityGuardDialogue(), node as NPC)
            return@on true
        }
        onUseWith(IntType.NPC, Items.DEATH_RUNE_560, NPCs.CITY_GUARD_862) { player, _, with ->
            if (Watchtower.stage(player) in GIVEN_RELIC..GIVEN_RIDDLE) DialogueLabeller.open(player, CityGuardDialogue(true), with as NPC)
            else sendMessage(player, "The guard is not listening to you.")
            return@onUseWith true
        }

        on(NPCs.SCARED_SKAVID_863, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, ScaredSkavidDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.MAD_SKAVID_864, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, MadSkavidDialogue(), node as NPC)
            return@on true
        }
        val skavids = mapOf(
            NPCs.SKAVID_865 to { SkavidDialogue("Cur bidith...", "Ig", "Bidith ig!", "Ig! Bidith ig!", ATTR_IG) },
            NPCs.SKAVID_866 to { SkavidDialogue("Gor cur...", "Ar", "Ar cur!", "Ar, Ar cur!", ATTR_AR) },
            NPCs.SKAVID_867 to { SkavidDialogue("Bidith tanath...", "Cur", "Cur tanath!", "Cur, cur tanath!", ATTR_CUR) },
            NPCs.SKAVID_868 to { SkavidDialogue("Tanath gor...", "Nod", "Gor nod!", "Nod, Gor nod!", ATTR_NOD) },
        )
        for ((id, dialogue) in skavids) on(id, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, dialogue(), node as NPC)
            return@on true
        }

        on(NPCs.ENCLAVE_GUARD_870, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, EnclaveGuardDialogue(), node as NPC)
            return@on true
        }
        onUseWith(IntType.NPC, Items.CAVE_NIGHTSHADE_2398, NPCs.ENCLAVE_GUARD_870) { player, _, with ->
            DialogueLabeller.open(player, EnclaveGuardDialogue(true), with as NPC)
            return@onUseWith true
        }

        on(NPCs.OGRE_TRADER_873, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, OgreTraderDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.OGRE_MERCHANT_874, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, OgreMerchantDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.OGRE_TRADER_875, IntType.NPC, "talk-to", "trade") { player, node ->
            DialogueLabeller.open(player, HostileTraderDialogue("Arr, small thing wants my food, does it? I'll teach you to deal with ogres!"), node as NPC)
            return@on true
        }
        on(NPCs.OGRE_TRADER_876, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, HostileTraderDialogue("Grrr, little animal; I shall destroy you!"), node as NPC)
            return@on true
        }
        on(NPCs.OGRE_TRADER_876, IntType.NPC, "trade") { player, node ->
            DialogueLabeller.open(player, HostileTraderDialogue("Trade with me? Who do you think you are?"), node as NPC)
            return@on true
        }
        on(NPCs.TOWER_GUARD_877, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, TowerGuardDialogue(), node as NPC)
            return@on true
        }
    }
}

/** Gorad fights only someone Grew has sent for his tooth, and loses one when he falls. */
class GoradBehavior : NPCBehavior(NPCs.GORAD_856) {
    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        val player = attacker as? Player ?: return false
        if (Watchtower.stage(player) >= COMPLETE) return true
        val sent = Watchtower.count(player, ATTR_GREW) == 1
        if (sent && !inInventory(player, Items.OGRE_TOOTH_2377)) return true
        if (shouldSendMessage) sendMessage(player, if (sent) "You have already got his tooth." else "You don't need to fight him now.")
        return false
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = killer as? Player ?: return
        if (Watchtower.count(player, ATTR_GREW) != 1 || hasAnItem(player, Items.OGRE_TOOTH_2377).exists()) return
        sendMessage(player, "Gorad has gone.")
        addItemOrDrop(player, Items.OGRE_TOOTH_2377)
        sendItemDialogue(player, Items.OGRE_TOOTH_2377, "He's dropped a tooth; I'll keep that!")
    }
}

/** Weapons do nothing to the ogre shamans; only the magic ogre potion does. */
class OgreShamanBehavior : NPCBehavior(5175, 5180, 5183, 5186, 5189, 5192) {
    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (shouldSendMessage && attacker is Player) sendMessage(attacker, "Your primitive weapons are no match for the shamans' superior magics.")
        return false
    }
}
