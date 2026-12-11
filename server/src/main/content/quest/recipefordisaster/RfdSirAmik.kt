package content.quest.recipefordisaster

import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Freeing Sir Amik Varze: a creme brulee supreme. Milk and cream, cornflour (sweetcorn through a mill), a vanilla pod
 * from the Kharazi Jungle, the Evil Chicken's egg from its lair (a raw chicken on the shrine in Zanaris opens it, once
 * the Wise Old Man has told you of it) and cinnamon ground from a dramen branch; then a black dragon of the lair drops
 * a dragon token, and K'klik the fairy dragon it summons flambes the pot. Progress is the AMIK attribute: 1 inspected,
 * 2 the Cook gave the recipe, 3 the Wise Old Man told you where the chicken is.
 */
object SirAmik {
    const val RECIPE = 2
    const val LAIR_KNOWN = 3
    const val ATTR_CHICKEN_DEAD = "/save:rfd:amik-chicken"  // the Evil Chicken of the lair has been killed once

    /** The egg is still wanted: no egg, no brulee with the egg in it, Sir Amik not yet freed. The chicken comes back for it. */
    fun needsEgg(player: Player) = !Guest.AMIK.freed(player) && intArrayOf(Items.EVIL_CHICKENS_EGG_7477, Items.BRULEE_7474, Items.BRULEE_7475, Items.BRULEE_SUPREME_7476).none { inInventory(player, it) || inBank(player, it) }

    // Zanaris and the lair (checked against the clipping dump)
    val SHRINE = Location(2453, 4476, 0)
    val LAIR_ARRIVE = Location(2457, 4356, 0)
    val LAIR_EXIT = Location(2453, 4473, 0)
    val LAIR = ZoneBorders(2432, 4352, 2495, 4415)
    val CHICKEN = Location(2470, 4380, 0)
    val VANILLA = Location(2817, 2895, 0)
    val ZANARIS = ZoneBorders(2368, 4352, 2495, 4479)
    val LUMBRIDGE = ZoneBorders(3200, 3200, 3240, 3240)

    fun hasBrulee(player: Player) = inInventory(player, Items.BRULEE_7475)
}

class RfdSirAmikListeners : InteractionListener {
    companion object {
        const val VANILLA_PLANT = 12239   // the vanilla plants of the Kharazi Jungle (2816-2819,2894-2896; cache dump)
        const val CHICKEN_SHRINE = 12093  // the Evil Chicken shrine in Zanaris (2453,4477)
        const val LAIR_PORTAL = 12260     // the way out of the lair (2459,4354)
        const val NEST = 12259            // the Evil Chicken's nest (2453,4402); it has no option in this cache, so the egg comes from the kill
        const val FLAMBE = 1234           // K'klik's breath (graphics)
    }

    override fun defineListeners() {
        on(NPCs.WISE_OLD_MAN_2253, IntType.NPC, "talk-to") { player, node ->
            if (content.quest.swansong.SwanSongDialogues.answer(player, node as NPC)) return@on true // academy: Swan Song
            if (Guest.AMIK.inspected(player) && Guest.AMIK.stage(player) < SirAmik.LAIR_KNOWN) DialogueLabeller.open(player, WiseOldManChickenDialogue(), node as NPC)
            else if (!content.quest.gardenoftranquility.GardenDialogues.wom(player, node as NPC)) openDialogue(player, NPCs.WISE_OLD_MAN_2253, node) // academy: Garden of Tranquillity's diplomacy test
            return@on true
        }

        // Assembling the brulee
        onUseWith(IntType.ITEM, Items.POT_OF_CREAM_2130, Items.BUCKET_OF_MILK_1927) { player, cream, milk ->
            if (Guest.AMIK.stage(player) < SirAmik.RECIPE) { sendMessage(player, "You don't know a recipe that wants that."); return@onUseWith true }
            if (removeItem(player, Item(cream.id, 1)) && removeItem(player, Item(milk.id, 1))) {
                addItem(player, Items.MILKY_MIXTURE_7471); addItem(player, Items.EMPTY_POT_1931)
                sendMessage(player, "You mix the pot of cream and the milk together.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.POT_OF_CORNFLOUR_7468, Items.MILKY_MIXTURE_7471) { player, flour, mix ->
            if (removeItem(player, Item(flour.id, 1)) && removeItem(player, Item(mix.id, 1))) {
                addItem(player, Items.CORNFLOUR_MIXTURE_7470); addItem(player, Items.EMPTY_POT_1931)
                sendMessage(player, "You mix the cornflour into the milk and cream mixture.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.VANILLA_POD_7465, Items.CORNFLOUR_MIXTURE_7470) { player, pod, mix ->
            if (removeItem(player, Item(pod.id, 1)) && removeItem(player, Item(mix.id, 1))) {
                addItem(player, Items.BRULEE_7473)
                sendMessage(player, "You add the vanilla pod to the brulee mixture.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.EVIL_CHICKENS_EGG_7477, Items.BRULEE_7473) { player, egg, mix ->
            if (removeItem(player, Item(egg.id, 1)) && removeItem(player, Item(mix.id, 1))) {
                addItem(player, Items.BRULEE_7474)
                sendMessage(player, "You mix in the Evil Chicken's egg.")
            }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.PESTLE_AND_MORTAR_233, Items.DRAMEN_BRANCH_771) { player, _, branch ->
            if (Guest.AMIK.stage(player) < SirAmik.RECIPE) { sendMessage(player, "You see no reason to grind up a dramen branch."); return@onUseWith true }
            if (removeItem(player, Item(branch.id, 1))) { animate(player, PiratePete.GRIND); addItem(player, Items.CINNAMON_7472); sendMessage(player, "You grind the branch into powder.") }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.CINNAMON_7472, Items.BRULEE_7474) { player, cinnamon, mix ->
            if (removeItem(player, Item(cinnamon.id, 1)) && removeItem(player, Item(mix.id, 1))) {
                addItem(player, Items.BRULEE_7475)
                sendMessage(player, "You sprinkle cinnamon on top of the brulee mixture. Now it just needs flambeing.")
            }
            return@onUseWith true
        }
        on(intArrayOf(Items.MILKY_MIXTURE_7471, Items.CORNFLOUR_MIXTURE_7470, Items.BRULEE_7473, Items.BRULEE_7474, Items.BRULEE_7475), IntType.ITEM, "empty") { player, item ->
            sendDialogueOptions(player, "Are you sure you want to empty that pot?", "Yes", "No")
            addDialogueAction(player) { p, button ->
                if (button == 2 && removeItem(p, Item(item.id, 1))) { addItem(p, Items.EMPTY_POT_1931); sendMessage(p, "You empty the contents of the pot onto the floor.") }
            }
            return@on true
        }

        // The Kharazi Jungle's vanilla plant
        on(VANILLA_PLANT, IntType.SCENERY, "search") { player, _ ->
            sendMessage(player, "You search through the leaves of the vanilla plant.")
            if (Guest.AMIK.stage(player) < SirAmik.RECIPE) return@on true
            if (freeSlots(player) == 0) sendMessage(player, "You need to make some space in your inventory to do that.")
            else { addItem(player, Items.VANILLA_POD_7465); sendMessage(player, "You pick a vanilla pod.") }
            return@on true
        }

        // The Evil Chicken shrine in Zanaris: a raw chicken opens the lair, once the Wise Old Man has pointed you there
        onUseWith(IntType.SCENERY, Items.RAW_CHICKEN_2138, CHICKEN_SHRINE) { player, chicken, _ ->
            if (Guest.AMIK.stage(player) < SirAmik.LAIR_KNOWN) { sendMessage(player, "Nice idea, but nothing interesting happens."); return@onUseWith true }
            if (removeItem(player, Item(chicken.id, 1))) {
                lock(player, 4)
                animate(player, 10100) // the offering and the arrival, as Zanaris's generic shrine handler had them
                sendMessage(player, "You offer the chicken to the shrine. The world spins...")
                runTask(player, 2) {
                    teleport(player, SirAmik.LAIR_ARRIVE)
                    animate(player, 9013)
                    RecipeForDisaster.unlockMusic(player, "Chickened Out")
                    if (Guest.AMIK.stage(player) >= SirAmik.RECIPE && SirAmik.needsEgg(player)) EvilChickenLair.spawnChicken(player)
                }
            }
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, Items.EGG_1944, CHICKEN_SHRINE) { player, _, _ -> sendMessage(player, "Nice idea, but nothing interesting happens."); return@onUseWith true }
        on(LAIR_PORTAL, IntType.SCENERY, "use", "enter", "exit") { player, _ ->
            teleport(player, SirAmik.LAIR_EXIT)
            return@on true
        }
        on(NEST, IntType.SCENERY, "search") { player, _ ->
            when {
                !getAttribute(player, SirAmik.ATTR_CHICKEN_DEAD, false) -> sendMessage(player, "The nest is guarded. You'll have to deal with the Evil Chicken first.")
                !SirAmik.needsEgg(player) -> sendMessage(player, "The nest is empty.")
                else -> { addItemOrDrop(player, Items.EVIL_CHICKENS_EGG_7477); sendMessage(player, "You take an egg from the Evil Chicken's nest.") }
            }
            return@on true
        }

        // The dragon's token: K'klik in Zanaris or Lumbridge
        on(Items.DRAGON_TOKEN_7478, IntType.ITEM, "rub") { player, _ ->
            if (!SirAmik.ZANARIS.insideBorder(player.location) && !SirAmik.LUMBRIDGE.insideBorder(player.location)) {
                sendMessage(player, "The dragon's token doesn't seem to work here. Try it in Lumbridge town or Zanaris.")
                return@on true
            }
            lock(player, 3)
            sendDialogue(player, "The world begins to fade...")
            runTask(player, 2) {
                val kklik = core.game.node.entity.npc.NPC.create(NPCs.KKLIK_3377, player.location.transform(1, 0, 0))
                kklik.isRespawn = false
                kklik.isWalks = false
                kklik.init()
                face(kklik, player)
                DialogueLabeller.open(player, KklikDialogue(kklik), kklik)
                runWorldTask(60) { if (kklik.isActive) poofClear(kklik) }
            }
            return@on true
        }
    }
}

/** The lair's Evil Chicken (one per player who comes for the egg) and the black dragons that keep its token. */
object EvilChickenLair {
    /** The chicken's level follows the player's combat level, a step above the random event's. */
    fun chickenFor(player: Player): Int = when (player.properties.currentCombatLevel) {
        in 0..10 -> NPCs.EVIL_CHICKEN_3366
        in 11..20 -> NPCs.EVIL_CHICKEN_3367
        in 21..40 -> NPCs.EVIL_CHICKEN_3368
        in 41..60 -> NPCs.EVIL_CHICKEN_3369
        in 61..90 -> NPCs.EVIL_CHICKEN_3370
        else -> NPCs.EVIL_CHICKEN_3371
    }

    fun spawnChicken(player: Player) {
        val chicken = NPC.create(chickenFor(player), SirAmik.CHICKEN)
        chicken.isRespawn = false
        chicken.isWalks = false
        chicken.init()
        setAttribute(chicken, "rfd:owner", player.username)
        registerHintIcon(player, chicken)
        runWorldTask(1000) { if (chicken.isActive) poofClear(chicken) }
    }
}

class LairChickenBehavior : NPCBehavior(NPCs.EVIL_CHICKEN_3366, NPCs.EVIL_CHICKEN_3367, NPCs.EVIL_CHICKEN_3368, NPCs.EVIL_CHICKEN_3369, NPCs.EVIL_CHICKEN_3370, NPCs.EVIL_CHICKEN_3371) {
    private val phrases = arrayOf("Bwuk bwuk bwuk", "Flee from me, @name!", "Begone, @name!", "MUAHAHAHAHAAA!")

    override fun tick(self: NPC): Boolean {
        if (getWorldTicks() % 12 == 0) {
            val owner = core.game.world.repository.Repository.getPlayerByName(getAttribute(self, "rfd:owner", ""))
            if (owner != null && owner.location.withinDistance(self.location, 10)) {
                self.sendChat(phrases.random().replace("@name", owner.username))
                if (!self.properties.combatPulse.isAttacking) self.attack(owner)
            }
        }
        return true
    }

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: core.game.node.entity.combat.CombatStyle, shouldSendMessage: Boolean): Boolean {
        val owner = getAttribute(self, "rfd:owner", "")
        if (attacker is Player && attacker.username != owner) { if (shouldSendMessage) sendMessage(attacker, "That chicken has its beady eye on someone else."); return false }
        return true
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = killer as? Player ?: return
        clearHintIcon(player)
        setAttribute(player, SirAmik.ATTR_CHICKEN_DEAD, true)
        GroundItemManager.create(Item(Items.EVIL_CHICKENS_EGG_7477), self.dropLocation, player)
        GroundItemManager.create(Item(Items.RAW_CHICKEN_2138), self.dropLocation, player)
        GroundItemManager.create(Item(Items.FEATHER_314, RandomFunction.random(32, 750)), self.dropLocation, player)
        sendMessage(player, "The Evil Chicken is dead. Its egg lies in the pile of feathers.")
    }
}

/** The lair's black dragons: one of them carries K'klik's token for whoever is on this part of the quest. */
class LairDragonBehavior : NPCBehavior(NPCs.BLACK_DRAGON_4673, NPCs.BLACK_DRAGON_4674, NPCs.BLACK_DRAGON_4675, NPCs.BLACK_DRAGON_4676, NPCs.BLACK_DRAGON_54) {
    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
        val player = killer as? Player ?: return
        if (!SirAmik.LAIR.insideBorder(self.location)) return
        if (Guest.AMIK.stage(player) >= SirAmik.RECIPE && !Guest.AMIK.freed(player) && !inInventory(player, Items.DRAGON_TOKEN_7478) && !inBank(player, Items.DRAGON_TOKEN_7478)) drops.add(Item(Items.DRAGON_TOKEN_7478))
    }
}

/** The Wise Old Man on the Evil Chicken, from his "Strange beasts" topic; everything else is his usual talk. */
class WiseOldManChickenDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("Greetings, ${player!!.username}.")
        options(
            DialogueOption("ask", "I'd just like to ask you something."),
            DialogueOption("other", "Talk about something else.", skipPlayer = true),
            title = "What would you like to say?"
        )
        label("other")
            open(player!!, npc!!.id, npc!!)
        label("ask")
            npc("Please do!")
            options(
                DialogueOption("beasts", "Strange beasts", skipPlayer = true),
                DialogueOption("other", "Something else", skipPlayer = true),
                title = "Pick a topic"
            )
        label("beasts")
            options(
                DialogueOption("chicken", "The Evil Chicken", "Could you tell me about the Evil Chicken, please?", ChatAnim.ASKING),
                DialogueOption("other", "Something else", skipPlayer = true),
                title = "Pick a topic"
            )
        label("chicken")
            npc("The Evil Chicken! Many are the myths and legends surrounding this foul bird. Some say that it is the result of a mad mage's attempt to summon a demon, others say that it was once a normal chicken that realised how limited its farmyard life was. It threw off its chains and attempted to unite the other chickens in revenge against their human captors.")
            npc("When that failed the Evil Chicken grew angry with its brethren and swore to kill any human or chicken that it ever encountered again!")
            npc("It is whispered that there is a coven of witches that meet, on the night of the full moon in the fabled fairy kingdom, to worship this bird and that they can summon it to do their twisted will!")
            player(ChatAnim.ASKING, "Right, so if you were looking for the chicken where would you go?")
            npc("I would start in the lands of the fairies, possibly there is some truth in the rumours of summoning the chicken there. Actually, I've done further research, it may be around here somewhere, if you're really thinking of going there you should be extremely careful, it's claimed that the chicken has forced some very powerful creatures to guard his lair.")
            exec { player, _ -> Guest.AMIK.setStage(player, SirAmik.LAIR_KNOWN) }
            npc(ChatAnim.ASKING, "Is there anything else you'd like to ask?")
            options(
                DialogueOption("ask", "Yes please."),
                DialogueOption("bye", "Thanks, maybe some other time."),
                title = "What would you like to say?"
            )
        label("bye")
            npc("As you wish. Farewell, ${player!!.username}.")
    }
}

/** K'klik the fairy dragon, summoned by his token: one wish, and the brulee is flambeed. */
class KklikDialogue(private val kklik: NPC) : DialogueLabeller() {
    override fun addConversation() {
        player(ChatAnim.SCARED, "What happened? I rubbed that coin and everything went black!")
        npc(ChatAnim.ASKING, "Who are you? You're not the hero I gave my token to!")
        npc(ChatAnim.ASKING, "How did you get that coin you used to summon me?")
        player("I took it from the dead body of a black dragon.")
        player("I didn't realise what it would do if I rubbed it.")
        player(ChatAnim.ASKING, "Who, or what, are you anyway?")
        npc("My name is K'klik. I am a Fairy Dragon.")
        npc(ChatAnim.SAD, "One of the last surviving members of my race, I fear.")
        npc("Enough of that: you summoned me, so how can I help?")
        player(ChatAnim.THINKING, "I'm afraid I don't understand.")
        npc("The person who holds my token can summon me by rubbing it.")
        npc("They then have the right to request one thing of me before returning my token.")
        player(ChatAnim.ASKING, "So I can ask one thing of you?")
        npc("That's right. What do you want?")
        goto("menu")
        label("menu")
            options(
                DialogueOption("flambe", "Please flambe this creme brulee for me.", optionIf = { p, _ -> SirAmik.hasBrulee(p) }),
                DialogueOption("keep", "Could I just keep your token for when I really need it, please?", expression = ChatAnim.ASKING),
                DialogueOption("xp", "Can I wish for some xp?", expression = ChatAnim.ASKING),
                DialogueOption("horse", "I'd like a horse, please."),
                title = "What will you ask for?"
            )
        label("keep")
            npc("I suppose that seems fair. Alright, just call me when you need me.")
            exec { _, _ -> poofClear(kklik) }
        label("xp")
            npc("Sorry, can't help. You'll have to ask the genie for that.")
            goto("menu")
        label("horse")
            npc("No horses in Gielinor. Try again.")
            goto("menu")
        label("flambe")
            npc(ChatAnim.HAPPY, "Sure, that's easy.")
            exec { player, _ -> if (inEquipment(player, Items.ICE_GLOVES_1580)) loadLabel(player, "do_it") }
            npc("I think you need to wear some sort of protective gloves, otherwise I'll flambé your arm.")
            options(
                DialogueOption("go_ahead", "Go ahead, I'll be fine."),
                DialogueOption("which_gloves", "What gloves do you have in mind?", expression = ChatAnim.ASKING)
            )
        label("which_gloves")
            npc("A pair of ice gloves should do the trick.")
            options(
                DialogueOption("go_ahead", "Go ahead, I'll be fine."),
                DialogueOption("fetch", "I'll go fetch them then.")
            )
        label("fetch")
            exec { _, _ -> poofClear(kklik) }
        label("go_ahead")
            npc("Okay, if you're sure.")
            exec { player, _ ->
                val shield = inEquipment(player, Items.ANTI_DRAGON_SHIELD_1540)
                if (shield) sendMessage(player, "Your shield absorbs most of the dragon fire!")
                impact(player, if (shield) RandomFunction.random(2, 6) else RandomFunction.random(15, 30))
                flambe(player)
            }
        label("do_it")
            exec { player, _ -> flambe(player) }
    }

    private fun flambe(player: Player) {
        if (removeItem(player, Item(Items.BRULEE_7475, 1))) addItem(player, Items.BRULEE_SUPREME_7476)
        removeItem(player, Item(Items.DRAGON_TOKEN_7478, 1))
        sendMessage(player, "The dragon's token has vanished from your backpack.")
        sendMessage(player, "K'klik breathes a jet of flame over the pot: the brulee is flambeed to perfection.")
        poofClear(kklik)
    }
}
