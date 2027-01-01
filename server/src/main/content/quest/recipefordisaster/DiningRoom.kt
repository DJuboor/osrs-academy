package content.quest.recipefordisaster

import content.quest.recipefordisaster.RecipeForDisaster.Companion.COOK_DONE
import content.quest.recipefordisaster.RecipeForDisaster.Companion.FROZEN
import content.quest.recipefordisaster.RecipeForDisaster.Companion.PORTAL
import core.api.*
import core.game.activity.Cutscene
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.QueueStrength
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.emote.Emotes
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.update.flag.context.Graphics
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * The dining room of Lumbridge Castle, and the copy of it frozen in time (region 7507, the room at 1861-1867 x
 * 5317-5330). The castle's large doors lead into the copy while the room is frozen; the copy's doors lead back. The
 * frozen guests are the cache's scenery there (one object each, "Inspect"), Aris and the frozen Culinaromancer stand
 * at the head of the table. Freeing the eighth guest restarts time: Aris and the portal appear in the castle's own
 * dining room (varbit 1850 = 4) and the copy is left behind.
 *
 * Places were read off world 8 (observe and a walk of every tile) rather than guessed.
 */
object DiningRoom {
    val CASTLE_DOORS = intArrayOf(12349, 12350)                    // the castle's large doors, and the copy's
    val CASTLE_DOOR_TILES = arrayOf(Location(3213, 3221, 0), Location(3213, 3222, 0))
    val COPY_DOOR_TILES = arrayOf(Location(1868, 5323, 0), Location(1868, 5324, 0))
    val COPY_BARRIERS = intArrayOf(12351, 12352, 12353)            // the copy's barriers: the way out
    val HALL = Location(3214, 3222, 0)                              // outside the castle's doors
    val COPY_ARRIVE = Location(1866, 5324, 0)                       // inside the copy's doors
    val ARIS = Location(1866, 5328, 0)                              // Aris in the copy (spawned from npc_spawns.json)
    val CASTLE_ROOM = Location(3210, 3221, 0)
    const val CASTLE_PORTAL = 12355                                 // the Culinaromancer's portal in the castle (varbit 1850 = 4)
    const val ARENA_PORTAL = 12356                                  // the four portals back, in his dimension

    /** The frozen guests' scenery in the copy, by guest (observed on world 8). */
    val GUEST_OBJECTS = mapOf(
        12330 to Guest.DWARF, 12332 to Guest.GOBLINS, 12334 to Guest.GOBLINS, 12337 to Guest.PETE, 12339 to Guest.GUIDE,
        12341 to Guest.DAVE, 12343 to Guest.SKRACH, 12345 to Guest.AMIK, 12347 to Guest.AWOWOGEI
    )

    /**
     * Who sits at the table, as this player sees it. The map places the frozen guests for good; object_overrides.json
     * puts the cache's own seats (12329-12346, each on its guest's varbit) in their place: 1 the frozen guest, 0 the
     * empty chair Aris leaves behind (the generals' shared chair, 12335, is such a seat on the map already).
     */
    fun syncGuests(player: Player) {
        for (guest in Guest.values()) setVarbit(player, guest.seatVarbit, if (RecipeForDisaster.frozen(player) && !guest.freed(player)) 1 else 0, true)
    }

    /** The eighth guest is safe: Tempus Procedit, the Culinaromancer flees through his portal. */
    fun timeRestarts(player: Player) {
        RecipeForDisaster.setStage(player, PORTAL)
        lock(player, 20)
        queueScript(player, 1, QueueStrength.SOFT) { stage ->
            when (stage) {
                0 -> { sendNPCDialogue(player, NPCs.GYPSY_3385, "Now you've freed them all, I'll restart time so you can deal with the culinaromancer."); return@queueScript delayScript(player, 4) }
                1 -> { sendPlayerDialogue(player, "If you're sure...", ChatAnim.WORRIED); return@queueScript delayScript(player, 3) }
                2 -> { sendNPCDialogue(player, NPCs.GYPSY_3385, "TEMPUS PROCEDIT!", ChatAnim.ANGRY); openOverlay(player, 170); return@queueScript delayScript(player, 4) }
                3 -> { closeOverlay(player); teleport(player, CASTLE_ROOM); sendNPCDialogue(player, NPCs.CULINAROMANCER_3387, "What was that?", ChatAnim.ANGRY); return@queueScript delayScript(player, 3) }
                4 -> { sendNPCDialogue(player, NPCs.GYPSY_3385, "We have broken your feeble spell! Begone!", ChatAnim.ANGRY); return@queueScript delayScript(player, 3) }
                5 -> { sendNPCDialogue(player, NPCs.CULINAROMANCER_3387, "You DARED to meddle?", ChatAnim.FURIOUS); return@queueScript delayScript(player, 3) }
                6 -> { sendNPCDialogue(player, NPCs.CULINAROMANCER_3387, "But you cannot defeat me! I'LL BE BACK!", ChatAnim.FURIOUS); return@queueScript delayScript(player, 3) }
                7 -> { closeDialogue(player); sendMessage(player, "The Culinaromancer teleports away, leaving a portal behind him."); return@queueScript delayScript(player, 2) }
                8 -> { sendPlayerDialogue(player, "Hooray - he's gone!", ChatAnim.HAPPY); return@queueScript delayScript(player, 3) }
                9 -> { sendNPCDialogue(player, NPCs.GYPSY_3385, "One day he'll return. You must go through the portal and finish him off."); return@queueScript stopExecuting(player) }
                else -> return@queueScript stopExecuting(player)
            }
        }
    }
}

class DiningRoomListeners : InteractionListener {
    override fun defineListeners() {
        // The castle's large doors: into the frozen copy while the room is frozen, the feast's cutscene before that
        on(DiningRoom.CASTLE_DOORS, IntType.SCENERY, "open") { player, node ->
            val door = node as Scenery
            val stage = RecipeForDisaster.stage(player)
            when {
                door.location in DiningRoom.COPY_DOOR_TILES -> { teleport(player, DiningRoom.HALL); sendMessage(player, "You step out of the frozen room, and back into the castle.") }
                door.location !in DiningRoom.CASTLE_DOOR_TILES || player.location.x < 3213 -> handleAutowalkDoor(player, door)
                stage == COOK_DONE -> SecretCouncilCutscene(player).start()
                stage == FROZEN -> { teleport(player, DiningRoom.COPY_ARRIVE); sendMessage(player, "You step through the doors into the room frozen in time."); RecipeForDisaster.unlockMusic(player, "Chef Surprize") }
                else -> handleAutowalkDoor(player, door)
            }
            return@on true
        }
        on(DiningRoom.COPY_BARRIERS, IntType.SCENERY, "pass-through") { player, _ ->
            teleport(player, DiningRoom.HALL)
            sendMessage(player, "You step out of the frozen room, and back into the castle.")
            return@on true
        }

        on(NPCs.GYPSY_3385, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, ArisDialogue(), node as NPC)
            return@on true
        }

        // The frozen guests: inspect for Aris's advice, feed them their dish
        on(DiningRoom.GUEST_OBJECTS.keys.toIntArray(), IntType.SCENERY, "inspect") { player, node ->
            val guest = DiningRoom.GUEST_OBJECTS[node.id] ?: return@on false
            if (!RecipeForDisaster.frozen(player)) { sendMessage(player, "Nothing happens."); return@on true }
            val aris = findLocalAris(player)
            if (aris == null) sendMessage(player, "Aris isn't here to advise you.") else DialogueLabeller.open(player, InspectGuestDialogue(guest), aris)
            return@on true
        }
        for ((objectId, guest) in DiningRoom.GUEST_OBJECTS) {
            val foods = when (guest) {
                Guest.DWARF -> intArrayOf(Items.DWARVEN_ROCK_CAKE_7510, Items.DWARVEN_ROCK_CAKE_7509)
                Guest.DAVE -> intArrayOf(Items.SPICY_STEW_7479, Items.STEW_2003)
                else -> intArrayOf(guest.food)
            }
            onUseWith(IntType.SCENERY, foods, objectId) { player, food, node ->
                feed(player, guest, food.id, node as Scenery)
                return@onUseWith true
            }
        }
    }

    private fun findLocalAris(player: Player): NPC? = core.game.world.map.RegionManager.getLocalNPCs(player.location, 16).firstOrNull { it.id == NPCs.GYPSY_3385 }

    /** A dish on a frozen guest. */
    private fun feed(player: Player, guest: Guest, food: Int, statue: Scenery) {
        if (!RecipeForDisaster.frozen(player) || RecipeForDisaster.stage(player) >= PORTAL) { sendMessage(player, "Nothing happens."); return }
        if (guest.freed(player)) { sendMessage(player, "They have already been teleported to safety."); return }
        if (!guest.inspected(player)) { sendNPCDialogue(player, NPCs.GYPSY_3385, "Inspect them first, so I can tell you what they need!"); return }
        val aris = findLocalAris(player)
        when (guest) {
            Guest.DWARF -> if (food == Items.DWARVEN_ROCK_CAKE_7509) {
                if (aris != null) DialogueLabeller.open(player, HotRockCakeDialogue(), aris) else sendMessage(player, "The cake is far too hot to feed to anyone.")
                return
            }
            Guest.DAVE -> {
                if (!EvilDave.recipeConfirmed(player)) { sendNPCDialogue(player, NPCs.GYPSY_3385, "You should make sure that's the correct recipe first."); return }
                if (food != Items.SPICY_STEW_7479 || !EvilDave.stewMatches(player)) { sendDialogue(player, "That's not the right kind of stew."); return }
            }
            Guest.AWOWOGEI -> {
                if (Guest.AWOWOGEI.stage(player) < Awowogei.RECIPE) { sendNPCDialogue(player, NPCs.GYPSY_3385, "You should make sure that's really his favourite dish first."); return }
                if (!inEquipment(player, Items.MSPEAK_AMULET_4021)) { sendMessage(player, "Maybe you should wear your amulet of Monkeyspeak before talking to the Monkey King..."); return }
            }
            else -> {}
        }
        if (!removeItem(player, Item(food, 1))) return
        if (guest == Guest.AWOWOGEI) { DialogueLabeller.open(player, AwowogeiFedDialogue(), NPC(NPCs.AWOWOGEI_3396, player.location)); return }
        if (guest == Guest.DAVE) { removeAttribute(player, EvilDave.ATTR_STEW); addItem(player, Items.BOWL_1923) }
        if (guest == Guest.AMIK) { addItem(player, Items.EMPTY_POT_1931); sendMessage(player, "Congratulations, you have saved Sir Amik Varze.") }
        if (guest == Guest.DAVE) {
            lock(player, 12)
            queueScript(player, 1, QueueStrength.SOFT) { stage ->
                when (stage) {
                    0 -> { sendNPCDialogue(player, NPCs.EVIL_DAVE_3394, "Woah, what happened?", ChatAnim.AMAZED); return@queueScript delayScript(player, 3) }
                    1 -> { sendPlayerDialogue(player, "I've just saved you from a buffet worse than death!", ChatAnim.HAPPY); return@queueScript delayScript(player, 3) }
                    2 -> { sendNPCDialogue(player, NPCs.EVIL_DAVE_3394, "Hey, this is pretty evil stew!", ChatAnim.HAPPY); return@queueScript delayScript(player, 3) }
                    3 -> { sendPlayerDialogue(player, "Yes. Now it's very important you remember what the stew tasted like!"); return@queueScript delayScript(player, 3) }
                    4 -> { sendNPCDialogue(player, NPCs.EVIL_DAVE_3394, "Why?", ChatAnim.ASKING); return@queueScript delayScript(player, 2) }
                    5 -> { sendPlayerDialogue(player, "Because... it just is!"); return@queueScript delayScript(player, 2) }
                    6 -> { sendNPCDialogue(player, NPCs.EVIL_DAVE_3394, "Okay."); return@queueScript delayScript(player, 2) }
                    7 -> { closeDialogue(player); RecipeForDisaster.freeGuest(player, guest, null); return@queueScript stopExecuting(player) }
                    else -> return@queueScript stopExecuting(player)
                }
            }
            return
        }
        RecipeForDisaster.freeGuest(player, guest, null)
    }
}

/** Aris, when a red hot rock cake comes near the dwarf. */
class HotRockCakeDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.ANGRY, "STOP! What do you think you're doing!")
        npc(ChatAnim.ANGRY, "You can't feed him red hot rock cakes! You'll kill him! Find a way to cool them down.")
        player("Oh, ok, I'll find a way to cool them down then.")
        npc("I hear there's a rather chilly reception on top of a rather icey mountain.")
    }
}

/**
 * Chef Surprise: the secret council's feast, in a private copy of the castle (region 12850): the Culinaromancer
 * returns and Aris freezes time. The table fills 3207-3211 x 3220-3224 with the room's ring of floor around it
 * (walked on world 8); the guests sit along its sides, the Duke at its north end, and the doors are to the east.
 */
class SecretCouncilCutscene(player: Player) : Cutscene(player) {
    // Region-local tiles (global - 3200)
    private val head = 9 to 25            // 3209,3225: the Duke, then the Culinaromancer
    private val inside = 12 to 21         // 3212,3221: just inside the doors
    private val outside = 14 to 21        // 3214,3221: in the hall
    private val seats = mapOf(
        NPCs.OSMAN_3388 to (11 to 24), NPCs.LUMBRIDGE_GUIDE_3393 to (11 to 23), NPCs.EVIL_DAVE_3394 to (11 to 22), NPCs.SIR_AMIK_VARZE_3395 to (11 to 21),
        NPCs.MOUNTAIN_DWARF_3390 to (7 to 20), NPCs.PIRATE_PETE_3389 to (7 to 21), NPCs.GENERAL_BENTNOZE_3392 to (7 to 22),
        NPCs.GENERAL_WARTFACE_3391 to (7 to 23), NPCs.SKRACH_UGLOGWEE_3398 to (7 to 24)
    )
    private val awowogeiSeat = 11 to 20

    override fun setup() {
        setExit(DiningRoom.COPY_ARRIVE)
        loadRegion(12850)
        addNPC(NPCs.DUKE_HORACIO_741, head.first, head.second, Direction.SOUTH)
        for ((id, seat) in seats) addNPC(id, seat.first, seat.second, if (seat.first == 7) Direction.EAST else Direction.WEST)
        addNPC(NPCs.AWOWOGEI_3396, outside.first + 1, outside.second, Direction.WEST)
        teleport(player, outside.first + 2, outside.second)
    }

    private fun say(id: Int, text: String, anim: ChatAnim = ChatAnim.NEUTRAL) = dialogueUpdate(id, anim, text)
    private fun look(x: Int, y: Int) { moveCamera(x, y - 4, 320, 90); rotateCamera(x, y, 240, 90) }
    private fun look(id: Int) { val l = getNPC(id)?.location ?: return; look(l.x - base.x, l.y - base.y) }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(6) }
            1 -> { teleport(player, outside.first + 2, outside.second); timedUpdate(2) }
            2 -> { fadeFromBlack(); look(NPCs.DUKE_HORACIO_741); timedUpdate(5) }
            3 -> say(NPCs.DUKE_HORACIO_741, "Welcome, gentlemen, to Lumbridge Castle.")
            4 -> { look(NPCs.OSMAN_3388); say(NPCs.DUKE_HORACIO_741, "I welcome Osman, Spymaster for the Emir of Al Kharid.") }
            5 -> say(NPCs.OSMAN_3388, "I thank you for your hospitality.")
            6 -> { look(NPCs.MOUNTAIN_DWARF_3390); say(NPCs.DUKE_HORACIO_741, "I welcome the chief guard of the White Wolf Mountain dwarves.") }
            7 -> say(NPCs.MOUNTAIN_DWARF_3390, "The beer's good!", ChatAnim.OLD_HAPPY)
            8 -> { look(NPCs.PIRATE_PETE_3389); say(NPCs.DUKE_HORACIO_741, "I welcome Pirate Pete from Braindeath Island.") }
            9 -> say(NPCs.PIRATE_PETE_3389, "Your rum's got no flavour!", ChatAnim.ANNOYED)
            10 -> { look(NPCs.GENERAL_BENTNOZE_3392); say(NPCs.DUKE_HORACIO_741, "I welcome the chief of the Goblin Village.") }
            11 -> say(NPCs.GENERAL_BENTNOZE_3392, "That me! Give me chair!", ChatAnim.OLD_DISTRESSED)
            12 -> say(NPCs.GENERAL_WARTFACE_3391, "No, it me! Chair mine!", ChatAnim.OLD_DISTRESSED)
            13 -> { look(NPCs.SKRACH_UGLOGWEE_3398); say(NPCs.DUKE_HORACIO_741, "I welcome Skrach Uglogwee of the Feldip Hills ogres.") }
            14 -> say(NPCs.SKRACH_UGLOGWEE_3398, "Der ogres, dey call me Bone Cruncher.", ChatAnim.OLD_NORMAL)
            15 -> { look(NPCs.LUMBRIDGE_GUIDE_3393); say(NPCs.DUKE_HORACIO_741, "I welcome my neighbour, Phileas the Lumbridge Guide.") }
            16 -> say(NPCs.LUMBRIDGE_GUIDE_3393, "I didn't have far to travel!", ChatAnim.HAPPY)
            17 -> { look(NPCs.EVIL_DAVE_3394); say(NPCs.DUKE_HORACIO_741, "From the town of Edgeville, I welcome Evil Dave.") }
            18 -> say(NPCs.EVIL_DAVE_3394, "These secret meetings are SOOO EVIL!", ChatAnim.EVIL_LAUGH)
            19 -> { look(NPCs.SIR_AMIK_VARZE_3395); say(NPCs.DUKE_HORACIO_741, "A hearty welcome to Sir Amik Varze, leader of the White Knights...") }
            20 -> say(NPCs.SIR_AMIK_VARZE_3395, "Do get a move on!", ChatAnim.ANNOYED)
            21 -> { look(awowogeiSeat.first, awowogeiSeat.second); say(NPCs.DUKE_HORACIO_741, "...and finally, I welcome the ruler of Ape Atoll, Awowogei.") }
            22 -> { look(NPCs.DUKE_HORACIO_741); say(NPCs.DUKE_HORACIO_741, "Awowogei?", ChatAnim.ASKING) }
            23 -> { move(getNPC(NPCs.AWOWOGEI_3396)!!, head.first + 1, head.second); timedUpdate(7) }
            24 -> say(NPCs.DUKE_HORACIO_741, "Please sit down!", ChatAnim.ANNOYED)
            25 -> { getNPC(NPCs.AWOWOGEI_3396)?.sendChat("Ikik..."); timedUpdate(3) }
            26 -> { animate(getNPC(NPCs.DUKE_HORACIO_741)!!, 423); move(getNPC(NPCs.AWOWOGEI_3396)!!, head.first + 3, head.second); timedUpdate(4) }
            27 -> say(NPCs.DUKE_HORACIO_741, "SIT DOWN!", ChatAnim.FURIOUS)
            28 -> { move(getNPC(NPCs.AWOWOGEI_3396)!!, awowogeiSeat.first, awowogeiSeat.second); timedUpdate(6) }
            29 -> say(NPCs.LUMBRIDGE_GUIDE_3393, "I think he's lost his Amulet of Manspeak.", ChatAnim.THINKING)
            30 -> say(NPCs.DUKE_HORACIO_741, "Aris seems to be late...", ChatAnim.THINKING)
            31 -> { addNPC(NPCs.MYSTERIOUS_OLD_MAN_410, head.first - 1, head.second, Direction.EAST); getNPC(NPCs.MYSTERIOUS_OLD_MAN_410)?.let { it.graphics(Graphics(TELEPORT_GFX)); it.sendChat("Greetings, Horacio!") }; timedUpdate(4) }
            32 -> say(NPCs.DUKE_HORACIO_741, "Oh, what now?", ChatAnim.ANNOYED)
            33 -> { getNPC(NPCs.MYSTERIOUS_OLD_MAN_410)?.sendChat("Here you go Horacio, it's all yours!"); timedUpdate(4) }
            34 -> { getNPC(NPCs.MYSTERIOUS_OLD_MAN_410)?.let { it.graphics(Graphics(TELEPORT_GFX)); it.clear() }; timedUpdate(2) }
            35 -> say(NPCs.DUKE_HORACIO_741, "Excuse me while I deal with this...", ChatAnim.ANNOYED)
            36 -> { getNPC(NPCs.DUKE_HORACIO_741)?.let { it.graphics(Graphics(TELEPORT_GFX)); it.clear() }; timedUpdate(2) }
            37 -> { look(NPCs.OSMAN_3388); say(NPCs.OSMAN_3388, "We should do something about that old man.") }
            38 -> say(NPCs.MOUNTAIN_DWARF_3390, "Agreed.", ChatAnim.OLD_NORMAL)
            39 -> { addNPC(NPCs.EVIL_BOB_2478, 12, 19, Direction.NORTH); getNPC(NPCs.EVIL_BOB_2478)?.sendChat("Meoooooow!"); timedUpdate(3) }
            40 -> say(NPCs.OSMAN_3388, "Nooooooooooooo!", ChatAnim.SCARED)
            41 -> { getNPC(NPCs.OSMAN_3388)?.let { it.graphics(Graphics(TELEPORT_GFX)); it.clear() }; getNPC(NPCs.EVIL_BOB_2478)?.clear(); timedUpdate(2) }
            42 -> say(NPCs.MOUNTAIN_DWARF_3390, "Wow - another one!", ChatAnim.OLD_DISTRESSED)
            43 -> { look(inside.first, inside.second); move(player, inside.first, inside.second); timedUpdate(5) }
            44 -> playerDialogueUpdate(ChatAnim.HAPPY, "Ooh - nice food!")
            45 -> say(NPCs.SKRACH_UGLOGWEE_3398, "You come here.", ChatAnim.OLD_NORMAL)
            46 -> playerDialogueUpdate(ChatAnim.ASKING, "Hello?")
            47 -> say(NPCs.SKRACH_UGLOGWEE_3398, "Is you my dinner?", ChatAnim.OLD_NORMAL)
            48 -> { getNPC(NPCs.GENERAL_BENTNOZE_3392)?.sendChat("Let go!"); timedUpdate(2) }
            49 -> playerDialogueUpdate(ChatAnim.SCARED, "No, I'm not!")
            50 -> { addNPC(NPCs.CULINAROMANCER_3387, head.first, head.second, Direction.SOUTH); getNPC(NPCs.CULINAROMANCER_3387)?.graphics(Graphics(TELEPORT_GFX)); look(NPCs.CULINAROMANCER_3387); timedUpdate(3) }
            51 -> say(NPCs.CULINAROMANCER_3387, "Aha! I'm BACK!", ChatAnim.EVIL_LAUGH)
            52 -> { getNPC(NPCs.AWOWOGEI_3396)?.sendChat("Ek uhuh!"); timedUpdate(2) }
            53 -> say(NPCs.SIR_AMIK_VARZE_3395, "Did we invite you?", ChatAnim.ANNOYED)
            54 -> say(NPCs.CULINAROMANCER_3387, "Hah! Your chef did! And now I'll kill you!", ChatAnim.FURIOUS)
            55 -> { animate(getNPC(NPCs.CULINAROMANCER_3387)!!, SPELL_ANIM); for ((id, _) in seats) if (id != NPCs.OSMAN_3388) getNPC(id)?.graphics(Graphics(SPELL_GFX)); getNPC(NPCs.AWOWOGEI_3396)?.graphics(Graphics(SPELL_GFX)); getNPC(NPCs.CULINAROMANCER_3387)?.sendChat("MUAHAHAHA!"); timedUpdate(4) }
            56 -> { addNPC(NPCs.GYPSY_3385, outside.first, outside.second, Direction.WEST); move(getNPC(NPCs.GYPSY_3385)!!, inside.first, inside.second - 1); timedUpdate(4) }
            57 -> say(NPCs.GYPSY_3385, "Sorry I'm late...")
            58 -> say(NPCs.CULINAROMANCER_3387, "I remember you...", ChatAnim.SUSPICIOUS)
            59 -> { animate(getNPC(NPCs.GYPSY_3385)!!, Emotes.PANIC.animation.id); timedUpdate(2) }
            60 -> say(NPCs.GYPSY_3385, "Aaargh!", ChatAnim.SCARED)
            61 -> { animate(getNPC(NPCs.CULINAROMANCER_3387)!!, SPELL_ANIM); getNPC(NPCs.GYPSY_3385)?.graphics(Graphics(SPELL_GFX)); timedUpdate(2) }
            62 -> say(NPCs.CULINAROMANCER_3387, "Muahahaha!", ChatAnim.EVIL_LAUGH)
            63 -> { animate(getNPC(NPCs.GYPSY_3385)!!, SPELL_ANIM); say(NPCs.GYPSY_3385, "TEMPUS CESSIT!", ChatAnim.ANGRY) }
            64 -> { player.interfaceManager.closeOverlay(); openOverlay(player, 170); timedUpdate(4) }
            65 -> { closeOverlay(player); say(NPCs.GYPSY_3385, "${player.username}, you must help me defeat this evil!") }
            66 -> end { RecipeForDisaster.setStage(player, FROZEN); sendMessage(player, "Time stands still in the dining room. Only you and Aris can move.") }
        }
    }

    companion object {
        const val TELEPORT_GFX = 86
        const val SPELL_GFX = 287
        const val SPELL_ANIM = 1979
    }
}
