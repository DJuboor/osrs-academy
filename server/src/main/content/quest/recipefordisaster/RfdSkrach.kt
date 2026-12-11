package content.quest.recipefordisaster

import content.data.Quests
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.event.EventHook
import core.game.event.ResourceProducedEvent
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.zone.ZoneBorders
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs

/**
 * Freeing Skrach Uglogwee: Rantz wants a boat to Karamja before he explains the Jubbly. The dead tree at the coast
 * south east of his cave is kicked over, trimmed and hollowed; he shoots an arrow into a tree on the Karamja beach,
 * and a chompy cooked under it brings Bugs and Fycie across in the log (the boat then runs both ways). A balloon toad
 * (a bloated toad, a rock and a ball of wool, blown up with the bellows) baits the Jubbly bird; shot with an ogre bow,
 * plucked, and roasted on the ogre spit by Rantz's cave. Progress is the SKRACH attribute: 1 inspected, 2 Rantz
 * agreed, 3 the tree is down, 4 the roots are trimmed, 5 it is hollowed, 6 the arrow is shot, 7 the chompy was cooked
 * on Karamja, 8 Rantz explained the balloon toad.
 */
object Skrach {
    const val AGREED = 2
    const val TREE_DOWN = 3
    const val TRIMMED = 4
    const val HOLLOWED = 5
    const val ARROW_SHOT = 6
    const val CHOMPY_COOKED = 7
    const val TOLD_JUBBLY = 8

    const val BOAT_VARBIT = 1908                           // the ogre boat at both shores (NPCs 3469/3470 show as 3472/3471)
    const val TREE_VARBIT = 1906                           // the dead tree at 2653,2963: its children 12550-12555 are the tree, the log and the boat
    const val ARROW_VARBIT = 1907                          // the tree on the Karamja beach at 2762,3081, with Rantz's arrow in it
    val FELDIP_BOAT = Location(2657, 2966, 0)             // where the boat lies on the Feldip coast (observed on world 8)
    val KARAMJA_BOAT = Location(2755, 3083, 0)            // and on the Karamja beach, under the tree with the arrow
    val FELDIP_LANDING = Location(2655, 2965, 0)
    val KARAMJA_LANDING = Location(2756, 3081, 0)
    val ARROW_TREE = ZoneBorders(2756, 3076, 2768, 3087)  // a fire within this of the tree with the arrow in it counts
    val RANTZ_COAST = Location(2659, 2962, 0)             // Rantz by the dead tree at the watery place
    val JUBBLY_HUNT = ZoneBorders(2600, 2920, 2680, 2980)  // south of Rantz's cave, where a balloon toad draws a Jubbly

    const val JUBBLY_COOK_LEVEL = 41
    const val JUBBLY_XP = 160.0

    /** The tree, the log and the boat follow the player's progress (varbits, so each player sees their own). */
    fun syncBoat(player: Player) {
        val s = Guest.SKRACH.stage(player)
        setVarbit(player, BOAT_VARBIT, if (s >= HOLLOWED) 1 else 0, true)
        setVarbit(player, TREE_VARBIT, when { s >= HOLLOWED -> 3; s >= TRIMMED -> 2; s >= TREE_DOWN -> 1; else -> 0 }, true)
        setVarbit(player, ARROW_VARBIT, if (s >= ARROW_SHOT) 1 else 0, true)
    }

    fun crossing(player: Player, toKaramja: Boolean) {
        lock(player, 8)
        sendMessage(player, "You board the barely sea-worthy log...")
        runTask(player, 4) {
            teleport(player, if (toKaramja) KARAMJA_LANDING else FELDIP_LANDING)
            if (!toKaramja) sendMessage(player, "<col=FF6600>You're ogre-propelled to the Feldip Hills!</col>")
            sendMessage(player, if (toKaramja) "The barely sea-worthy log arrives on the Karamja shore." else "The barely sea-worthy log arrives at the Feldip Hills.")
        }
    }
}

class RfdSkrachListeners : InteractionListener {
    companion object {
        /** Any woodcutting axe but the blessed one. */
        fun isAxe(id: Int): Boolean { val n = core.cache.def.impl.ItemDefinition.forId(id).name.lowercase(); return n.endsWith(" axe") && !n.startsWith("blessed") }
        val LOG = intArrayOf(12550, 12551, 12552, 12553, 12554, 12555)   // the dead tree's forms (varbit 1906)
        val OGRE_SPIT = intArrayOf(3375, 3372, 3373, 3374, 3382, 3383, 12561, 12562, 12563)   // the spit by Rantz's cave, in all its forms (varbit 1770)
        const val ROCK_PILE = 12564         // the piles of rock near Rantz's cave
        val FILLED_BELLOWS = intArrayOf(Items.OGRE_BELLOWS_3_2872, Items.OGRE_BELLOWS_2_2873, Items.OGRE_BELLOWS_1_2874)
    }

    override fun defineListeners() {
        on(NPCs.RANTZ_1010, IntType.NPC, "talk-to") { player, node ->
            // academy: One Small Favour's mattress comes first when that quest has business with Rantz
            if (content.quest.onesmallfavour.FavourListeners.intercept(player, node as NPC) { p, n ->
                    runTask(p, 1) {
                        if (Guest.SKRACH.inspected(p) && !Guest.SKRACH.freed(p) && isQuestComplete(p, Quests.BIG_CHOMPY_BIRD_HUNTING)) DialogueLabeller.open(p, RantzRfdDialogue(), n)
                        else openDialogue(p, NPCs.RANTZ_1010, n)
                    }
                }) return@on true
            if (Guest.SKRACH.inspected(player) && !Guest.SKRACH.freed(player) && isQuestComplete(player, Quests.BIG_CHOMPY_BIRD_HUNTING)) DialogueLabeller.open(player, RantzRfdDialogue(), node as NPC)
            else openDialogue(player, NPCs.RANTZ_1010, node)
            return@on true
        }
        on(NPCs.RANTZ_3467, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, RantzCoastDialogue(), node as NPC)
            return@on true
        }
        // The ogre boat: Bugs and Fycie's lift, once it floats
        on(intArrayOf(NPCs.OGRE_BOAT_3471, NPCs.OGRE_BOAT_3472), IntType.NPC, "talk-to", "board", "travel") { player, node ->
            DialogueLabeller.open(player, OgreBoatDialogue(node.id == NPCs.OGRE_BOAT_3471), node as NPC)
            return@on true
        }

        // The log: roots trimmed with an axe, then hollowed
        onUseWithWildcard(IntType.SCENERY, { used, with -> with in LOG && isAxe(used) }) { player, _, _ ->
            when (Guest.SKRACH.stage(player)) {
                Skrach.TREE_DOWN -> { Guest.SKRACH.setStage(player, Skrach.TRIMMED); Skrach.syncBoat(player); animate(player, 875); sendDialogue(player, "You trim the roots of the tree back.") }
                Skrach.TRIMMED -> { Guest.SKRACH.setStage(player, Skrach.HOLLOWED); Skrach.syncBoat(player); animate(player, 875); sendDialogue(player, "You hollow out a bit of the boat...") }
                else -> sendMessage(player, "Rantz hasn't asked you to do anything with it.")
            }
            return@onUseWithWildcard true
        }

        // A rock from a pile of rocks (any pickaxe)
        on(ROCK_PILE, IntType.SCENERY, "mine") { player, _ ->
            if (getTool(player, true) == null) { sendMessage(player, "You need a pickaxe to mine this rock."); return@on true }
            if (freeSlots(player) == 0) { sendMessage(player, "Your inventory is too full to hold any more rocks."); return@on true }
            lock(player, 4)
            animate(player, getTool(player, true)!!.animation)
            sendMessage(player, "You swing your pick at the rock.")
            runTask(player, 3) { addItem(player, Items.ROCK_1480); sendMessage(player, "You manage to mine a rock.") }
            return@on true
        }
        // Balloon toad: filled bellows on a bloated toad, with a rock and a ball of wool
        onUseWith(IntType.ITEM, FILLED_BELLOWS, Items.BLOATED_TOAD_2875) { player, bellows, toad ->
            if (Guest.SKRACH.stage(player) < Skrach.TOLD_JUBBLY) { sendMessage(player, "The toad is quite bloated enough already."); return@onUseWith true }
            if (!inInventory(player, Items.ROCK_1480) || !inInventory(player, Items.BALL_OF_WOOL_1759)) { sendMessage(player, "You need a rock and a ball of wool to tie the toad down with."); return@onUseWith true }
            if (removeItem(player, Item(toad.id, 1)) && removeItem(player, Item(Items.ROCK_1480, 1)) && removeItem(player, Item(Items.BALL_OF_WOOL_1759, 1))) {
                removeItem(player, Item(bellows.id, 1))
                addItem(player, if (bellows.id == Items.OGRE_BELLOWS_1_2874) Items.OGRE_BELLOWS_2871 else bellows.id + 1)
                addItem(player, Items.BALLOON_TOAD_7564)
                sendMessage(player, "You blow the bloated toad up into a balloon toad.")
            }
            return@onUseWith true
        }
        // Placing the balloon toad south of Rantz's cave
        on(Items.BALLOON_TOAD_7564, IntType.ITEM, "drop", "place") { player, item ->
            if (!Skrach.JUBBLY_HUNT.insideBorder(player.location)) { sendMessage(player, "Rantz said to put the bait down south of his cave."); return@on true }
            if (!removeItem(player, Item(item.id, 1))) return@on true
            sendMessage(player, "You carefully place the balloon toad bait.")
            val toad = core.game.node.entity.npc.NPC.create(NPCs.BALLOON_TOAD_3473, player.location)
            toad.isRespawn = false; toad.isWalks = false
            toad.init()
            setAttribute(toad, "rfd:owner", player.username)
            runWorldTask(RandomFunction.random(15, 30)) {
                if (!toad.isActive) return@runWorldTask
                if (RandomFunction.random(4) == 0) {
                    poofClear(toad)
                    GroundItemManager.create(Item(Items.BALL_OF_WOOL_1759), player.location, player)
                    sendMessage(player, "The toad floats away, leaving only the wool behind. No Jubbly came for it.")
                    return@runWorldTask
                }
                val jubbly = core.game.node.entity.npc.NPC.create(NPCs.JUBBLY_BIRD_3476, toad.location.transform(RandomFunction.random(-2, 2), RandomFunction.random(-2, 2), 0))
                jubbly.isRespawn = false
                jubbly.init()
                setAttribute(jubbly, "rfd:owner", player.username)
                runWorldTask(3) { if (toad.isActive) poofClear(toad) }
                runWorldTask(300) { if (jubbly.isActive) poofClear(jubbly) }
                sendMessage(player, "A Jubbly bird swoops down on the balloon toad!")
            }
            return@on true
        }
        // The carcass: pluck it
        on(NPCs.JUBBLY_BIRD_3477, IntType.NPC, "pluck") { player, node ->
            val bird = node as NPC
            if (getAttribute(bird, "rfd:owner", "") != player.username) { sendMessage(player, "That isn't your kill."); return@on true }
            sendMessage(player, "You start plucking the Jubbly bird.")
            lock(player, 4)
            runTask(player, 3) {
                if (!bird.isActive) return@runTask
                poofClear(bird)
                addItemOrDrop(player, Items.RAW_JUBBLY_7566)
                addItemOrDrop(player, Items.FEATHER_314, RandomFunction.random(20, 60))
                sendMessage(player, "You pluck the Jubbly bird and take its meat.")
            }
            return@on true
        }
        // Cooking the Jubbly: only the ogre spit will do
        onUseWith(IntType.ITEM, Items.RAW_JUBBLY_7566, Items.IRON_SPIT_7225) { player, _, _ ->
            sendPlayerDialogue(player, "I saw some large static ogre spits near Jiggig and Rantz. Perhaps I can cook this jubbly meat there?", ChatAnim.THINKING)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, Items.RAW_JUBBLY_7566, *OGRE_SPIT) { player, jubbly, _ ->
            if (getDynLevel(player, Skills.COOKING) < Skrach.JUBBLY_COOK_LEVEL) { sendMessage(player, "You need a Cooking level of ${Skrach.JUBBLY_COOK_LEVEL} to cook a Jubbly."); return@onUseWith true }
            if (!removeItem(player, Item(jubbly.id, 1))) return@onUseWith true
            lock(player, 10)
            animate(player, 883)
            sendMessage(player, "You carefully place the Jubbly on the spit-roast.")
            sendMessage(player, "You start to cook the Jubbly...it takes some time.")
            runTask(player, 8) {
                if (RandomFunction.random(100) < 15 && getDynLevel(player, Skills.COOKING) < 99) { addItem(player, Items.BURNT_JUBBLY_7570); sendMessage(player, "You accidentally burn the Jubbly.") }
                else { addItem(player, Items.COOKED_JUBBLY_7568); rewardXP(player, Skills.COOKING, Skrach.JUBBLY_XP); sendMessage(player, "Eventually the Jubbly is nicely cooked.") }
            }
            return@onUseWith true
        }
    }
}

/** Every player listens for the chompy cooked under the arrow tree (hooked at login). */
class RfdLoginListener : LoginListener {
    override fun login(player: Player) { player.hook(Event.ResourceProduced, ChompyOnTheBeach) }
}

/** A chompy cooked under the arrow tree on the Karamja beach brings the boat: hooked on the cooking result. */
object ChompyOnTheBeach : EventHook<ResourceProducedEvent> {
    override fun process(entity: Entity, event: ResourceProducedEvent) {
        val player = entity as? Player ?: return
        if (event.itemId != Items.COOKED_CHOMPY_2878 || Guest.SKRACH.stage(player) != Skrach.ARROW_SHOT || !Skrach.ARROW_TREE.insideBorder(player.location)) return
        Guest.SKRACH.setStage(player, Skrach.CHOMPY_COOKED)
        sendDialogue(player, "You hear a commotion out to sea...")
        runTask(player, 3) {
            sendNPCDialogueLines(player, NPCs.BUGS_1012, ChatAnim.OLD_NORMAL, false, "Hey there...we's could smell da Chompy from ages back...it smells lish!")
            runTask(player, 1) { addDialogueAction(player) { p, _ -> sendNPCDialogue(p, NPCs.BUGS_1012, "Dad says you can get a lift back with us if you want?", ChatAnim.OLD_NORMAL) } }
        }
    }
}

/** The Jubbly bird: an ogre bow to shoot it, a carcass to pluck when it falls. */
class JubblyBehavior : NPCBehavior(NPCs.JUBBLY_BIRD_3476) {
    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: core.game.node.entity.combat.CombatStyle, shouldSendMessage: Boolean): Boolean {
        val player = attacker as? Player ?: return true
        if (!inEquipment(player, Items.OGRE_BOW_2883) && !inEquipment(player, Items.COMP_OGRE_BOW_4827)) { /* either ogre bow, as the 2009 game took */ if (shouldSendMessage) sendMessage(player, "You need an ogre bow to hunt Jubbly birds."); return false }
        return true
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = killer as? Player ?: return
        sendMessage(player, "You scratch a notch on your bow for the jubbly bird kill.")
        val carcass = NPC.create(NPCs.JUBBLY_BIRD_3477, self.location)
        carcass.isRespawn = false; carcass.isWalks = false
        carcass.init()
        setAttribute(carcass, "rfd:owner", player.username)
        runWorldTask(200) { if (carcass.isActive) poofClear(carcass) }
    }
}

/** Rantz at his cave, on the Jubbly. "Hey, I wanted to ask about hats..." goes to his usual talk. */
class RantzRfdDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.OLD_HAPPY, "Hey deyr, t'anks for da chompy, it was scrumbly!")
        options(
            DialogueOption("hats", "Hey, I wanted to ask about hats...", skipPlayer = true),
            DialogueOption("skrach", "I'm trying to free Skrach, can you help?", expression = ChatAnim.ASKING, optionIf = { p, _ -> Guest.SKRACH.stage(p) < Skrach.HOLLOWED }),
            DialogueOption("jubbly_now", "Can you tell me how to get Jubbly now?", expression = ChatAnim.ASKING, optionIf = { p, _ -> Guest.SKRACH.stage(p) in Skrach.HOLLOWED..Skrach.CHOMPY_COOKED }),
            DialogueOption("jubbly_how", "Ok, now tell me how to get Jubbly!", expression = ChatAnim.ASKING, optionIf = { p, _ -> Guest.SKRACH.stage(p) >= Skrach.TOLD_JUBBLY }),
            DialogueOption("sorry", "Actually, I don't need to talk to you...sorry.")
        )
        label("hats")
            open(player!!, NPCs.RANTZ_1010, npc!!)
        label("sorry")

        label("skrach")
            exec { player, _ ->
                when (Guest.SKRACH.stage(player)) {
                    Skrach.AGREED -> loadLabel(player, "go_watery")
                    Skrach.TREE_DOWN, Skrach.TRIMMED -> loadLabel(player, "boat_not_done")
                    else -> if (getAttribute(player, "rfd:rantz-refused", false)) loadLabel(player, "asked_before")
                }
            }
            npc(ChatAnim.OLD_NORMAL, "Skrach...he big boss? Skrach like da Jubbly chompy...is bestest yums like chompy.")
            goto("help_me")
        label("asked_before")
            npc(ChatAnim.OLD_NORMAL, "You's creatures says dis before! Skrach big boss? Skrach like da Jubbly chompy...is bestest yums like chompy.")
            goto("help_me")
        label("help_me")
            player(ChatAnim.ASKING, "Ok, so can you help me get some Jubbly Chompy?")
            npc(ChatAnim.OLD_NORMAL, "Rantz tell creature hows to stick da Jubbly...just like da Chompy...")
            npc(ChatAnim.OLD_HAPPY, "Soon, creature be da ogre too like Rantz! Harr, har, har!")
            player(ChatAnim.THINKING, "A nice thought, but unlikely...")
            npc(ChatAnim.OLD_NORMAL, "But creature do Rantz stuffsies first...yous creature gets Rantz to other lands over 'der so Rantz gets da stuffsies for da glugs-glugs.")
            line("Rantz points to the North East, in the direction of Karamja.")
            npc(ChatAnim.OLD_NORMAL, "Yous do dis creature for da Jubbly?")
            goto("deal")
        label("deal")
            options(
                DialogueOption("involved", "What's involved?", expression = ChatAnim.ASKING),
                DialogueOption("return", "What do I get in return?", expression = ChatAnim.ASKING),
                DialogueOption("do_it", "Ok, I'll do it."),
                DialogueOption("no_way", "No way am I doing that!", expression = ChatAnim.ANGRY)
            )
        label("involved")
            npc(ChatAnim.OLD_NORMAL, "You's creature gets Rantz to other lands over 'der so Rantz gets da stuffsies for da glug-glugs.")
            goto("deal")
        label("return")
            npc(ChatAnim.OLD_NORMAL, "Me's shows da creatures how to sneaky, sneaky stick da Jubbly!")
            goto("deal")
        label("do_it")
            npc(ChatAnim.OLD_HAPPY, "Dat's da good fing, you's creature goes down by da watery place, over near da cabbage! Me's says more der'.")
            line("Rantz points to the south east near a largish tree.")
            player("Ok, will do!")
            exec { player, _ -> Guest.SKRACH.setStage(player, Skrach.AGREED) }
        label("no_way")
            exec { player, _ -> setAttribute(player, "/save:rfd:rantz-refused", true) }
        label("go_watery")
            npc(ChatAnim.OLD_NORMAL, "Dat's da good fing, you's creature goes down by da watery place, over near da cabbage! Me's says more der'.")
        label("boat_not_done")
            npc(ChatAnim.OLD_NORMAL, "You's creatures not done for Rantz fingies yet! Go's back to da watery place.")

        label("jubbly_now")
            exec { player, _ ->
                when (Guest.SKRACH.stage(player)) {
                    Skrach.HOLLOWED -> loadLabel(player, "shoot")
                    Skrach.ARROW_SHOT -> loadLabel(player, "not_done")
                    else -> loadLabel(player, "jubbly_how")
                }
            }
        label("shoot")
            player(ChatAnim.ASKING, "Ok, the boat's ready, now tell me how to get a Jubbly.")
            npc(ChatAnim.OLD_NORMAL, "Yous do other stuffsies for Rantz first. We's needs da bestest groundy for da walking on new land.")
            player(ChatAnim.ASKING, "Bestest groundy? New land?")
            npc(ChatAnim.OLD_NORMAL, "Rantz use stabbie chucker and stick da dirt for da over der' place. You's creature make da chompy by da stabber so Fycie and Bugs sniffs da bestest yumms and splosh over wiv da boatsie!")
            player(ChatAnim.THINKING, "???")
            line("Rantz prepares to shoot the bow...")
            exec { player, npc -> animate(npc, 426); sendMessage(player, "Rantz shoots an arrow out to sea."); Guest.SKRACH.setStage(player, Skrach.ARROW_SHOT); Skrach.syncBoat(player) }
            npc(ChatAnim.OLD_NORMAL, "Ok you's person...goes find da stabber!")
        label("not_done")
            player(ChatAnim.ASKING, "Please, can you just show me how to catch a Jubbly!")
            npc(ChatAnim.OLD_NORMAL, "Creatures not done Rantz stuffsies yet!")
            player(ChatAnim.ASKING, "Ok, what do you need me to do now?")
            npc(ChatAnim.OLD_NORMAL, "Rantz done used da stabbie chucker and stock da dirt for da over der' place. You's creature make da chompy by da stabber so Fycie and Bugs sniffs da bestest yumms and splosh over wiv da boatsie!")
            player(ChatAnim.THINKING, "Huh?")
            npc(ChatAnim.OLD_NORMAL, "You's creature...goes to da over der' place and cook da chompy by da stabber!")
            line("Rantz points over to the north east, in the dim distance you can see a beach near Tai Bwo Wannai.")
        label("jubbly_how")
            player(ChatAnim.ASKING, "Ok, now tell me how to get Jubbly!")
            exec { player, _ -> if (Guest.SKRACH.stage(player) >= Skrach.TOLD_JUBBLY) loadLabel(player, "jubbly_again") }
            npc(ChatAnim.OLD_NORMAL, "What's creature's say?")
            player("I've helped with your scheme to get over to Karamja, now help me by telling me how to get Jubbly!")
            npc(ChatAnim.OLD_HAPPY, "Ohhh, get's Jubbly...dat's da easy fing...you's creature is a bit stoopid for not know dat!")
            player(ChatAnim.ANGRY, "Just tell me!")
            npc(ChatAnim.OLD_NORMAL, "Okays creature's keeps hairsies on...")
            exec { player, _ -> Guest.SKRACH.setStage(player, Skrach.TOLD_JUBBLY) }
            goto("jubbly_again")
        label("jubbly_again")
            npc(ChatAnim.OLD_NORMAL, "Ok then you's creature...you's use da big blowers on da fatsie toady. Creature makes da fatsie toady and den needs da rocksie an da wooly fing to stick it down da ground.")
    }
}

/** Rantz by the dead tree at the water's edge. */
class RantzCoastDialogue : DialogueLabeller() {
    override fun addConversation() {
        options(
            DialogueOption("hats", "Ask about hats...", skipPlayer = true),
            DialogueOption("here", "Ok, here I am...I guess this is the watery place? What now?", expression = ChatAnim.ASKING, optionIf = { p, _ -> Guest.SKRACH.stage(p) == Skrach.AGREED }),
            DialogueOption("roots", "Can you tell me how to get Jubbly now?", expression = ChatAnim.ASKING, optionIf = { p, _ -> Guest.SKRACH.stage(p) == Skrach.TREE_DOWN }),
            DialogueOption("hollow", "Now can you please tell me how to get Jubbly?", expression = ChatAnim.ASKING, optionIf = { p, _ -> Guest.SKRACH.stage(p) == Skrach.TRIMMED }),
            DialogueOption("sorry", "Actually, I don't need to talk to you...sorry.")
        )
        label("hats")
            npc(ChatAnim.OLD_NORMAL, "Hatsies is up at da cave, creature. Rantz busy wiv da boatsie here.")
        label("sorry")
        label("here")
            npc(ChatAnim.OLD_NORMAL, "You's creatures says what Rantz need for da going over da big water to da over'der place.")
            line("Rantz points to the North East...")
            player(ChatAnim.THINKING, "Oh, so you want to go to Karamja...hmmmm, it's a bit of a long walk. You'd probably be better off with a boat!")
            npc(ChatAnim.OLD_DISTRESSED, "Is what me's says...you's creature no helpsies...just says Rantz saysies back!")
            player(ChatAnim.HALF_GUILTY, "Ohhhh...sorry! Ok, for a boat you'll need something that floats in order to make a hull.")
            npc(ChatAnim.OLD_NORMAL, "Uh rocksie?")
            player("Close!... But perhaps a tree would be better?")
            npc(ChatAnim.OLD_HAPPY, "Me finks me has found one...")
            exec { player, npc -> animate(npc, 423); sendMessage(player, "Rantz kicks over the old tree."); Guest.SKRACH.setStage(player, Skrach.TREE_DOWN); Skrach.syncBoat(player) }
            player(ChatAnim.THINKING, "...very good...")
        label("roots")
            npc(ChatAnim.OLD_NORMAL, "You's creatures not done for Rantz fingies yet! Da boatsie is da guddun...will carry rantz to da over place?")
            player("You can't use that as a boat! The roots are still hanging off it.")
            npc(ChatAnim.OLD_NORMAL, "Ok, you's creature makes it better!")
        label("hollow")
            npc(ChatAnim.OLD_NORMAL, "Creatures not done yet! Da boatsie not good for da stuffsies! Da stuffsies for da glug-glugs goes in da watery stuffs.")
            player("Well, yes, you've got no space to put anything in there... it needs to be hollowed out a bit.")
            npc(ChatAnim.OLD_NORMAL, "Ok, you's creature makes it better!")
    }
}

/** Bugs in the ogre boat: a lift across, each way, once the chompy has been cooked on the beach. */
class OgreBoatDialogue(private val onKaramja: Boolean) : DialogueLabeller() {
    override fun addConversation() {
        exec { player, _ -> if (Guest.SKRACH.stage(player) < Skrach.CHOMPY_COOKED) loadLabel(player, "not_yet") }
        npc(ChatAnim.OLD_NORMAL, NPCs.BUGS_1012, "Dad says you can get a free lift back with us if you want?")
        options(
            DialogueOption("yes", "Yes please, I'll get a lift back with you.", expression = ChatAnim.HAPPY),
            DialogueOption("no", "No thanks.")
        )
        label("yes")
            exec { player, _ -> Skrach.crossing(player, toKaramja = !onKaramja) }
        label("no")
        label("not_yet")
            line("The log sits on the shore. Nobody is here to row it anywhere yet.")
    }
}
