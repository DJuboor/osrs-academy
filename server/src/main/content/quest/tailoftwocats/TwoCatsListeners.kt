package content.quest.tailoftwocats

import content.interfaces.ScrollInterface
import content.interfaces.ScrollLine
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.ATTR_GROW_MS
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.ATTR_PLANTED
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.BUCKET
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.BUCKET_OF_MILK
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.CHOCOLATE_CAKE
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.CHORES
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.CHORES_DONE
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.CHORES_LIST
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.DIBBER
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.LAMP
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.MOUSE_TOY
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.POTATO_SEED
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.PRESENT
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.RAKE
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.RECIPE
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.SHEARS
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.TINDERBOX
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.VB_BED
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.VB_FIRE
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.VB_HAIR
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.VB_PATCH
import content.quest.tailoftwocats.ATailOfTwoCats.Companion.VB_TABLE
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction
import org.rs09.consts.Components

/**
 * A Tail of Two Cats: who answers for the quest, Unferth's house and its chores, the quest's items. Unferth, Hild,
 * Gertrude, Reldo and the Apothecary have the world's own dialogue when the quest has nothing to say.
 */
class TwoCatsListeners : InteractionListener, LoginListener {
    companion object {
        /** Reldo's part in this quest (The Giant Dwarf owns his talk-to and asks this first). */
        @JvmStatic fun reldo(player: Player, npc: NPC): Boolean {
            val st = ATailOfTwoCats.stage(player)
            if (!((st == ATailOfTwoCats.ASKED_GERTRUDE || st == ATailOfTwoCats.ASKED_RELDO) && ATailOfTwoCats.hasCat(player))) return false
            DialogueLabeller.open(player, ReldoTwoCatsDialogue(), npc); return true
        }
        /** The Apothecary's part (One Small Favour owns his talk-to and asks this first). */
        @JvmStatic fun apothecary(player: Player, npc: NPC): Boolean {
            if (!apothecaryAnswers(player)) return false
            DialogueLabeller.open(player, ApothecaryTwoCatsDialogue(), npc); return true
        }
        /** Your own cat's chores talk (Icthlarin's Little Helper's cat listener owns cats and asks this first). */
        @JvmStatic fun cat(player: Player, npc: NPC): Boolean {
            val st = ATailOfTwoCats.stage(player)
            if (player.familiarManager.familiar !== npc || st !in CHORES until ATailOfTwoCats.UNFERTH_ILL || !ATailOfTwoCats.wearingCatspeak(player)) return false
            DialogueLabeller.open(player, CatChoresDialogue(), npc); return true
        }
        /** Unferth by his hair: 2655 bald (his usual look) to 2659 long; the spawn is the cache's wrapper, 2654. */
        val UNFERTH = intArrayOf(2655, 2656, 2657, 2658, 2659)
        const val UNFERTH_SPAWN = 2654
        const val HILD = 1090
        const val GERTRUDE = 780
        const val RELDO = 2660
        const val APOTHECARY = 638
        const val NEITE_SOPHANEM = 1992
        const val NEITE_BURTHORPE = 2653

        const val BED_UNMADE = 9437
        val FIREPLACE_OUT = 9440
        val FIREPLACE_LAID = 9441
        val TABLES = intArrayOf(9430, 9431, 9432, 9433, 9434)
        const val BOOKCASE = 9443
        val PATCH_WEEDS = intArrayOf(9402, 9401, 9400)
        const val PATCH_RAKED = 9403

        val UNFERTH_DOOR: Location = Location.create(2919, 3554, 0)
        val LOGS = intArrayOf(1511, 1521, 1519, 1517, 1515, 1513, 2862, 3438, 3440, 3442, 3444, 3446, 3448, 6332, 6333, 10810, 12581, 12583)

        private const val ANIM_RAKE = 2273
        private const val ANIM_DIBBER = 2291
        private const val ANIM_BED = 832
        private const val ANIM_LOGS = 2697
        private const val ANIM_LIGHT = 2698
        private const val ANIM_SHEAR = 2695

        /** The list from Bob and the house as he left it: Unferth's hair grown, the dishes empty. */
        fun giveChores(player: Player) {
            setVarbit(player, VB_BED, 0, true)
            setVarbit(player, VB_FIRE, 0, true)
            setVarbit(player, VB_TABLE, 1, true)
            setVarbit(player, VB_HAIR, 4, true)
            setVarbit(player, VB_PATCH, 0, true)
            if (!inInventory(player, CHORES_LIST)) addItemOrDrop(player, CHORES_LIST)
            ATailOfTwoCats.setStage(player, CHORES)
        }

        /** After each chore: with the last one done, the cat says so and Unferth is next. */
        fun choreDone(player: Player) {
            if (ATailOfTwoCats.stage(player) != CHORES || !ATailOfTwoCats.choresDone(player)) return
            ATailOfTwoCats.setStage(player, CHORES_DONE)
            if (ATailOfTwoCats.hasCat(player) && ATailOfTwoCats.wearingCatspeak(player)) openDialogue(player, ChoresFinishedDialogue())
        }

        /** The potatoes grow through the patch's four stages over 15 to 35 minutes from planting, online or not. */
        fun grow(player: Player): Boolean {
            val planted = getAttribute(player, ATTR_PLANTED, 0L)
            if (planted == 0L || getVarbit(player, VB_PATCH) !in 4..7) return true
            val total = getAttribute(player, ATTR_GROW_MS, 25 * 60_000L)
            val frac = ((platform.clock.GameClock.millis() - planted).toDouble() / total).coerceIn(0.0, 1.0) // academy: game clock
            val value = if (frac >= 1.0) 8 else 4 + (frac * 4).toInt().coerceAtMost(3)
            if (value != getVarbit(player, VB_PATCH)) setVarbit(player, VB_PATCH, value, true)
            if (value == 8) {
                removeAttribute(player, ATTR_PLANTED)
                sendMessage(player, "Perhaps I should have a look and see if Unferth's potatoes have grown...")
                choreDone(player)
                return true
            }
            return false
        }

        fun watchPatch(player: Player) {
            GameWorld.Pulser.submit(object : Pulse(50) {
                override fun pulse(): Boolean = !player.isActive || grow(player)
            })
        }

        private fun chore(player: Player) = ATailOfTwoCats.stage(player) == CHORES
    }

    override fun login(player: Player) {
        if (getAttribute(player, ATTR_PLANTED, 0L) != 0L) watchPatch(player)
    }

    override fun defineListeners() {
        // ---- who talks for the quest ----
        on(UNFERTH, IntType.NPC, "talk-to") { player, node ->
            openUnferth(player, node as NPC)
            return@on true
        }
        on(HILD, IntType.NPC, "talk-to") { player, node ->
            if (hildAnswers(player)) DialogueLabeller.open(player, HildTwoCatsDialogue(), node as NPC) else openOwn(player, node as NPC)
            return@on true
        }
        on(TwoCatsBob.BOB, IntType.NPC, "talk-to") { player, node ->
            if (!ATailOfTwoCats.wearingCatspeak(player)) sendChat(node as NPC, "Miaoww")
            else DialogueLabeller.open(player, BobTwoCatsDialogue(), node as NPC)
            return@on true
        }
        on(GERTRUDE, IntType.NPC, "talk-to") { player, node ->
            // academy: Two Cats' question first while it is asked (its "Talk about something else" leads on to Ratcatchers), then Ratcatchers
            val st = ATailOfTwoCats.stage(player)
            if ((st == ATailOfTwoCats.FOUND_BOB || st == ATailOfTwoCats.ASKED_GERTRUDE) && ATailOfTwoCats.hasCat(player)) DialogueLabeller.open(player, GertrudeTwoCatsDialogue(), node as NPC)
            else if (!content.quest.ratcatchers.RcTalk.gertrude(player, node as NPC)) openOwn(player, node)
            return@on true
        }
        on(intArrayOf(NEITE_SOPHANEM, NEITE_BURTHORPE), IntType.NPC, "talk-to") { player, node ->
            if (!ATailOfTwoCats.wearingCatspeak(player)) sendChat(node as NPC, "Miaoww")
            else DialogueLabeller.open(player, NeiteDialogue(), node as NPC)
            return@on true
        }

        // ---- Tidy House ----
        on(BED_UNMADE, IntType.SCENERY, "make") { player, _ ->
            if (!chore(player)) { sendPlayerDialogue(player, "I'm not touching someone else's bed!"); return@on true }
            animate(player, ANIM_BED)
            setVarbit(player, VB_BED, 1, true)
            choreDone(player)
            return@on true
        }

        // ---- Warm Human ----
        onUseWith(IntType.SCENERY, LOGS, FIREPLACE_OUT) { player, used, _ ->
            if (!chore(player)) return@onUseWith false
            if (!removeItem(player, used.id)) return@onUseWith true
            animate(player, ANIM_LOGS)
            setVarbit(player, VB_FIRE, 1, true)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, TINDERBOX, FIREPLACE_LAID) { player, _, _ ->
            if (!chore(player)) return@onUseWith false
            animate(player, ANIM_LIGHT)
            setVarbit(player, VB_FIRE, 2, true)
            choreDone(player)
            return@onUseWith true
        }

        // ---- Feed Human ----
        on(TABLES, IntType.SCENERY, "inspect") { player, _ ->
            sendDialogue(player, when (getVarbit(player, VB_TABLE)) {
                0 -> "The table is bare."
                1 -> "The table has an empty cake stand and empty milk glass on it."
                2 -> "The table has an empty cake stand and full milk glass on it." // not in the transcript: milk first
                3 -> "The table has a chocolate cake and empty milk glass on it."
                else -> "The table has a chocolate cake and full milk glass on it."
            })
            return@on true
        }
        onUseWith(IntType.SCENERY, CHOCOLATE_CAKE, *TABLES) { player, used, _ ->
            val t = getVarbit(player, VB_TABLE)
            if (!chore(player) || t !in 1..2) return@onUseWith false
            if (!removeItem(player, used.id)) return@onUseWith true
            animate(player, ANIM_BED)
            setVarbit(player, VB_TABLE, if (t == 2) 4 else 3, true)
            choreDone(player)
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, BUCKET_OF_MILK, *TABLES) { player, used, _ ->
            val t = getVarbit(player, VB_TABLE)
            if (!chore(player) || (t != 1 && t != 3)) return@onUseWith false
            if (!removeItem(player, used.id)) return@onUseWith true
            addItemOrDrop(player, BUCKET)
            animate(player, ANIM_BED)
            setVarbit(player, VB_TABLE, if (t == 3) 4 else 2, true)
            choreDone(player)
            return@onUseWith true
        }
        on(BOOKCASE, IntType.SCENERY, "search") { player, _ ->
            when {
                ATailOfTwoCats.stage(player) < CHORES || inInventory(player, RECIPE) || inBank(player, RECIPE) -> sendDialogue(player, "You find nothing of interest.")
                freeSlots(player) < 1 -> sendDialogue(player, "You have found a recipe but do not have the space in your inventory for it.")
                else -> { addItem(player, RECIPE); sendItemDialogue(player, RECIPE, "You have found a recipe.") }
            }
            return@on true
        }

        // ---- Tidy Human: shear until he is bald ----
        // the spawn's own id too: a use falls through to the shown child only after it, and a child NPC has no tile to walk to
        onUseWith(IntType.NPC, SHEARS, UNFERTH_SPAWN, *UNFERTH) { player, _, with ->
            if (!chore(player) || getVarbit(player, VB_HAIR) !in 4..7) return@onUseWith false
            val unferth = with as NPC
            face(unferth, player.location)
            queueScript(player, 0) { _ ->
                if (getVarbit(player, VB_HAIR) >= 8) { choreDone(player); return@queueScript stopExecuting(player) }
                animate(player, ANIM_SHEAR)
                setVarbit(player, VB_HAIR, getVarbit(player, VB_HAIR) + 1, true)
                return@queueScript delayScript(player, 3)
            }
            return@onUseWith true
        }

        // ---- Tend Garden ----
        onUseWith(IntType.SCENERY, RAKE, *PATCH_WEEDS) { player, _, _ ->
            if (!chore(player)) return@onUseWith false
            queueScript(player, 0) { _ ->
                val p = getVarbit(player, VB_PATCH)
                if (p >= 3) return@queueScript stopExecuting(player)
                animate(player, ANIM_RAKE)
                setVarbit(player, VB_PATCH, p + 1, true)
                return@queueScript delayScript(player, 4)
            }
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, POTATO_SEED, PATCH_RAKED) { player, _, _ ->
            if (!chore(player)) return@onUseWith false
            when {
                !inInventory(player, DIBBER) -> sendMessage(player, "You need a seed dibber to plant seeds.")
                amountInInventory(player, POTATO_SEED) < 4 -> sendMessage(player, "You need 4 potato seeds to plant this patch.")
                else -> {
                    removeItem(player, Item(POTATO_SEED, 4))
                    animate(player, ANIM_DIBBER)
                    setVarbit(player, VB_PATCH, 4, true)
                    setAttribute(player, ATTR_PLANTED, platform.clock.GameClock.millis()) // academy: game clock
                    setAttribute(player, ATTR_GROW_MS, RandomFunction.random(15, 36) * 60_000L)
                    sendMessage(player, "You plant 4 potato seeds in the patch.")
                    watchPatch(player)
                }
            }
            return@onUseWith true
        }

        // ---- the quest's items ----
        on(CHORES_LIST, IntType.ITEM, "read") { player, _ ->
            fun mark(done: Boolean, s: String) = if (done) "<str>$s</str>" else s
            ScrollInterface.scrollSetup(player, Components.MESSAGESCROLL_220, arrayOf(
                ScrollLine("Chores", 3),
                ScrollLine(mark(getVarbit(player, VB_BED) == 1, "Tidy House"), 5),
                ScrollLine(mark(getVarbit(player, VB_FIRE) == 2, "Warm Human"), 6),
                ScrollLine(mark(getVarbit(player, VB_TABLE) == 4, "Feed Human"), 7),
                ScrollLine(mark(getVarbit(player, VB_HAIR) == 8, "Tidy Human"), 8),
                ScrollLine(mark(getVarbit(player, VB_PATCH) == 8, "Tend Garden"), 9),
                ScrollLine("Bob", 11),
            ))
            return@on true
        }
        on(RECIPE, IntType.ITEM, "read") { player, _ ->
            // not in any local source: the recipe's own wording; what it says is what the table wants
            ScrollInterface.scrollSetup(player, Components.MESSAGESCROLL_220, arrayOf(
                ScrollLine("My favourite recipe", 3),
                ScrollLine("One chocolate cake, whole, on the cake stand.", 5),
                ScrollLine("One glass of fresh milk, from the bucket.", 6),
                ScrollLine("Serve on the table.", 8),
            ))
            return@on true
        }
        on(PRESENT, IntType.ITEM, "open") { player, node ->
            if (freeSlots(player) < 2) { sendMessage(player, "You need two free inventory spaces to open the present."); return@on true }
            if (!removeItem(player, node as Item)) return@on true
            addItem(player, LAMP, 2)
            addItem(player, MOUSE_TOY)
            sendItemDialogue(player, LAMP, "Inside the present you find two antique lamps and a mouse toy.")
            return@on true
        }
    }
}

/** Talk-to on your own cat, while you look after Unferth. Kept apart: a second registration elsewhere stops only this. */
// Cats talk through Icthlarin's Little Helper's CatTalkListener, which asks TwoCatsListeners.cat first.
