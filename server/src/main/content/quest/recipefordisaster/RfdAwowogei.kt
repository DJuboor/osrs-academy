package content.quest.recipefordisaster

import content.skill.cooking.CookingRewrite
import content.quest.monkeymadness.MonkeyMadnessListeners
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
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.tools.RandomFunction
import org.rs09.consts.Components
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Freeing King Awowogei: the king on Ape Atoll won't name his favourite dish, but the three wise monkeys in the temple
 * of Marimbo let it slip to a monkey planning his birthday party: a giant snake stuffed with sliced banana and monkey
 * nut paste. Shown ordinary bananas and nuts they insist on a red banana (the spiky tree on the west coast, bent down
 * with a rope by a gorilla) and Tchiki monkey nuts (the bush in the hole after the agility course's rope swing, a
 * ninja monkey's squeeze). The snakes live in the pit on Crash Island; the stuffed snake is cooked on the long rock
 * beyond the crack in the temple's vault, across hot rocks only a zombie monkey can stand on. Fed to the frozen king
 * wearing the monkeyspeak amulet, it also wins the Ape Atoll Teleport spell.
 *
 * Progress is the AWOWOGEI attribute: 1 inspected, 2 the king refused and mentioned the three monkeys, 3 the monkeys
 * told the recipe (the big snakes now leave a corpse), 4 they corrected both ingredients (the tree bears red bananas
 * once the banana is corrected, the bush has nuts once the nuts are), 5 a raw stuffed snake has been made, 6 it is
 * cooked. The places are the cache's: the tree 12610 (varbit 1918) at 2696,2785, the hole 12581 at 2758,2729 to the
 * bush 12615 at 3020,5457, the pit 12602 at 2921,2721 to the rope 12601 at 3023,5488, the vault's crack 12617 at
 * 2805,9199 to the hot rocks and the rock 12633 (varbit 1857) at 3056,5484, all in region 12117 (walked on world 8).
 */
object Awowogei {
    const val ASKED_KING = 2
    const val RECIPE = 3
    const val INGREDIENTS = 4
    const val STUFFED = 5
    const val COOKED = 6

    const val ATTR_RED_BANANA = "/save:rfd:awo-banana"     // the monkeys corrected the banana: the tree bears red ones
    const val ATTR_TCHIKI = "/save:rfd:awo-nuts"           // the monkeys corrected the nuts: the bush has Tchiki nuts
    const val ATTR_ATE_BANANA = "/save:rfd:awo-ate-banana" // Mizaru snatched a red banana once
    const val ATTR_ATE_NUTS = "/save:rfd:awo-ate-nuts"     // Mizaru snatched the Tchiki nuts once

    const val TREE_VARBIT = 1918                           // the tree on the west coast: 0 Banana tree, 2 Red Banana Tree bare, 3 with fruit
    val TREE = intArrayOf(12606, 12607, 12608, 12609)      // its forms (12610's children)
    const val HOLE = 12581                                 // after the agility course's rope swing
    const val BUSH = 12615
    const val NUT_CAVE_EXIT = 12616
    const val PIT = 12602                                  // Crash Island
    const val PIT_ROPE = 12601
    const val VAULT_CRACK = 12617                          // the temple's vault, between the two bamboo ramps
    const val HOT_ROCKS_CRACK = 12657
    val HOT_ROCK = intArrayOf(12634, 12635, 12636, 12637)  // the long rock the snake is cooked on (12633's forms)
    /** The rock's snake (12633's varbit, the cache's "cooking snake state"): 0 bare, then its three forms with the snake on
     *  it, read from their colours: 2 grey (raw), 3 golden brown (cooked), 1 dark (burnt). No source gives how long each
     *  shows: the snake lies raw for the cook's 4 ticks and the result shows for 3 (the owner's call). */
    const val SNAKE_VARBIT = 1857
    val WISE_MONKEYS = intArrayOf(NPCs.MIZARU_3481, NPCs.KIKAZARU_3482, NPCs.IWAZARU_3483)

    val NUT_CAVE = Location(3023, 5458, 0)
    val ZIPLINE_LANDING = Location(2765, 2745, 0)         // where the course's zipline puts you down, by the bridge
    val PIT_FLOOR = Location(3023, 5490, 0)
    val PIT_SIDE = Location(2920, 2723, 0)
    val HOT_ROCKS_IN = Location(3068, 5485, 0)
    val VAULT_SIDE = Location(2805, 9198, 0)
    val HOT_ROCKS = ZoneBorders(3057, 5479, 3067, 5491, 0, true)

    const val COOKING_LEVEL = 70
    const val SNAKE_COOK_XP = 160.0

    private const val GORILLA = 1482
    private val NINJA = intArrayOf(1480, 1481)
    private val ZOMBIE = intArrayOf(1485, 1486)

    fun stage(player: Player) = Guest.AWOWOGEI.stage(player)
    fun wantsFeast(player: Player) = Guest.AWOWOGEI.inspected(player) && !Guest.AWOWOGEI.freed(player)
    fun toldBanana(player: Player) = getAttribute(player, ATTR_RED_BANANA, false)
    fun toldNuts(player: Player) = getAttribute(player, ATTR_TCHIKI, false)
    fun isGorilla(player: Player) = player.appearance.isNpc && player.appearance.npcId == GORILLA
    fun isNinja(player: Player) = player.appearance.isNpc && player.appearance.npcId in NINJA
    fun isZombie(player: Player) = player.appearance.isNpc && player.appearance.npcId in ZOMBIE

    /** The tree on the west coast shows red bananas once the monkeys have corrected the banana, and none after the feast. */
    fun syncTree(player: Player) {
        setVarbit(player, TREE_VARBIT, when { Guest.AWOWOGEI.freed(player) -> 2; toldBanana(player) -> 3; else -> 0 }, true)
    }

    fun told(player: Player, attribute: String) {
        setAttribute(player, attribute, true)
        if (toldBanana(player) && toldNuts(player)) Guest.AWOWOGEI.setStage(player, INGREDIENTS)
        syncTree(player)
    }
}

class RfdAwowogeiListeners : InteractionListener {
    override fun defineListeners() {
        on(Awowogei.WISE_MONKEYS, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, WiseMonkeysDialogue(), node as NPC)
            return@on true
        }
        onUseWith(IntType.NPC, intArrayOf(Items.BANANA_1963, Items.MONKEY_NUTS_4012, Items.RED_BANANA_7572, Items.SLICED_RED_BANANA_7574, Items.TCHIKI_MONKEY_NUTS_7573, Items.TCHIKI_NUT_PASTE_7575, Items.SNAKE_CORPSE_7576, Items.RAW_STUFFED_SNAKE_7577, Items.STUFFED_SNAKE_7579), *Awowogei.WISE_MONKEYS) { player, used, monkey ->
            if (!inEquipment(player, Items.MSPEAK_AMULET_4021)) { DialogueLabeller.open(player, WiseMonkeysDialogue(), monkey as NPC); return@onUseWith true }
            if (Awowogei.stage(player) < Awowogei.RECIPE) { sendDialogue(player, "These monkeys are too busy arguing with each other to notice you."); return@onUseWith true }
            val start = when (used.id) {
                Items.BANANA_1963 -> if (Awowogei.toldBanana(player)) "tree_again" else "banana"
                Items.MONKEY_NUTS_4012 -> if (Awowogei.toldNuts(player)) "bush_again" else "nuts"
                Items.RED_BANANA_7572, Items.SLICED_RED_BANANA_7574 -> if (getAttribute(player, Awowogei.ATTR_ATE_BANANA, false)) "banana_again" else "banana_eaten"
                Items.TCHIKI_MONKEY_NUTS_7573, Items.TCHIKI_NUT_PASTE_7575 -> if (getAttribute(player, Awowogei.ATTR_ATE_NUTS, false)) "nuts_again" else "nuts_eaten"
                Items.SNAKE_CORPSE_7576 -> "snake"
                Items.RAW_STUFFED_SNAKE_7577 -> "stuffed"
                else -> "smells_good"
            }
            DialogueLabeller.open(player, WiseMonkeysDialogue(start, used.id), monkey as NPC)
            return@onUseWith true
        }

        // The red banana tree: too spiky to climb, bent down with a rope by a gorilla
        on(Awowogei.TREE, IntType.SCENERY, "pick") { player, _ ->
            if (getVarbit(player, Awowogei.TREE_VARBIT) != 3) sendMessage(player, "There are no bananas on the tree right now.")
            else { sendMessage(player, "The tree is too spikey for even a monkey to climb."); sendMessage(player, "It looks like you'll need to find a way to bring the bananas within reach.") }
            return@on true
        }
        onUseWith(IntType.SCENERY, Items.ROPE_954, *Awowogei.TREE) { player, _, _ ->
            when {
                Guest.AWOWOGEI.freed(player) -> sendMessage(player, "You have already made the King's meal, you dont need any more of these.")
                !MonkeyMadnessListeners.isMonkey(player) -> sendMessage(player, "You are not monkey enough to bend that tree!")
                !Awowogei.isGorilla(player) -> sendMessage(player, "You're just not that great an ape!")
                !Awowogei.toldBanana(player) -> sendMessage(player, "There are no bananas on the tree right now.")
                inInventory(player, Items.RED_BANANA_7572) -> sendMessage(player, "You already have one Red Banana, better not take another.")
                freeSlots(player) == 0 -> sendMessage(player, "You do not have space in your inventory for that item.")
                else -> {
                    animate(player, 827)
                    addItem(player, Items.RED_BANANA_7572)
                    sendMessage(player, "You bend the tree down with the rope and pick a red banana.")
                    if (getAttribute(player, Awowogei.ATTR_ATE_BANANA, false)) sendMessage(player, "I hope Mizaru doesn't find this one!")
                }
            }
            return@onUseWith true
        }

        // The hole after the rope swing: a ninja monkey scampers down to the Tchiki nut bush
        on(Awowogei.HOLE, IntType.SCENERY, "enter") { player, _ ->
            when {
                Awowogei.isGorilla(player) || Awowogei.isZombie(player) -> sendMessage(player, "Only the stealthiest and most agile monkey can use this!")
                Awowogei.isNinja(player) -> {
                    sendMessage(player, "You scamper through the vine choked hole...")
                    lock(player, 3)
                    runTask(player, 2) { teleport(player, Awowogei.NUT_CAVE); sendMessage(player, "...and find yourself in front of a magnificent Monkey Nut bush.") }
                }
                else -> {
                    lock(player, 3)
                    runTask(player, 2) { teleport(player, Awowogei.NUT_CAVE); impact(player, RandomFunction.random(2, 6)); sendMessage(player, "You slip climbing down the hole and land hard on the floor.") }
                }
            }
            return@on true
        }
        on(Awowogei.BUSH, IntType.SCENERY, "pick") { player, _ ->
            when {
                Guest.AWOWOGEI.freed(player) -> sendMessage(player, "You have already made the King's meal, you dont need any more of these.")
                !Awowogei.toldNuts(player) -> sendMessage(player, "There are no nuts on the bush right now.")
                inInventory(player, Items.TCHIKI_MONKEY_NUTS_7573) -> sendMessage(player, "You already have one Tchiki Monkey Nut, better not take another.")
                freeSlots(player) == 0 -> sendMessage(player, "You do not have space in your inventory for that item.")
                else -> {
                    animate(player, 827)
                    addItem(player, Items.TCHIKI_MONKEY_NUTS_7573)
                    sendMessage(player, "You take some Tchiki Nuts from the bush.")
                    if (getAttribute(player, Awowogei.ATTR_ATE_NUTS, false)) sendMessage(player, "I hope Mizaru doesn't find this one!")
                }
            }
            return@on true
        }
        on(Awowogei.NUT_CAVE_EXIT, IntType.SCENERY, "climb-up") { player, _ -> climb(player, Awowogei.ZIPLINE_LANDING, "You climb up out of the hole and slide down the zipline to the foot of the course."); return@on true }

        // The pit on Crash Island and the rope out of it
        on(Awowogei.PIT, IntType.SCENERY, "enter") { player, _ ->
            openDialogue(player, object : DialogueLabeller() {
                override fun addConversation() {
                    options(DialogueOption("no", "No, I'm going to run away and cry", skipPlayer = true), DialogueOption("yes", "Yes, I'm as hard as nails.", skipPlayer = true), title = "It looks dangerous, are you sure you wish to enter?")
                    label("no")
                    label("yes")
                    exec { p, _ -> climb(p, Awowogei.PIT_FLOOR, "You climb down the rope into the pit.") }
                }
            }, NPC(NPCs.BIG_SNAKE_3484, player.location))
            return@on true
        }
        on(Awowogei.PIT_ROPE, IntType.SCENERY, "climb") { player, _ -> climb(player, Awowogei.PIT_SIDE, "You climb up the rope and out of the pit."); return@on true }

        // The crack in the temple's vault, to the hot rocks and back
        on(Awowogei.VAULT_CRACK, IntType.SCENERY, "enter") { player, _ -> squeeze(player, Awowogei.HOT_ROCKS_IN); return@on true }
        on(Awowogei.HOT_ROCKS_CRACK, IntType.SCENERY, "enter") { player, _ -> squeeze(player, Awowogei.VAULT_SIDE); return@on true }

        // Preparing the ingredients and stuffing the snake
        onUseWith(IntType.ITEM, Items.KNIFE_946, Items.RED_BANANA_7572) { player, _, banana ->
            if (removeItem(player, Item(banana.id, 1))) { addItem(player, Items.SLICED_RED_BANANA_7574); sendMessage(player, "You deftly chop the red banana into slices.") }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, Items.PESTLE_AND_MORTAR_233, Items.TCHIKI_MONKEY_NUTS_7573) { player, _, nuts ->
            if (removeItem(player, Item(nuts.id, 1))) { animate(player, PiratePete.GRIND); addItem(player, Items.TCHIKI_NUT_PASTE_7575); sendMessage(player, "You grind the tchiki monkey nuts into a smooth sticky paste.") }
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, intArrayOf(Items.RED_BANANA_7572, Items.SLICED_RED_BANANA_7574, Items.TCHIKI_MONKEY_NUTS_7573, Items.TCHIKI_NUT_PASTE_7575), Items.SNAKE_CORPSE_7576) { player, _, corpse ->
            val banana = listOf(Items.SLICED_RED_BANANA_7574, Items.RED_BANANA_7572).firstOrNull { inInventory(player, it) }
            val nuts = listOf(Items.TCHIKI_NUT_PASTE_7575, Items.TCHIKI_MONKEY_NUTS_7573).firstOrNull { inInventory(player, it) }
            if (banana == null || nuts == null) { sendMessage(player, "You need both the banana and the monkey nuts to stuff the snake."); return@onUseWith true }
            if (removeItem(player, Item(corpse.id, 1)) && removeItem(player, Item(banana, 1)) && removeItem(player, Item(nuts, 1))) {
                val prepared = banana == Items.SLICED_RED_BANANA_7574 && nuts == Items.TCHIKI_NUT_PASTE_7575
                addItem(player, if (prepared) Items.RAW_STUFFED_SNAKE_7577 else Items.ODD_STUFFED_SNAKE_7578)
                sendMessage(player, "You carefully stuff the ingredients into the snake corpse. Ewww!")
                if (prepared) Guest.AWOWOGEI.setStage(player, Awowogei.STUFFED)
            }
            return@onUseWith true
        }

        // Cooking: only the long rock beyond the hot rocks will do
        onUseWith(IntType.SCENERY, intArrayOf(Items.SNAKE_CORPSE_7576, Items.ODD_STUFFED_SNAKE_7578), *Awowogei.HOT_ROCK) { player, snake, _ ->
            sendItemDialogue(player, snake.id, "The snake isn't ready for cooking yet.")
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, intArrayOf(Items.RAW_STUFFED_SNAKE_7577, Items.ODD_STUFFED_SNAKE_7578), *CookingRewrite.COOKING_OBJs.distinct().toIntArray()) { player, _, _ ->
            sendDialogue(player, "You try to stuff the snake into the oven but it just won't fit!")
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, Items.RAW_STUFFED_SNAKE_7577, *Awowogei.HOT_ROCK) { player, snake, _ ->
            val level = getDynLevel(player, Skills.COOKING)
            if (level < Awowogei.COOKING_LEVEL) { sendMessage(player, "You need a Cooking level of ${Awowogei.COOKING_LEVEL} to cook this."); return@onUseWith true }
            if (!removeItem(player, Item(snake.id, 1))) return@onUseWith true
            lock(player, 5)
            animate(player, 897)
            setVarbit(player, Awowogei.SNAKE_VARBIT, 2)
            runTask(player, 4) {
                val burnt = level < 99 && RandomFunction.random(100) < maxOf(5, 45 - (level - Awowogei.COOKING_LEVEL) * 2)
                setVarbit(player, Awowogei.SNAKE_VARBIT, if (burnt) 1 else 3)
                runTask(player, 3) { setVarbit(player, Awowogei.SNAKE_VARBIT, 0) }
                if (burnt) {
                    sendItemDialogue(player, Items.RAW_STUFFED_SNAKE_7577, "You burn the stuffed snake.")
                } else {
                    addItem(player, Items.STUFFED_SNAKE_7579)
                    rewardXP(player, Skills.COOKING, Awowogei.SNAKE_COOK_XP)
                    Guest.AWOWOGEI.setStage(player, Awowogei.COOKED)
                    sendItemDialogue(player, Items.STUFFED_SNAKE_7579, "You cook the stuffed snake to perfection.")
                }
            }
            return@onUseWith true
        }
    }

    private fun climb(player: Player, dest: Location, message: String) {
        lock(player, 3)
        animate(player, 828)
        runTask(player, 2) { teleport(player, dest); sendMessage(player, message) }
    }

    private fun squeeze(player: Player, dest: Location) {
        lock(player, 3)
        runTask(player, 2) { teleport(player, dest); sendDialogue(player, "You squeeze through the gap.") }
    }
}

/** The big snakes in the pit on Crash Island: bones always, and a corpse once the monkeys have named the dish. */
class BigSnakeBehavior : NPCBehavior(NPCs.BIG_SNAKE_3484) {
    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
        if (drops.none { it.id == Items.BONES_526 }) drops.add(Item(Items.BONES_526))
        val player = killer as? Player ?: return
        if (Awowogei.stage(player) >= Awowogei.RECIPE && !Guest.AWOWOGEI.freed(player)) drops.add(Item(Items.SNAKE_CORPSE_7576))
    }
}

/** The hot rocks beyond the vault's crack: only undead feet are spared. */
class HotRocksArea : MapArea {
    override fun defineAreaBorders() = arrayOf(Awowogei.HOT_ROCKS)
    override fun entityStep(entity: Entity, location: Location, lastLocation: Location) {
        val player = entity as? Player ?: return
        if (Awowogei.isZombie(player)) return
        impact(player, RandomFunction.random(1, 4))
        sendMessage(player, "The hot rocks burn your feet.")
    }
}

/** Awowogei on his throne, asked about his favourite dish by a monkey who has inspected him in the frozen room. */
class AwowogeiFeastDialogue : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (Awowogei.stage(player) >= Awowogei.ASKED_KING) loadLabel(player, "again") }
        npc("Hello stranger, what can I do for you?")
        player(ChatAnim.ASKING, "Do you have a particular favourite dish?")
        npc("What? No. Definitely not.")
        player(ChatAnim.ASKING, "Are you sure?...")
        npc("Absolutely, I can't let you have sensitive information like that...")
        player("So you do have a favourite dish, but you don't want to tell me.")
        npc("I won't tell you anything - and neither will the three monkeys, I made sure of that. I can't have any monkey knowing about it.")
        player(ChatAnim.ASKING, "So if I talk with these three monkeys they'll tell me all about it?")
        npc(ChatAnim.ANGRY, "NO! Now go away and leave me in peace.")
        exec { player, _ -> Guest.AWOWOGEI.setStage(player, Awowogei.ASKED_KING) }
        goto("end")
        label("again")
            npc(ChatAnim.ANGRY, "Go away, I have nothing further to say to you!")
        label("end")
    }
}

/** The three wise monkeys in the temple of Marimbo: the recipe, and what you have brought them ([start] is the branch an item used on them opens). */
class WiseMonkeysDialogue(private val start: String? = null, private val item: Int = 0) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ ->
            val stage = Awowogei.stage(player)
            when {
                !inEquipment(player, Items.MSPEAK_AMULET_4021) -> loadLabel(player, "ook")
                start != null -> loadLabel(player, start)
                stage < Awowogei.ASKED_KING -> loadLabel(player, "busy")
                stage == Awowogei.ASKED_KING -> loadLabel(player, "intro")
                stage == Awowogei.RECIPE -> loadLabel(player, "looking")
                stage == Awowogei.INGREDIENTS -> loadLabel(player, if (inInventory(player, Items.SNAKE_CORPSE_7576)) "snake" else if (!Awowogei.toldNuts(player) || !anyInInventory(player, Items.TCHIKI_MONKEY_NUTS_7573, Items.TCHIKI_NUT_PASTE_7575)) "bush_again" else "tree_again")
                stage == Awowogei.STUFFED -> loadLabel(player, if (inInventory(player, Items.RAW_STUFFED_SNAKE_7577)) "stuffed" else "lost")
                stage == Awowogei.COOKED -> loadLabel(player, if (inInventory(player, Items.STUFFED_SNAKE_7579)) "smells_good" else "lost_dish")
                else -> loadLabel(player, "legend")
            }
        }
        label("ook")
            player(ChatAnim.ASKING, "Hello?")
            iwa("Ook Ah Ook! Ah! Ook! Ook Ah Ook!")
            miz("Ook. Ah Ah! Ah Uh Ah! Ook. Ook.")
            miz("Ah Ah! Ook. Ook Ah Ook! Ook Ah Uh!")
            line("You don't understand a word. Maybe you've forgotten to wear something...")
            goto("end")
        label("busy")
            line("These monkeys are too busy arguing with each other to notice you.")
            goto("end")

        label("intro")
            kik(ChatAnim.ASKING, "What? eh? Did you say something?")
            miz(ChatAnim.ASKING, "Who's there? Hello?")
            iwa("mmmmghmhhmh")
            player(ChatAnim.ASKING, "Hello?")
            kik(ChatAnim.ASKING, "Who are you?")
            line("It doesn't look like this monkey can hear you.")
            miz(ChatAnim.ASKING, "Is there somebody there?")
            line("It doesn't look like this monkey can see you.")
            iwa("mmmmghhh mhhhh")
            line("It doesn't look like this monkey can... you get the idea...")
            player(ChatAnim.THINKING, "There's something familiar about you guys...")
            goto("menu")
        label("menu")
            options(
                DialogueOption("who", "Who are you?", expression = ChatAnim.ASKING),
                DialogueOption("doing_here", "What are you doing here?", "So What exactly are you doing here?", expression = ChatAnim.ASKING),
                DialogueOption("dish", "Do you know anything about the King's favourite dish?", expression = ChatAnim.ASKING),
                DialogueOption("end", "That's all for the moment."),
                title = "So, Mr Monkeys ..."
            )
        label("who")
            miz("I'm Mizaru - This is Iwazaru")
            iwa("mmhggmmmhh")
            miz("He says hello, and this is Kikazaru")
            kik("...")
            miz(ChatAnim.ANGRY, "Oi, you, pay attention!")
            line("Mizaru gives Kikazaru a slap.")
            kik("What? Oh, Hello who are you? I'm Kikazaru.")
            miz(ChatAnim.ANNOYED, "I've already said that.")
            kik("What? Oh, This is Mizaru and Kikazaru.")
            line("Mizaru turns and stares at Kikazaru.")
            miz(ChatAnim.ANGRY, "I'VE ALREADY SAID THAT.")
            miz(ChatAnim.ANNOYED, "Not very bright that one.")
            iwa("ggmmhhmm")
            line("Iwazaru waves his hands around at Kikazaru in a way that might be monkey sign language.")
            kik(ChatAnim.ANNOYED, "(sarcastically) Yeah, while you're the clever monkey around here aren't you?")
            iwa("(Iwazaru waves his arms again. Whatever he said it wasn't very polite.)")
            kik(ChatAnim.LAUGH, "Hee Hee Hee, you're so rude.")
            miz(ChatAnim.ANGRY, "Grrr. Do you have any other questions?")
            options(
                DialogueOption("doing_here", "So What exactly are you doing here?", expression = ChatAnim.ASKING),
                DialogueOption("dish", "Do you know anything about Awowogei's favourite dish?", expression = ChatAnim.ASKING),
                DialogueOption("wrong", "What's... wrong with you?", expression = ChatAnim.ASKING),
                DialogueOption("end", "That's all for the moment."),
                title = "So, Mr Monkeys ..."
            )
        label("doing_here")
            miz("Oh, just monkeying around.")
            iwa("(Iwazaru slaps his forehead)")
            miz("You look trustworthy, I'll tell you a secret.")
            miz("(whispers) We're on a top secret mission, given to us by the King...")
            miz("We are the exalted Guardians of one of the King's biggest secrets.")
            miz("Can't say any more than that or the King would go Ape on us.")
            player("Oh go on...")
            miz("No. We will protect the recipe with our lives...")
            iwa("grrmmh fffhmmm (Iwazaru looks disgruntled)")
            kik("Yeah, I agree with Iwazaru. The king CURSED us!")
            player(ChatAnim.ASKING, "How did he curse you?")
            goto("curse")
        label("wrong")
            goto("curse")
        label("curse")
            iwa("hmhmhhhh mmgghh")
            kik("I know, I know, I'll tell him")
            miz(ChatAnim.ANGRY, "NO!, I forbid you to tell this stranger anything!")
            kik("I can't hear you...")
            miz(ChatAnim.ANGRY, "Yeah, well hear this gnome-brain! (He slaps Kikazaru)")
            kik("Ow! There was this recipe right.")
            miz(ChatAnim.ANGRY, "Stop it!")
            line("Mizaru slaps Iwazaru. Iwazaru slaps Mizaru back. They start to fight.")
            kik("(Oof!) He liked it so much he married the cook! YEAH? Have some of this! (poke!)")
            miz(ChatAnim.SCARED, "AARGH not in the eye! (kick)")
            kik("(Oof!) The King thought it was magic and AAAIEEE! He got a priest to curse us to keep quiet. (headbutt!)")
            line("Mizaru slumps to the floor and rolls about in pain.")
            kik("Ha! Serves you right! Anyway, The priest only had enough ingredients for one curse, so when he tried to keep us all from telling anyone the recipe, each of us only got part of the curse. That's why I can't hear")
            kik("anything now.")
            iwa("mmmmghhh (he nods his head)")
            player(ChatAnim.ASKING, "Can you tell me what this recipe is then?")
            goto("recipe")
        label("dish")
            goto("recipe")
        label("recipe")
            miz(ChatAnim.SUSPICIOUS, "How do you know about that - It's top secret information you know.")
            player("Well, I am also on a top secret mission.")
            miz(ChatAnim.ASKING, "Ah I see, can you tell me what the mission is?")
            player("Well, it's on a strict need to know basis. I'm sure you understand.")
            miz("Of course, of course.")
            player("However, I think I can trust you with sensitive material.")
            iwa("(Iwazaru raises an eyebrow dubiously. You give him a wink.)")
            player("(You whisper in Mizaru's ear) I've been charged with organising a secret party to celebrate the king's birthday, keep it quiet though, don't let a single monkey know.")
            miz("Well, in that case, you definitely do need to know the recipe.")
            miz("The King has a real soft spot for Roasted Giant Snake stuffed with sliced banana and monkey nut paste.")
            iwa("GGHHMM! (Iwazaru starts jumping up and down)")
            miz("Yup, you need to find some bananas, and some monkey nuts and stuff a Giant snake with them, It's as simple as that. Stop hassling me Iwazaru.")
            player(ChatAnim.ASKING, "Where do I find this stuff then?")
            miz("Every monkey knows where to get hold of nuts and bananas, but I believe that the snakes live on a nearby island. Never seen one myself.")
            exec { player, _ -> Guest.AWOWOGEI.setStage(player, Awowogei.RECIPE) }
            goto("end")

        label("looking")
            exec { player, _ ->
                when {
                    !Awowogei.toldNuts(player) && inInventory(player, Items.MONKEY_NUTS_4012) -> loadLabel(player, "nuts")
                    !Awowogei.toldBanana(player) && inInventory(player, Items.BANANA_1963) -> loadLabel(player, "banana")
                }
            }
            player(ChatAnim.ASKING, "What am I looking for again?")
            miz("Some monkey nuts, a banana and a snake to stuff them into.")
            player(ChatAnim.ASKING, "Where do I find this stuff then?")
            miz("I've heard that there are snakes on a small island just to the east of here. Nuts and bananas? Just check out the normal places.")
            iwa("gghmnmmn !!!")
            miz(ChatAnim.ANNOYED, "Stop making such a fuss Iwazaru.")
            player(ChatAnim.THINKING, "Are you sure he's not trying to say something important....")
            miz("No, no, no. Always looking to be the centre of attention that one. Don't let him worry you.")
            player(ChatAnim.THINKING, "...If you say so...")
            goto("end")

        // Ordinary monkey nuts: Iwazaru's lecture, translated
        label("nuts")
            miz("Ah, monkey nuts. Good work")
            iwa("(Iwazaru is hysterically trying to get your attention)")
            miz(ChatAnim.ANNOYED, "Stop playing around Iwazaru.")
            iwa("(Iwazaru grabs you by the arm)")
            iwa("(He shakes his head vigourously)")
            player(ChatAnim.THINKING, "I think Iwazaru is trying to say something.")
            miz("Oh ignore him.")
            iwa("mmmh!! (He quickly makes some signs at Kikazaru)")
            kik(ChatAnim.THINKING, "Ah, I see...")
            kik("Iwazaru says that you have the wrong kind of monkey nuts. Ordinary Monkeys nuts just won't do.")
            kik("There is a special type of monkey nut that grows on the island and has a subtle and distinctive flavour that is highly valued by all monkeys with a sophisticated palate.")
            kik("They are called Tchiki monkey nuts and require a very particular combination of soil and climate.")
            kik("They need the minerals and dampness found in hill caves, but they also cannot grow without sunlight.")
            kik("Myth and Legend shrouds the History of the Tchiki Monkey Nut.")
            kik("Some say that it is the nut that gave monkeys their superior intelligence!")
            kik("Others say Tchiki Monkey nuts are the food of the Monkey Gods.")
            kik("Either way, you will have to find a path through treacherous undergrowth to harvest the Nut of Kings.")
            player(ChatAnim.AMAZED, "... He said all that?")
            kik("Yup")
            player(ChatAnim.THINKING, "I never realised monkey sign language was so...concise. Anyway, where do I find this plant then?")
            iwa("(Iwazaru nods enthusiastically and points South)")
            kik("Look to the hills, south of here.")
            player("Right! I'd better start looking for this Tchiki Monkey Nut Bush then...")
            exec { player, _ -> Awowogei.told(player, Awowogei.ATTR_TCHIKI) }
            goto("end")
        // An ordinary banana: a red one is wanted
        label("banana")
            miz("This feels like the banana, this should do the job.")
            iwa("(Iwazaru Jumps up and down waving his arms and legs about wildly)")
            miz(ChatAnim.ANGRY, "Quiet! Iwazaru.")
            iwa("(Iwazaru grabs you by the arm)")
            iwa("(He shakes his head vigourously)")
            player(ChatAnim.THINKING, "I think your friend wants to tell me something.")
            miz("Oh ignore him, he's clueless.")
            miz(ChatAnim.ANGRY, "GGGRRRMMHHGG!!")
            iwa("(Iwazaru makes what you suspect was a very rude gesture to Mizaru)")
            iwa("(Iwazaru starts gesturing at Kikazaru)")
            kik(ChatAnim.THINKING, "hmmm...")
            iwa("(Iwazaru gestures some more)")
            kik(ChatAnim.ASKING, "Really?")
            iwa("(Iwazaru waves his arms about yet more)")
            kik("Oh that's very interesting.")
            player("....")
            player("Well....")
            iwa("(Iwazaru sighs. And points to you.)")
            kik("What, eh, oh right.")
            kik("Iwazaru says that you have the wrong type of banana.")
            kik("You need a red one.")
            player(ChatAnim.ANNOYED, "(sigh), I should have guessed that it wouldn't be that easy. A red banana. Don't all bananas taste the same?")
            iwa("(Iwazaru looks shocked)")
            kik("(Mizaru looks astounded)")
            kik("(Kikazaru looks blankly over your shoulder)")
            kik(ChatAnim.ANGRY, "How can a monkey say such a thing!")
            player(ChatAnim.WORRIED, "Oh, you mean RED bananas, yes, of course, I've heard that they are the tastiest. Much tastier than blue bananas. How could I forget. Bah, only a fake monkey wouldn't know that. Ahem.")
            kik(ChatAnim.SUSPICIOUS, "Blue bananas? There's no such thing. Hey, wait a second where did you say you came from?")
            player(ChatAnim.WORRIED, "Errm I'm not from round here, anyway, moving quickly on, is there a red banana tree nearby?")
            iwa("(Iwazaru nods enthusiastically and points West)")
            miz("Iwazaru says that there is a tree in the West of the Island.")
            player("Right! I'd better start looking for a red banana tree.")
            exec { player, _ -> Awowogei.told(player, Awowogei.ATTR_RED_BANANA) }
            goto("end")

        label("bush_again")
            player(ChatAnim.ASKING, "Where's this tchiki monkey nut bush again?")
            miz("Iwazaru says that there is a bush in a cave somewhere in the hills just south of the village.")
            player("Thanks.")
            goto("end")
        label("tree_again")
            player(ChatAnim.ASKING, "Where's this red banana tree again?")
            miz("Iwazaru says that there is a tree in the West of the Island.")
            player("Thanks.")
            goto("end")
        label("snake")
            player(ChatAnim.ASKING, "Is this the right kind of snake, Iwazaru?")
            iwa("Iwazaru looks at the snake, sniffs it and nods sagely.")
            player("Thanks.")
            goto("end")

        label("stuffed")
            player("I've stuffed the snake.")
            miz("You'd better cook it now then.")
            goto("how_cook")
        label("lost")
            miz(ChatAnim.ASKING, "Have you cooked the snake yet?")
            options(
                DialogueOption("lost_it", "I've lost the snake", "I'm afraid I've lost it.", expression = ChatAnim.WORRIED),
                DialogueOption("end", "I haven't cooked the snake yet."),
                title = "Select an Option"
            )
        label("lost_it")
            miz("That was a bit careless wasn't it? You'd better go and make another one then.")
            options(
                DialogueOption("need_again", "What do I need again?", "Err what am I doing again?", expression = ChatAnim.ASKING),
                DialogueOption("how_cook", "So how do I cook it again?", expression = ChatAnim.ASKING)
            )
        label("need_again")
            miz("Get a red banana, some tchiki monkey nuts, and the snake corpse. Prepare the ingredients and stuff them into the snake. Simple. Even Kikazaru could do it.")
            player("Thanks.")
            goto("end")
        label("how_cook")
            player(ChatAnim.ASKING, "How do I cook this thing, it's huge! It's not going to fit in an oven or on a spit?")
            miz(ChatAnim.THINKING, "A very good question. Anyone know?")
            iwa("(Iwazaru nods) He looks at Kikazaru to translate for him.")
            kik("Zzzzzzzzzzzzzzz")
            iwa("(Iwazaru prods Kikazaru)")
            kik("Zzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzzz")
            iwa("(Iwazaru sighs, and then points to the floor directly beneath him, then acts like a zombie.")
            iwa("He then points at you and falls over and plays dead, gets up and then shrugs.)")
            player(ChatAnim.THINKING, "Hmmm, somewhere underneath here, with zombies?")
            iwa("(Iwazaru nods)")
            iwa("(He then wipes his forehead as if it were hot and points at the sacrificial pyre in the east of the temple.)")
            player(ChatAnim.THINKING, "Somewhere hot, nearby? What's this business about me dying though - that's not so cool.")
            iwa("(Iwazaru shrugs)")
            player("Well, I suppose I'd better have a look.")
            goto("end")

        label("lost_dish")
            miz(ChatAnim.ASKING, "You still here? You haven't lost the royal dish have you?")
            player(ChatAnim.WORRIED, "Errr I'm afraid I have.")
            miz("You'd better make another one then... You know what to do.")
            goto("end")
        label("smells_good")
            miz(ChatAnim.HAPPY, "Mmmm, something smells good...")
            player("Yup, it's all cooked and ready to go, or at least I think it is.")
            miz(ChatAnim.THINKING, "Maybe the King wouldn't notice if we had a little bit?")
            kik("Just a little taste.")
            iwa("Iwazaru slaps both of the other monkeys on the back of the head!")
            player(ChatAnim.ANNOYED, "Yeah, listen to Iwazaru - stay away from my stuffed snake! I'm not making another one. There was more than enough monkey business involved in making this one.")
            miz("Take that thing away from us. It will only fill us with unfulfilled longing...")
            player(ChatAnim.HAPPY, "Thanks for your help guys! I've had more fun than a barrel of monkeys doing this.")
            player("Though I wish I'd realised earlier on that Iwazaru was the monkey with brains...")
            miz(ChatAnim.LAUGH, "Ooh. You cheeky monkey!")
            iwa("(Iwazaru mimes a crown on his head.)")
            player("Heh, time to serve this to the king...")
            goto("end")

        // A red banana or Tchiki nuts shown to them: Mizaru snatches the first
        label("banana_eaten")
            player(ChatAnim.ASKING, "Is this the red banana I'm looking for?")
            line("Mizaru grabs the banana surprisingly quickly for a blind monkey.")
            exec { player, _ -> removeItem(player, Item(item, 1)); setAttribute(player, Awowogei.ATTR_ATE_BANANA, true) }
            player(ChatAnim.WORRIED, "Wait! I need that, you don't have to eat...")
            iwa("(Iwazaru slaps his forehead!)")
            kik("Too late...")
            miz(ChatAnim.HAPPY, "Hmmm, oh yes very tasty.")
            player(ChatAnim.ASKING, "Well... is that the right one?")
            miz("Oh yes, I'd recognise the taste of red anywhere.")
            player(ChatAnim.ANNOYED, "Really... I suppose I'd better get another one now.")
            goto("end")
        label("banana_again")
            player(ChatAnim.ASKING, "This is the right one?")
            line("You hold on to the red banana tightly.")
            iwa("Iwazaru nods and gives you the thumbs up.")
            player("Thanks.")
            goto("end")
        label("nuts_eaten")
            player("I think I've got some Tchiki monkey nuts.")
            line("Mizaru snatches the nuts from your grasp in an eye blink.")
            exec { player, _ -> removeItem(player, Item(item, 1)); setAttribute(player, Awowogei.ATTR_ATE_NUTS, true) }
            player(ChatAnim.WORRIED, "Don't eat them...")
            iwa("(Iwazaru shrugs apologetically!)")
            miz(ChatAnim.HAPPY, "Mmm these are very tasty. Tchiki Monkey nuts really are the best nuts I've ever tasted.")
            kik("But I'm afraid you're going to have to get some more.")
            goto("end")
        label("nuts_again")
            player(ChatAnim.ASKING, "So these are definitely Tchiki Monkey nuts then?")
            line("Mizaru tries to snatch the nuts from your grip. You slap his wrists.")
            player(ChatAnim.ANNOYED, "Oi. I need these.")
            iwa("Iwazaru nods and gives you the thumbs up.")
            player("Thanks.")
            goto("end")

        label("legend")
            line("Mizaru is singing.")
            miz("Born from an egg on a mountain top,")
            miz("The punkiest Monkey that ever popped,")
            player(ChatAnim.ASKING, "What are you singing?")
            miz("It's an old Monkey Legend.")
        label("end")
    }

    private fun miz(text: String) = npc(ChatAnim.NEUTRAL, NPCs.MIZARU_3481, text)
    private fun miz(anim: ChatAnim, text: String) = npc(anim, NPCs.MIZARU_3481, text)
    private fun kik(text: String) = npc(ChatAnim.NEUTRAL, NPCs.KIKAZARU_3482, text)
    private fun kik(anim: ChatAnim, text: String) = npc(anim, NPCs.KIKAZARU_3482, text)
    private fun iwa(text: String) = npc(ChatAnim.NEUTRAL, NPCs.IWAZARU_3483, text)
}

/** The frozen king, fed his roasted stuffed snake: the spell is wrung out of him. */
class AwowogeiFedDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.AMAZED, "Err Where am I? Ooh! Roasted Stuffed Snake, lovely.")
        npc(ChatAnim.HAPPY, "Mmmm, I'm sure I can detect the delicate aroma of Tchiki Monkey nuts, and the sweet perfume of Red Bananas, all slowly caramelised on hot rocks.")
        line("King Awowogei tucks into his roasted snake.")
        npc(ChatAnim.ASKING, "*munch* Who are you?")
        player("I'm just a wandering chef, travelling from town to town saving peoples lives.")
        npc("*gorge* You're a bit odd, aren't you?")
        player(ChatAnim.ANNOYED, "Yet again, my heroic work goes unappreciated, I suppose that is the fate of a true hero.")
        player(ChatAnim.ASKING, "So ... I've heard that this dish makes you more cooperative.")
        npc("*stuff* That's a lie, no definitely not. Well maybe.")
        player(ChatAnim.ASKING, "Well, getting to Ape Atoll is quite a pain. Do you have a way of making it easier to get there?")
        npc(ChatAnim.WORRIED, "N, Nnnnn..... nghghghnmnmn ... Yes there is a spell.")
        player(ChatAnim.ASKING, "Will you let me know how to cast it?")
        npc(ChatAnim.WORRIED, "Absolutely No... Nerrrrnnnn...Oh, go on then.")
        player(ChatAnim.ASKING, "So, what do I need to know?")
        npc("Well, it will take a while to explain...")
        exec { player, _ ->
            lock(player, 4)
            openOverlay(player, Components.FADE_TO_BLACK_120)
            runTask(player, 3) { closeOverlay(player); openOverlay(player, Components.FADE_FROM_BLACK_170); runTask(player, 2) { closeOverlay(player) } }
        }
        player(ChatAnim.THINKING, "Ah I see, so the banana actually has the crucial effect on the teleportation matrix.")
        npc("Yes, yes, of course.")
        player(ChatAnim.GUILTY, "I'm sorry I forced you to tell me the spell.")
        npc("Oh that's alright - it could have been worse - you could have asked me to marry you.")
        player("Yes - that would have been a lot worse.")
        npc(ChatAnim.THINKING, "Anyway, it seems you have done me a favour. Though I'm a bit confused about what went on here.")
        player("You're confused? Get a ticket and join the queue, Your Monkeyness.")
        exec { player, _ -> RecipeForDisaster.freeGuest(player, Guest.AWOWOGEI, null) }
    }
}
