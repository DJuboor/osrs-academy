package content.quest.anothersliceofham

import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.ALVIJAR
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.BEATEN_SIGMUND
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.BRUSH
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.BUILDERS
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.CLEAN
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.COMPLETE
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.DIGGING
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.DIG_VARBITS
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.DIRTY
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.DK_SPHERE
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.GV_SPHERE
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.INFILTRATE
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.IN_VILLAGE
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.MACE
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.MOSSFISTS
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.OLDAK
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.QUEST
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.SCRIBE
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.SERGEANTS
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.SIGMUND_NOPRAYER
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.SLIMETOES
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.TEGDAK
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.TICKET_DWARF
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.TICKET_GOBLIN
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.TROWEL
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.URTAG
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.ZANIK
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.stage
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.unlockMusic
import content.quest.anothersliceofham.AnotherSliceOfHam.Companion.zanik
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location

class SliceListeners : InteractionListener {

    override fun defineListeners() {
        on(URTAG, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, UrtagDialogue(), node as NPC); true }
        on(ALVIJAR, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, if (stage(player) == 0) UrtagDialogue(direct = true) else AlvijarDialogue(), node as NPC); true
        }
        on(BUILDERS, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, BuilderDialogue(), node as NPC); true }
        on(TEGDAK, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, TegdakDialogue(), node as NPC); true }
        onUseWith(IntType.NPC, DIRTY + CLEAN, TEGDAK, TEGDAK_SPAWN) { player, _, with -> DialogueLabeller.open(player, TegdakDialogue(), with as NPC); true }
        onUseWith(IntType.NPC, intArrayOf(TROWEL, BRUSH, MACE), TEGDAK, TEGDAK_SPAWN) { player, _, with -> DialogueLabeller.open(player, TegdakDialogue(usedOther = true), with as NPC); true }
        on(intArrayOf(ZANIK, ZANIK_AT_DIG), IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, ZanikDialogue(), node as NPC); true }
        on(SCRIBE, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, ScribeDialogue(), node as NPC); true }
        on(OLDAK, IntType.NPC, "talk-to") { player, node ->
            if (content.quest.landofthegoblins.LotgListeners.oldak(player, node as NPC)) return@on true // academy: Land of the Goblins
            DialogueLabeller.open(player, OldakDialogue(), node as NPC); true
        }
        on(OLDAK, IntType.NPC, "buy-sphere") { player, node -> DialogueLabeller.open(player, OldakSphereDialogue(), node as NPC); true }
        on(intArrayOf(MOSSFISTS, SLIMETOES), IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, SergeantDialogue(), node as NPC); true }
        on(intArrayOf(TICKET_GOBLIN, TICKET_DWARF), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, TicketDialogue(node.id == TICKET_GOBLIN), node as NPC); true
        }

        // The village's goblins, with Zanik at the player's side; otherwise their own talk (GoblinVillageDialogue).
        on(VILLAGE_GOBLINS, IntType.NPC, "talk-to") { player, node ->
            val npc = node as NPC
            if (stage(player) == IN_VILLAGE && zanik(player) != null) DialogueLabeller.open(player, VillageGoblinDialogue(npc.id !in RED_GOBLINS), npc)
            else player.dialogueInterpreter.open(npc.id, npc)
            true
        }

        // Dorgesh-Kaan's south-west doorway: the dig while it runs, shut while the station is finished, then the station.
        on(DK_DOORWAY, IntType.SCENERY, "enter") { player, _ ->
            val s = stage(player)
            when {
                s in SERGEANTS..BEATEN_SIGMUND -> sendMessage(player, "The staircase is closed while the train station is being completed. You will have to find another way down there.")
                s >= COMPLETE -> {
                    teleport(player, STATION)
                    unlockMusic(player, "Slice of Station")
                }
                else -> teleport(player, DIG_ENTRY)
            }
            true
        }
        on(STATION_DOORWAY, IntType.SCENERY, "enter") { player, _ -> teleport(player, DK_EXIT); true }

        // Six dig spots: a trowel extracts the artefact; the specimen table and a brush clean it.
        onUseWith(IntType.SCENERY, TROWEL, *(HOTSPOTS + HOTSPOT_ARTEFACTS)) { player, _, with -> dig(player, with as Scenery); true }
        onUseWith(IntType.SCENERY, DIRTY, SPECIMEN_TABLE) { player, used, _ ->
            val i = DIRTY.indexOf(used.id)
            if (!inInventory(player, BRUSH)) { sendMessage(player, "You will need a specimen brush in order to clean the artefact."); return@onUseWith true }
            animate(player, BRUSHING)
            lock(player, 2)
            runTask(player, 2) {
                if (removeItem(player, used.id)) { addItem(player, CLEAN[i]); sendMessage(player, "You clean the find with your brush.") }
            }
            true
        }
        on(DIRTY + CLEAN, IntType.ITEM, "drop") { player, node ->
            val id = node.id
            val i = DIRTY.indexOf(id).takeIf { it >= 0 } ?: CLEAN.indexOf(id)
            if (removeItem(player, Item(id, 1))) {
                setVarbit(player, DIG_VARBITS[i], 0, true)
                sendMessage(player, "You drop the artefact and it rolls back to its original place in the ground.")
            }
            true
        }

        // The Goblin Village tower.
        on(SliceInstances.LADDER_UP, IntType.SCENERY, "climb-up") { player, _ -> SliceInstances.climbTower(player, true); true }
        on(TOWER_LADDER_DOWN, IntType.SCENERY, "climb-down") { player, _ -> SliceInstances.climbTower(player, false); true }
        on(TOWER_CRATE, IntType.SCENERY, "hide-behind") { player, _ -> animate(player, SliceInstances.CROUCH); sendMessage(player, "You hide behind the crate."); true }

        // The swamp caves' new ladder and H.A.M.'s tunnel.
        on(SWAMP_LADDER, IntType.SCENERY, "climb-down") { player, _ ->
            when (stage(player)) {
                SERGEANTS -> sendMessage(player, "You should find the goblin sergeants before going down there.")
                INFILTRATE, BEATEN_SIGMUND -> { animate(player, 827); lock(player, 2); runTask(player, 1) { SliceInstances.enterBase(player) } }
                else -> sendMessage(player, "Nothing interesting happens.")
            }
            true
        }
        on(BASE_LADDER_UP, IntType.SCENERY, "climb-up") { player, _ -> SliceInstances.backUp(player, false); true }
        on(BASE_CRATE, IntType.SCENERY, "hide-behind") { player, node -> SliceInstances.hide(player, node as Scenery); true }
        on(BASE_LADDER_DOWN, IntType.SCENERY, "climb-down") { player, _ -> SliceInstances.toRailway(player); true }
        on(RAILWAY_LADDER_UP, IntType.SCENERY, "climb-up") { player, _ -> SliceInstances.backUp(player, true); true }
        on(TIED_ZANIK, IntType.SCENERY, "untie") { player, _ ->
            when {
                SliceInstances.sigmundAlive(player) -> {
                    SliceInstances.base(player)?.sigmund?.let { sendChat(it, "Got you!") }
                    sendMessage(player, "You cannot untie Zanik until you have defeated Sigmund!")
                }
                stage(player) == BEATEN_SIGMUND -> GrandOpeningCutscene(player).start()
            }
            true
        }

        // Oldak's spheres.
        on(GV_SPHERE, IntType.ITEM, "break") { player, node -> breakSphere(player, node.id, SliceInstances.VILLAGE); true }
        on(DK_SPHERE, IntType.ITEM, "break") { player, node -> breakSphere(player, node.id, DORGESH_KAAN); true }
    }

    private fun dig(player: Player, spot: Scenery) {
        val i = HOTSPOTS.indexOf(spot.id).takeIf { it >= 0 } ?: HOTSPOT_ARTEFACTS.indexOf(spot.id)
        if (i < 0 || stage(player) != DIGGING || getVarbit(player, DIG_VARBITS[i]) != 0) { sendMessage(player, "Nothing interesting happens."); return }
        if (freeSlots(player) == 0) { sendMessage(player, "You don't have enough inventory space."); return }
        animate(player, TROWELLING)
        lock(player, 3)
        runTask(player, 3) {
            if (getVarbit(player, DIG_VARBITS[i]) != 0) return@runTask
            setVarbit(player, DIG_VARBITS[i], 1, true)
            addItem(player, DIRTY[i])
            sendMessage(player, "You extract the artefact.")
        }
    }

    private fun breakSphere(player: Player, id: Int, to: Location) {
        if (player.locks.isTeleportLocked || !removeItem(player, Item(id, 1))) return
        animate(player, SliceInstances.SPHERE_BREAK)
        lock(player, 4)
        runTask(player, 3) { teleport(player, to) }
    }

    companion object {
        const val ZANIK_AT_DIG = 5870
        const val TEGDAK_SPAWN = 5869 // after the quest, the spawn that shows him (AnotherSliceOfHam)
        const val DK_DOORWAY = 23052
        const val STATION_DOORWAY = 23285
        const val SPECIMEN_TABLE = 23305
        val HOTSPOTS = intArrayOf(23290, 23293, 23296, 23534, 23301, 23304)
        val HOTSPOT_ARTEFACTS = intArrayOf(23288, 23291, 23294, 23302, 23299, 23297)
        const val TOWER_LADDER_DOWN = 23532
        const val TOWER_CRATE = 23533
        const val SWAMP_LADDER = 23279
        const val BASE_LADDER_UP = 23377
        const val BASE_CRATE = 23283
        const val BASE_LADDER_DOWN = 23376
        const val RAILWAY_LADDER_UP = 23504
        const val TIED_ZANIK = 23284
        const val TROWELLING = 2272
        const val BRUSHING = 6159      // guessed: no brushing sequence is named in the dumps
        val VILLAGE_GOBLINS = intArrayOf(4479, 4480, 4481, 4482, 4483, 4484, 4485, 4486, 4487, 4488, 4489, 4490, 4491, 4492)
        val RED_GOBLINS = intArrayOf(4483, 4484, 4485, 4481, 4479, 4482, 4480)

        val DIG_ENTRY: Location = Location.create(2520, 5606, 0)
        val STATION: Location = Location.create(2488, 5537, 0)
        val DK_EXIT: Location = Location.create(2696, 5277, 1) // tile: 2695,5278 is not a tile to stand on
        val DORGESH_KAAN: Location = Location.create(2704, 5363, 0)
        val KELDAGRIM_PLATFORM: Location = Location.create(2438, 5536, 0)

        /** The free ride between the stations once the line is open. */
        fun ride(player: Player, fromDorgeshKaan: Boolean) {
            if (!hasRequirement(player, QUEST)) return
            sendMessage(player, "You board the train and wait for it to depart.")
            AnotherSliceOfHam.fadeTeleport(player, if (fromDorgeshKaan) KELDAGRIM_PLATFORM else STATION.transform(-2, 3, 0)) {
                sendMessage(player, if (fromDorgeshKaan) "The train arrives at Keldagrim." else "The train arrives at Dorgesh-Kaan.")
            }
        }
    }
}
