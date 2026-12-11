package content.quest.eadgarsruse

import content.data.Quests
import content.skill.cooking.CookingRewrite
import content.quest.eadgarsruse.EadgarsRuse.Companion.ATTR_PETE_CHUNKS
import content.quest.eadgarsruse.EadgarsRuse.Companion.ATTR_PETE_VODKA
import content.quest.eadgarsruse.EadgarsRuse.Companion.COMPLETE
import content.quest.eadgarsruse.EadgarsRuse.Companion.EXPLAINED_PLAN
import content.quest.eadgarsruse.EadgarsRuse.Companion.GOT_BURNT_MEAT
import content.quest.eadgarsruse.EadgarsRuse.Companion.HID_PARROT
import content.quest.eadgarsruse.EadgarsRuse.Companion.NEEDS_PARROT_BACK
import content.quest.eadgarsruse.EadgarsRuse.Companion.NEEDS_POTION
import content.quest.eadgarsruse.EadgarsRuse.Companion.UNLOCKED_STOREROOM
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.QueueStrength
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery as SceneryObj

/**
 * Eadgar's Ruse's objects and items, translated from the 2004 script: alco-chunks and the aviary hatch, the prison
 * rack, troll thistle (picked, dried, ground, mixed), the kitchen drawers, the storeroom door, its patrolling guards
 * and the goutweed crate. The talk-to listeners for the quest's people are here too; their lines are in
 * [EadgarsRuseDialogues.kt].
 */
class EadgarsRuseListeners : InteractionListener, StartupListener {

    companion object {
        /** Region 44_157, the Troll Stronghold's lowest floor: the storeroom's 2004 coordinates are offsets from here. */
        private const val BASE_X = 2816
        private const val BASE_Y = 10048
        const val STRONGHOLD_REGION = 44 shl 8 or 157

        /** Where a knocked-out intruder wakes: just inside the storeroom door. */
        val KO_SPOT: Location = Location.create(2865, 10088, 0)
        val SLEEPING_GUARD_TILE: Location = Location.create(2857, 10075, 0)
        val PRISON_RACK: Location = Location.create(2828, 10096, 0)
        const val AVIARY_HATCH = 4043

        /** The five places troll thistle grows on top of Trollheim. */
        val THISTLE_SPOTS = arrayOf(Location.create(2883, 3670, 0), Location.create(2887, 3675, 0), Location.create(2891, 3676, 0), Location.create(2892, 3686, 0), Location.create(2902, 3674, 0))

        val LIQUORS = intArrayOf(Items.VODKA_2015, Items.GIN_2019, Items.BRANDY_2021, Items.WHISKY_2017)

        const val ATTR_ROUTE = "eadgar:route"
        const val ATTR_LEG = "eadgar:leg"
        const val ATTR_IDLE = "eadgar:idle"
        const val ATTR_KO = "eadgar:knocked-out"

        /** The eight storeroom guards' patrols (NPCs 1142 to 1149 in order), as 2004's region offsets. */
        val PATROLS: Array<Array<IntArray>> = arrayOf(
            arrayOf(intArrayOf(34, 44), intArrayOf(43, 44), intArrayOf(43, 41), intArrayOf(34, 41)),
            arrayOf(intArrayOf(34, 41), intArrayOf(34, 38), intArrayOf(39, 38), intArrayOf(39, 41)),
            arrayOf(intArrayOf(39, 41), intArrayOf(39, 38), intArrayOf(43, 38), intArrayOf(43, 41)),
            arrayOf(intArrayOf(34, 38), intArrayOf(38, 38), intArrayOf(38, 34), intArrayOf(36, 34), intArrayOf(36, 30), intArrayOf(34, 30)),
            arrayOf(intArrayOf(45, 32), intArrayOf(47, 32), intArrayOf(44, 29), intArrayOf(45, 29), intArrayOf(48, 32), intArrayOf(48, 37), intArrayOf(45, 37)),
            arrayOf(intArrayOf(39, 34), intArrayOf(36, 34), intArrayOf(36, 30), intArrayOf(34, 30), intArrayOf(34, 27), intArrayOf(37, 27), intArrayOf(37, 29), intArrayOf(39, 29)),
            arrayOf(intArrayOf(42, 28), intArrayOf(42, 34), intArrayOf(39, 34), intArrayOf(39, 28)),
            arrayOf(intArrayOf(48, 37), intArrayOf(48, 32), intArrayOf(45, 29), intArrayOf(44, 29), intArrayOf(47, 32), intArrayOf(45, 32), intArrayOf(45, 37))
        )

        fun patrol(index: Int): Array<Location> = PATROLS[index].map { Location.create(BASE_X + it[0], BASE_Y + it[1], 0) }.toTypedArray()

        fun onStrongholdFloor(player: Player) = player.location.regionId == STRONGHOLD_REGION && player.location.z == 0

        /**
         * A storeroom guard has seen the player: a thrown club, 0 to 6 damage, and they wake by the door two ticks
         * later. Anything they picked up stays with them.
         */
        fun knockOut(player: Player, guard: NPC, cry: String, closeChat: Boolean = true) {
            if (getAttribute(player, ATTR_KO, 0) > getWorldTicks()) return
            setAttribute(player, ATTR_KO, getWorldTicks() + 5)
            if (closeChat) closeDialogue(player)
            sendChat(guard, cry)
            face(guard, player.location)
            lock(player, 3)
            queueScript(player, 2, QueueStrength.SOFT) { _ ->
                if (onStrongholdFloor(player)) {
                    teleport(player, KO_SPOT)
                    impact(player, RandomFunction.random(7))
                }
                return@queueScript stopExecuting(player)
            }
        }

        /** The goutweed crate: one goutweed a search, and the guard sleeping beside it wakes every time. */
        fun searchGoutweedCrate(player: Player) {
            if (getAttribute(player, ATTR_KO, 0) > getWorldTicks()) return
            addItemOrDrop(player, Items.GOUTWEED_3261)
            sendItemDialogue(player, Items.GOUTWEED_3261, "You've found some goutweed!")
            player.questRepository.syncronizeTab(player)
            val guard = findLocalNPC(player, NPCs.GUARD_1150) ?: return
            knockOut(player, guard, "Hm?", closeChat = false)
        }

        /** The storeroom door: free from its own tile (the way out); from outside it takes the key once, after Burntmeat has talked. */
        fun storeroomDoor(player: Player, door: core.game.node.scenery.Scenery) {
            val stage = EadgarsRuse.stage(player)
            when {
                player.location == door.location || stage >= UNLOCKED_STOREROOM -> handleAutowalkDoor(player, door)
                stage == GOT_BURNT_MEAT && removeItem(player, Items.STOREROOM_KEY_3269) -> {
                    EadgarsRuse.setStage(player, UNLOCKED_STOREROOM)
                    sendMessage(player, "You unlock the door.")
                    handleAutowalkDoor(player, door)
                }
                else -> sendMessage(player, "You need to find the right key to open this door.")
            }
        }

        /** Pineapple chunks in strong liquor: only once Parroty Pete has said what happened to the parrots and what they like. */
        fun makeAlcoChunks(player: Player, liquor: Int) {
            when {
                EadgarsRuse.stage(player) >= COMPLETE || EadgarsRuse.owns(player, Items.DRUNK_PARROT_3266) -> sendMessage(player, "You don't need to make any more.")
                !getAttribute(player, ATTR_PETE_VODKA, false) || !getAttribute(player, ATTR_PETE_CHUNKS, false) -> sendMessage(player, "Why would you want to do that?")
                removeItem(player, Items.PINEAPPLE_CHUNKS_2116) && removeItem(player, liquor) -> addItemOrDrop(player, Items.ALCO_CHUNKS_3270)
            }
        }

        fun catchParrot(player: Player) {
            if (EadgarsRuse.owns(player, Items.DRUNK_PARROT_3266)) {
                sendMessage(player, "You've already caught one.")
                return
            }
            if (EadgarsRuse.stage(player) >= EXPLAINED_PLAN) {
                // from here on a lost parrot flies to Eadgar, who hands it back
                sendPlayerDialogue(player, "The parrott flew off, I wonder where it went? Silly thing prefered Eadgar to me!", FacialExpression.THINKING)
                sendMessage(player, "The parrott flew off, you need to find it again.")
                return
            }
            if (!removeItem(player, Items.ALCO_CHUNKS_3270)) return
            addItemOrDrop(player, Items.DRUNK_PARROT_3266)
            val pete = findLocalNPC(player, NPCs.PARROTY_PETE_1216)?.takeIf { it.location.withinDistance(player.location, 14) }
            if (pete != null) DialogueLabeller.open(player, CatchParrotDialogue(true), pete)
            else openDialogue(player, CatchParrotDialogue(false), NPC(NPCs.PARROT_4535))
        }

        fun hideParrot(player: Player) {
            if (EadgarsRuse.stage(player) == EXPLAINED_PLAN && removeItem(player, Items.DRUNK_PARROT_3266)) {
                EadgarsRuse.setStage(player, HID_PARROT)
                sendMessage(player, "You hide the parrot under the torture rack.")
            } else {
                sendMessage(player, "Why would you want to do that?")
            }
        }

        fun searchRack(player: Player, rack: Location) {
            val stage = EadgarsRuse.stage(player)
            when {
                rack != PRISON_RACK -> sendDialogue(player, "You look under the rack but find nothing.")
                stage == HID_PARROT -> openDialogue(player, RackParrotDialogue(false), NPC(NPCs.PARROT_4535))
                stage == NEEDS_PARROT_BACK -> openDialogue(player, RackParrotDialogue(true), NPC(NPCs.PARROT_4535))
                else -> sendDialogue(player, "You look under the rack but find nothing.")
            }
        }

        /** Ground thistle into a ranarr potion: the troll truth potion, only while Eadgar is waiting for it. */
        fun mixTrollPotion(player: Player) {
            val stage = EadgarsRuse.stage(player)
            when {
                stage >= COMPLETE -> sendMessage(player, "You don't need to make any more.")
                stage != NEEDS_POTION -> sendPlayerDialogue(player, "Hmmm...perhaps I shouldn't try and mix these together. It might have unpredictable results...", FacialExpression.THINKING)
                getDynLevel(player, Skills.HERBLORE) < 31 -> sendDialogue(player, "You need level 31 Herblore to make this potion.")
                removeItem(player, Items.GROUND_THISTLE_3264) && removeItem(player, Items.RANARR_POTIONUNF_99) -> {
                    animate(player, 363)
                    addItemOrDrop(player, Items.TROLL_POTION_3265)
                    rewardXP(player, Skills.HERBLORE, 77.5)
                    sendMessage(player, "You add the ground Troll Thistle to the potion.")
                    player.questRepository.syncronizeTab(player)
                }
            }
        }
    }

    /** The eight patrolling guards; their spawns are here, not in npc_spawns.json, because each needs its route. */
    override fun startup() {
        for (i in PATROLS.indices) {
            val route = patrol(i)
            val guard = core.game.node.entity.npc.NPC.create(NPCs.GUARD_1142 + i, route[0])
            guard.isWalks = false
            guard.walkRadius = 20
            setAttribute(guard, ATTR_ROUTE, route)
            guard.init()
        }
    }

    override fun defineListeners() {
        // Alco-chunks and the aviary hatch at Ardougne Zoo
        onUseWith(IntType.ITEM, Items.PINEAPPLE_CHUNKS_2116, *LIQUORS) { player, used, with ->
            makeAlcoChunks(player, if (used.id == Items.PINEAPPLE_CHUNKS_2116) with.id else used.id)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, Items.ALCO_CHUNKS_3270, AVIARY_HATCH) { player, _, _ ->
            catchParrot(player)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, Items.PINEAPPLE_CHUNKS_2116, AVIARY_HATCH) { player, _, _ ->
            if (removeItem(player, Items.PINEAPPLE_CHUNKS_2116)) {
                sendDialogue(player, "You manage to attract a parrot, but it flies away when you try to catch it.")
                sendMessage(player, "I need some way to slow it down...")
            }
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, LIQUORS, AVIARY_HATCH) { player, _, _ ->
            sendPlayerDialogue(player, "They won't drink it straight from the bottle...")
            return@onUseWith true
        }
        on(Items.DRUNK_PARROT_3266, IntType.ITEM, "drop") { player, node ->
            if (removeItem(player, node.asItem())) sendMessage(player, "You release the parrot, and it flies away.")
            return@on true
        }

        // The rack in the troll prison
        on(SceneryObj.RACK_3821, IntType.SCENERY, "search") { player, node ->
            searchRack(player, node.location)
            return@on true
        }
        onUseWith(IntType.SCENERY, Items.DRUNK_PARROT_3266, SceneryObj.RACK_3821) { player, _, with ->
            if (with.location == PRISON_RACK) hideParrot(player) else sendMessage(player, "Why would you want to do that?")
            return@onUseWith true
        }

        // Troll thistle: picked on Trollheim (it grows back somewhere else), dried over a fire, ground, mixed
        on(NPCs.THISTLE_1214, IntType.NPC, "pick") { player, node ->
            sendMessage(player, "You pick the Troll Thistle.")
            addItemOrDrop(player, Items.TROLL_THISTLE_3262)
            val npc = node as NPC
            val spots = THISTLE_SPOTS.filter { it != npc.location }
            teleport(npc, spots[RandomFunction.random(spots.size)])
            return@on true
        }
        onUseWith(IntType.SCENERY, Items.TROLL_THISTLE_3262, *CookingRewrite.COOKING_OBJs.distinct().toIntArray()) { player, used, _ ->
            if (removeItem(player, used.asItem())) {
                animate(player, 897)
                addItemOrDrop(player, Items.DRIED_THISTLE_3263)
                sendMessage(player, "You dry the troll thistle over the fire.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.PESTLE_AND_MORTAR_233, Items.DRIED_THISTLE_3263) { player, _, _ ->
            if (removeItem(player, Items.DRIED_THISTLE_3263)) {
                animate(player, 364)
                addItemOrDrop(player, Items.GROUND_THISTLE_3264)
                sendMessage(player, "You grind the Troll Thistle.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.RANARR_POTIONUNF_99, Items.TROLL_THISTLE_3262) { player, _, _ ->
            sendMessage(player, "I need to dry it over a fire first.")
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.RANARR_POTIONUNF_99, Items.DRIED_THISTLE_3263) { player, _, _ ->
            sendMessage(player, "It's too big to fit in the vial.")
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.RANARR_POTIONUNF_99, Items.GROUND_THISTLE_3264) { player, _, _ ->
            mixTrollPotion(player)
            return@onUseWith true
        }
        on(intArrayOf(Items.TROLL_THISTLE_3262, Items.DRIED_THISTLE_3263), IntType.ITEM, "drop") { player, node ->
            if (removeItem(player, node.asItem())) sendMessage(player, "The Troll Thistle withers away as soon as it hits the ground.")
            return@on true
        }

        // Burntmeat's kitchen drawers
        on(SceneryObj.KITCHEN_DRAWERS_3816, IntType.SCENERY, "open") { player, node ->
            animate(player, 536)
            replaceScenery(node.asScenery(), SceneryObj.KITCHEN_DRAWERS_3817, 300)
            return@on true
        }
        on(SceneryObj.KITCHEN_DRAWERS_3817, IntType.SCENERY, "close") { player, node ->
            animate(player, 535)
            replaceScenery(node.asScenery(), SceneryObj.KITCHEN_DRAWERS_3816, -1)
            return@on true
        }
        on(SceneryObj.KITCHEN_DRAWERS_3817, IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "You search the drawers...")
            when {
                EadgarsRuse.stage(player) != GOT_BURNT_MEAT || EadgarsRuse.owns(player, Items.STOREROOM_KEY_3269) -> sendMessage(player, "You don't find anything.")
                freeSlots(player) == 0 -> sendMessage(player, "You open the fake bottom of the drawer and see a key, but don't have space to take it.")
                else -> {
                    sendMessage(player, "You open the fake bottom of the drawer and find the storeroom key.")
                    addItem(player, Items.STOREROOM_KEY_3269)
                }
            }
            return@on true
        }

        // The storeroom
        on(SceneryObj.STOREROOM_DOOR_3810, IntType.SCENERY, "open") { player, node ->
            storeroomDoor(player, node.asScenery())
            return@on true
        }
        on(SceneryObj.GOUTWEED_CRATE_3822, IntType.SCENERY, "search") { player, _ ->
            searchGoutweedCrate(player)
            return@on true
        }

        // People. Sanfew keeps his Druidic Ritual dialogue until that quest is done.
        on(NPCs.SANFEW_454, IntType.NPC, "talk-to") { player, node ->
            // academy: One Small Favour's dwarf initiate comes first when that quest has business with Sanfew
            if (content.quest.onesmallfavour.FavourListeners.intercept(player, node as NPC) { p, n ->
                    runTask(p, 1) { if (isQuestComplete(p, Quests.DRUIDIC_RITUAL)) DialogueLabeller.open(p, SanfewEadgarDialogue(), n) else p.dialogueInterpreter.open(n.id, n) }
                }) return@on true
            if (isQuestComplete(player, Quests.DRUIDIC_RITUAL)) DialogueLabeller.open(player, SanfewEadgarDialogue(), node as NPC)
            else player.dialogueInterpreter.open(node.id, node)
            return@on true
        }
        on(NPCs.EADGAR_1113, IntType.NPC, "talk-to") { player, node ->
            // the same Eadgar stands in his cell in the troll prison and at home in his cave
            if (node.location.regionId == STRONGHOLD_REGION) openDialogue(player, EadgarCellDialogue(), node as NPC)
            else DialogueLabeller.open(player, EadgarDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.BURNTMEAT_1151, IntType.NPC, "talk-to") { player, node ->
            if (content.quest.myarm.MyArmsBigAdventure.answerBurntmeat(player, node as NPC)) return@on true // academy: My Arm's Big Adventure, once Eadgar's Ruse is done
            DialogueLabeller.open(player, BurntmeatDialogue(), node as NPC)
            return@on true
        }
        onUseWith(IntType.NPC, Items.FAKE_MAN_3268, NPCs.BURNTMEAT_1151) { player, _, with ->
            DialogueLabeller.open(player, BurntmeatDialogue(), with as NPC)
            return@onUseWith true
        }
        on(NPCs.PARROTY_PETE_1216, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, ParrotyPeteDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.TEGID_1213, IntType.NPC, "talk-to") { player, node ->
            // Mourning's End Part I: with a bloodied mourner top and no soap, the talk is about his soap
            if (content.quest.mourningsendparti.MourningsEndListeners.wantsSoap(player))
                DialogueLabeller.open(player, content.quest.mourningsendparti.TegidSoapDialogue(), node as NPC)
            else DialogueLabeller.open(player, TegidDialogue(), node as NPC)
            return@on true
        }
    }
}

/**
 * A patrolling storeroom guard walks its route leg by leg and knocks out any player on its own tile or on the one or
 * two tiles ahead of it, as the 2004 script's timer does.
 */
class StoreroomGuardBehavior : NPCBehavior(*IntArray(8) { NPCs.GUARD_1142 + it }) {
    override fun tick(self: NPC): Boolean {
        val route = getAttribute<Array<Location>?>(self, EadgarsRuseListeners.ATTR_ROUTE, null) ?: return true
        var leg = getAttribute(self, EadgarsRuseListeners.ATTR_LEG, 1) % route.size
        var idle = getAttribute(self, EadgarsRuseListeners.ATTR_IDLE, 0)
        if (self.location == route[leg] || idle >= 3) {
            leg = (leg + 1) % route.size
            idle = 0
            setAttribute(self, EadgarsRuseListeners.ATTR_LEG, leg)
        }
        if (self.walkingQueue.isMoving) {
            idle = 0
        } else {
            forceWalk(self, route[leg], "dumb")
            idle++
        }
        setAttribute(self, EadgarsRuseListeners.ATTR_IDLE, idle)

        val here = self.location
        val dest = route[leg]
        val dx = Integer.signum(dest.x - here.x)
        val dy = Integer.signum(dest.y - here.y)
        val seen = arrayOf(here, here.transform(dx, dy, 0), here.transform(dx * 2, dy * 2, 0))
        for (player in RegionManager.getLocalPlayers(here, 3)) {
            if (player.location in seen) EadgarsRuseListeners.knockOut(player, self, "!")
        }
        return true
    }
}
