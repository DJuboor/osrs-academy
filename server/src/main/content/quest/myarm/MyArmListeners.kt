package content.quest.myarm

import content.interfaces.BookInterface
import content.interfaces.BookLine
import content.interfaces.Page
import content.interfaces.PageSet
import content.quest.myarm.MyArmsBigAdventure.Companion.ATTR_COMPOSTED
import content.quest.myarm.MyArmsBigAdventure.Companion.ATTR_CURED
import content.quest.myarm.MyArmsBigAdventure.Companion.BARNABY_QUEST
import content.quest.myarm.MyArmsBigAdventure.Companion.BARNABY_SHIP
import content.quest.myarm.MyArmsBigAdventure.Companion.COOKING_POT
import content.quest.myarm.MyArmsBigAdventure.Companion.DUNG
import content.quest.myarm.MyArmsBigAdventure.Companion.FAKE_PATCH
import content.quest.myarm.MyArmsBigAdventure.Companion.FETCH_LUMP
import content.quest.myarm.MyArmsBigAdventure.Companion.GOT_MANUAL
import content.quest.myarm.MyArmsBigAdventure.Companion.GROWING
import content.quest.myarm.MyArmsBigAdventure.Companion.HARVEST
import content.quest.myarm.MyArmsBigAdventure.Companion.MURCAILY
import content.quest.myarm.MyArmsBigAdventure.Companion.MURCAILY_NOSTICKS
import content.quest.myarm.MyArmsBigAdventure.Companion.MY_ARMS
import content.quest.myarm.MyArmsBigAdventure.Companion.PATCH_TREATED
import content.quest.myarm.MyArmsBigAdventure.Companion.Patch
import content.quest.myarm.MyArmsBigAdventure.Companion.READ_MANUAL
import content.quest.myarm.MyArmsBigAdventure.Companion.SEE_BURNTMEAT
import content.quest.myarm.MyArmsBigAdventure.Companion.TREAT_PATCH
import content.quest.myarm.MyArmsBigAdventure.Companion.TROUGH_A
import content.quest.myarm.MyArmsBigAdventure.Companion.TROUGH_B
import content.quest.myarm.MyArmsBigAdventure.Companion.VB_DUNG
import content.quest.myarm.MyArmsBigAdventure.Companion.VB_RAKEJOKE
import content.quest.myarm.MyArmsBigAdventure.Companion.VB_SUPERCOMPOST
import content.quest.myarm.MyArmsBigAdventure.Companion.VB_TUBERS
import content.quest.myarm.MyArmsBigAdventure.Companion.patch
import content.quest.myarm.MyArmsBigAdventure.Companion.setPatch
import content.quest.myarm.MyArmsBigAdventure.Companion.setStage
import content.quest.myarm.MyArmsBigAdventure.Companion.stage
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import org.rs09.consts.Items

/** Talk-to, items on My Arm, the Death Plateau pot, the roof soil patch, the farming manual and the rake. */
class MyArmListeners : InteractionListener {

    companion object {
        private const val ANIM_BUCKET = 5015          // MYARM_HUMAN_BUCKET: scooping the pot
        private const val ANIM_DIG = 830
        private const val ARM_POUR_BUCKET = 4994
        private const val ARM_POUR_VIAL = 4996
        private const val ARM_BREAK_RAKE = 4998
        private const val ARM_GIVE_RAKE = 4999
        private const val ARM_RAKE = 5001
        private const val ARM_PLANT = 4993
        private const val ARM_PICK = 4992
        private const val GFX_RAKE_HEAD = 840
        private const val GFX_COMPOST = 841
        private const val GFX_VIAL = 842

        private val MANUAL = arrayOf(
            PageSet(
                Page(
                    BookLine("<col=8A0808>Farmer Gricoller's", 97),
                    BookLine("<col=8A0808>Farming Manual", 68),
                    BookLine("", 69),
                    BookLine("Preparing the soil", 70),
                    BookLine("", 71),
                    BookLine("Before a crop is planted, the", 72),
                    BookLine("soil must be made ready for", 73),
                    BookLine("it. Soil in lowland fields", 74),
                    BookLine("wants only a little compost,", 75),
                    BookLine("but high, cold mountain soil", 76),
                    BookLine("is thin and poor.", 77),
                ),
                Page(
                    BookLine("For a mountain area, mix", 82),
                    BookLine("three buckets of camel dung", 83),
                    BookLine("and seven buckets of", 84),
                    BookLine("supercompost into the soil,", 85),
                    BookLine("digging each in with a", 86),
                    BookLine("spade.", 87),
                ),
            ),
        )

        private fun manualPage(player: Player, pageNum: Int, buttonID: Int): Boolean {
            BookInterface.pageSetup(player, BookInterface.FANCY_BOOK_26, "Farming Manual", MANUAL)
            return true
        }

        private fun armSays(player: Player, npc: NPC, vararg lines: String) =
            sendNPCDialogueLines(player, npc.id, FacialExpression.NEUTRAL, false, *lines)
    }

    override fun defineListeners() {
        on(MY_ARMS, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, MyArmDialogue(), node as NPC)
            return@on true
        }
        on(intArrayOf(BARNABY_SHIP, BARNABY_QUEST), IntType.NPC, "talk-to") { player, node ->
            if (!MyArmsBigAdventure.answerBarnaby(player, node as NPC)) openDialogue(player, content.area.ardougne.CaptainBarnabyDialogue(), node)
            return@on true
        }
        on(intArrayOf(MURCAILY, MURCAILY_NOSTICKS), IntType.NPC, "talk-to") { player, node ->
            if (content.minigame.tbwcleanup.TbwVillagers.answerMurcaily(player, node as NPC)) return@on true // academy: the Cleanup's Murcaily outside this quest's tuber stages
            DialogueLabeller.open(player, MurcailyMyArmDialogue(), node as NPC)
            return@on true
        }

        // Death Plateau: a bucket in the trolls' cooking pot
        onUseWith(IntType.SCENERY, Items.BUCKET_1925, COOKING_POT) { player, _, _ ->
            animate(player, ANIM_BUCKET)
            sendMessage(player, "You dip the bucket into the pot...")
            val wants = stage(player) == FETCH_LUMP && !inInventory(player, Items.GOUTWEEDY_LUMP_9901) && !inBank(player, Items.GOUTWEEDY_LUMP_9901)
            if (wants && freeSlots(player) > 0) {
                sendMessage(player, "... And find something lumpy.")
                addItem(player, Items.GOUTWEEDY_LUMP_9901)
                sendChat(player, "Ow - HOT!")
            } else {
                sendMessage(player, "...but you don't find anything nice.")
            }
            return@onUseWith true
        }

        on(Items.FARMING_MANUAL_9903, IntType.ITEM, "read") { player, node ->
            BookInterface.openBook(player, BookInterface.FANCY_BOOK_26, ::manualPage)
            if (stage(player) == GOT_MANUAL) setStage(player, READ_MANUAL)
            storeBookInHouse(player, node)
            return@on true
        }

        // The rake My Arm broke: the head goes back on the handle
        onUseWith(IntType.ITEM, Items.RAKE_HEAD_5348, Items.RAKE_HANDLE_5347) { player, used, with ->
            if (removeItem(player, used.asItem()) && removeItem(player, with.asItem())) {
                addItem(player, Items.RAKE_5341)
                sendMessage(player, "You reattach the rake head to the handle.")
            }
            return@onUseWith true
        }

        onUseAnyWith(IntType.SCENERY, FAKE_PATCH) { player, used, _ -> usedOnPatch(player, used.asItem()); true }
        onUseAnyWith(IntType.NPC, *MY_ARMS) { player, used, with -> givenToMyArm(player, used.asItem(), with as NPC); true }
    }

    /** Items on My Arm's soil patch: the dung and supercompost the manual asks for, dug in with a spade. */
    private fun usedOnPatch(player: Player, item: Item) {
        val stage = stage(player)
        if (stage > TREAT_PATCH) return sendPlayerDialogue(player, "My Arm can tend the patch himself. I'm not growing the goutweed for him.")
        if (stage < TREAT_PATCH) return sendPlayerDialogue(player, "I don't think that's going to help just now.")
        val spade = inInventory(player, Items.SPADE_952)
        when (item.id) {
            Items.SUPERCOMPOST_6034 -> {
                if (!spade) return sendPlayerDialogue(player, "I need a spade to dig the supercompost in properly.")
                val n = getVarbit(player, VB_SUPERCOMPOST)
                if (n >= 7) return sendPlayerDialogue(player, "I don't think it'll need any more supercompost.")
                if (!removeItem(player, item.id)) return
                addItem(player, Items.BUCKET_1925)
                animate(player, ANIM_DIG)
                setVarbit(player, VB_SUPERCOMPOST, n + 1, true)
                if (n + 1 == 7) sendPlayerDialogue(player, "Great, that's enough supercompost.")
            }
            Items.UGTHANKI_DUNG_4601 -> {
                if (!spade) return sendPlayerDialogue(player, "I'm not mixing dung into the soil with my hands! I need a spade to dig it in properly.")
                val n = getVarbit(player, VB_DUNG)
                if (n >= 3) return sendPlayerDialogue(player, "I think I've given it enough dung already.")
                if (!removeItem(player, item.id)) return
                addItem(player, Items.BUCKET_1925)
                animate(player, ANIM_DIG)
                setVarbit(player, VB_DUNG, n + 1, true)
                if (n + 1 == 3) sendPlayerDialogue(player, "Phew - that's enough dung.")
            }
            Items.COMPOST_6032 -> return sendPlayerDialogue(player, "Unfortunately the book definitely said SUPERcompost.")
            else -> return sendPlayerDialogue(player, "I don't think that's going to help just now.")
        }
        if (getVarbit(player, VB_DUNG) >= 3 && getVarbit(player, VB_SUPERCOMPOST) >= 7) {
            setPatch(player, Patch.TREATED)
            setStage(player, PATCH_TREATED)
        }
    }

    /** Items handed to My Arm: the farming lesson on the roof, and the spade at harvest. */
    private fun givenToMyArm(player: Player, item: Item, arm: NPC) {
        if (!item.definition.isUnnoted) return armSays(player, arm, "I not want your bitty bit of paper.")
        val stage = stage(player)
        if (stage == HARVEST) {
            if (item.id != Items.SPADE_952) return armSays(player, arm, "T'ank you very much for da kind offer, but My Arm not really needin' one of those just now.")
            return harvest(player, arm)
        }
        if (stage != GROWING) {
            DialogueLabeller.open(player, MyArmDialogue("irrelevant"), arm)
            return
        }
        val patch = patch(player)
        val weedy = patch in Patch.WEEDS_3..Patch.WEEDS_1
        face(arm, player, 2)
        when (item.id) {
            Items.RAKE_5341 -> {
                if (!weedy) return armSays(player, arm, "Nuffing' interesting happened.")
                if (getVarbit(player, VB_RAKEJOKE) == 0) {
                    // the first rake does not survive a troll
                    if (!removeItem(player, Items.RAKE_5341)) return
                    setVarbit(player, VB_RAKEJOKE, 1, true)
                    lock(player, 4)
                    animate(arm, ARM_BREAK_RAKE)
                    sendGraphics(GFX_RAKE_HEAD, arm.location)
                    runTask(player, 3) {
                        animate(arm, ARM_GIVE_RAKE)
                        addItemOrDrop(player, Items.RAKE_HANDLE_5347)
                        produceGroundItem(player, Items.RAKE_HEAD_5348, 1, MyArmsBigAdventure.PATCH_LOC.transform(-1, -2, 0))
                    }
                    return
                }
                if (!removeItem(player, Items.RAKE_5341)) return
                lock(player, 8)
                animate(arm, ARM_RAKE)
                var p = patch
                runTask(player, 2, 3) {
                    p = if (p >= Patch.WEEDS_1) Patch.RAKED else p + 1
                    setPatch(player, p)
                    animate(arm, ARM_RAKE)
                    if (p == Patch.RAKED) { animate(arm, ARM_GIVE_RAKE); addItemOrDrop(player, Items.RAKE_5341) }
                }
            }
            Items.RAKE_HEAD_5348 -> DialogueLabeller.open(player, MyArmDialogue("rake_head"), arm)
            Items.RAKE_HANDLE_5347 -> DialogueLabeller.open(player, MyArmDialogue("rake_handle"), arm)
            Items.SPADE_952 -> if (weedy) armSays(player, arm, "Da spade not working on dese weedies.") else armSays(player, arm, "Nuffing' interesting happened.")
            Items.SUPERCOMPOST_6034, Items.COMPOST_6032 -> {
                if (weedy) return DialogueLabeller.open(player, MyArmDialogue("irrelevant"), arm)
                if (patch != Patch.RAKED) return armSays(player, arm, "I t'ink we already treated da soil.")
                if (!removeItem(player, item.id)) return
                addItem(player, Items.BUCKET_1925)
                visualize(arm, ARM_POUR_BUCKET, GFX_COMPOST)
                setPatch(player, Patch.COMPOSTED)
                // regular compost has no effect on a hardy tuber (OSRS quick guide)
                if (item.id == Items.SUPERCOMPOST_6034) setAttribute(player, ATTR_COMPOSTED, true)
            }
            Items.HARDY_GOUT_TUBERS_9902 -> {
                if (!removeItem(player, item.id)) return
                setVarbit(player, VB_TUBERS, 1, true)
                armSays(player, arm, "T'anks, ${player.username}.")
            }
            Items.SEED_DIBBER_5343 -> {
                if (weedy) return armSays(player, arm, "I can't get da goutweed thing in da ground with all these weeds here.")
                if (getVarbit(player, VB_TUBERS) == 0) return DialogueLabeller.open(player, MyArmDialogue("need_tubers"), arm)
                if (patch >= Patch.PLANTED) return armSays(player, arm, "Nuffing' interesting happened.")
                lock(player, 4)
                animate(arm, ARM_PLANT)
                setPatch(player, Patch.PLANTED)
                runTask(player, 4) {
                    if (getAttribute(player, ATTR_COMPOSTED, false)) {
                        setPatch(player, Patch.GROWING)
                        RocCutscene(player).start()
                    } else {
                        setPatch(player, Patch.DISEASED)
                        sendMessage(player, "The goutweed has become diseased.")
                    }
                }
            }
            Items.PLANT_CURE_6036 -> {
                if (weedy) return armSays(player, arm, "Da weedies look healthy enough, t'anks.")
                if (patch != Patch.DISEASED) return DialogueLabeller.open(player, MyArmDialogue("irrelevant"), arm)
                if (!removeItem(player, item.id)) return
                addItem(player, Items.VIAL_229)
                visualize(arm, ARM_POUR_VIAL, GFX_VIAL)
                setAttribute(player, ATTR_CURED, true)
                setPatch(player, Patch.GROWING)
                runTask(player, 3) { RocCutscene(player).start() }
            }
            else -> DialogueLabeller.open(player, MyArmDialogue("irrelevant"), arm)
        }
    }

    /** My Arm digs up his goutweed: seven pickings at 45 Farming XP each (OSRS wiki rewards). */
    private fun harvest(player: Player, arm: NPC) {
        lock(player, 16)
        face(arm, MyArmsBigAdventure.PATCH_LOC)
        sendMessage(player, "As My Arm harvests his crop, you gain Farming XP.")
        runTask(player, 2, 7) {
            animate(arm, ARM_PICK)
            val before = getStatLevel(player, Skills.FARMING)
            rewardXP(player, Skills.FARMING, 45.0)
            if (getStatLevel(player, Skills.FARMING) > before) {
                sendChat(arm, "W00t - farming level!")
                sendMessage(player, "Congratulations! My Arm just advanced a Farming level.")
            }
        }
        runWorldTask(16) {
            setPatch(player, Patch.RAKED)
            setStage(player, SEE_BURNTMEAT)
            DialogueLabeller.open(player, MyArmDialogue("harvested"), arm)
        }
    }
}

/**
 * Ugthanki dung for the roof patch (2009 wiki): red hot sauce in the Pollnivneach trough by Ali the Camel Man's
 * camels, and a camel leaves a pile of dung a moment later; a bucket takes it. Its own class so that if The Feud's
 * build registers the same trough, only this small listener is affected (merge note in the q-myarm report).
 */
class UgthankiDungListener : InteractionListener {
    override fun defineListeners() {
        onUseWith(IntType.SCENERY, Items.RED_HOT_SAUCE_4610, TROUGH_A, TROUGH_B) { player, used, with ->
            if (content.quest.thefeud.FeudListeners.hotSauce(player, used)) return@onUseWith true // academy: The Feud
            if (!removeItem(player, used.asItem())) return@onUseWith true
            sendMessage(player, "You pour the red hot sauce into the trough.")
            content.quest.thefeud.FeudListeners.pourSauce(player)
            val at = with.location.transform(1, 2, 0)
            runWorldTask(content.quest.thefeud.FeudListeners.SAUCE_TICKS) {
                sendMessage(player, "A camel eats from the trough, and leaves something behind.")
                val pile = addScenery(DUNG, at, 0, 10)
                runWorldTask(100) { if (pile.isActive) removeScenery(pile) }
            }
            return@onUseWith true
        }
        onUseWith(IntType.SCENERY, Items.BUCKET_1925, DUNG) { player, _, with -> scoop(player, with as Scenery) }
        on(DUNG, IntType.SCENERY, "pick-up") { player, node ->
            if (!inInventory(player, Items.BUCKET_1925)) sendMessage(player, "You need a bucket to pick that up.") else scoop(player, node as Scenery)
            return@on true
        }
    }

    private fun scoop(player: Player, pile: Scenery): Boolean {
        if (removeItem(player, Items.BUCKET_1925)) {
            addItem(player, Items.UGTHANKI_DUNG_4601)
            sendMessage(player, "You scoop the dung into the bucket.")
            removeScenery(pile)
        }
        return true
    }
}
