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
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.map.Location
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Freeing the Mountain Dwarf: his father Rohak, in the bar of the tunnel under White Wolf Mountain, bakes dwarven
 * rock cakes but won't share them until four pints of Emily's "golden nectar" (an Asgarnian ale with a coin dropped
 * in) loosen him. The cake comes out red hot; ice gloves or an icefiend's dying breath cool it. Progress is the DWARF
 * attribute: 1 inspected, 2 drunk, 3 agreed, 4 paid, 5 a cake made; the ales poured and Emily's secret are their own.
 */
object MountainDwarf {
    const val OLD_DWARF = 3401                           // "An old Dwarf", Rohak before he gives his name (ConstLib misnames the id)
    val OLD_DWARF_IDS = intArrayOf(3401, 3402, 3403)     // 3401 is a multi-NPC: players see (and the engine dispatches on) its shown form, 3402 on world 8
    const val DRUNK = 2
    const val AGREED = 3
    const val PAID = 4
    const val CAKE_MADE = 5

    const val ATTR_ALES = "/save:rfd:dwarf-ales"         // Asgoldian ales Rohak has had, 0..4
    const val ATTR_SECRET = "/save:rfd:asgoldian"        // Emily told you the secret of the golden ale
    const val CAKE_PRICE = 100
    const val CAKE_TICKS = 25                            // the hot cake stays on Rohak's table this long

    val ROHAK = Location(2863, 9878, 0)                  // the bar under White Wolf Mountain (walked on world 8)
    val TABLE = Location(2862, 9878, 0)                  // where the cake is set down
    val INGREDIENTS = linkedMapOf(Items.EGG_1944 to "an egg", Items.POT_OF_FLOUR_1933 to "a pot of flour", Items.BUCKET_OF_MILK_1927 to "a bucket of milk", Items.BOWL_OF_WATER_1921 to "a bowl of water")

    fun knowsSecret(player: Player) = getAttribute(player, ATTR_SECRET, false)
    fun hasAllIngredients(player: Player) = INGREDIENTS.keys.all { inInventory(player, it) }
    fun hasCake(player: Player) = inInventory(player, Items.DWARVEN_ROCK_CAKE_7509) || inInventory(player, Items.DWARVEN_ROCK_CAKE_7510) || inBank(player, Items.DWARVEN_ROCK_CAKE_7509) || inBank(player, Items.DWARVEN_ROCK_CAKE_7510)
    fun wearingGloves(player: Player) = getItemFromEquipment(player, EquipmentSlot.HANDS) != null
    fun wearingIceGloves(player: Player) = inEquipment(player, Items.ICE_GLOVES_1580)

    /** Rohak takes the ingredients and sets a red hot cake on the table for a little while. */
    fun bakeCake(player: Player) {
        for (id in INGREDIENTS.keys) removeItem(player, Item(id, 1))
        Guest.DWARF.setStage(player, CAKE_MADE)
        GroundItemManager.create(GroundItem(Item(Items.DWARVEN_ROCK_CAKE_7509), TABLE, CAKE_TICKS, player))
    }
}

class RfdDwarfListeners : InteractionListener {
    companion object {
        /** Emily and Kaylee at the Rising Sun, asked by their Talk-to's owner (NPCTalkListener): true when this quest took the conversation. */
        fun emily(player: Player, npc: NPC): Boolean {
            if ((npc.id != NPCs.EMILY_736 && npc.id != NPCs.KAYLEE_3217) || !Guest.DWARF.inspected(player)) return false
            DialogueLabeller.open(player, EmilyRfdDialogue(), npc)
            return true
        }
    }

    override fun defineListeners() {
        on(MountainDwarf.OLD_DWARF_IDS, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, RohakDialogue(), node as NPC)
            return@on true
        }
        onUseWith(IntType.NPC, Items.ASGOLDIAN_ALE_7508, *MountainDwarf.OLD_DWARF_IDS) { player, _, node ->
            DialogueLabeller.open(player, RohakDialogue(), node as NPC)
            return@onUseWith true
        }

        // The secret is in the gold: a coin in an Asgarnian ale
        onUseWith(IntType.ITEM, Items.COINS_995, Items.ASGARNIAN_ALE_1905) { player, coins, ale ->
            if (!MountainDwarf.knowsSecret(player)) { sendMessage(player, "Why would I want to drop a coin in my drink?"); return@onUseWith true }
            if (removeItem(player, Item(coins.id, 1)) && removeItem(player, Item(ale.id, 1))) {
                addItem(player, Items.ASGOLDIAN_ALE_7508)
                sendMessage(player, "You drop a gold coin into the ale. It takes on a golden sheen.")
            }
            return@onUseWith true
        }

        // The hot cake on Rohak's table: gloves to lift it, ice gloves cool it on the way up
        on(Items.DWARVEN_ROCK_CAKE_7509, IntType.GROUNDITEM, "take") { player, node ->
            val item = node as GroundItem
            if (!MountainDwarf.wearingGloves(player)) {
                sendMessage(player, "The rock cake is red hot. You'd burn your hands picking it up without gloves.")
                return@on true
            }
            if (freeSlots(player) == 0) { sendMessage(player, "You don't have enough room to take the rock cake."); return@on true }
            if (MountainDwarf.wearingIceGloves(player)) {
                addItem(player, Items.DWARVEN_ROCK_CAKE_7510)
                sendMessage(player, "Your ice gloves cool the hot rock cake as you pick it up.")
            } else {
                addItem(player, Items.DWARVEN_ROCK_CAKE_7509)
                sendMessage(player, "You pick up the rock cake. Even through your gloves it is painfully hot.")
            }
            GroundItemManager.destroy(item)
            return@on true
        }
    }
}

/** An icefiend's dying breath cools a hot rock cake its killer carries. */
class IcefiendBehavior : NPCBehavior(NPCs.ICEFIEND_7716, NPCs.ICEFIEND_7714, NPCs.ICEFIEND_7715, NPCs.ICEFIEND_6217, NPCs.ICEFIEND_3406) {   // Ice Mountain spawns 7716
    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = killer as? Player ?: return
        if (inInventory(player, Items.DWARVEN_ROCK_CAKE_7509) && removeItem(player, Item(Items.DWARVEN_ROCK_CAKE_7509, 1))) {
            addItem(player, Items.DWARVEN_ROCK_CAKE_7510)
            sendMessage(player, "The dying breath of the icefiend cools your hot rock cake.")
        }
    }
}

/** Rohak, "An old Dwarf" in the bar under the mountain, before and after the golden nectar. */
class RohakDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val s = Guest.DWARF.stage(player)
            when {
                s == 0 -> loadLabel(player, "stranger")
                s == 1 && inInventory(player, Items.ASGOLDIAN_ALE_7508) -> loadLabel(player, "ale${getAttribute(player, MountainDwarf.ATTR_ALES, 0) + 1}")
                s == 1 && getAttribute(player, MountainDwarf.ATTR_ALES, 0) == 0 && !getAttribute(player, "rfd:rohak-met", false) -> { setAttribute(player, "rfd:rohak-met", true); loadLabel(player, "first") }
                s == 1 -> loadLabel(player, "never")
                s == MountainDwarf.DRUNK -> loadLabel(player, "drunk")
                s == MountainDwarf.AGREED -> loadLabel(player, "sober")
                s == MountainDwarf.PAID -> loadLabel(player, "ingredients")
                MountainDwarf.hasCake(player) -> loadLabel(player, "any_use")
                else -> loadLabel(player, "lost")
            }
        }

        label("stranger")
            npc(ChatAnim.OLD_NORMAL, "Hello there. Come for a pint? The tunnel's long and the beer's good.")

        label("first")
            player(ChatAnim.WORRIED, "...son...time bubble...culinaromancer...freeze...rockcakes!")
            npc(ChatAnim.OLD_DEFAULT, "...")
            npc(ChatAnim.OLD_NORMAL, "I have absolutely no clue what you are on about. Sit down, catch your breath and explain please!")
            player("Ok. Your son, the one who guards the tunnel entrance?")
            npc(ChatAnim.OLD_HAPPY, "Oh aye. Good lad he is.")
            player("Well he's at a special meeting and he's frozen by the culinaromancer!")
            npc(ChatAnim.OLD_NORMAL, "Ok... you lost me again. I just got back from visitin' him up top, he's fine.")
            player(ChatAnim.ANGRY, "He's in a TIME BUBBLE!")
            npc(ChatAnim.OLD_NORMAL, "Oh that. No no, he's quite ok. That was last week.")
            player("I need your rock cakes to free him from it.")
            npc(ChatAnim.OLD_NOT_INTERESTED, NPCs.ROHAK_3403, "You're delusional. Never would old Rohak give away his special recipe, not for all the golden nectar from the Rising Sun!")

        label("never")
            npc(ChatAnim.OLD_NOT_INTERESTED, NPCs.ROHAK_3403, "I would never give away me special rock cake recipe, not for all the golden nectar from the Rising Sun!")

        label("ale1")
            player(ChatAnim.HAPPY, "Here, have a drink.")
            exec { player, _ -> pour(player) }
            item(Item(Items.ASGOLDIAN_ALE_7508), "You hand the ale to the dwarf who slurps it with a noise of a thousand seals celebrating a rain of fish.")
            npc(ChatAnim.OLD_HAPPY, NPCs.ROHAK_3403, "Is that what I think it is?")
            player("Maybe!")
            npc(ChatAnim.OLD_HAPPY, NPCs.ROHAK_3403, "That's from the Rising Sun, the barmaid there will never tell me the recipe she uses. It's divine!")
            player("Speaking of recipes....")
            npc(ChatAnim.OLD_DRUNK_LEFT, NPCs.ROHAK_3403, "No! I shwears I'll never tell...")
            item(Item(Items.ASGOLDIAN_ALE_7508), "The dwarf nurses the very last drops of the pint as if he'd really like more.")
        label("ale2")
            player(ChatAnim.HAPPY, "Here, have another.")
            exec { player, _ -> pour(player) }
            npc(ChatAnim.OLD_HAPPY, NPCs.ROHAK_3403, "Don't mind if I do!")
        label("ale3")
            player(ChatAnim.HAPPY, "I think you deserve another pint.")
            exec { player, _ -> pour(player) }
            npc(ChatAnim.OLD_HAPPY, NPCs.ROHAK_3403, "Don't mind if I do!")
        label("ale4")
            player(ChatAnim.HAPPY, "I'm sure another pint will go down nicely.")
            exec { player, _ -> pour(player) }
            npc(ChatAnim.OLD_DRUNK_RIGHT, NPCs.ROHAK_3403, "Don't mind if I do!")
            line("Several beers later....")
            exec { player, _ -> Guest.DWARF.setStage(player, MountainDwarf.DRUNK) }

        label("drunk")
            npc(ChatAnim.OLD_DRUNK_LEFT, NPCs.ROHAK_3403, "Ahhh, yer me besht mate... mate.")
            player(ChatAnim.HAPPY, "You're a good friend Rohak, do you think you could do me a favour?")
            npc(ChatAnim.OLD_DRUNK_RIGHT, NPCs.ROHAK_3403, "Fer you ${player!!.username}? Fer you I'd... I'd... shlide down a shlope of thishtlesh wif no 'elmet on!")
            player("I don't need you to do that ... friend. Just something as simple as baking me some of your wonderful rock cakes. Hmm? For your good friend?")
            npc(ChatAnim.OLD_DRUNK_LEFT, NPCs.ROHAK_3403, "Fer you! Anyfin'! Fer a price of course!")
            player(ChatAnim.HAPPY, "Good. I'm sure I have some gold somewhere!")
            exec { player, _ -> Guest.DWARF.setStage(player, MountainDwarf.AGREED) }

        label("sober")
            player(ChatAnim.ASKING, "How much gold do you want to make the cake?")
            npc(ChatAnim.OLD_DISTRESSED, NPCs.ROHAK_3403, "WHAT?! That wasn't a dream? Oh my aching head...")
            player("No, not a dream, you agreed to make me your special rock cake, for a fee.")
            npc(ChatAnim.OLD_NORMAL, NPCs.ROHAK_3403, "Oh.")
            npc(ChatAnim.OLD_NORMAL, NPCs.ROHAK_3403, "100 gold, no less!")
            exec { player, _ -> if (!inInventory(player, Items.COINS_995, MountainDwarf.CAKE_PRICE)) loadLabel(player, "no_money") }
            npc(ChatAnim.OLD_NORMAL, NPCs.ROHAK_3403, "Also... you'll need to get the ingredients too. Milk, flour, egg and bowl of water, mind it's a bowl and not a dirty bucket.")
            exec { player, _ -> if (removeItem(player, Item(Items.COINS_995, MountainDwarf.CAKE_PRICE))) Guest.DWARF.setStage(player, MountainDwarf.PAID) }
            item(Item(Items.COINS_995, 100), "You hand over 100 gold.")
            player("You didn't say I'd have to run around... but ok! Milk, flour, egg, bowl of water....I'll be back!")
        label("no_money")
            player(ChatAnim.THINKING, "Maybe I should have some more money with me, he did say he'd want payment...")

        label("ingredients")
            exec { player, _ ->
                val held = MountainDwarf.INGREDIENTS.keys.count { inInventory(player, it) }
                loadLabel(player, when (held) { 0 -> "forgotten"; 4 -> "all"; else -> "some" })
            }
        label("forgotten")
            npc(ChatAnim.OLD_NORMAL, NPCs.ROHAK_3403, "Have you forgotten the ingredients list? I'll need an egg, a pot of flour, a bucket of milk and a bowl of water to make these cakes for you.")
            player("Ok, I'll see about getting them.")
        label("some")
            player("I have found some of the things you asked for:")
            manual { player, _ ->
                val parts = listOf(
                    if (inInventory(player, Items.EGG_1944)) "I have the egg" else "I don't have an egg, I'll look for some chickens",
                    if (inInventory(player, Items.POT_OF_FLOUR_1933)) "I have a pot of flour" else "I don't have a pot of flour, but I'll investigate the windmills",
                    if (inInventory(player, Items.BUCKET_OF_MILK_1927)) "I have the bucket of milk" else "I don't have any milk but I'll check out the cows",
                    if (inInventory(player, Items.BOWL_OF_WATER_1921)) "I have a bowl of water!" else "I don't have a bowl of water")
                return@manual player.dialogueInterpreter.sendDialogues(player, ChatAnim.NEUTRAL, *splitLines(parts.joinToString(", ") + "."))
            }
            npc(ChatAnim.OLD_NORMAL, NPCs.ROHAK_3403, "That's all well and good...but come back when you have all the ingredients. You're lucky Dwarves stick to their word else I might not make these cakes for you.")
            player(ChatAnim.ANNOYED, "Okay okay I'll get right on it! Keep your beard on!")
            npc(ChatAnim.OLD_DISTRESSED, NPCs.ROHAK_3403, "What did you say?")
            player(ChatAnim.WORRIED, "N..n...nothing honest!")
        label("all")
            player(ChatAnim.HAPPY, "I have all the items you asked for...is that it? I could make these!")
            npc(ChatAnim.OLD_NORMAL, NPCs.ROHAK_3403, "No you couldn't, there's a special ingredient, but I'm not going to tell you what it is!")
            player("Well... here's the ingredients anyway.")
            goto("bake")
        label("bake")
            exec { player, _ -> MountainDwarf.bakeCake(player) }
            item(Item(Items.EGG_1944), "You hand over the ingredients and watch the dwarf make the cake.")
            line("Rohak places the cake on the table.")
            npc(ChatAnim.OLD_HAPPY, NPCs.ROHAK_3403, "There, as good as my word. Hot rock cakes to my special recipe.")

        label("any_use")
            npc(ChatAnim.OLD_NORMAL, NPCs.ROHAK_3403, "Got any use out of that rock cake I made you ${player!!.username}?")
            player("Not yet but I will. I'm going to save your son.")
            npc(ChatAnim.OLD_NORMAL, NPCs.ROHAK_3403, "I keep tellin you, he's fine!")

        label("lost")
            npc(ChatAnim.OLD_NORMAL, NPCs.ROHAK_3403, "Got any use out of that rock cake I made you ${player!!.username}?")
            player(ChatAnim.SAD, "I appear to have lost it somewhere, can you make me another?")
            npc(ChatAnim.OLD_NORMAL, NPCs.ROHAK_3403, "I suppose so, but you'll need all the ingredients like last time.")
            exec { player, _ ->
                val held = MountainDwarf.INGREDIENTS.keys.count { inInventory(player, it) }
                loadLabel(player, when (held) { 0 -> "forgotten"; 4 -> "lost_all"; else -> "some" })
            }
        label("lost_all")
            player("I lost the rock cake! But I have more ingredients, will you make me some more please?")
            npc(ChatAnim.OLD_NORMAL, NPCs.ROHAK_3403, "Oh... I suppose so. Give me the ingredients.")
            goto("bake")
    }

    private fun pour(player: Player) {
        if (removeItem(player, Item(Items.ASGOLDIAN_ALE_7508, 1))) {
            addItem(player, Items.BEER_GLASS_1919)
            setAttribute(player, MountainDwarf.ATTR_ALES, getAttribute(player, MountainDwarf.ATTR_ALES, 0) + 1)
        }
    }
}

/** Emily (and Kaylee) of the Rising Sun on dwarves and ale, once the dwarf has been inspected; the bar's own talk otherwise. */
class EmilyRfdDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.HAPPY, "Heya! What can I get you?")
        options(
            DialogueOption("ales", "What ales are you serving?", skipPlayer = true),
            DialogueOption("dwarves", "What can you tell me about dwarves and ale?", expression = ChatAnim.ASKING)
        )
        label("ales") // the bar's own talk, opened as a stage of this one (opened from an exec it was closed at once)
            open(player!!, npc!!.id, npc!!)
        label("dwarves")
            exec { player, _ -> if (MountainDwarf.knowsSecret(player)) loadLabel(player, "forgotten") }
            npc(ChatAnim.THINKING, "Erm... they like it?")
            player("No no no... I mean what kind of ale do they drink?")
            npc("Well I know for sure that they enjoy my special recipe.")
            player(ChatAnim.ASKING, "Oh? Would you tell me?")
            npc(ChatAnim.ANNOYED, "And lose money? I think not!")
            options(
                DialogueOption("hundred", "I could offer you some in return, how about 100 gold?"),
                DialogueOption("two_hundred", "I could offer you some in return, how about 200 gold?"),
                DialogueOption("persuade", "(Persuade)I'm really quite trustworthy once you get to know me.", "Oh go on, I'm really quite trustworthy once you get to know me.", optionIf = { p, _ -> inEquipment(p, Items.RING_OF_CHAROSA_6465) })
            )
        label("hundred")
            exec { player, _ ->
                loadLabel(player, when {
                    inInventory(player, Items.CHOCOLATE_BAR_1973) -> "chocolate"
                    inInventory(player, Items.PLAIN_PIZZA_2289) -> "pizza"
                    else -> "no_deal"
                })
            }
        label("no_deal")
            npc("Sorry, no deal, that wouldn't even cover my expenses.")
        label("chocolate")
            npc(ChatAnim.HAPPY, "You have CHOCOLATE in your pack, I can smell it! 50 gold and chocolate and the secret is yours!!")
            options(
                DialogueOption("choc_deal", "You have a deal."),
                DialogueOption("choc_mine", "Sorry, that chocolate is mine.", "Sorry, no deal.")
            )
        label("choc_deal")
            exec { player, _ ->
                if (!inInventory(player, Items.COINS_995, 50)) loadLabel(player, "not_enough")
                else { removeItem(player, Item(Items.COINS_995, 50)); removeItem(player, Item(Items.CHOCOLATE_BAR_1973, 1)); setAttribute(player, MountainDwarf.ATTR_SECRET, true) }
            }
            player("You have a deal. Here you go...")
            item(Item(Items.CHOCOLATE_BAR_1973), Item(Items.COINS_995, 250), "You hand over the chocolate and money.")
            goto("secret")
        label("choc_mine", "pizza_mine")
            npc("Your loss! Next customer please!")
        label("pizza")
            npc("Welll... maybe... look.. I'm on duty here at the bar so I can't get anything to eat, I could murder a pizza.")
            player("I just happen to have some on me.")
            npc(ChatAnim.HAPPY, "Pizza and 100 gold and the secret is yours!")
            options(
                DialogueOption("pizza_deal", "You have a deal."),
                DialogueOption("pizza_mine", "Sorry, that pizza is mine.", "Sorry, no deal.")
            )
        label("pizza_deal")
            exec { player, _ ->
                if (!inInventory(player, Items.COINS_995, 100)) loadLabel(player, "not_enough")
                else { removeItem(player, Item(Items.COINS_995, 100)); removeItem(player, Item(Items.PLAIN_PIZZA_2289, 1)); setAttribute(player, MountainDwarf.ATTR_SECRET, true) }
            }
            player("You have a deal. Here you go...")
            item(Item(Items.PLAIN_PIZZA_2289), Item(Items.COINS_995, 250), "You hand over the pizza and money.")
            goto("secret")
        label("not_enough")
            player(ChatAnim.SAD, "Oh, I don't have enough money on me.")
        label("two_hundred")
            exec { player, _ ->
                when {
                    !inInventory(player, Items.COINS_995, if (inEquipment(player, Items.RING_OF_CHAROSA_6465)) 150 else 200) -> loadLabel(player, "no_money")
                    inEquipment(player, Items.RING_OF_CHAROSA_6465) -> loadLabel(player, "charos")
                }
            }
            npc(ChatAnim.ASKING, "You sure you haven't got anymore?")
            player("Just 200... honest!")
            npc("Hand it over then and I'll tell you the secret.")
            exec { player, _ -> removeItem(player, Item(Items.COINS_995, 200)); setAttribute(player, MountainDwarf.ATTR_SECRET, true) }
            item(Item(Items.COINS_995, 250), "You hand over 200 gold.")
            goto("secret")
        label("charos")
            npc(ChatAnim.HAPPY, "You're a good person... for you, 150 and you have a deal.")
            exec { player, _ -> removeItem(player, Item(Items.COINS_995, 150)); setAttribute(player, MountainDwarf.ATTR_SECRET, true) }
            item(Item(Items.COINS_995, 250), "You hand over 150 gold.")
            goto("secret")
        label("no_money")
            player(ChatAnim.SAD, "But I don't have the money on me. I'll have to come back.")
        label("persuade")
            exec { player, _ -> setAttribute(player, MountainDwarf.ATTR_SECRET, true) }
            npc("Mmmmm... the secret is in the gold. Drop a gold coin into asgarnian ale and you'll get this weird golden ale that the dwarves seem to love. I think they're genetically attracted to gold.")
            player(ChatAnim.HAPPY, "Thanks.")
            npc(ChatAnim.AMAZED, "What...what am I saying? I just gave you the secret!")
        label("secret")
            npc("Mmmmm... the secret is in the gold. Drop a gold coin into asgarnian ale and you'll get this weird golden ale that the dwarves seem to love, I think they're genetically attracted to gold.")
        label("forgotten")
            npc(ChatAnim.ASKING, "Oh it's you again. Forgotten the secret already?")
            player(ChatAnim.HALF_GUILTY, "No... I just... misplaced it.")
            npc("Mmmmm... the secret is in the gold. Drop a gold coin into asgarnian ale and you'll get this weird golden ale that the dwarves seem to love, I think they're genetically attracted to gold.")
            player("Thanks, I won't forg...err... misplace it, this time.")
    }
}
