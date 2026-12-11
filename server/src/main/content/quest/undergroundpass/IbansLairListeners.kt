package content.quest.undergroundpass

import content.skill.agility.AgilityHandler
import content.quest.undergroundpass.UndergroundPassListeners.Companion.fall
import content.quest.undergroundpass.UndergroundPassListeners.Companion.stepOver
import content.quest.regicide.Regicide
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.QueueStrength
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Location
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery as SceneryObj

/**
 * Iban's lair: the walkways over the soulless, Kardia's house, the dwarves' cavern and Iban's tomb, the cages of the
 * half-soulless, the temple and the well the doll goes into.
 */
class IbansLairListeners : InteractionListener {

    companion object {
        val DWARF_CAVERN_STAIRS = Location(2336, 9796, 0)   // below the lair's south stairs; Koftik raves nearby
        val SOUTH_STAIRS_TOP = Location(2150, 4546, 1)
        val NW_STAIRS_TOP = Location(2114, 4729, 1)
        val NW_STAIRS_BOTTOM = Location(2308, 9915, 0)       // the spider den's way up
        val BEFORE_GREAT_DOORS = Location(2369, 9718, 0)
        val EXIT_CAVERN = Location(2490, 9717, 0)            // where the collapsing temple throws you; Koftik waits
        val WELL_ROOM_DOOR_INSIDE = Location(2014, 4712, 1)  // the post-quest temple (Regicide's Well of Voyage), a second copy of the map
        const val JUMP = 2586
        val AMULETS = intArrayOf(Items.AMULET_OF_DOOMION_1498, Items.AMULET_OF_OTHANIAN_1497, Items.AMULET_OF_HOLTHION_1499)
        private val IBAN_GREETS = listOf("Iban seems to sense danger.", "Iban: Who dares bring the witch's magic into my temple?",
            "His eyes fixate on you as he raises his arm...", "Iban: An imposter dares desecrate this sacred place!",
            "Iban: ... Home to the only true child of Zamorak.", "Iban: Join the damned, mortal!")
        private val IBAN_FALLS = listOf("You throw the doll of Iban into the pit...", "Iban: What's happening? It's so dark here...so dark!",
            "Iban: I'm falling into the dark, what have you done?", "Iban falls to his knees clutching his throat...", "Iban: Noooooooo!",
            "Iban slumps motionless to the floor...", "A roar comes from the pit of the damned.", "The infamous Iban has finally gone to rest.",
            "Amongst Iban's remains you find his staff.", "Suddenly around you rocks crash to the floor", "as the ground begins to shake...",
            "... The temple walls begin to collapse in...", "... And you're thrown from the temple platform.")
    }

    override fun defineListeners() {
        // Stairs between the walkways and the caverns below, and the doors back to the pass
        on(SceneryObj.CAVE_STAIRS_3222, IntType.SCENERY, "descend") { player, node ->
            teleport(player, if (node.location.y < 4600) DWARF_CAVERN_STAIRS else NW_STAIRS_BOTTOM)
            return@on true
        }
        on(SceneryObj.CAVE_STAIRS_3223, IntType.SCENERY, "ascend") { player, node ->
            teleport(player, if (node.location.y > 9900) NW_STAIRS_TOP else SOUTH_STAIRS_TOP)
            return@on true
        }
        on(intArrayOf(34288, 34289), IntType.SCENERY, "open") { player, _ -> teleport(player, BEFORE_GREAT_DOORS); return@on true }

        // The broken walkways: jump the gaps, or fall among the soulless
        on(intArrayOf(3254, 3255), IntType.SCENERY, "cross") { player, node ->
            if (AgilityHandler.hasFailed(player, 1, 0.25)) {
                val l = player.location
                fall(player, "You attempt to jump over the gap... and miss your footing. You fall to the cavern floor!", RandomFunction.random(4, 8), Location(l.x, l.y, 0))
            } else {
                sendMessage(player, "You attempt to jump over the gap... you manage to cross safely.")
                stepOver(player, node.asScenery(), JUMP, 60)
            }
            return@on true
        }

        // Kardia's house: a witch who wants her cat
        on(SceneryObj.WINDOW_3362, IntType.SCENERY, "search") { player, _ ->
            if (getAttribute(player, UP.ATTR_CAT, false)) sendMessage(player, "The witch is busy with her cat.")
            else {
                sendMessage(player, "Inside you see a witch, she appears to be looking for something.")
                findLocalNPC(player, NPCs.KARDIA_992)?.let { sendChat(it, "Here kitty, kitty!") }
            }
            return@on true
        }
        on(SceneryObj.DOOR_3270, IntType.SCENERY, "open", "knock") { player, node ->
            if (getAttribute(player, UP.ATTR_CAT, false)) handleAutowalkDoor(player, node.asScenery())
            else {
                sendMessage(player, "The door is locked. A bolt of magic from inside the house hits you!")
                findLocalNPC(player, NPCs.KARDIA_992)?.let { sendChat(it, "Blast them dwarves! We need to deal with them!") }
                impact(player, RandomFunction.random(3, 6))
            }
            return@on true
        }
        on(NPCs.WITCHS_CAT_993, IntType.NPC, "pick-up", "take", "catch") { player, _ ->
            when {
                getAttribute(player, UP.ATTR_CAT, false) -> sendMessage(player, "The witch has her cat back; leave it be.")
                inInventory(player, Items.WITCHS_CAT_1491) -> sendMessage(player, "You already have the cat.")
                freeSlots(player) == 0 -> sendMessage(player, "You have no room to carry the cat.")
                else -> { sendMessage(player, "You pick up the cat. It purrs."); addItem(player, Items.WITCHS_CAT_1491) }
            }
            return@on true
        }
        onUseWith(IntType.SCENERY, Items.WITCHS_CAT_1491, SceneryObj.DOOR_3270) { player, cat, _ ->
            if (!removeItem(player, Item(cat.id, 1))) return@onUseWith true
            setAttribute(player, UP.ATTR_CAT, true)  // at once: with the cat gone and this unset, the helper showed the cat step again
            lock(player, 5)
            sendMessage(player, "... you place the cat by the door.")
            runTask(player, 2) {
                sendMessage(player, "You knock on the door and hide around the corner.")
                runTask(player, 2) { sendMessage(player, "The Witch takes the cat inside.") }
            }
            return@onUseWith true
        }
        on(SceneryObj.CHEST_3272, IntType.SCENERY, "open") { player, node ->
            when {
                !getAttribute(player, UP.ATTR_CAT, false) -> sendMessage(player, "The chest is locked.")
                UP.stage(player) >= UP.HAVE_DOLL -> sendMessage(player, "The chest is empty.")
                freeSlots(player) < 4 -> sendMessage(player, "There are things in the chest, but you need four free spaces to take them.")
                else -> {
                    replaceScenery(node.asScenery(), SceneryObj.CHEST_3273, 5)
                    sendMessage(player, "You search the chest...")
                    sendMessage(player, "Inside you find a book, a wooden doll and two potions.")
                    addItem(player, Items.DOLL_OF_IBAN_1492); addItem(player, Items.HISTORY_OF_IBAN_1494)
                    addItem(player, Items.RESTORE_POTION4_2430); addItem(player, Items.SUPER_ATTACK4_2436)
                    UP.setStage(player, UP.HAVE_DOLL)
                }
            }
            return@on true
        }

        // The demons' chest holds Iban's shadow
        on(SceneryObj.CHEST_3274, IntType.SCENERY, "open") { player, _ ->
            when {
                getAttribute(player, UP.ATTR_SHADOW, false) || inInventory(player, Items.IBANS_SHADOW_1500) -> sendMessage(player, "The chest is empty.")
                !AMULETS.all { inInventory(player, it) } -> sendMessage(player, "You attempt to open the chest but it's magically sealed.")
                else -> {
                    AMULETS.forEach { removeItem(player, Item(it, 1)) }
                    sendMessage(player, "The three amulets glow red so you place them on the chest.")
                    sendMessage(player, "The chest opens. Inside you find a strange dark liquid.")
                    addItem(player, Items.IBANS_SHADOW_1500)
                }
            }
            return@on true
        }

        // The dwarves' huts have plain doors the config doesn't know
        on(39469, IntType.SCENERY, "open") { player, node -> handleAutowalkDoor(player, node.asScenery()); return@on true }

        // Iban's tomb: dwarf brew and a tinderbox leave his ashes
        onUseWith(IntType.SCENERY, Items.BUCKET_1925, SceneryObj.BARREL_3344) { player, bucket, _ ->
            if (removeItem(player, Item(bucket.id, 1))) { addItem(player, Items.DWARF_BREW_1501); sendMessage(player, "You fill a bucket with dwarf brew.") }
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, Items.DWARF_BREW_1501, SceneryObj.TOMB_3353) { player, brew, _ ->
            if (getAttribute(player, UP.ATTR_BREW, false)) sendMessage(player, "You have already poured brew over the tomb.")
            else if (removeItem(player, Item(brew.id, 1))) {
                addItem(player, Items.BUCKET_1925)
                sendMessage(player, "You pour the brew over the tomb.")
                setAttribute(player, UP.ATTR_BREW, true)
            }
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, Items.TINDERBOX_590, SceneryObj.TOMB_3353) { player, _, tomb ->
            if (!getAttribute(player, UP.ATTR_BREW, false)) sendMessage(player, "The tomb is cold stone. It won't burn as it is.")
            else {
                sendMessage(player, "You light the tomb and it bursts into flames.")
                replaceScenery(tomb.asScenery(), SceneryObj.TOMB_3354, 20)
                setAttribute(player, UP.ATTR_TOMB_BURNT, true)
            }
            return@onUseWith true
        }
        on(intArrayOf(SceneryObj.TOMB_3353, SceneryObj.TOMB_3354), IntType.SCENERY, "search") { player, _ ->
            when {
                !getAttribute(player, UP.ATTR_TOMB_BURNT, false) -> {
                    sendMessage(player, "You try to open the lid of the tomb but it refuses to open.")
                    sendMessage(player, "You hear a strange noise from below.")
                    sendMessage(player, "Iban: Stay away from my body!")
                    impact(player, RandomFunction.random(4, 10))
                    sendChat(player, "Aaarrgghh!")
                }
                getAttribute(player, UP.ATTR_ASHES, false) || inInventory(player, Items.IBANS_ASHES_1502) -> sendMessage(player, "Only scorched stone remains.")
                freeSlots(player) == 0 -> sendMessage(player, "You find the ashes of Iban's corpse, but you have no room for them.")
                else -> { sendMessage(player, "You search the remains of the tomb and find the ashes of Iban's corpse."); addItem(player, Items.IBANS_ASHES_1502) }
            }
            return@on true
        }

        // The cages of the half-soulless; one holds the bones of Iban's dove
        on(intArrayOf(SceneryObj.CAGE_3351, SceneryObj.CAGE_3352), IntType.SCENERY, "search") { player, node ->
            findLocalNPC(player, NPCs.HALF_SOULLESS_991)?.let { sendChat(it, "Kuluf Ali Monopiate!") }
            if (inEquipment(player, Items.KLANKS_GAUNTLETS_1495)) sendMessage(player, "The half-soulless snaps at your arm, but Klank's gauntlets hold.")
            else { sendMessage(player, "The half-soulless bites your arm!"); sendChat(player, "Aaarrgghh!"); impact(player, RandomFunction.random(3, 5)) }
            when {
                node.id != SceneryObj.CAGE_3351 || getAttribute(player, UP.ATTR_DOVE, false) || inInventory(player, Items.IBANS_DOVE_1496) ->
                    sendMessage(player, "You search through the bottom of the cage but find nothing.")
                freeSlots(player) == 0 -> sendMessage(player, "You find the bones of a dove, but you don't have enough room to take them.")
                else -> { sendMessage(player, "You search through the bottom of the cage and find Iban's dove."); addItem(player, Items.IBANS_DOVE_1496) }
            }
            return@on true
        }

        // The doll takes its four elements, in any order
        onUseWith(IntType.ITEM, Items.IBANS_SHADOW_1500, Items.DOLL_OF_IBAN_1492) { player, shadow, _ ->
            if (removeItem(player, Item(shadow.id, 1))) { sendMessage(player, "You pour the strange liquid over the doll."); UP.smear(player, UP.ATTR_SHADOW) }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.IBANS_ASHES_1502, Items.DOLL_OF_IBAN_1492) { player, ashes, _ ->
            if (removeItem(player, Item(ashes.id, 1))) { sendMessage(player, "You smear the ashes onto the doll."); UP.smear(player, UP.ATTR_ASHES) }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.IBANS_DOVE_1496, Items.DOLL_OF_IBAN_1492) { player, dove, _ ->
            if (removeItem(player, Item(dove.id, 1))) {
                sendMessage(player, "You crumble the dove's skeleton into dust...")
                sendMessage(player, "... and rub it into the doll.")
                UP.smear(player, UP.ATTR_DOVE)
            }
            return@onUseWith true
        }
        on(Items.DOLL_OF_IBAN_1492, IntType.ITEM, "search", "look") { player, _ ->
            sendMessage(player, "You carefully search the doll...")
            if (getAttribute(player, UP.ATTR_BLOOD, false)) sendMessage(player, "Blood has been smeared onto the doll.")
            if (getAttribute(player, UP.ATTR_DOVE, false)) sendMessage(player, "Crushed bones have been spread onto the doll.")
            if (getAttribute(player, UP.ATTR_ASHES, false)) sendMessage(player, "Burnt ash has been smeared onto the doll.")
            if (getAttribute(player, UP.ATTR_SHADOW, false)) sendMessage(player, "A dark liquid has been poured over the doll.")
            sendMessage(player, "The doll is made from old wood and cloth.")
            return@on true
        }

        // The temple: only followers of Zamorak may enter, and only the finished doll is worth taking in
        // the Well of Voyage room's pair (2015,4711 and 2015,4712): the south leaf's west tile is blocked, so both open from
        // the landing west of the north leaf (else the south leaf is "I can't reach that"); the lair's pair walks as usual
        setDest(IntType.SCENERY, intArrayOf(SceneryObj.DOOR_3333, SceneryObj.DOOR_3334), "open") { _, node ->
            if (node.location.x < 2100) WELL_ROOM_DOOR_INSIDE else node.location
        }
        on(intArrayOf(SceneryObj.DOOR_3333, SceneryObj.DOOR_3334), IntType.SCENERY, "open") { player, node ->
            when {
                node.location.x < 2100 -> teleport(player, IbanBehavior.TEMPLE_DOOR_OUTSIDE)   // the Well of Voyage room's doors (Regicide) lead back to the lair
                player.location.x <= 2142 -> teleport(player, IbanBehavior.TEMPLE_DOOR_OUTSIDE)
                UP.stage(player) >= UP.IBAN_DEAD && Regicide.started(player) -> {
                    sendMessage(player, "You pull open the large doors...")
                    sendMessage(player, "...and enter the temple. The Well of Voyage stands where Iban's pit was.")
                    teleport(player, WELL_ROOM_DOOR_INSIDE)
                }
                UP.stage(player) >= UP.IBAN_DEAD -> sendMessage(player, "The temple has collapsed in on itself. There is no way in.")
                UP.stage(player) < UP.HAVE_DOLL -> sendMessage(player, "You have no reason to go in there.")
                !UP.dollComplete(player) -> sendMessage(player, "You should wait until you have the finished doll before going in there.")
                !DiscipleBehavior.wearingRobes(player) -> sendMessage(player, "The door refuses to open. Only followers of Zamorak may enter.")
                else -> {
                    sendMessage(player, "You pull open the large doors...")
                    sendMessage(player, "...and enter the temple.")
                    teleport(player, IbanBehavior.TEMPLE_DOOR_INSIDE)
                    queueScript(player, 2, QueueStrength.SOFT) { stage ->
                        sendMessage(player, IBAN_GREETS[stage])
                        if (stage + 1 < IBAN_GREETS.size) delayScript(player, 2) else stopExecuting(player)
                    }
                }
            }
            return@on true
        }
        onUseWith(IntType.SCENERY, Items.DOLL_OF_IBAN_1492, SceneryObj.WELL_3359) { player, doll, _ ->
            if (!UP.dollComplete(player)) { sendMessage(player, "The doll is not finished. Iban's magic flings it back at you."); return@onUseWith true }
            if (!removeItem(player, Item(doll.id, 1))) return@onUseWith true
            lock(player, IBAN_FALLS.size * 2 + 4)
            queueScript(player, 1, QueueStrength.SOFT) { stage ->
                sendMessage(player, IBAN_FALLS[stage])
                if (stage == 8) { addItemOrDrop(player, Items.IBANS_STAFF_1409); UP.setStage(player, UP.IBAN_DEAD) }
                if (stage + 1 < IBAN_FALLS.size) delayScript(player, 2)
                else { teleport(player, EXIT_CAVERN); sendMessage(player, "You land in a cave. Koftik is here, and he seems himself again."); stopExecuting(player) }
            }
            return@onUseWith true
        }
    }
}
