package content.quest.shadesofmortton

import content.data.Quests
import content.interfaces.BookInterface
import content.interfaces.BookLine
import content.interfaces.Page
import content.interfaces.PageSet
import content.quest.shadesofmortton.ShadesOfMortton.Companion.AFFLICTED
import content.quest.shadesofmortton.ShadesOfMortton.Companion.APOTHECARY
import content.quest.shadesofmortton.ShadesOfMortton.Companion.CHISEL
import content.quest.shadesofmortton.ShadesOfMortton.Companion.COINS
import content.quest.shadesofmortton.ShadesOfMortton.Companion.CURE_TICKS
import content.quest.shadesofmortton.ShadesOfMortton.Companion.DIARY
import content.quest.shadesofmortton.ShadesOfMortton.Companion.GRIMY_ROGUES_PURSE
import content.quest.shadesofmortton.ShadesOfMortton.Companion.GRIMY_TARROMIN
import content.quest.shadesofmortton.ShadesOfMortton.Companion.LIMESTONE
import content.quest.shadesofmortton.ShadesOfMortton.Companion.LIMESTONE_BRICK
import content.quest.shadesofmortton.ShadesOfMortton.Companion.LOCALS
import content.quest.shadesofmortton.ShadesOfMortton.Companion.MADE_SERUM
import content.quest.shadesofmortton.ShadesOfMortton.Companion.OLIVE_OIL
import content.quest.shadesofmortton.ShadesOfMortton.Companion.RAZMIRE
import content.quest.shadesofmortton.ShadesOfMortton.Companion.RAZMIRE_AFFLICTED
import content.quest.shadesofmortton.ShadesOfMortton.Companion.SERUM_207
import content.quest.shadesofmortton.ShadesOfMortton.Companion.SERUM_208
import content.quest.shadesofmortton.ShadesOfMortton.Companion.ULSQUIRE
import content.quest.shadesofmortton.ShadesOfMortton.Companion.ULSQUIRE_AFFLICTED
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.tools.RandomFunction

/**
 * Shades of Mort'ton's objects, items and people, translated from the 2004 script: the shelf and the smashed table in
 * Herbi Flax's shack, his diary, the serums on Razmire, Ulsquire and the townsfolk, Razmire's two shops, the
 * Apothecary's lesson, the signpost and carving limestone into bricks. The lines are in [ShadesOfMorttonDialogues.kt].
 */
class ShadesOfMorttonListeners : InteractionListener {

    companion object {
        private const val TITLE = "Diary of Herbi Flax"

        /** The diary, a screen of 2004's book per entry; "|" ends a line. */
        private val DIARY_PAGES = arrayOf(
            "<col=08088A>~ Page 11 ~</col>|Some local townsfolk are worried about the mists coming from the North East. Ordered more fire logs from Razmire's shop, must find a more reliable source of fyreneght. That money grabbing Razmire didn't know  what I was talking about, had to explain they were ashes! Herbs like harralander, marrentil and tarromin in short supply. I'm hoping the latter will make solution 194 the best yet.||The remains of a primitive temple to the north have piqued my curiosity.",
            "<col=08088A>~ Page 12 ~</col>|Not much happening today, though the stench from the east increases.||The people of Mort'ton seem very depressed. Noticed several townsfolk just staring blankly into the air.||I'll keep further notes to aid my study of the effects from the Sanguinesti region.||Saradomin protect us.||Temple is most likely early pagan and devoted to elemental power.",
            "<col=08088A>~ Page 13 ~</col>|The townsfolk are quite short in temper and fight readily amongst themselves at the slightest provocation. I've been out with my assistant Liornish Stemplehair, she's an able assistant, but preoccupied with her family life. How will she become a respected scholar in her own right? Temple was almost surely made of limestone bricks and shows signs of heat damage in the centre.||Samples from Mort Myre appear inconclusive at this stage, more testing needed.",
            "<col=08088A>~ Page 14 ~</col>|Horror of horrors! The local tradesman Razmire has started charging higher prices for everyday consumables. How will we live? He blames the lack of trade from the temple but I believe he just wishes to fleece us all before leaving the town.||Some further experimentation has been inconclusive.||First test vials with Guam not succesful. Senithiline process with water and tarromin proving succesful.",
            "<col=08088A>~ Page 15 ~</col>|Temple to the North, is known to the locals as 'Flamtaer' holds an interesting story.||Local superstition talks about pagan rites and a sacred flame which could, 'hold for permanence'.||Was said to be involved in marriage ceremonies due to 'mystical aura'.||Also have reports of supernatural activity with shadowy creatures being seen!||Such utter nonesense!",
            "<col=08088A>~ Page 16 ~</col>|The mists from Mort Myre are getting worse and the stagnation of the swamp is having an effect on the towns people.||Victims of the effect become vacant and unintelligible, though some words do seem familiar. Only a handful of people have succumbed, but more fall into this state on a daily basis. No known cure at this stage. Heard some further superstitious nonsense regarding a 'sacred-flame' where Flamtaer stood.",
            "<col=08088A>~ Page 17 ~</col>|A small breakthrough!||A patient only slightly afflicted had a short recovery with solution 194, but this lasted only a few minutes. Although a small step, this gives me a hope that a cure can be found.||This new solution might last longer with fyreneght, but I must pack and leave soon before the affliction gets to me.",
            "<col=08088A>~ Page 18 ~</col>|It's too late!|| I already show the signs of the aflliction.||I'm saddened that my work will not reach the scientific community of Varrock.||I'd have liked to have shown my work before my peers.||Ulsquire makes me laugh, he believes the pagan flame may still have power. Even with this strange affliction, I feel a quiet reservation that...",
            "<col=08088A>~ Page 19 ~</col>|Must write this quickly as it's hard to concentrate. Solution 198 was a change to 194 with added Snake-weed.||This had little effect though, solution 194 was still the strongest so far.||Need to increase this effectiveness with further refinement of senithiline process and perhaps addition of other compounds.",
            "<col=08088A>~ Page 20 ~</col>|Possible last entry... solution 194 revised to 207 which gives longer term but still not permanent relief from the affliction.||Senithelene works best with added fyrneght but lasts short time... agitation and warmth should seal this..||This cursed afflication has some evil to it, a darkness I cannot fathom.||Laughing at Ulsquire before but his suggestions may have merit.",
            "<col=08088A>~ Page 21 ~</col>||Ffssies urgsl sikflv|dfdsf....|||urgll splats fysi rsil||<col=08088A>~ Page 22 ~</col>||raditz ufus spokes me too||wets lands in deis tinker",
            "<col=08088A>~ Page 25 ~</col>|Index of Solution|content value (ScV)||Water ScV(100)|Tarromin ScV(94)|Fyrneght ScV(13)||Water+Tarromin|ScV(194)||Fyrneght+Water ScV(113)"
        )

        private const val LINE_WIDTH = 28
        private const val LINES_PER_PAGE = 11

        /** [text] broken into the book's lines: "|" ends a line, words wrap at [LINE_WIDTH] characters. */
        fun wrap(text: String): List<String> {
            val lines = ArrayList<String>()
            for (paragraph in text.split("|")) {
                var line = ""
                for (word in paragraph.split(" ")) {
                    val width = (line + word).replace(Regex("<[^>]*>"), "").length
                    if (line.isNotEmpty() && width + 1 > LINE_WIDTH) {
                        lines.add(line)
                        line = word
                    } else line = if (line.isEmpty()) word else "$line $word"
                }
                lines.add(line)
            }
            return lines
        }

        /** The diary as page sets: the left page is children 55 to 65, the right 66 to 76. */
        val CONTENTS: Array<PageSet> = DIARY_PAGES.flatMap { entry ->
            wrap(entry).chunked(LINES_PER_PAGE * 2).map { set ->
                val pages = set.chunked(LINES_PER_PAGE).mapIndexed { side, lines ->
                    Page(*lines.mapIndexed { i, text -> BookLine(text, 55 + side * LINES_PER_PAGE + i) }.toTypedArray())
                }
                PageSet(*pages.toTypedArray())
            }
        }.toTypedArray()

        /** Reading to the diary's last page is what starts the quest. */
        private fun display(player: Player, pageNum: Int, buttonID: Int): Boolean {
            BookInterface.pageSetup(player, BookInterface.FANCY_BOOK_3_49, TITLE, CONTENTS)
            if (BookInterface.isLastPage(pageNum, CONTENTS.size)) startByDiary(player)
            return true
        }

        fun startByDiary(player: Player) {
            if (ShadesOfMortton.stage(player) == 0) startQuest(player, Quests.SHADES_OF_MORTTON)
        }

        fun searchShelf(player: Player) {
            when {
                hasAnItem(player, DIARY).exists() -> sendMessage(player, "You find nothing useful here.")
                freeSlots(player) < 1 -> sendItemDialogue(player, DIARY, "There's a book on the shelf but you don't have room to take it.")
                else -> {
                    addItem(player, DIARY)
                    sendItemDialogue(player, DIARY, "You find an interesting looking book on the shelf.")
                }
            }
        }

        fun searchTable(player: Player) {
            when {
                ShadesOfMortton.flag(player, "table") -> sendMessage(player, "You search the table but find nothing.")
                freeSlots(player) < 3 -> sendItemDialogue(player, GRIMY_TARROMIN, "You see three herbs inside, but you don't have enough inventory space to take them.")
                else -> {
                    ShadesOfMortton.setFlag(player, "table")
                    addItem(player, GRIMY_TARROMIN, 2)
                    addItem(player, GRIMY_ROGUES_PURSE)
                    sendDoubleItemDialogue(player, GRIMY_TARROMIN, GRIMY_ROGUES_PURSE, "You find a selection of herbs.")
                }
            }
        }

        private fun who(npc: NPC) = if (npc.id == RAZMIRE || npc.id == RAZMIRE_AFFLICTED) "razmire" else "ulsquire"
        private fun curedForm(who: String) = if (who == "razmire") RAZMIRE else ULSQUIRE

        private fun showCured(npc: NPC, who: String) {
            if (npc.id != curedForm(who)) transformNpc(npc, curedForm(who), CURE_TICKS)
        }

        private fun open(player: Player, npc: NPC, who: String, entry: String, already: Boolean = false, permCoins: Int = 0) {
            val first = !ShadesOfMortton.flag(player, "used-$who")
            if (first) ShadesOfMortton.setFlag(player, "used-$who")
            if (who == "razmire") openDialogue(player, RazmireDialogue(entry, first, already, permCoins), npc)
            else openDialogue(player, UlsquireDialogue(first, already, permCoins), npc)
        }

        /** Talk-to and Razmire's trade options: sense only from someone this player's serum is still working on. */
        fun talk(player: Player, npc: NPC, entry: String = "talk") {
            val who = who(npc)
            if (!ShadesOfMortton.cured(player, who)) {
                openDialogue(player, AfflictedTalkDialogue(), npc)
                return
            }
            showCured(npc, who)
            open(player, npc, who, entry)
        }

        /** Serum 207 on Razmire or Ulsquire: a dose, and he talks for a while. Bought serum is not fresh enough. */
        fun useSerum207(player: Player, serum: Item, npc: NPC) {
            val who = who(npc)
            player.inventory.replace(Item(ShadesOfMortton.doseDown(SERUM_207, serum.id)), serum.slot)
            if (ShadesOfMortton.stage(player) < MADE_SERUM) {
                openDialogue(player, AfflictedTalkDialogue(notFresh = true), npc)
                return
            }
            showCured(npc, who)
            ShadesOfMortton.cure(player, who)
            open(player, npc, who, "talk", already = ShadesOfMortton.flag(player, "perm-$who"))
        }

        /** Serum 208 on Razmire or Ulsquire: once each, for good, and some coins for the trouble. */
        fun useSerum208(player: Player, serum: Item, npc: NPC) {
            val who = who(npc)
            showCured(npc, who)
            if (ShadesOfMortton.flag(player, "perm-$who")) {
                open(player, npc, who, "talk", already = true)
                return
            }
            ShadesOfMortton.setFlag(player, "perm-$who")
            player.inventory.replace(Item(ShadesOfMortton.doseDown(SERUM_208, serum.id)), serum.slot)
            val coins = RandomFunction.random(180, 220)
            platform.market.CoinFlow.pay(player, "quests", coins)
            open(player, npc, who, "talk", permCoins = coins)
        }

        /** A dose of Serum 207 on one of the townsfolk: fifty ticks of sense and a small gift. */
        fun cureLocal(player: Player, serum: Item, npc: NPC) {
            val i = AFFLICTED.indexOf(npc.id)
            if (i < 0) return
            player.inventory.replace(Item(ShadesOfMortton.doseDown(SERUM_207, serum.id)), serum.slot)
            transformNpc(npc, LOCALS[i], 50)
            val roll = RandomFunction.random(256)
            val (item, amount, what) = when {
                roll < 59 -> Triple(COINS, RandomFunction.random(10, 20), "some coins")
                roll < 85 -> Triple(ShadesOfMortton.SWAMP_PASTE, RandomFunction.random(1, 20), "some swamp paste")
                roll < 105 -> Triple(OLIVE_OIL[3], RandomFunction.random(1, 3), "some olive oil")
                roll < 120 -> Triple(OLIVE_OIL[2], RandomFunction.random(1, 3), "some olive oil")
                roll < 128 -> Triple(OLIVE_OIL[1], 1, "some olive oil")
                roll < 139 -> Triple(OLIVE_OIL[0], 1, "some olive oil")
                roll < 169 -> RandomFunction.random(1, 3).let { Triple(ShadesOfMortton.VIAL_OF_WATER, it, if (it == 1) "a water vial" else "some water vials") }
                roll < 209 -> Triple(ShadesOfMortton.LOGS, RandomFunction.random(1, 5), "some logs")
                roll < 243 -> RandomFunction.random(1, 3).let { Triple(GRIMY_TARROMIN, it, if (it == 1) "a herb" else "some herbs") }
                roll < 246 -> Triple(ShadesOfMortton.HAMMER, 1, "a hammer")
                else -> RandomFunction.random(1, 3).let { Triple(ShadesOfMortton.VIAL, it, if (it == 1) "an empty vial" else "some empty vials") }
            }
            addItemOrDrop(player, item, amount)
            sendMessage(player, "The local gives you $what.")
            openDialogue(player, CuredLocalDialogue(thanks = true), npc)
        }

        /** The 2004 skill roll: [low] in 256 at level 1 rising to [high] in 256 at level 99. */
        fun statRandom(level: Int, low: Int, high: Int): Boolean {
            val chance = (low * (99 - level) + high * (level - 1)) / 98 + 1
            return RandomFunction.random(256) < chance
        }

        /** A chisel on limestone: a brick, or a rock for the heavy handed (certain from level 40). */
        fun carveLimestone(player: Player) {
            if (getDynLevel(player, Skills.CRAFTING) < 12) {
                sendDialogue(player, "You need a Crafting level of 12 to carve limestone bricks.")
                return
            }
            if (!removeItem(player, Item(LIMESTONE))) return
            animate(player, 1309)
            if (statRandom(getDynLevel(player, Skills.CRAFTING), 20, 610)) {
                sendMessage(player, "You use the chisel on the limestone and carve it into a building block.")
                addItem(player, LIMESTONE_BRICK)
                platform.scaling.Batching.process(player, listOf(Item(LIMESTONE)), LIMESTONE_BRICK, 1) // academy: a batch of bricks from a batch of limestone, loose or noted
                rewardXP(player, Skills.CRAFTING, 6.0)
            } else {
                sendMessage(player, "You're too heavy handed and smash the limestone into bits.")
                addItem(player, ShadesOfMortton.ROCK)
                rewardXP(player, Skills.CRAFTING, 1.5)
            }
        }
    }

    override fun defineListeners() {
        on(ShadesOfMortton.SHELF, IntType.SCENERY, "search") { player, _ ->
            searchShelf(player)
            return@on true
        }
        on(ShadesOfMortton.SMASHED_TABLE, IntType.SCENERY, "search") { player, _ ->
            searchTable(player)
            return@on true
        }
        on(ShadesOfMortton.SIGNPOST, IntType.SCENERY, "search") { player, _ ->
            sendDialogue(player, "You inspect the signpost more closely. You see nothing wrong with it initially, but after some time you notice teeth marks in the wood..it looks like several people have tried eating the post.")
            return@on true
        }
        on(DIARY, IntType.ITEM, "read") { player, _ ->
            BookInterface.openBook(player, BookInterface.FANCY_BOOK_3_49, ::display)
            return@on true
        }

        val pair = intArrayOf(RAZMIRE, RAZMIRE_AFFLICTED, ULSQUIRE, ULSQUIRE_AFFLICTED)
        on(pair, IntType.NPC, "talk-to") { player, node ->
            talk(player, node as NPC)
            return@on true
        }
        on(RAZMIRE, IntType.NPC, "trade-general-store") { player, node ->
            talk(player, node as NPC, "general")
            return@on true
        }
        on(RAZMIRE, IntType.NPC, "trade-builders-store") { player, node ->
            talk(player, node as NPC, "builders")
            return@on true
        }
        onUseWith(IntType.NPC, SERUM_207, *pair) { player, used, with ->
            useSerum207(player, used as Item, with as NPC)
            return@onUseWith true
        }
        onUseWith(IntType.NPC, SERUM_208, *pair) { player, used, with ->
            useSerum208(player, used as Item, with as NPC)
            return@onUseWith true
        }
        onUseWith(IntType.NPC, SERUM_207, *AFFLICTED) { player, used, with ->
            cureLocal(player, used as Item, with as NPC)
            return@onUseWith true
        }
        on(LOCALS, IntType.NPC, "talk-to") { player, node ->
            openDialogue(player, CuredLocalDialogue(thanks = false), node as NPC)
            return@on true
        }
        onUseWith(IntType.NPC, DIARY, APOTHECARY) { player, _, with ->
            openDialogue(player, ApothecaryDiaryDialogue(), with as NPC)
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, CHISEL, LIMESTONE) { player, _, _ ->
            carveLimestone(player)
            return@onUseWith true
        }
    }
}
