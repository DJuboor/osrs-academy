package content.quest.thegiantdwarf

import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.DialogueOption
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import platform.scaling.Batching

/**
 * Keldagrim's townsfolk who hand out minitasks, as the 2009 wiki's "Minitasks" and "NPCs of Keldagrim" pages list
 * them. The wiki names only two kinds of goods (Agmundi: "items such as thread"; Saro: "basic smithable armour") and
 * says the rest "correspond to the dwarf's job", so the other lists are drawn from each dwarf's trade. Experience is
 * in the skill of the goods (Crafting, Mining or Smithing); goods of no such skill pay coins.
 */
enum class MinitaskGiver(val npc: Int, val skill: Int, vararg val goods: Int) {
    AGMUNDI(2161, Skills.CRAFTING, 1734, 1737, 1759),            // thread, wool, ball of wool
    VERMUNDI(2162, Skills.CRAFTING, 1734, 1737, 1759),
    SARO(2153, Skills.SMITHING, 1139, 1137, 1189, 1191, 1103),   // bronze and iron med helms and kiteshields, bronze chainbody
    SANTIRI(2152, Skills.SMITHING, 1205, 1203, 1277, 1279, 1375, 1363), // bronze and iron daggers, swords, battleaxes
    VIGR(2151, Skills.SMITHING, 1337, 1335),                     // bronze and iron warhammers
    TATI(2160, Skills.MINING, 440, 453),                         // iron ore, coal
    RANDIVOR(2156, -1, 2309, 1933),                              // bread, pots of flour
    NOLAR(2158, Skills.CRAFTING, 1761, 1741),                    // soft clay, leather
    HERVI(2157, Skills.CRAFTING, 1623, 1621),                    // uncut sapphires and emeralds
    GULLDAMAR(2159, Skills.MINING, 442);                         // silver ore

    companion object {
        fun of(npc: Int): MinitaskGiver? = values().firstOrNull { it.npc == npc }
    }
}

/** A shopkeeper's minitask, sharing the companies' order state ([TradeTasks]): one task in hand at a time. */
class MinitaskDialogue(private val giver: MinitaskGiver, private val usual: (Player, NPC) -> Unit) : DwarfDialogue() {
    companion object {
        private const val OFFER_ITEM = "giantdwarf:mini-offer-item"
        private const val OFFER_AMOUNT = "giantdwarf:mini-offer-amount"
    }

    private fun mine(player: Player) = getAttribute(player, TradeTasks.ATTR_TASK_NPC, 0) == giver.npc && getAttribute(player, TheGiantDwarf.ATTR_TASK_ITEM, 0) > 0
    private fun busyElsewhere(player: Player) = getAttribute(player, TheGiantDwarf.ATTR_TASK_ITEM, 0) > 0 && !mine(player) && !TradeTasks.late(player)

    override fun addConversation() {
        val p = player!!
        val item = getAttribute(p, TheGiantDwarf.ATTR_TASK_ITEM, 0)
        val amount = getAttribute(p, TheGiantDwarf.ATTR_TASK_AMOUNT, 0)
        val offerItem = getAttribute(p, OFFER_ITEM, 0)
        val offer = if (offerItem > 0) "${getAttribute(p, OFFER_AMOUNT, 0)} x ${getItemName(offerItem).lowercase()}" else "nothing"

        exec { player, _ ->
            loadLabel(player, when {
                !mine(player) -> "menu"
                TradeTasks.late(player) -> "late"
                Batching.held(player, item) >= amount -> "deliver"
                else -> "remind"
            })
        }

        label("menu")
            options(
                DialogueOption("usual", "Talk to the shopkeeper.", skipPlayer = true),
                DialogueOption("ask", "Do you have any tasks for me?")
            )

        label("usual")
            exec { player, npc -> closeDialogue(player); usual(player, npc) }

        label("ask")
            exec { player, _ ->
                when {
                    busyElsewhere(player) -> loadLabel(player, "busy")
                    (0..1).random() == 0 -> loadLabel(player, "none")
                    else -> {
                        setAttribute(player, OFFER_ITEM, giver.goods.random())
                        setAttribute(player, OFFER_AMOUNT, (2..5).random())
                    }
                }
            }
            d("As it happens I am short of stock. Bring me $offer within ${TheGiantDwarf.TASK_MINUTES} minutes and I'll make it worth your while.")
            options(
                DialogueOption("take", "I'll take it."),
                DialogueOption("leave", "No, thanks.")
            )

        label("take")
            exec { player, _ ->
                TradeTasks.drop(player)
                setAttribute(player, TheGiantDwarf.ATTR_TASK_ITEM, getAttribute(player, OFFER_ITEM, 0))
                setAttribute(player, TheGiantDwarf.ATTR_TASK_AMOUNT, getAttribute(player, OFFER_AMOUNT, 2))
                setAttribute(player, TheGiantDwarf.ATTR_TASK_DUE, (platform.clock.GameClock.millis() / 60000L).toInt() + TheGiantDwarf.TASK_MINUTES) // academy: game clock
                setAttribute(player, TradeTasks.ATTR_TASK_NPC, giver.npc)
                removeAttributes(player, OFFER_ITEM, OFFER_AMOUNT)
            }
            dh("Good. Don't dawdle.")

        label("leave")
            d("Suit yourself.")

        label("none")
            d("No, not right now... maybe I'll have something for you to do later, but nothing at the moment.")

        label("busy")
            d("I hear you are already running an errand for someone else in this city. Finish that first.")

        label("remind")
            d("You were going to bring me $amount x ${if (item > 0) getItemName(item).lowercase() else "something"}. Where is it?")
            options(
                DialogueOption("wait", "I'm working on it."),
                DialogueOption("giveup", "I can't do it."),
                DialogueOption("usual", "Never mind that for now.", skipPlayer = true)
            )

        label("wait")
            d("Then hurry.")

        label("giveup")
            exec { player, _ -> TradeTasks.drop(player) }
            da("Then I shall find someone who can.")

        label("late")
            exec { player, _ -> TradeTasks.drop(player) }
            da("You are too late, I had to buy it elsewhere. Next time be quicker.")

        label("deliver")
            exec { player, _ ->
                if (!removeItem(player, Item(item, amount))) { loadLabel(player, "remind"); return@exec }
                TradeTasks.drop(player)
                if (giver.skill < 0 || (0..1).random() == 0) {
                    val coins = (200..600).random()
                    platform.market.CoinFlow.pay(player, "quests", coins)
                    sendMessage(player, "You are paid $coins coins.")
                } else {
                    val xp = (500..1000).random()
                    rewardXP(player, giver.skill, xp.toDouble())
                    sendMessage(player, "You are rewarded with $xp ${Skills.SKILL_NAME[giver.skill]} experience.")
                }
            }
            dh("Just what I needed, and in good time. Here, for your trouble.")
    }
}

/** Talk-to on the minitask givers the quest has no part for: the task first, then whatever they said before. */
class KeldagrimMinitaskListeners : InteractionListener {
    override fun defineListeners() {
        val quest = intArrayOf(TheGiantDwarfListeners.VERMUNDI, TheGiantDwarfListeners.SARO, TheGiantDwarfListeners.SANTIRI)
        for (giver in MinitaskGiver.values().filter { it.npc !in quest }) {
            on(giver.npc, IntType.NPC, "talk-to") { player, node ->
                DialogueLabeller.open(player, MinitaskDialogue(giver) { p, n ->
                    if (!content.area.keldagrim.KeldagrimTownsfolk.answer(p, n) && !p.dialogueInterpreter.open(n.id, n)) content.stubs.DefaultTalk.talk(p, n) // academy: x-areas, the shopkeepers' own talk
                }, node as NPC)
                return@on true
            }
        }
    }
}
