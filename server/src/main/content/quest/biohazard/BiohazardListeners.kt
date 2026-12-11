package content.quest.biohazard

import content.data.Quests
import content.quest.biohazard.Biohazard.Companion.CLIMBED_LADDER
import content.quest.biohazard.Biohazard.Companion.FOUND_DISTILLATOR
import content.quest.biohazard.Biohazard.Companion.FOUND_SECRET
import content.quest.biohazard.Biohazard.Companion.GIVEN_DISTILLATOR
import content.quest.biohazard.Biohazard.Companion.POISONED_STEW
import content.quest.biohazard.Biohazard.Companion.RELEASED_PIGEONS
import content.quest.biohazard.Biohazard.Companion.SPOKEN_CHEMIST
import content.quest.biohazard.Biohazard.Companion.SPOKEN_JERICO
import content.quest.biohazard.Biohazard.Companion.USED_BIRDFEED
import content.skill.agility.AgilityHandler
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.global.action.DoorActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery as SceneryObj

/**
 * Biohazard's objects and items, translated from the 2004 script: Jerico's cupboard, the watchtower, the pigeon cage,
 * the rope ladder, the mourners' cauldron, headquarters door, caged room and crate, the Varrock gate search, Guidor's
 * bedroom door and the Combat Training Camp's gates. The talk-to listeners for the quest's people are here too; their
 * lines are in [BiohazardDialogues.kt].
 */
class BiohazardListeners : InteractionListener {

    companion object {
        /** Where Omart's ladder lands in West Ardougne, and Kilron's in the east. */
        val WEST_OF_WALL: Location = Location.create(2556, 3267, 0)
        val EAST_OF_WALL: Location = Location.create(2559, 3267, 0)

        /** Up the rope ladder and down the other side; the first crossing moves the quest on. */
        fun climbLadder(player: Player, dest: Location) {
            closeDialogue(player)
            lock(player, 4)
            sendMessage(player, "You climb up the rope ladder...")
            if (Biohazard.stage(player) == RELEASED_PIGEONS) Biohazard.setStage(player, CLIMBED_LADDER)
            queueScript(player, 3) {
                teleport(player, dest)
                sendMessage(player, "and drop down on the other side.")
                return@queueScript stopExecuting(player)
            }
        }

        /** The tile a door or gate would put the player on. */
        private fun across(player: Player, door: Scenery): Location = DoorActionHandler.getEndLocation(player, door)

        /**
         * The mourners' headquarters door (front at y 3320, back at y 3328). Leaving is always allowed. Going in: a
         * doctor is expected while the stew is poisoned. After the quest the door is the mourners' again: Mourning's End
         * Part I's outfit opens it (MourningsEndListeners.frontDoor, asked first by MournerHQDoors).
         */
        fun headquartersDoor(player: Player, door: Scenery) {
            val end = across(player, door)
            val leaving = if (door.location.y <= 3320) end.y < player.location.y else end.y > player.location.y
            val stage = Biohazard.stage(player)
            when {
                leaving -> handleAutowalkDoor(player, door)
                stage >= Biohazard.COMPLETE -> sendNPCDialogue(player, NPCs.MOURNER_357, "Who are you? Go away!", FacialExpression.ANNOYED)
                stage == POISONED_STEW || stage == FOUND_DISTILLATOR ->
                    if (Biohazard.wearingGown(player)) {
                        sendNPCDialogue(player, NPCs.MOURNER_357, "In you go doc.")
                        handleAutowalkDoor(player, door)
                    } else {
                        val guard = findLocalNPC(player, NPCs.MOURNER_357)
                        if (guard != null) DialogueLabeller.open(player, HeadquartersGuardDialogue(), guard)
                        else sendNPCDialogue(player, NPCs.MOURNER_357, "Stay away from there. Several mourners are ill with food poisoning, we're waiting for a doctor.")
                    }
                stage >= CLIMBED_LADDER -> sendDialogue(player, "The door is locked. You can hear the mourners eating... You need to distract them from their stew.")
                else -> sendNPCDialogue(player, NPCs.MOURNER_357, "Who are you? Go away!", FacialExpression.ANNOYED)
            }
        }

        /** Guidor's bedroom door in Varrock: his wife lets a priest in, once the chemist has sent you. */
        fun guidorDoor(player: Player, door: Scenery) {
            val entering = across(player, door).x > player.location.x
            when {
                !entering -> handleAutowalkDoor(player, door)
                Biohazard.stage(player) < SPOKEN_CHEMIST -> sendPlayerDialogue(player, "That's someone's bedroom. I'm not going in there without a reason.")
                Biohazard.dressedAsPriest(player) -> {
                    sendMessage(player, "Guidor's wife allows you to go in.")
                    handleAutowalkDoor(player, door)
                }
                else -> {
                    sendMessage(player, "Guidor's wife refuses to let you enter.")
                    openDialogue(player, NPCs.GUIDORS_WIFE_342, true, true)
                }
            }
        }
    }

    override fun defineListeners() {
        // Jerico's cupboard
        on(SceneryObj.CUPBOARD_2056, IntType.SCENERY, "open") { _, node ->
            replaceScenery(node.asScenery(), SceneryObj.CUPBOARD_2057, -1)
            return@on true
        }
        on(SceneryObj.CUPBOARD_2057, IntType.SCENERY, "close") { _, node ->
            replaceScenery(node.asScenery(), SceneryObj.CUPBOARD_2056, -1)
            return@on true
        }
        on(SceneryObj.CUPBOARD_2057, IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "The cupboard is full of birdfeed.")
            when {
                Biohazard.stage(player) < SPOKEN_JERICO -> sendPlayerDialogue(player, "I guess pigeons really love this stuff.")
                Biohazard.stage(player) >= USED_BIRDFEED || inInventory(player, Items.BIRD_FEED_422) -> sendPlayerDialogue(player, "I don't need any more birdfeed.")
                hasAnItem(player, Items.BIRD_FEED_422).exists() -> sendPlayerDialogue(player, "I shouldn't take any more of Jerico's birdfeed. I've already got enough in the bank.")
                !addItem(player, Items.BIRD_FEED_422) -> sendMessage(player, "You don't have room for any birdfeed.")
                else -> sendPlayerDialogue(player, "Mmm, birdfeed! Now what could I do with that?")
            }
            return@on true
        }

        // The watchtower by the West Ardougne gates
        // the fence's tiles are solid and its walls face the tower, so nothing outside reaches it by the usual rule:
        // stand on the tile outside it (south of the y 3301 run, east of the x 2563 run)
        setDest(IntType.SCENERY, intArrayOf(SceneryObj.WATCHTOWER_FENCE_2067), "investigate", "use") { _, node ->
            if (node.location.y == 3301) node.location.transform(0, -1, 0) else node.location.transform(1, 0, 0)
        }
        on(SceneryObj.WATCHTOWER_FENCE_2067, IntType.SCENERY, "investigate") { player, _ ->
            val mourner = findLocalNPC(player, NPCs.MOURNER_372)
            if (mourner != null) DialogueLabeller.open(player, WatchtowerMournerDialogue(), mourner)
            else sendNPCDialogue(player, NPCs.MOURNER_372, "Keep away civilian.")
            return@on true
        }
        onUseWith(IntType.SCENERY, Items.BIRD_FEED_422, SceneryObj.WATCHTOWER_FENCE_2067) { player, _, _ ->
            if (Biohazard.stage(player) != SPOKEN_JERICO || !removeItem(player, Items.BIRD_FEED_422)) {
                sendMessage(player, "Nothing interesting happens.")
                return@onUseWith true
            }
            sendMessage(player, "You throw a hand full of seeds onto the watch tower.")
            Biohazard.setStage(player, USED_BIRDFEED)
            queueScript(player, 2) {
                sendMessage(player, "The mourners do not seem to notice.")
                return@queueScript stopExecuting(player)
            }
            return@onUseWith true
        }
        on(Biohazard.PIGEONS, IntType.ITEM, "open") { player, _ ->
            // beside the watchtower, with the feed thrown
            if (Biohazard.stage(player) != USED_BIRDFEED || !inBorders(player, 2559, 3299, 2565, 3307)) {
                sendMessage(player, "You open the cage.")
                sendMessage(player, "The pigeons don't want to leave.")
                return@on true
            }
            if (removeItem(player, Biohazard.PIGEONS)) addItemOrDrop(player, Biohazard.EMPTY_CAGE)
            sendMessage(player, "The pigeons fly towards the watch tower.")
            Biohazard.setStage(player, RELEASED_PIGEONS)
            queueScript(player, 4) {
                sendMessage(player, "The mourners frantically try to scare them away.")
                return@queueScript stopExecuting(player)
            }
            return@on true
        }

        // The mourners' headquarters: the yard fence and the stew
        on(SceneryObj.FENCE_2068, IntType.SCENERY, "squeeze-through") { player, node ->
            sendMessage(player, "You squeeze through the fence.")
            // not forceWalk's "clip": on dev it left the player on the same tile, locked until the next login
            AgilityHandler.forceWalk(player, -1, player.location, across(player, node.asScenery()), Animation.create(3844), 5, 0.0, null)
            return@on true
        }
        onUseWith(IntType.SCENERY, Items.ROTTEN_APPLE_1984, SceneryObj.CAULDRON_2043) { player, _, _ ->
            if (!removeItem(player, Items.ROTTEN_APPLE_1984)) return@onUseWith true
            sendMessage(player, "You place the rotten apple in the pot...")
            lock(player, 3)
            queueScript(player, 3) {
                if (Biohazard.stage(player) == CLIMBED_LADDER) {
                    Biohazard.setStage(player, POISONED_STEW)
                    sendMessage(player, "and it quickly dissolves into the stew.")
                }
                sendMessage(player, "That wasn't very nice.")
                return@queueScript stopExecuting(player)
            }
            return@onUseWith true
        }

        // Upstairs: the caged room and the crate
        on(intArrayOf(SceneryObj.GATE_2058, SceneryObj.GATE_2060), IntType.SCENERY, "open") { player, node ->
            val entering = across(player, node.asScenery()).x > player.location.x
            if (entering && !inInventory(player, Biohazard.KEY)) {
                sendMessage(player, "The gate is locked.")
                sendMessage(player, "You need a key.")
            } else {
                handleAutowalkDoor(player, node.asScenery())
            }
            return@on true
        }
        onUseWith(IntType.SCENERY, Biohazard.KEY, SceneryObj.GATE_2058, SceneryObj.GATE_2060) { player, _, with ->
            sendMessage(player, "The key fits the gate.")
            handleAutowalkDoor(player, with.asScenery())
            return@onUseWith true
        }
        on(SceneryObj.CRATE_2064, IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "You search the crate.")
            if (Biohazard.stage(player) > FOUND_DISTILLATOR || hasAnItem(player, Items.DISTILLATOR_420).exists()) {
                sendMessage(player, "It's empty.")
            } else if (!addItem(player, Items.DISTILLATOR_420)) {
                sendMessage(player, "You don't have room for what is inside.")
            } else {
                if (Biohazard.stage(player) == POISONED_STEW) Biohazard.setStage(player, FOUND_DISTILLATOR)
                sendMessage(player, "and find Elena's distillator.")
            }
            return@on true
        }

        // The gate into Varrock's south-east quarter, where Guidor lives and the Dancing Donkey stands: the guard takes
        // any vial you carry in while the sample is on its way to Guidor
        on(intArrayOf(SceneryObj.GATE_2050, SceneryObj.GATE_2051), IntType.SCENERY, "open") { player, node ->
            val entering = across(player, node.asScenery()).x > player.location.x
            if (entering && Biohazard.stage(player) in GIVEN_DISTILLATOR until FOUND_SECRET) {
                sendNPCDialogue(player, NPCs.GUARD_368, "Halt. I need to conduct a search on you. There have been reports of someone bringing a virus into Varrock.")
                sendMessage(player, "The guard searches you.")
                for (vial in Biohazard.VIALS) if (removeItem(player, vial)) sendMessage(player, "He takes the vial of ${getItemName(vial).lowercase()} from you.")
                sendMessage(player, "You may now pass.")
            }
            handleAutowalkDoor(player, node.asScenery())
            return@on true
        }

        // The Combat Training Camp north of Ardougne: King Lathas's permission is the quest's reward
        on(intArrayOf(SceneryObj.GATE_2039, SceneryObj.GATE_2041), IntType.SCENERY, "open") { player, node ->
            val entering = across(player, node.asScenery()).y > player.location.y
            if (entering && !isQuestComplete(player, Quests.BIOHAZARD)) {
                sendNPCDialogue(player, NPCs.GUARD_344, "This is a restricted area. You can only enter under the authority of King Lathas.")
            } else {
                handleAutowalkDoor(player, node.asScenery())
            }
            return@on true
        }

        // People. Anyone with a life outside the quest falls back to their own dialogue.
        on(intArrayOf(335, NPCs.ELENA_3209), IntType.NPC, "talk-to") { player, node ->
            // Mourning's End Part I: while the head mourner wants the grain poisoned, Elena talks toxins
            if (content.quest.mourningsendparti.MourningsEndPartI.stage(player) == content.quest.mourningsendparti.MourningsEndPartI.POISON)
                DialogueLabeller.open(player, content.quest.mourningsendparti.ElenaMourningDialogue(), node as NPC)
            else DialogueLabeller.open(player, ElenaBiohazardDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.JERICO_366, IntType.NPC, "talk-to") { player, node ->
            if (Biohazard.stage(player) >= POISONED_STEW) sendMessage(player, "Jerico is busy looking for his bird feed.")
            else DialogueLabeller.open(player, JericoDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.OMART_350, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, OmartDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.KILRON_349, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, KilronDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.NURSE_SARAH_373, IntType.NPC, "talk-to") { player, node ->
            if (Biohazard.stage(player) == CLIMBED_LADDER || Biohazard.stage(player) == POISONED_STEW) DialogueLabeller.open(player, NurseSarahBiohazardDialogue(), node as NPC)
            else player.dialogueInterpreter.open(node.id, node)
            return@on true
        }
        on(intArrayOf(NPCs.MOURNER_369, NPCs.MOURNER_371), IntType.NPC, "talk-to") { player, node ->
            // the mourners at their stew, inside the headquarters; the same mourners elsewhere keep their own lines
            if (!inBorders(player, 2542, 3321, 2555, 3327)) player.dialogueInterpreter.open(node.id, node)
            else if (Biohazard.stage(player) == POISONED_STEW) DialogueLabeller.open(player, SickMournerDialogue(), node as NPC)
            else sendMessage(player, "The mourner doesn't feel like talking.")
            return@on true
        }
        on(NPCs.MOURNER_370, IntType.NPC, "talk-to") { player, node ->
            if (Biohazard.stage(player) == POISONED_STEW && Biohazard.wearingGown(player) && !inInventory(player, Biohazard.KEY)) DialogueLabeller.open(player, DyingMournerDialogue(), node as NPC)
            else sendMessage(player, "The mourner doesn't feel like talking.")
            return@on true
        }
        on(NPCs.CHEMIST_367, IntType.NPC, "talk-to") { player, node ->
            val stage = Biohazard.stage(player)
            when {
                stage == GIVEN_DISTILLATOR && inInventory(player, Items.PLAGUE_SAMPLE_418) -> DialogueLabeller.open(player, ChemistBiohazardDialogue(), node as NPC)
                stage == SPOKEN_CHEMIST && !hasAnItem(player, Items.TOUCH_PAPER_419).exists() -> DialogueLabeller.open(player, ChemistTouchPaperDialogue(), node as NPC)
                else -> player.dialogueInterpreter.open(node.id, node)
            }
            return@on true
        }
        for (boy in ErrandBoy.values()) {
            on(boy.rimmington, IntType.NPC, "talk-to") { player, node ->
                DialogueLabeller.open(player, ErrandBoyDialogue(boy), node as NPC)
                return@on true
            }
            on(boy.varrock, IntType.NPC, "talk-to") { player, node ->
                DialogueLabeller.open(player, ErrandBoyVarrockDialogue(boy), node as NPC)
                return@on true
            }
        }
        on(NPCs.GUIDORS_WIFE_342, IntType.NPC, "talk-to") { player, node ->
            val stage = Biohazard.stage(player)
            if (stage == SPOKEN_CHEMIST || stage == FOUND_SECRET) DialogueLabeller.open(player, GuidorsWifeBiohazardDialogue(), node as NPC)
            else player.dialogueInterpreter.open(node.id, node)
            return@on true
        }
        on(NPCs.GUIDOR_343, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, GuidorDialogue(), node as NPC)
            return@on true
        }
    }
}

/** The really sick mourner upstairs carries the key to the caged room. */
class SickMournerBehavior : NPCBehavior(NPCs.MOURNER_370) {
    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = killer as? Player ?: return
        if (inInventory(player, Biohazard.KEY)) return
        sendMessage(player, "You search the mourner...")
        sendMessage(player, "and find a key.")
        addItemOrDrop(player, Biohazard.KEY)
    }
}
