package content.quest.grandtree

import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Sounds
import content.data.Quests
import content.interfaces.ScrollInterface
import content.interfaces.ScrollLine
import org.rs09.consts.Components

class GrandTreeListeners: InteractionListener {

    val roots = arrayOf(
        Location(2467,9896,0),
        Location(2468,9890,0),
        Location(2465,9891,0),
        Location(2465,9891,0),
        Location(2473,9897,0),
    )

    // https://youtu.be/-jfueZpRhzU?t=184
    val hazelmereScrollText = arrayOf(
        ScrollLine("Es lemanto meso pro eis prit ta Cinqo mond.", 6),
        ScrollLine("Mi lovos ta lemanto Daconia arpos", 7),
        ScrollLine("et Daconia arpos eto meriz ta priw!", 8)
    )

    fun unlockTUZODoor(player: Player) {
        if (getAttribute(player, "/save:grandtree:twig1", false) &&
            getAttribute(player, "/save:grandtree:twig2", false) &&
            getAttribute(player, "/save:grandtree:twig3", false) &&
            getAttribute(player, "/save:grandtree:twig4", false)
        ){
            sendDialogue(player,"With a grinding of machinery, a trapdoor snaps open!")
            //SceneryBuilder.replace(Scenery(2444, Location(2487,3464,2), 22 , 2), Scenery(2445, Location(2487,3464,2), 22 , 2),20)
        }
    }

    override fun defineDestinationOverrides() {
        setDest(IntType.NPC, intArrayOf(NPCs.CHARLIE_673),"talk-to"){ player, _ ->
            return@setDest player.location
        }
    }

    override fun defineListeners() {
        on(NPCs.KING_NARNODE_SHAREEN_670, IntType.NPC, "talk-to"){ player, npc ->
            if (content.quest.eyesofglouphrie.EyesOfGlouphrie.answer(player, npc as NPC)) return@on true // academy: The Eyes of Glouphrie's spies
            val aboveground = 9782
            // academy: once his tree is saved, Narnode's business is the 10th squad (Monkey Madness)
            if(isQuestComplete(player, Quests.THE_GRAND_TREE))
                core.game.dialogue.DialogueLabeller.open(player, content.quest.monkeymadness.KingNarnodeMonkeyMadnessDialogue(), npc as NPC)
            else if(player.location.regionId == aboveground)
                openDialogue(player, KingNarnodeDialogue(), npc)
            else
                openDialogue(player, KingNarnodeUnderGroundDialogue(), npc)
            return@on true
        }
        on(NPCs.HAZELMERE_669, IntType.NPC, "talk-to"){ player, npc ->
            if (content.quest.whileguthixsleeps.WgsTalk.answer(player, npc as NPC)) return@on true // academy: While Guthix Sleeps
            if (content.quest.pathofglouphrie.PathOfGlouphrieDialogues.hazelmere(player, npc as NPC)) return@on true // academy: The Path of Glouphrie
            if (content.quest.eyesofglouphrie.EyesOfGlouphrie.answer(player, npc as NPC)) return@on true // academy: The Eyes of Glouphrie's memories
            openDialogue(player, HazelmereDialogue(), npc)
            return@on true
        }
        on(NPCs.GLOUGH_671, IntType.NPC, "talk-to"){ player, npc ->
            // academy: Monkey Madness: his fee for the hangar's reinitialisation, and his parting words after it
            val mm = content.quest.monkeymadness.MonkeyMadness.stage(player)
            val hangarWaits = mm >= content.quest.monkeymadness.MonkeyMadness.HANGAR && mm < content.quest.monkeymadness.MonkeyMadness.FLIGHT_CLEARED
                && !getAttribute(player, content.quest.monkeymadness.MonkeyMadness.ATTR_REINITIALISED, false)
            if (hangarWaits || mm >= content.quest.monkeymadness.MonkeyMadness.COMPLETE)
                core.game.dialogue.DialogueLabeller.open(player, content.quest.monkeymadness.GloughMonkeyMadnessDialogue(), npc as NPC)
            else openDialogue(player, GloughDialogue(), npc)
            return@on true
        }
        on(intArrayOf(NPCs.SHIPYARD_WORKER_675, NPCs.SHIPYARD_WORKER_38, NPCs.SHIPYARD_WORKER_39), IntType.NPC, "talk-to"){ player, npc ->
            openDialogue(player, ShipyardWorkerGenericDialogue(), npc)
            return@on true
        }
        on(NPCs.CHARLIE_673, IntType.NPC, "talk-to"){ player, npc ->
            openDialogue(player, CharlieDialogue(), npc)
            return@on true
        }
        on(NPCs.CAPTAIN_ERRDO_3811, IntType.NPC, "talk-to"){ player, npc ->
            openDialogue(player, CaptainErrdoDialogue(), npc)
            return@on true
        }
        on(NPCs.ANITA_672, IntType.NPC, "talk-to"){ player, npc ->
            openDialogue(player, AnitaDialogue(), npc)
            return@on true
        }
        on(Items.HAZELMERES_SCROLL_786, IntType.ITEM, "read") { player, node ->
            ScrollInterface.scrollSetup(player, Components.MESSAGESCROLL_220, hazelmereScrollText)
            return@on true
        }

        on(2444, IntType.SCENERY, "open"){ player, node ->
            if(node.location == Location(2487,3464,2) && !isQuestComplete(player, Quests.THE_GRAND_TREE)){
                if(getAttribute(player, "/save:grandtree:twig1", false) &&
                    getAttribute(player, "/save:grandtree:twig2", false) &&
                    getAttribute(player, "/save:grandtree:twig3", false) &&
                    getAttribute(player, "/save:grandtree:twig4", false)){
                    player.animator.animate(Animation(828))
                    BlackDemonCutscene(player).start()
                }
            }
            return@on true
        }

        on(2446, IntType.SCENERY, "open"){ player, node ->
            if(node.location == Location(2463, 3497, 0) && isQuestComplete(
                    player!!,
                    Quests.THE_GRAND_TREE
                )){
                player.animator.animate(Animation(828))
                // Go to tunnels
                teleport(player, Location(2464, 9897, 0))
            }
            return@on true
        }

        onUseWith(IntType.SCENERY, 788, 2436){ player, used, with ->
            SceneryBuilder.replace(Scenery(2436, Location(2482,3462,1)),Scenery(2437, Location(2482,3462,1)),2)
            sendDialogue(player,"You found a scroll!")
            addItemOrDrop(player, Items.INVASION_PLANS_794)
            if(getQuestStage(player!!, Quests.THE_GRAND_TREE) < 60)
                setQuestStage(player!!, Quests.THE_GRAND_TREE, 60)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, Items.TWIGS_789, 2440){ player, used, with ->
            setAttribute(player, "/save:grandtree:twig1", true)
            removeItem(player, used.asItem())
            GroundItemManager.create(used.asItem(), with.location, player)
            unlockTUZODoor(player)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, Items.TWIGS_790, 2441){ player, used, with ->
            setAttribute(player, "/save:grandtree:twig2", true)
            removeItem(player, used.asItem())
            GroundItemManager.create(used.asItem(), with.location, player)
            unlockTUZODoor(player)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, Items.TWIGS_791, 2442){ player, used, with ->
            setAttribute(player, "/save:grandtree:twig3", true)
            removeItem(player, used.asItem())
            GroundItemManager.create(used.asItem(), with.location, player)
            unlockTUZODoor(player)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, Items.TWIGS_792, 2443){ player, used, with ->
            setAttribute(player, "/save:grandtree:twig4", true)
            removeItem(player, used.asItem())
            GroundItemManager.create(used.asItem(), with.location, player)
            unlockTUZODoor(player)
            return@onUseWith true
        }
        // Removing twigs
        on(Items.TWIGS_789, IntType.GROUNDITEM, "take"){ player, node ->
            setAttribute(player, "/save:grandtree:twig1", false)
            return@on true
        }
        on(Items.TWIGS_790, IntType.GROUNDITEM, "take"){ player, node ->
            setAttribute(player, "/save:grandtree:twig2", false)
            return@on true
        }
        on(Items.TWIGS_791, IntType.GROUNDITEM, "take"){ player, node ->
            setAttribute(player, "/save:grandtree:twig3", false)
            return@on true
        }
        on(Items.TWIGS_792, IntType.GROUNDITEM, "take"){ player, node ->
            setAttribute(player, "/save:grandtree:twig4", false)
            return@on true
        }
        on(2435, IntType.SCENERY, "search"){ player, _ ->
            if(getQuestStage(player, Quests.THE_GRAND_TREE) == 47){
                sendItemDialogue(player, Items.GLOUGHS_JOURNAL_785,"You've found Glough's Journal!")
                addItemOrDrop(player, Items.GLOUGHS_JOURNAL_785)
            }
            return@on true
        }

        // Roots for Daconia rock
        on(intArrayOf(32319, 32320), IntType.SCENERY, "search"){ player, node -> // academy: two of the five roots (2467,9896 and 2473,9897) are 32320
            if(getQuestStage(player, Quests.THE_GRAND_TREE) < 99 || player.hasItem(Item(Items.DACONIA_ROCK_793))){ return@on true; }
            // RNG for which root the rock is under
            if(node.location == roots[(getAttribute(player,"treegnome:rock",2) - 1).coerceIn(0, roots.size - 1)]){ // academy: the key Narnode sets (1-5), not one nothing sets
                sendItemDialogue(player, Item(Items.DACONIA_ROCK_793), "You've found a Daconia rock!")
                addItemOrDrop(player,Items.DACONIA_ROCK_793)
            }
            return@on true
        }
        // Gate Karamja
        // academy: once the worker has the password the gate opens both ways, so it no longer traps a player inside
        on(intArrayOf(2438, 2439), IntType.SCENERY, "open"){ player, _ ->
            // academy: during Monkey Madness's first chapter the worker wants to see the Royal Seal
            if (content.quest.monkeymadness.MonkeyMadness.stage(player) == content.quest.monkeymadness.MonkeyMadness.STARTED)
                openDialogue(player, content.quest.monkeymadness.ShipyardWorkerSealDialogue(), NPC(NPCs.SHIPYARD_WORKER_675))
            else if (knowsShipyardPassword(player)) openShipyardGate(player)
            else openDialogue(player, ShipyardWorkerDialogue(), NPC(NPCs.SHIPYARD_WORKER_675))
            return@on true
        }
        on(2451, IntType.SCENERY, "push"){ player, roots ->
            if (hasRequirement(player, Quests.THE_GRAND_TREE)) {
                val outsideMine = player.location == Location.create(2467, 9903, 0) || player.location == Location.create(2468, 9903, 0)
                if(outsideMine) {
                    forceMove(player, player.location, player.location.transform(0, 2, 0), 25, 60, null, 819)
                } else {
                    forceMove(player, player.location, player.location.transform(0, -2, 0), 25, 60, null, 819)
                }
                animate(player, 2572, false)
                animateScenery(roots.asScenery(), 452)
                playAudio(player, Sounds.TANGLEVINE_APPEAR_2316)
            }
            return@on true
        }
    }

    // academy: the shipyard gate, opened on the map's own gate (DoorActionHandler finds its other leaf and rotation there)
    companion object {
        fun knowsShipyardPassword(player: Player) = getAttribute(player, "/save:grandtree:opt1", false)
            && getAttribute(player, "/save:grandtree:opt2", false) && getAttribute(player, "/save:grandtree:opt3", false)

        fun openShipyardGate(player: Player) {
            val gate = getScenery(Location(2945, 3041, 0))?.takeIf { it.id == 2438 } ?: return
            core.game.global.action.DoorActionHandler.autowalkFence(player, gate, 3727, 3728)
        }
    }
}
