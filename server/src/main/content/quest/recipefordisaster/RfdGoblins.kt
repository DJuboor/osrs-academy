package content.quest.recipefordisaster

import core.api.*
import core.api.utils.CameraShakeType
import core.game.activity.Cutscene
import core.game.component.Component
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.MovementPulse
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.world.map.Direction
import core.game.world.map.Location
import core.game.world.map.path.Pathfinder
import core.game.world.map.zone.ZoneBorders
import core.game.world.update.flag.context.Graphics
import org.rs09.consts.Components
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Sounds

/**
 * Freeing the Goblin generals: Wartface and Bentnoze can't agree on a dish, so Mudknuckles, the goblin cook in the
 * cellar under Goblin Village, makes the slop of compromise from orange slices that aren't orange (blue dye), maggots
 * that aren't bland (spice on fishing bait) and bread that isn't crunchy (water), once his charcoal experiment has
 * blown him onto the wall and the cauldron through the village's roof ([CauldronCutscene]). From then on the player
 * has the blown-up kitchen, the copy Jagex drew 40 tiles south of the clean one, and sees the hole above it. Progress is the GOBLINS attribute: 1 inspected, 2 charcoal asked for,
 * 3 the cauldron went off and he told you the recipe, 4 slop received.
 */
object GoblinGenerals {
    const val CHARCOAL_ASKED = 2
    const val EXPLODED = 3
    const val SLOP_GIVEN = 4

    val COOK = Location(2978, 9910, 0)                   // Mudknuckles beside his cauldron (12400 at 2980,9910) in the kitchen under the village (walked on world 8)
    val LADDER_DOWN = Location(2960, 3507, 0)            // the village's ladder (12389); the kitchen's ladder back up is 12390 at 2981,9916
    val CELLAR_ARRIVE = Location(2980, 9914, 0)
    val LADDER_UP = Location(2981, 9916, 0)
    const val LADDER_UP_ID = 12390

    /** The blown-up kitchen: the same room 40 tiles south, sooty, with the crater and its own ladder (12391). */
    val CHARRED_ARRIVE = Location(2981, 9875, 0)
    val CHARRED_LADDER_UP = Location(2981, 9876, 0)
    const val CHARRED_LADDER_UP_ID = 12391
    val CHARRED_COOK = Location(2981, 9868, 0)           // in front of the wall he was blown onto
    private val CLEAN_KITCHEN = ZoneBorders(2972, 9904, 2990, 9919)

    /** Jagex's 100goblin_explosion: the house over the kitchen whole (0), with the roof flying off (1), or with the hole (2). */
    const val ROOF_VARBIT = 1868
    const val ROOF_BLAST = 1
    const val ROOF_HOLE = 2

    /** The cook takes his charcoal ground as well. */
    val CHARCOAL = intArrayOf(Items.CHARCOAL_973, Items.GROUND_CHARCOAL_704)

    fun hasAllIngredients(player: Player) = inInventory(player, Items.DYED_ORANGE_7514) && inInventory(player, Items.SPICY_MAGGOTS_7513) && inInventory(player, Items.SOGGY_BREAD_7512)
    fun hasCharcoal(player: Player) = CHARCOAL.any { inInventory(player, it) }

    /** Whether the cauldron has gone off for this player. */
    fun exploded(player: Player) = Guest.GOBLINS.stage(player) >= EXPLODED || Guest.GOBLINS.freed(player)

    /** The ladder in the village leads to the kitchen as the player left it. */
    fun kitchen(player: Player): Location = if (exploded(player)) CHARRED_ARRIVE else CELLAR_ARRIVE

    /** The house in the village as the player's own progress has it; a player who logged out in the clean kitchen wakes in the burnt one. */
    fun sync(player: Player) {
        setVarbit(player, ROOF_VARBIT, if (exploded(player)) ROOF_HOLE else 0)
        if (exploded(player) && CLEAN_KITCHEN.insideBorder(player)) teleport(player, CHARRED_ARRIVE)
    }

    /** The experiment: the charcoal is spent and the progress saved first, so a player who logs out of the scene misses only the scene. */
    fun explode(player: Player) {
        val charcoal = CHARCOAL.firstOrNull { inInventory(player, it) } ?: return
        if (!removeItem(player, Item(charcoal, 1))) return
        Guest.GOBLINS.setStage(player, EXPLODED)
        CauldronCutscene(player).start()
    }
}

/**
 * Mudknuckles' experiment: the cauldron shakes and blows up in the kitchen, flies out through the roof past the goblins
 * of the village, and leaves him stuck to the south wall of the burnt kitchen. Scenery, people, animations, graphics
 * and sounds are the ones Jagex made for it (the names are those of the cache); the lines are the original's.
 */
class CauldronCutscene(player: Player) : Cutscene(player) {
    private lateinit var cook: NPC
    private lateinit var listener: NPC
    private lateinit var passer: NPC

    override fun setup() {
        setExit(GoblinGenerals.CHARRED_ARRIVE)
    }

    private fun cast(id: Int, x: Int, y: Int, facing: Direction): NPC { addNPC(id, x, y, facing); return getNPCs(id).last() }
    private fun cauldron(id: Int) { getObject(CAULDRON_X, CAULDRON_Y)?.let { replaceScenery(it, id, -1) } }
    private fun white(overlay: Int) { player.interfaceManager.closeOverlay(); player.interfaceManager.openOverlay(Component(overlay)) }

    override fun runStage(stage: Int) {
        when (stage) {
            0 -> { fadeToBlack(); timedUpdate(5) }
            // The kitchen: both behind the cauldron, seen from the ladder's side
            1 -> {
                loadRegion(KITCHEN)
                cook = cast(NPCs.GOBLIN_COOK_3413, 37, 53, Direction.NORTH)
                teleport(player, 39, 53)
                timedUpdate(2)
            }
            2 -> { face(player, base.transform(39, 56, 0)); moveCamera(36, 59, 380); rotateCamera(38, 53, 120); timedUpdate(1) }
            3 -> { fadeFromBlack(); sendMessage(player, "You both gather around the cauldron."); timedUpdate(4) }
            4 -> { closeOverlay(); sendChat(player, "Are you sure this is a good idea?"); timedUpdate(4) }
            5 -> { sendChat(cook, "Absolutely, best idea Mudknuckles ever had."); timedUpdate(4) }
            6 -> { sendChat(player, "I'm really not convinced that..."); timedUpdate(3) }
            7 -> { cauldron(SHAKING); playAudio(player, Sounds.CAULDRON_SHAKE_INITIAL_1025); sendMessage(player, "The cauldron begins to shake."); timedUpdate(2) }
            8 -> { animate(player, PANIC); playAudio(player, Sounds.CAULDRON_SHAKE_1024); sendChat(player, "Should it shake like that?"); timedUpdate(4) }
            9 -> {
                shakeCamera(CameraShakeType.TRUCK, 0, 2, 128, 4)
                playAudio(player, Sounds.CAULDRON_SHAKE_LOOP_1026)
                sendMessage(player, "The ground begins to rumble.")
                // he runs for the corner past the shelves
                player.pulseManager.run(object : MovementPulse(player, base.transform(43, 54, 0), Pathfinder.SMART, true) { override fun pulse() = true })
                timedUpdate(4)
            }
            10 -> { sendChat(cook, "It fine, it..."); timedUpdate(2) }
            11 -> {
                cauldron(EXPLOSION)
                playAudio(player, Sounds.CAULDRON_EXPLODES_1021)
                sendMessage(player, "The cauldron explodes!")
                animate(cook, THROWN_BACK)
                white(Components.FADE_TO_WHITE_122)      // with the fireball: its animation puts the cauldron back a second later
                timedUpdate(3)
            }
            12 -> { playAudio(player, Sounds.CAULDRON_OUTSIDE_FIRST_1020); timedUpdate(1) }
            // The village above
            13 -> {
                camera.reset()
                loadRegion(VILLAGE)
                setVarbit(player, GoblinGenerals.ROOF_VARBIT, 0)
                listener = cast(NPCs.GOBLIN_4483, 12, 50, Direction.EAST)
                passer = cast(NPCs.GOBLIN_4488, 11, 43, Direction.NORTH)
                teleport(player, 5, 45)                  // out of sight, in the hut across the way
                timedUpdate(2)
            }
            14 -> { moveCamera(10, 57, 850); rotateCamera(14, 48, 250); timedUpdate(1) }
            15 -> { white(Components.FADE_FROM_WHITE_177); timedUpdate(3) }
            16 -> { closeOverlay(); sendChat(listener, "What that noise?"); move(passer, 11, 48); timedUpdate(5) }
            17 -> { face(listener, passer); face(passer, listener); sendChat(listener, "You just hear that?"); timedUpdate(3) }
            18 -> { sendChat(passer, "Hear what?"); timedUpdate(3) }
            19 -> {
                shakeCamera(CameraShakeType.TRUCK, 0, 2, 128, 4)
                playAudio(player, Sounds.CAULDRON_OUTSIDE_SECOND_1023)
                sendChat(listener, "Now there shaking too!")
                timedUpdate(4)
            }
            20 -> {
                val roof = base.transform(ROOF_X, ROOF_Y, 0)
                setVarbit(player, GoblinGenerals.ROOF_VARBIT, GoblinGenerals.ROOF_BLAST)
                playAudio(player, Sounds.CAULDRON_OUTSIDE_1022)
                sendGraphics(Graphics(ROOF_FLAMES, ROOF_HEIGHT), roof)
                Projectile.create(roof, roof.transform(-4, -12, 0), FLYING_CAULDRON, 40, 200, 0, 120, 50, 0).send()
                face(listener, roof); face(passer, roof)
                timedUpdate(1)
            }
            21 -> { setVarbit(player, GoblinGenerals.ROOF_VARBIT, GoblinGenerals.ROOF_HOLE); timedUpdate(3) }
            22 -> { resetShake(); timedUpdate(1) }
            23 -> { face(passer, listener); sendChat(passer, "Ah. That'd be Mudknuckles again then."); timedUpdate(5) }
            24 -> { fadeToBlack(); timedUpdate(5) }
            // What is left of the kitchen
            25 -> {
                camera.reset()
                loadRegion(KITCHEN)
                cook = cast(NPCs.GOBLIN_COOK_3415, 37, 10, Direction.NORTH)
                teleport(player, 37, 17)
                timedUpdate(2)
            }
            26 -> { face(player, base.transform(37, 12, 0)); moveCamera(40, 21, 550); rotateCamera(37, 14, 100); timedUpdate(1) }
            27 -> { fadeFromBlack(); timedUpdate(4) }
            28 -> { closeOverlay(); sendChat(player, "Mudknuckles?"); timedUpdate(4) }
            29 -> { moveCamera(37, 15, 300); rotateCamera(37, 10, 200); timedUpdate(3) }
            30 -> { animate(cook, FALL_FROM_WALL); playAudio(player, Sounds.GOBLIN_FALLS_1028, 60); timedUpdate(5) }
            31 -> { cook.transform(NPCs.GOBLIN_COOK_3414); sendChat(cook, "It..."); timedUpdate(3) }
            32 -> { sendChat(cook, "It worked!"); timedUpdate(4) }
            33 -> { moveCamera(40, 21, 550); rotateCamera(37, 14, 100); sendChat(player, "It did... ?!"); timedUpdate(4) }
            34 -> end { GoblinGenerals.sync(player) }
        }
    }

    private fun resetShake() { moveCamera(10, 57, 850); rotateCamera(14, 48, 250) }

    companion object {
        private const val KITCHEN = 11930
        private const val VILLAGE = 11830
        private const val CAULDRON_X = 36
        private const val CAULDRON_Y = 54
        private const val SHAKING = 12401          // 100goblin_cauldron_shake
        private const val EXPLOSION = 12402        // 100goblin_cauldron_blast
        private const val PANIC = 2105
        private const val THROWN_BACK = 3400
        private const val FALL_FROM_WALL = 3402
        private const val FLYING_CAULDRON = 581
        private const val ROOF_FLAMES = 582
        private const val ROOF_X = 16
        private const val ROOF_Y = 49
        private const val ROOF_HEIGHT = 200
    }
}

class RfdGoblinListeners : InteractionListener, LoginListener, StartupListener {
    override fun login(player: Player) { runTask(player, 1) { GoblinGenerals.sync(player) } } // the save is read after this

    override fun startup() {
        core.game.node.entity.npc.NPC.create(NPCs.GOBLIN_COOK_3414, GoblinGenerals.CHARRED_COOK).also { it.isWalks = true; it.walkRadius = 3; it.init() }
    }

    override fun defineListeners() {
        // Down to Mudknuckles' kitchen and back
        on(12389, IntType.SCENERY, "climb-down") { player, node ->
            // the id is other ladders' too (the brass-key shed's, down to Edgeville Dungeon): false here does not fall
            // through to the generic ladder, and a resident stood in that shed for 551 calls
            if (node.location != GoblinGenerals.LADDER_DOWN) return@on core.game.global.action.ClimbActionHandler.climbLadder(player, node.asScenery(), "climb-down")
            teleport(player, GoblinGenerals.kitchen(player))
            return@on true
        }
        on(GoblinGenerals.CHARRED_LADDER_UP_ID, IntType.SCENERY, "climb-up") { player, _ ->
            teleport(player, GoblinGenerals.LADDER_DOWN.transform(0, -1, 0))
            return@on true
        }
        on(GoblinGenerals.LADDER_UP_ID, IntType.SCENERY, "climb-up") { player, node ->
            if (node.location != GoblinGenerals.LADDER_UP) return@on core.game.global.action.ClimbActionHandler.climbLadder(player, node.asScenery(), "climb-up")
            teleport(player, GoblinGenerals.LADDER_DOWN.transform(0, -1, 0))
            return@on true
        }
        on(intArrayOf(NPCs.GENERAL_WARTFACE_4494, NPCs.GENERAL_BENTNOZE_4493), IntType.NPC, "talk-to") { player, node ->
            if (content.quest.anothersliceofham.AnotherSliceOfHam.answer(player, node as NPC)) return@on true // academy: Another Slice of H.A.M.
            // academy: Goblin Diplomacy until it is done, and The Lost Tribe's question (stage 43), are the generals' own
            // dialogue plugin (GDiplomacyCutscene.GoblinGeneralDialogue); this listener took every Talk-to from it
            if (getQuestStage(player, content.data.Quests.GOBLIN_DIPLOMACY) < 100 || getQuestStage(player, content.data.Quests.THE_LOST_TRIBE) == 43)
                return@on player.dialogueInterpreter.open(node.id, node)
            DialogueLabeller.open(player, GeneralsVillageDialogue(), node as NPC)
            return@on true
        }
        on(intArrayOf(NPCs.GOBLIN_COOK_3413, NPCs.GOBLIN_COOK_3414), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, MudknucklesDialogue(), node as NPC)
            return@on true
        }
        onUseWith(IntType.NPC, GoblinGenerals.CHARCOAL, NPCs.GOBLIN_COOK_3413) { player, _, node ->
            DialogueLabeller.open(player, MudknucklesDialogue(), node as NPC)
            return@onUseWith true
        }

        // Orange slices that aren't orange: blue, green or purple; the other dyes are too close to it
        onUseWith(IntType.ITEM, DYES, Items.ORANGE_SLICES_2112) { player, dye, slices ->
            if (removeItem(player, Item(dye.id, 1)) && removeItem(player, Item(slices.id, 1))) {
                addItem(player, Items.DYED_ORANGE_7514)
                sendMessage(player, "You add the dye to the oranges. They turn an appealing greyish brown colour.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, WEAK_DYES, Items.ORANGE_SLICES_2112) { player, _, _ ->
            sendMessage(player, "I doubt this dye will affect the colour significantly.")
            sendMessage(player, "Maybe a different colour of dye would be more effective.")
            return@onUseWith true
        }
        // Maggots that aren't bland: a light dusting, so the spice is kept
        onUseWith(IntType.ITEM, intArrayOf(Items.SPICE_2007, Items.GNOME_SPICE_2169), Items.FISHING_BAIT_313) { player, _, bait ->
            if (removeItem(player, Item(bait.id, 1))) {
                addItem(player, Items.SPICY_MAGGOTS_7513)
                sendMessage(player, "You add a light dusting of spices to the maggots.")
            }
            return@onUseWith true
        }
        // Bread that isn't crunchy
        for ((water, empty) in WATER) onUseWith(IntType.ITEM, water, Items.BREAD_2309) { player, _, bread ->
            if (removeItem(player, Item(water, 1)) && removeItem(player, Item(bread.id, 1))) {
                addItem(player, Items.SOGGY_BREAD_7512)
                addItem(player, empty)
                sendMessage(player, "You soak the nice crispy bread until it becomes slimy to the touch.")
            }
            return@onUseWith true
        }
    }

    companion object {
        private val DYES = intArrayOf(Items.BLUE_DYE_1767, Items.GREEN_DYE_1771, Items.PURPLE_DYE_1773)
        private val WEAK_DYES = intArrayOf(Items.RED_DYE_1763, Items.YELLOW_DYE_1765, Items.ORANGE_DYE_1769, Items.PINK_DYE_6955)
        private val WATER = mapOf(Items.BUCKET_OF_WATER_1929 to Items.BUCKET_1925, Items.JUG_OF_WATER_1937 to Items.JUG_1935, Items.BOWL_OF_WATER_1921 to Items.BOWL_1923)
    }
}

/** Wartface and Bentnoze at home in Goblin Village. */
class GeneralsVillageDialogue : DialogueLabeller() {
    override fun addConversation() {
        options(
            DialogueOption("food", "Can I ask about what food you like?", expression = ChatAnim.ASKING, optionIf = { p, _ -> Guest.GOBLINS.inspected(p) && !Guest.GOBLINS.freed(p) }),
            DialogueOption("life", "So how is life for the goblins?", expression = ChatAnim.ASKING)
        )
        label("food")
            npc(ChatAnim.OLD_NORMAL, NPCs.GENERAL_WARTFACE_4494, "What? Why?")
            options(
                DialogueOption("spell", "I need to save you from the Culinaromancer's spell."),
                DialogueOption("market", "Market research."),
                DialogueOption("no_reason", "Erm... no particular reason.")
            )
        label("spell")
            npc(ChatAnim.OLD_NORMAL, NPCs.GENERAL_BENTNOZE_4493, "From who's what?")
            player("At the council meeting in Lumbridge, there was a Culinaromancer who tried to cast an evil spell on you!")
            npc(ChatAnim.OLD_NORMAL, NPCs.GENERAL_WARTFACE_4494, "Lumbridge...?")
            npc(ChatAnim.OLD_NORMAL, NPCs.GENERAL_WARTFACE_4494, "Oh yeah. Me remember. Me was goblin representy thingy.")
            npc(ChatAnim.OLD_DISTRESSED, NPCs.GENERAL_BENTNOZE_4493, "No you weren't! That was me!")
            player("Never mind that, don't you remember the spell?")
            npc(ChatAnim.OLD_NORMAL, NPCs.GENERAL_BENTNOZE_4493, "All me remember is Wartface stealin' chair!")
            npc(ChatAnim.OLD_DISTRESSED, NPCs.GENERAL_WARTFACE_4494, "Weren't your chair. You shouldn' even've been there!")
            player("But...")
            npc(ChatAnim.OLD_NORMAL, NPCs.GENERAL_BENTNOZE_4493, "I there before you were. So I get chair...")
            player(ChatAnim.ANNOYED, "Never mind.")
        label("market")
            npc(ChatAnim.OLD_NORMAL, NPCs.GENERAL_WARTFACE_4494, "But us never use your markets.")
            player("Exactly. That's why we need to find out what goblins eat, so we can better cater to your needs.")
            npc(ChatAnim.OLD_NOT_INTERESTED, NPCs.GENERAL_BENTNOZE_4493, "Go away human, we busy.")
            player("But it'll only take a minute of your time.")
            npc(ChatAnim.OLD_DISTRESSED, NPCs.GENERAL_BENTNOZE_4493, "I said we busy!")
        label("no_reason")
            npc(ChatAnim.OLD_NOT_INTERESTED, NPCs.GENERAL_WARTFACE_4494, "Me see no particular reason to answer you then.")
        label("life")
            npc(ChatAnim.OLD_NORMAL, "Life good. Goblins is strong, village is ours, and Wartface's armour is the wrong colour.")
            npc(ChatAnim.OLD_DISTRESSED, NPCs.GENERAL_WARTFACE_4494, "Is not! Bentnoze's is!")
    }
}

/** Mudknuckles, the goblin cook in the cellar, before and after his experiment. */
class MudknucklesDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            when {
                Guest.GOBLINS.stage(player) >= GoblinGenerals.EXPLODED -> loadLabel(player, "burnt")
                else -> loadLabel(player, "busy")
            }
        }

        label("busy")
            npc(ChatAnim.OLD_NOT_INTERESTED, "Go away human, me's busy here!")
            player(ChatAnim.ASKING, "Busy doing what?")
            npc(ChatAnim.OLD_NORMAL, "Me's working on new way of cooking. Will be most famous-est goblin cook ever.")
            options(
                DialogueOption("charcoal_got", "I've got the charcoal you were after.", optionIf = { p, _ -> Guest.GOBLINS.stage(p) == GoblinGenerals.CHARCOAL_ASKED && GoblinGenerals.hasCharcoal(p) }),
                DialogueOption("new_way", "What is this new way of cooking?", expression = ChatAnim.ASKING),
                DialogueOption("help", "I need your help...", "I need your help. Wartface and Bentnoze have been trapped by a terrible curse!", optionIf = { p, _ -> Guest.GOBLINS.inspected(p) }),
                DialogueOption("leave", "Well, I guess I'll leave you to it.")
            )
        label("new_way")
            npc(ChatAnim.OLD_NORMAL, "Got the idea from the dwarves. Saw them playing with something. They called it a malty canned nun or summat. Used lotsa heat and bright light.")
            npc(ChatAnim.OLD_NORMAL, "Wouldn't tell Mudknuckles how it worked of course. But I figured it out. Mudknuckles is smarter than them. Now I'm gonna be able to cook better'n anyone. And faster too, yes.")
            options(
                DialogueOption("help", "I need your help...", "I need your help. Wartface and Bentnoze have been trapped by a terrible curse!", optionIf = { p, _ -> Guest.GOBLINS.inspected(p) }),
                DialogueOption("luck", "Well, good luck with that.")
            )
        label("luck")
            npc(ChatAnim.OLD_NORMAL, "No luck. Will work cos Mudknuckles destined for great things.")
        label("help")
            npc(ChatAnim.OLD_NORMAL, "Oh, maybe that why Mudknuckles not been shouted at recently.")
            npc(ChatAnim.OLD_NORMAL, "Hmmm, s'pose me should help. But first Mudknuckles must finish experiment. Unfortunately is missing one vital ingredient.")
            options(
                DialogueOption("what_need", "What do you need? Maybe I can get it for you.", expression = ChatAnim.ASKING),
                DialogueOption("later", "I guess I'll come back later then.")
            )
        label("what_need")
            npc(ChatAnim.OLD_NORMAL, "Is called charcoal. Mudknuckles hear you can get it from shops on Karamja, but the customs officers, they no like goblins any more.")
            npc(ChatAnim.OLD_NORMAL, "Burnt trees, they good too. Smash 'em up with axes. But Mudknuckles only knows of burnt trees in the wilderness, and Mudknuckles too afraid to go there.")
            player("Ok, I'll see what I can do.")
            exec { player, _ -> Guest.GOBLINS.setStage(player, GoblinGenerals.CHARCOAL_ASKED) }
        label("later")
        label("leave")
            npc(ChatAnim.OLD_NORMAL, "Yes, Mudknuckles too busy to talk.")
        label("charcoal_got")
            npc(ChatAnim.OLD_HAPPY, "Really? Then no time to lose. Mudknuckles already have everything else. Sulphur 'n stuff.")
            player(ChatAnim.WORRIED, "Sulphur? Er...")
            npc(ChatAnim.OLD_NORMAL, "Must be moving. Follow me.")
            exec { player, _ -> GoblinGenerals.explode(player) }

        label("burnt")
            npc(ChatAnim.OLD_HAPPY, NPCs.GOBLIN_COOK_3414, "You the human who helped me. Mudknuckles is very grateful, will be famous real soon now. Is just collecting results. And so many results! On walls, on ceiling, everywhere!")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "I thinking of calling it fast food, 'cos of how fast it goes from raw to burnt, see?")
            options(
                DialogueOption("great", "That sounds like a great idea."),
                DialogueOption("sell", "Do you think that will sell?", "Do you think that will sell? Like you said, it's burnt.", ChatAnim.ASKING),
                DialogueOption("got_ingredients", "I've got the ingredients we need...", "I've got the ingredients we need to make a meal for Wartface and Bentnoze.", optionIf = { p, _ -> Guest.GOBLINS.stage(p) == GoblinGenerals.EXPLODED && GoblinGenerals.hasAllIngredients(p) && getAttribute(p, "rfd:goblins-recipe", false) }),
                DialogueOption("help2", "I need your help...", skipPlayer = true, optionIf = { p, _ -> !Guest.GOBLINS.freed(p) }),
                DialogueOption("experiment", "I'll leave you to your experimentation then.")
            )
        label("great")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "You think so? Everyone else think Mudknuckles crazy. Seem think explosive cooking might be dangerous or summat.")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Can't see why. Not like you gonna get food poisoning. Food is very well cooked.")
            player(ChatAnim.THINKING, "Er... yes... I'm sure food poisoning was what they were worried about.")
        label("sell")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "So maybe some imperfections, but fast food will sell. People buy anything when in hurry, even if does taste like sawdust.")
        label("experiment")
            player("I'll leave you to your experimentation then.")
        label("help2")
            exec { player, _ ->
                when {
                    Guest.GOBLINS.stage(player) >= GoblinGenerals.SLOP_GIVEN && inInventory(player, Items.SLOP_OF_COMPROMISE_7511) -> loadLabel(player, "sure")
                    Guest.GOBLINS.stage(player) >= GoblinGenerals.SLOP_GIVEN -> loadLabel(player, "lost_slop")
                    getAttribute(player, "rfd:goblins-recipe", false) -> loadLabel(player, "recipe_again")
                    else -> loadLabel(player, "recipe")
                }
            }
        label("recipe")
            player("I need your help...")
            npc(ChatAnim.OLD_HAPPY, NPCs.GOBLIN_COOK_3414, "Yes, yes, Mudknuckles very grateful, how can I help?")
            player("Your leaders, Wartface and Bentnoze, have been trapped by a terrible curse!")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "So that's why Mudknuckles not been shouted at recently. But how can I be helping? Cooking and magic no mix.")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Tried that before, Mudknuckles had some very angry wizards at door after trying to burn staffs to cook on.")
            player("I need to create a dish that both of the Generals would eat to save them from the curse.")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Oh...")
            player(ChatAnim.ASKING, "What?")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Is impossible. Mudknuckles try it before, but their requests, they make no sense.")
            player(ChatAnim.ASKING, "Why, what did they want?")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Well Bentnoze wanted fruit in the dish. But Wartface, only fruit he eat is sliced oranges.")
            player("That doesn't sound too bad.")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Maybe, but Bentnoze objects to the colour.")
            player(ChatAnim.ASKING, "Anything else?")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Wartface, he want some nice juicy maggots.")
            player(ChatAnim.ASKING, "Where can I get maggots?")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Humans use them all the time for fishing. Mudknuckles think this a crazy waste of maggots mind, but each to their own.")
            player("Each to their own indeed, but what's the problem?")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Bentnoze not like maggots, say they're too bland. Would only eat them if they spicier.")
            player("Ok, is there anything other than orange slices and maggots?")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Bentnoze asked for some bread in the mix.")
            player("Let me guess, Wartface complained right?")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Yep, Wartface think bread too crunchy. He prefer slimier soggier food, like the maggots.")
            player("So let me get this straight. I need orange slices which aren't orange, maggots that aren't bland, and bread which isn't crunchy?")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Yep, 'bout sums it up. Bring 'em all to me and Mudknuckles will make suitable dish.")
            player(ChatAnim.ROLLING_EYES, "Wonderful. Well, I guess I'll have to see what I can do.")
            exec { player, _ -> setAttribute(player, "/save:rfd:goblins-recipe", true) }
        label("recipe_again")
            player("I need your help. About that dish that both Wartface and Bentnoze would eat...")
            options(
                DialogueOption("q_orange", "What was the problem with the orange slices?", expression = ChatAnim.ASKING),
                DialogueOption("q_maggots", "Why did Bentnoze object to the maggots?", expression = ChatAnim.ASKING),
                DialogueOption("q_bread", "What did Wartface have against bread?", expression = ChatAnim.ASKING)
            )
        label("q_orange")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Well Bentnoze wanted fruit in the dish. But Wartface, only fruit he eat is sliced oranges, and Bentnoze object to the colour of them.")
        label("q_maggots")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Bentnoze not like maggots, say they're too bland. Would only eat them if they spicier.")
        label("q_bread")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Wartface think bread too crunchy. He prefer his food to be soggier.")
        label("got_ingredients")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Mudknuckles is confused. Ingredients make no sense. But give 'em here and Mudknuckles make what you need.")
            exec { player, _ ->
                removeItem(player, Item(Items.DYED_ORANGE_7514, 1)); removeItem(player, Item(Items.SPICY_MAGGOTS_7513, 1)); removeItem(player, Item(Items.SOGGY_BREAD_7512, 1))
                addItem(player, Items.SLOP_OF_COMPROMISE_7511)
                Guest.GOBLINS.setStage(player, GoblinGenerals.SLOP_GIVEN)
            }
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "There you go, but don't go blaming Mudknuckles if doesn't work.")
            item(Item(Items.SLOP_OF_COMPROMISE_7511), "The goblin hands you a bowl containing some kind of indescribable grey mush.")
            player(ChatAnim.HAPPY, "Great, thanks!")
        label("sure")
            player(ChatAnim.ASKING, "I need your help. Are you sure Wartface and Bentnoze will both eat this dish we've made?")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Highly unlikely, but is best Mudknuckles can come up with am afraid.")
        label("lost_slop")
            player(ChatAnim.SAD, "I need your help. I lost the dish you gave to me to save Wartface and Bentnoze.")
            npc(ChatAnim.OLD_NORMAL, NPCs.GOBLIN_COOK_3414, "Is ok, Mudknuckles make plenty. Take some more.")
            exec { player, _ -> addItem(player, Items.SLOP_OF_COMPROMISE_7511) }
            item(Item(Items.SLOP_OF_COMPROMISE_7511), "The goblin hands you another bowl of the appealing grey mush.")
    }
}
