package content.quest.recipefordisaster

import content.skill.summoning.Pet
import core.api.*
import core.cache.def.impl.SceneryDefinition
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Freeing Pirate Pete: fishcakes of ground cod, ground kelp, ground giant crab meat and breadcrumbs. Murphy at Port
 * Khazard rigs a fishbowl into diving gear and takes you down off Mudskipper Point; the kelp grows there, Nung the
 * mogre keeps the giant crabs penned and wants five mudskipper hides, then a needle and three bronze wire. Rocks in
 * your pockets let you stand on the sea bed to fight. Progress is the PETE attribute: 1 inspected, 2 the Cook found
 * the recipe, 3 Murphy explained diving, 4 the apparatus is made, 5 Nung wants hides, 6 the hides are in (he wants
 * wire), 7 the pen is yours, 8 the Cook explained how to combine.
 */
object PiratePete {
    const val RECIPE = 2
    const val MURPHY = 3
    const val APPARATUS = 4
    const val NUNG = 5
    const val HIDES = 6
    const val PEN = 7
    const val COMBINE = 8

    const val ATTR_HIDES = "/save:rfd:pete-hides"       // mudskipper hides given to Nung, 0..5
    const val ATTR_ROCKS = "rfd:rocks"                  // rocks in your pockets under the sea, 0..5 (gone when you surface)
    const val HIDES_NEEDED = 5
    const val ROCKS_NEEDED = 5
    const val WIRE_NEEDED = 3
    const val MAX_WEIGHT = 27.0
    const val GRIND = 364

    // The sea bed off Mudskipper Point is plane 1 of the region under it (observed on world 8): Murphy's anchor at
    // 2963,9477, the kelp beds, the mudskippers' cavern entrance at 2949-2950,9516 and the crab pen's door at 2974-2975,9514
    val DIVE_ARRIVE = Location(2964, 9479, 1)
    val SURFACE = Location(2667, 3161, 0)
    val SEA_BED = ZoneBorders(2944, 9472, 3007, 9535, 1, true)
    val CAVE_INSIDE = Location(2950, 9520, 1)
    val CAVE_OUTSIDE = Location(2950, 9515, 1)
    val PEN_INSIDE = Location(2975, 9516, 1)
    val PEN_OUTSIDE = Location(2975, 9513, 1)

    val INGREDIENTS = intArrayOf(Items.GROUND_COD_7528, Items.GROUND_KELP_7517, Items.GROUND_CRAB_MEAT_7527, Items.BREADCRUMBS_7515)

    fun hasAllIngredients(player: Player) = INGREDIENTS.all { inInventory(player, it) }
    fun rocks(player: Player) = getAttribute(player, ATTR_ROCKS, 0)
    fun wearingGear(player: Player) = inEquipment(player, Items.FISHBOWL_HELMET_7534) && inEquipment(player, Items.DIVING_APPARATUS_7535)
    fun hasGear(player: Player) = inEquipmentOrInventory(player, Items.FISHBOWL_HELMET_7534) && inEquipmentOrInventory(player, Items.DIVING_APPARATUS_7535)
    fun canFightUnderwater(player: Player) = rocks(player) >= ROCKS_NEEDED

    /** Over the side of Murphy's boat and down to the sea bed. */
    fun dive(player: Player) {
        lock(player, 6)
        sendMessage(player, "You put on your diving gear and go over the side of the boat...")
        runTask(player, 3) {
            teleport(player, DIVE_ARRIVE)
            sendMessage(player, "...and sink gently down to the sea bed.")
            RecipeForDisaster.unlockMusic(player, "Davy Jones' Locker")
        }
    }
}

class RfdPiratePeteListeners : InteractionListener {
    companion object {
        const val KELP = 12478                                   // the kelp beds (scenery ids observed on world 8)
        val CAVE_ENTRANCE = intArrayOf(12460, 12461)
        val CAVE_EXIT = intArrayOf(12462, 12463)
        val PEN_DOOR = intArrayOf(12467, 12468)
        const val ANCHOR = 12475
    }

    override fun defineListeners() {
        on(intArrayOf(NPCs.MURPHY_463, NPCs.MURPHY_464), IntType.NPC, "talk-to") { player, node ->
            if (Guest.PETE.stage(player) >= PiratePete.RECIPE && !Guest.PETE.freed(player)) DialogueLabeller.open(player, MurphyRfdDialogue(), node as NPC)
            else DialogueLabeller.open(player, content.minigame.fishingtrawler.MurphyDialogue(), node as NPC)
            return@on true
        }
        on(NPCs.NUNG_3465, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, NungDialogue(), node as NPC)
            return@on true
        }
        onUseWith(IntType.NPC, Items.MUDSKIPPER_HIDE_7532, NPCs.NUNG_3465) { player, _, node ->
            DialogueLabeller.open(player, NungDialogue(), node as NPC)
            return@onUseWith true
        }
        on(NPCs.MOGRE_GUARD_3420, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, MogreGuardDialogue(false), node as NPC)
            return@on true
        }

        // Grinding and slicing
        onUseWith(IntType.ITEM, Items.PESTLE_AND_MORTAR_233, Items.RAW_COD_341, Items.KELP_7516, Items.CRAB_MEAT_7518) { player, _, with ->
            if (Guest.PETE.stage(player) < PiratePete.RECIPE) { sendMessage(player, "You see no reason to grind that up."); return@onUseWith true }
            val (result, text) = when (with.id) {
                Items.RAW_COD_341 -> Items.GROUND_COD_7528 to "You grind the Cod into a paste."
                Items.KELP_7516 -> Items.GROUND_KELP_7517 to "You grind the Kelp into flakes."
                else -> Items.GROUND_CRAB_MEAT_7527 to "You grind the Giant Crab meat into a paste."
            }
            if (removeItem(player, Item(with.id, 1))) { animate(player, PiratePete.GRIND); addItem(player, result); sendMessage(player, text) }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.KNIFE_946, Items.BREAD_2309) { player, _, bread ->
            if (Guest.PETE.stage(player) < PiratePete.RECIPE) { sendMessage(player, "You see no reason to cut up a perfectly good loaf."); return@onUseWith true }
            if (removeItem(player, Item(bread.id, 1))) { addItem(player, Items.BREADCRUMBS_7515); sendMessage(player, "You slice the bread into breadcrumbs.") }
            return@onUseWith true
        }
        // The four ingredients on each other
        onUseWith(IntType.ITEM, PiratePete.INGREDIENTS, *PiratePete.INGREDIENTS) { player, _, _ ->
            if (Guest.PETE.stage(player) < PiratePete.COMBINE) { sendMessage(player, "You do not yet know how to make fishcakes."); return@onUseWith true }
            if (!PiratePete.hasAllIngredients(player)) { sendMessage(player, "You need ground cod, ground kelp, ground giant crab meat and breadcrumbs to make a fishcake."); return@onUseWith true }
            for (id in PiratePete.INGREDIENTS) removeItem(player, Item(id, 1))
            addItem(player, Items.RAW_FISHCAKE_7529)
            sendMessage(player, "You mix all the ingredients together to make an uncooked fishcake.")
            return@onUseWith true
        }
        // Cooked on a range; level 31
        onUseWithWildcard(IntType.SCENERY, { used, with -> used == Items.RAW_FISHCAKE_7529 && (SceneryDefinition.forId(with).name ?: "").let { it.contains("range", true) || it.contains("stove", true) || it == "Fire" } }) { player, cake, _ ->
            if (getDynLevel(player, Skills.COOKING) < 31) { sendMessage(player, "You need a Cooking level of 31 to cook a fishcake."); return@onUseWithWildcard true }
            if (removeItem(player, Item(cake.id, 1))) {
                animate(player, 883)
                addItem(player, Items.COOKED_FISHCAKE_7530)
                rewardXP(player, Skills.COOKING, 100.0)
                sendMessage(player, "You manage to cook a fishcake.")
            }
            return@onUseWithWildcard true
        }

        // The sea bed: kelp, rocks, the mudskipper cavern, the crab pen and the chain back up
        on(KELP, IntType.SCENERY, "pick", "take") { player, _ ->
            if (freeSlots(player) == 0) sendMessage(player, "You don't have enough room to take the kelp.")
            else { addItem(player, Items.KELP_7516); sendMessage(player, "You take some Kelp.") }
            return@on true
        }
        // Rocks lie about the sea bed as items; picked up they go in your pockets, five let you stand
        on(Items.ROCK_7533, IntType.GROUNDITEM, "take") { player, node ->
            val have = PiratePete.rocks(player)
            if (have >= PiratePete.ROCKS_NEEDED) sendMessage(player, "You have enough rocks to stand on the sea bed if you need to.")
            else { setAttribute(player, PiratePete.ATTR_ROCKS, have + 1); sendMessage(player, "You pick up a rock and put it in your pocket.") }
            removeGroundItem(node as core.game.node.item.GroundItem)
            return@on true
        }
        on(CAVE_ENTRANCE, IntType.SCENERY, "enter") { player, _ ->
            when {
                Guest.PETE.stage(player) < PiratePete.NUNG -> sendMessage(player, "You have no idea what is in there, best leave it for the time being.")
                !PiratePete.canFightUnderwater(player) -> sendMessage(player, "You need to collect 5 rocks to get into the pen.")
                else -> { sendMessage(player, "You enter the cave..."); teleport(player, PiratePete.CAVE_INSIDE) }
            }
            return@on true
        }
        on(CAVE_EXIT, IntType.SCENERY, "exit") { player, _ ->
            sendMessage(player, "You exit the cave.")
            sendMessage(player, "You kick off the sea bed and begin swimming again.")
            teleport(player, PiratePete.CAVE_OUTSIDE)
            return@on true
        }
        on(PEN_DOOR, IntType.SCENERY, "open") { player, node ->
            val inside = PiratePete.PEN_INSIDE.getDistance(player.location) < PiratePete.PEN_OUTSIDE.getDistance(player.location)
            if (inside) { sendMessage(player, "You kick off from the sea bed and begin swimming again."); teleport(player, PiratePete.PEN_OUTSIDE); return@on true }
            val guard = findLocalNPC(player, NPCs.MOGRE_GUARD_3420)
            when {
                Guest.PETE.stage(player) < PiratePete.PEN && guard != null -> DialogueLabeller.open(player, MogreGuardDialogue(true), guard)
                Guest.PETE.stage(player) < PiratePete.PEN -> sendMessage(player, "The pen is shut, and the mogres don't look like they'd open it for you.")
                !PiratePete.canFightUnderwater(player) -> { sendMessage(player, "You try to enter the pen, but the current is too strong."); sendMessage(player, "You need to collect 5 rocks to get into the pen.") }
                else -> {
                    if (guard != null && !getAttribute(player, "rfd:pen-ok", false)) { setAttribute(player, "rfd:pen-ok", true); DialogueLabeller.open(player, MogreGuardDialogue(true), guard) }
                    else { sendMessage(player, "With the rocks in your pocket you can quite easily land on the sea bed."); sendMessage(player, "It is a little slippery, but you should be able to fight normally."); teleport(player, PiratePete.PEN_INSIDE) }
                }
            }
            return@on true
        }
        on(ANCHOR, IntType.SCENERY, "climb") { player, _ ->
            if (PiratePete.rocks(player) > 0) { sendMessage(player, "You have to drop all of your rocks to surface."); removeAttribute(player, PiratePete.ATTR_ROCKS) }
            lock(player, 5)
            runTask(player, 2) {
                teleport(player, PiratePete.SURFACE)
                sendNPCDialogue(player, NPCs.MURPHY_463, "How did it go?")
                sendMessage(player, "You return to port.")
            }
            return@on true
        }
    }

    private fun findLocalNPC(player: Player, id: Int): NPC? = core.game.world.map.RegionManager.getLocalNPCs(player.location, 12).firstOrNull { it.id == id }
}

/** Mudskippers (hides, five for Nung) and the penned giant crabs (meat, and a shell and claw for the crafty), fought only standing on rocks. */
class MogreCampBehavior : NPCBehavior(NPCs.MUDSKIPPER_3422, NPCs.MUDSKIPPER_3423, NPCs.CRAB_3421, NPCs.CRAB_3424) {
    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: core.game.node.entity.combat.CombatStyle, shouldSendMessage: Boolean): Boolean {
        val player = attacker as? Player ?: return true
        if (PiratePete.canFightUnderwater(player)) return true
        if (shouldSendMessage) sendMessage(player, "You can't fight while you're floating about. You need rocks in your pockets to stand on the sea bed.")
        return false
    }

    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
        when (self.id) {
            NPCs.MUDSKIPPER_3422, NPCs.MUDSKIPPER_3423 -> drops.add(Item(Items.MUDSKIPPER_HIDE_7532))
            else -> {
                drops.add(Item(Items.CRAB_MEAT_7518))
                if (core.tools.RandomFunction.random(3) == 0) drops.add(Item(Items.FRESH_CRAB_SHELL_7538))
                if (core.tools.RandomFunction.random(3) == 0) drops.add(Item(Items.FRESH_CRAB_CLAW_7536))
            }
        }
    }
}

/** Murphy on the Fishing Trawler's pier at Port Khazard: the diving gear and the trip down. */
class MurphyRfdDialogue : DialogueLabeller() {
    override fun addConversation() {
        options(
            DialogueOption("rfd", "Talk about Recipe for Disaster.", skipPlayer = true),
            DialogueOption("other", "Talk about something else.", skipPlayer = true)
        )
        label("other")
            exec { player, npc -> DialogueLabeller.open(player, content.minigame.fishingtrawler.MurphyDialogue(), npc) }
        label("rfd")
            exec { player, _ ->
                val s = Guest.PETE.stage(player)
                when {
                    s < PiratePete.MURPHY -> loadLabel(player, "crabs")
                    s < PiratePete.APPARATUS && inInventory(player, Items.FISHBOWL_6667) -> loadLabel(player, "fishbowl")
                    s < PiratePete.APPARATUS -> loadLabel(player, "no_fishbowl")
                    !inEquipmentOrInventory(player, Items.FISHBOWL_HELMET_7534) && !inBank(player, Items.FISHBOWL_HELMET_7534) -> loadLabel(player, "lost_helmet")
                    !inEquipmentOrInventory(player, Items.DIVING_APPARATUS_7535) && !inBank(player, Items.DIVING_APPARATUS_7535) -> loadLabel(player, "lost_apparatus")
                    else -> loadLabel(player, "all_set")
                }
            }

        label("crabs")
            player(ChatAnim.ASKING, "Murphy, what can you tell me about giant crabs?")
            npc("Giant Crabs? Why, I used to haul up a few of those whenever I set my nets around Rimmington.")
            npc(ChatAnim.ASKING, "Why the interest?")
            player("I need to get some Giant Crab Meat and Kelp. Can you tell me where I can get some?")
            npc("Well, the only thing I can think to do is to go down there and look to see if there are any left.")
            player(ChatAnim.ASKING, "Go down there? What do you mean?")
            npc("As in under the water!")
            npc(ChatAnim.ASKING, "Tell me, can you get your hands on a fishbowl?")
            player("I'm sure I will be able to if I put my mind to it, why do you ask?")
            npc("Well, I know how to rig up a handy set of breathing gear that can allow you to keep air inside the fishbowl.")
            npc("You just put the barrel of air on your back, with the fishbowl over your head, and then dive over the side.")
            npc("It should hold enough air to keep you alive for quite some time.")
            player(ChatAnim.WORRIED, "That sounds pretty dangerous...")
            npc("Not at all. I'll even weigh anchor with the chain somewhere easy to reach so you can climb out easily enough if you run into trouble.")
            player(ChatAnim.WORRIED, "I'm still not happy about this...")
            npc("Well, I can't think of any other way to check. If you come up with a better plan then feel free to tell me.")
            npc("In the meantime I'll wait, and if you want me to take you diving I'll be ready.")
            npc(ChatAnim.ASKING, "By the way, why are you so interested in crabs all of a sudden?")
            player("I can't tell you I'm afraid. The very fabric of space and time could collapse!")
            npc(ChatAnim.THINKING, "O...k...")
            npc("Well, I guess some people will do anything for a bit of fresh seafood.")
            exec { player, _ -> Guest.PETE.setStage(player, PiratePete.MURPHY) }

        label("no_fishbowl")
            npc(ChatAnim.HAPPY, "Ahoy there! Up for a bit of a swim?")
            player("Not just yet.")
            npc("Well, whenever you want me to get you some diving gear, just come and see me with a fishbowl.")

        label("fishbowl")
            npc(ChatAnim.HAPPY, "Ahoy there! Up for a bit of a swim?")
            player(ChatAnim.HAPPY, "I certainly am.")
            npc(ChatAnim.HAPPY, "Great! I'll sort that fishbowl out for you.")
            exec { player, _ ->
                if (removeItem(player, Item(Items.FISHBOWL_6667, 1))) {
                    addItemOrDrop(player, Items.FISHBOWL_HELMET_7534)
                    addItemOrDrop(player, Items.DIVING_APPARATUS_7535)
                    Guest.PETE.setStage(player, PiratePete.APPARATUS)
                }
            }
            item(Item(Items.FISHBOWL_HELMET_7534), "Murphy attaches some tubes to the backpack and the fishbowl and puts a rubber hood inside.")
            npc("There you go.")
            player(ChatAnim.ASKING, "Are you sure this is safe?")
            npc(ChatAnim.HAPPY, "Sure! It's as sound as my ship!")
            npc(ChatAnim.ASKING, "Want me to take you out now?")
            goto("go_diving")

        label("lost_helmet")
            player(ChatAnim.ASKING, "Murphy, can I get another diving helmet?")
            exec { player, _ -> if (freeSlots(player) == 0) loadLabel(player, "no_room_helmet") else addItem(player, Items.FISHBOWL_HELMET_7534) }
            npc("Sure, here you go. Try not to lose this one, I'm not a very good glassblower.")
            player(ChatAnim.ASKING, "What do you mean?")
            npc("Well, the bowls I make tend to shatter under pressure into razor-sharp shards of lethal, face shredding shrapnel.")
            npc("Don't let it bother you, I think I know what I'm doing wrong now.")
            player(ChatAnim.WORRIED, "O...k...")
        label("no_room_helmet")
            npc("Well sure, just as soon as you have some spare space for it.")

        label("lost_apparatus")
            player(ChatAnim.ASKING, "Hello Murphy. Do you have a spare diving backpack?")
            npc("Sure, I have plenty after the...little incident.")
            player(ChatAnim.ASKING, "What 'little incident'?")
            npc("Nothing to worry yourself about.")
            exec { player, _ -> if (freeSlots(player) == 0) loadLabel(player, "no_room_apparatus") else addItem(player, Items.DIVING_APPARATUS_7535) }
            npc("Here, have this one. Only dropped once!")
            player(ChatAnim.SUSPICIOUS, "Is that blood?")
            npc("No, no.")
            npc(ChatAnim.HALF_GUILTY, "Well, yes.")
            npc("But seriously, what are the chances of getting a jellyfish jammed in there again?")
        label("no_room_apparatus")
            npc("Well, I have plenty of them under the tap, getting sluiced off. When you have space for one come and see me.")

        label("all_set")
            npc(ChatAnim.HAPPY, "Ahoy there! All set for a dive?")
            goto("go_diving")
        label("go_diving")
            options(
                DialogueOption("dive", "Yes, Let's go diving.", expression = ChatAnim.HAPPY),
                DialogueOption("not_yet", "Not just yet.")
            )
        label("not_yet")
            npc("Ok, well I'll be here if you change your mind.")
        label("dive")
            exec { player, _ ->
                val pet = player.familiarManager.familiar
                loadLabel(player, when {
                    !PiratePete.wearingGear(player) -> "not_geared"
                    player.settings.weight > PiratePete.MAX_WEIGHT -> "too_heavy"
                    pet is Pet && pet.pet.isGrownCat(pet.itemId) || pet is Pet && (pet.itemId == pet.pet.babyItemId) && pet.pet.food.isNotEmpty() && pet.pet.babyItemId in 1555..1560 -> "cat_following"
                    pet != null -> "pet_following"
                    (1555..1572).any { inInventory(player, it) } -> "cat_in_bag"
                    else -> "off"
                })
            }
        label("not_geared")
            npc("Well I can't take you out until you are properly geared up.")
            npc("We lost three diving parties that way!")
            player("Ok, well I'll just put my diving helmet and diving backpack on.")
        label("too_heavy")
            npc("Well that's the sort of spirit I like to see. However you are far too heavy to go diving right now.")
            player(ChatAnim.ASKING, "What do you mean?")
            npc("Well, I can't take you diving if you are carrying more than 27kg worth of equipment.")
            npc("We arrived at that number through trial and error, and the errors were not pretty let me assure you.")
            player(ChatAnim.ASKING, "So what can I do?")
            npc("Well, if you pop over to a bank and leave all your heavy equipment behind then I'll take you out.")
            npc("See you then!")
        label("pet_following")
            npc("I'm not taking you out for a dive with that pet following you. It'll get wet.")
        label("cat_following")
            npc(ChatAnim.ASKING, "You want that cat of yours to drown or something?")
            player(ChatAnim.ASKING, "You mean you can't make them an adorable set of tiny diving gear?")
            npc("No. Just...no.")
            npc("I'm not taking you out for a dive with that cat following you.")
            npc("I'm not a cat person, and it'd have to stay on the ship while you were down.")
        label("cat_in_bag")
            npc("You know, I can see your cat right there.")
            player(ChatAnim.ASKING, "What do you mean?")
            npc("I'm looking right at it. See, it's just there in your bag!")
            npc("I'm not taking you out with that cat. I'm not some sort of cat-sitter, so go and put it somewhere safe, then come back.")
            player("O'kay...")
            player(ChatAnim.THINKING, "I still think I should get some cat-sized diving gear...")
        label("off")
            npc(ChatAnim.HAPPY, "Ok, let's be off then.")
            player(ChatAnim.HAPPY, "Ok, see you soon Murphy!")
            npc("Good luck, I'll weigh anchor. Climb up the chain to get aboard.")
            exec { player, _ -> PiratePete.dive(player) }
    }
}

/** A mogre guard on the sea bed; at the pen door he speaks for Nung. */
class MogreGuardDialogue(private val atDoor: Boolean) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            loadLabel(player, when {
                !atDoor -> "silly"
                Guest.PETE.stage(player) < PiratePete.PEN -> "no_fishies"
                else -> "ok"
            })
        }
        label("silly")
            npc(ChatAnim.OLD_NORMAL, "Silly fishy! You lookin' like likkle Mogre wid your likkle arms an' wid your likkle legs!")
            npc(ChatAnim.OLD_NORMAL, "Swim along silly round head fishy!")
            npc(ChatAnim.OLD_NORMAL, "Dont let dem big skippies eat you!")
        label("no_fishies")
            npc(ChatAnim.OLD_DISTRESSED, "Hey! Nung says no fishies in da big crunchy claws!")
            npc(ChatAnim.OLD_NORMAL, "You want crunchies, you talk to him, an' hope he not hungry!")
        label("ok")
            npc(ChatAnim.OLD_DISTRESSED, "Hey! Nung says no fishies...")
            player("I just spoke to Nung, he said it was ok.")
            npc(ChatAnim.OLD_NORMAL, "Well...if Nung say it ok, den go ahead.")
            exec { player, _ ->
                if (!PiratePete.canFightUnderwater(player)) { sendMessage(player, "You try to enter the pen, but the current is too strong."); sendMessage(player, "You need to collect 5 rocks to get into the pen.") }
                else { sendMessage(player, "With the rocks in your pocket you can quite easily land on the sea bed."); sendMessage(player, "It is a little slippery, but you should be able to fight normally."); teleport(player, PiratePete.PEN_INSIDE) }
            }
    }
}

/** Nung, who keeps the giant crabs. */
class NungDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = Guest.PETE.stage(player)
            val hides = getAttribute(player, PiratePete.ATTR_HIDES, 0)
            loadLabel(player, when {
                s < PiratePete.APPARATUS -> "fishy"
                s < PiratePete.NUNG -> "first"
                s == PiratePete.NUNG && inInventory(player, Items.MUDSKIPPER_HIDE_7532) -> "hides"
                s == PiratePete.NUNG -> "no_hides"
                // academy: Nung keeps the needle, so it must be one carried: the toolbelt's can't be handed over (the hand-in took nothing and said it had)
                s == PiratePete.HIDES && amountInInventory(player, Items.NEEDLE_1733) > 0 && inInventory(player, Items.BRONZE_WIRE_1794, PiratePete.WIRE_NEEDED) -> "wire"
                s == PiratePete.HIDES && inInventory(player, Items.NEEDLE_1733) && inInventory(player, Items.BRONZE_WIRE_1794, PiratePete.WIRE_NEEDED) -> "belt_needle"
                s == PiratePete.HIDES -> "no_wire"
                else -> "clothes"
            }.also { if (it == "hides" && hides >= PiratePete.HIDES_NEEDED) loadLabel(player, "no_wire") })
        }
        label("fishy")
            npc(ChatAnim.OLD_NORMAL, "Hey, silly fishy wit da round head! Swim away before Nung eats you!")
        label("first")
            npc(ChatAnim.OLD_NORMAL, "Hey, silly fishy wit da round head!")
            player(ChatAnim.ASKING, "Me?")
            npc(ChatAnim.OLD_NORMAL, "Ya! What kinda fishy you's tinkin you are?")
            player("I'm not any kind of fishy, err, fish.")
            npc(ChatAnim.OLD_NORMAL, "Well what you doin' here if you's no a fishy?")
            player("Well I'm trying to get some Giant Crab meat.")
            npc(ChatAnim.OLD_HAPPY, "Dis fishy is a funny fishy!")
            npc(ChatAnim.OLD_NORMAL, "Whats this fishy wanting?")
            player("You see those big crabs? I want one of those.")
            npc(ChatAnim.OLD_DISTRESSED, "You's here to stealin' my big crunchy claws?")
            npc(ChatAnim.OLD_DISTRESSED, "Nung should smash your stoopid round head!")
            npc(ChatAnim.OLD_NORMAL, "Always the big nettings was taking my big crunchy claws, I put them in the cages, and now you's come to get them.")
            npc(ChatAnim.OLD_DISTRESSED, "Swim away little fishy or I eat you till you's dead!")
            player(ChatAnim.WORRIED, "Wait, could I buy some of the crab meat?")
            npc(ChatAnim.OLD_NORMAL, "Silly round head fishy want to swaps big crunchy claws?")
            npc(ChatAnim.OLD_NORMAL, "Naaah...you no real deal. I bet you no do Nung big favour.")
            player("Seriously, I need to get that meat. I'll do your big favour if you want.")
            npc(ChatAnim.OLD_HAPPY, "Hah! Silly round head fishy! If you get Nung 5 big skippy skins, den maybe Nung thinking you ok.")
            player(ChatAnim.ASKING, "Big skippy skins?")
            npc(ChatAnim.OLD_NORMAL, "Ya, da big skippies live over dere.")
            npc(ChatAnim.OLD_NORMAL, "You need lotsa big big stones to get down dere. Den you kill da big skippies and bring da skins to Nung.")
            npc(ChatAnim.OLD_NORMAL, "You do dis, den maybe Nung let you swaps da big crunchy claws.")
            exec { player, _ -> Guest.PETE.setStage(player, PiratePete.NUNG) }
        label("no_hides")
            npc(ChatAnim.OLD_NORMAL, "Hey fishy! You gots da skippy skins?")
            player("Not yet.")
            npc(ChatAnim.OLD_NORMAL, "Den no crunchy claws for you!")
        label("hides")
            player("Nung, I have your giant Mudskipper Skins.")
            npc(ChatAnim.OLD_NORMAL, "What you say? Has da silly round headed fishy got da big skippy skins?")
            player(ChatAnim.ROLLING_EYES, "Sigh...")
            player("Yes, I have the big skippy skins.")
            npc(ChatAnim.OLD_HAPPY, "Silly round head fishy done good!  Gimme!")
            exec { player, _ ->
                var given = getAttribute(player, PiratePete.ATTR_HIDES, 0)
                while (given < PiratePete.HIDES_NEEDED && removeItem(player, Item(Items.MUDSKIPPER_HIDE_7532, 1))) given++
                setAttribute(player, PiratePete.ATTR_HIDES, given)
                if (given >= PiratePete.HIDES_NEEDED) { Guest.PETE.setStage(player, PiratePete.HIDES); loadLabel(player, "enough") } else loadLabel(player, "more")
            }
        label("more")
            npc(ChatAnim.OLD_NORMAL, "Ya, dis fishy is a good fishy, but it no count good like Nung! Nung say dere are dis many hides left for da fishy to get.")
            manual { player, _ -> player.dialogueInterpreter.sendDialogue("Nung holds up ${PiratePete.HIDES_NEEDED - getAttribute(player, PiratePete.ATTR_HIDES, 0)} of his fingers.") }
            npc(ChatAnim.OLD_NORMAL, "Go get me da hides little fishy!")
        label("enough")
            npc(ChatAnim.OLD_HAPPY, "Ya, da round head fishy does a good big favour for Nung.")
            npc(ChatAnim.OLD_NORMAL, "I am thinkin you's ok enough to swaps the giant crunchy claws now.")
            player(ChatAnim.HAPPY, "Great! How much do you want for them?")
            npc(ChatAnim.OLD_NORMAL, "You's gotta get me somefing to make dese hides to a cloak and flippers and hat, den I lets you have all the big crunchy claws you can get.")
            npc(ChatAnim.OLD_NORMAL, "But it not be easy")
            player("Well I'll do it. What do I need? An item of ancient power? Something from the deepest, darkest dungeon in the world?")
            player("What sort of monsters will I need to fight? I'd best grab myself some potions too.")
            player(ChatAnim.ASKING, "Will there be traps? Should I bring cakes?")
            npc(ChatAnim.OLD_NORMAL, "Ya, it real dangerous for a fishy.")
            npc(ChatAnim.OLD_NORMAL, "You's gotta go up to da topsies, and your gotta get a needly-thing and some wirey stuff.")
            player("A needle.")
            npc(ChatAnim.OLD_NORMAL, "Ya.")
            player("And bronze wire.")
            npc(ChatAnim.OLD_NORMAL, "Ya. Tree wirey stuffs.")
            player("So, all I have to do is bring you three rolls of bronze wire and a needle, and I can have all the Giant Crabs I can kill?")
            npc(ChatAnim.OLD_NORMAL, "Ya, but be a sneaky round head fishy. Da topsies has not water for a little fishy like you to breathing.")
            npc(ChatAnim.OLD_DISTRESSED, "It REAL dangerous.")
            player(ChatAnim.ROLLING_EYES, "Yeah, sounds it.")
        label("no_wire")
            npc(ChatAnim.OLD_NORMAL, "Has da fish brung Nung the wiry stuff and the needly thing?")
            player("Not yet.")
            npc(ChatAnim.OLD_NORMAL, "Nung not supprised, the upsies is real scaredy for da little fishies like you.")
        label("belt_needle")
            player("Nung, I have the wire, and a needle on my toolbelt.")
            npc(ChatAnim.OLD_NORMAL, "Nung keeps da needly thing. Fishy brings Nung one in his hands, not on da belt.")
        label("wire")
            player("Nung, I have the needle and wire.")
            npc(ChatAnim.OLD_HAPPY, "Nung thinks this is a useful fishy he finds. Gimme!")
            exec { player, _ ->
                if (removeItem(player, Item(Items.NEEDLE_1733, 1)) && removeItem(player, Item(Items.BRONZE_WIRE_1794, PiratePete.WIRE_NEEDED))) Guest.PETE.setStage(player, PiratePete.PEN)
            }
            npc(ChatAnim.OLD_HAPPY, "Nung have all da wiry stuff and needly things he needs to make da biggestest skippy skin hat ever!")
            npc(ChatAnim.OLD_NORMAL, "You's a good little fishy, you eat as many big crunchy claws as you want.")
            npc(ChatAnim.OLD_NORMAL, "Maybe you get big and strong like Nung!")
            player(ChatAnim.HAPPY, "Thanks!")
        label("clothes")
            npc(ChatAnim.OLD_NORMAL, "Hey fishy. If you's a good fishy I might sell yous bitses of skippy skin clothes.")
            npc(ChatAnim.OLD_NORMAL, "But Nung needs time to makes them first.")
    }
}
