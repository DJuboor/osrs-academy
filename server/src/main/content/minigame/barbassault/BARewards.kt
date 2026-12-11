package content.minigame.barbassault

import content.minigame.barbassault.BarbAssault.Role
import core.api.*
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.player.Player
import core.game.node.item.Item
import kotlin.random.Random

/**
 * Commander Connad's rewards (interface 491's rows, top to bottom): role levels, the Penance armour and granite body
 * (OSRS wiki "Armour": points in every role, a queen kill for the hats, torso, skirt and granite body), and the three
 * gambles (200, 400, 500 points of one role, as the 530 screen prices them; OSRS wiki "Gambles" for the prizes).
 */
object BARewards {
    val NAMES = arrayOf("Attacker level", "Collector level", "Defender level", "Healer level", "Fighter hat", "Ranger hat",
        "Runner hat", "Healer hat", "Fighter torso", "Penance skirt", "Runner boots", "Penance gloves", "Granite body",
        "Low-level gamble", "Medium-level gamble", "High-level gamble")
    private val LEVEL_ROLES = arrayOf(Role.ATTACKER, Role.COLLECTOR, Role.DEFENDER, Role.HEALER)

    class Kit(val item: Int, val points: Int, val queen: Boolean, val coins: Int = 0)
    /** rows 4-12 */
    val KIT = arrayOf(Kit(10548, 275, true), Kit(10550, 275, true), Kit(10549, 275, true), Kit(10547, 275, true),
        Kit(10551, 375, true), Kit(10555, 375, true), Kit(10552, 100, false), Kit(10553, 150, false), Kit(10564, 0, true, 95_000))
    val SELLABLE: IntArray = KIT.filter { it.points > 0 }.map { it.item }.toIntArray()

    fun levelText(r: Role, lv: Int): String = when (r) {
        Role.ATTACKER -> "+${BarbAssault.attackBonus(lv)} bonus damage"
        Role.COLLECTOR -> "Bag stores ${BarbAssault.bagSize(lv)}"
        Role.DEFENDER -> "Lure range ${BarbAssault.lureRange(lv)}"
        Role.HEALER -> "Class $lv healing"
    }

    fun buy(p: Player, row: Int) {
        when (row) {
            in 0..3 -> levelUp(p, LEVEL_ROLES[row])
            in 4..12 -> kit(p, KIT[row - 4])
            in 13..15 -> gamble(p, row - 13)
        }
    }

    private fun levelUp(p: Player, r: Role) {
        val next = BarbAssault.level(p, r) + 1
        if (next > 5) { sendMessage(p, "You are already at the highest ${r.title.lowercase()} level."); return }
        val cost = BarbAssault.LEVEL_COST[next]
        if (BarbAssault.points(p, r) < cost) { sendMessage(p, "You need $cost ${r.title} Honour Points to reach level $next."); return }
        BarbAssault.addPoints(p, r, -cost)
        BarbAssault.setLevel(p, r, next)
        sendMessage(p, "Your ${r.title.lowercase()} level is now $next: ${levelText(r, next)}.")
    }

    private fun kit(p: Player, k: Kit) {
        if (k.queen && BarbAssault.queenKills(p) == 0) { sendMessage(p, "You need to have killed the Penance Queen to buy that."); return }
        if (k.points > 0 && Role.values().any { BarbAssault.points(p, it) < k.points }) { sendMessage(p, "You need ${k.points} Honour Points in each role for that."); return }
        if (k.coins > 0 && !inInventory(p, 995, k.coins)) { sendMessage(p, "You need %,d coins for that.".format(k.coins)); return }
        if (!hasSpaceFor(p, Item(k.item))) { sendMessage(p, "You don't have enough inventory space."); return }
        if (k.coins > 0) removeItem(p, Item(995, k.coins))
        for (r in Role.values()) BarbAssault.addPoints(p, r, -k.points)
        addItem(p, k.item)
        content.system.CollectionLog.obtain(p, k.item)
        sendMessage(p, "You buy a ${getItemName(k.item).lowercase()}.")
    }

    /** Using kit on Connad: he buys it back for 80% of its points in every role (queen kills aren't refunded). */
    fun sellBack(p: Player, id: Int) {
        val k = KIT.firstOrNull { it.item == id && it.points > 0 } ?: return
        val back = k.points * 4 / 5
        sendNPCDialogue(p, BarbAssault.CONNAD, "Don't you want it anymore? I'll buy it back off you for $back points in each of the four roles.")
        addDialogueAction(p) { pl, _ ->
            sendDialogueOptions(pl, "${getItemName(id)}: $back points", "Sell it back to Commander Connad.", "Keep it.")
            addDialogueAction(pl) { pl2, button ->
                if (button == 2 && removeItem(pl2, Item(id))) {
                    for (r in Role.values()) BarbAssault.addPoints(pl2, r, back)
                    sendItemDialogue(pl2, id, "You sell your kit back to Commander Connad for $back points.")
                } else pl2.dialogueInterpreter.close()
            }
        }
    }

    // ---- gambles ----------------------------------------------------------------------------------------------------
    val GAMBLE_COST = intArrayOf(200, 400, 500)
    private val TIER = arrayOf("Low", "Medium", "High")

    /** One prize: [id] (noted when [noted]), between [min] and [max]. */
    class Prize(val id: Int, val min: Int, val max: Int = min, val noted: Boolean = false)

    /** OSRS wiki, Barbarian Assault/Gambles: 32 prizes a tier, each 1/32; the high tier's dragon pieces at 1/16,000 each. */
    val LOW = listOf(Prize(255, 15, 25, true), Prize(2998, 15, 25, true), Prize(259, 15, 25, true), Prize(5294, 5, 7), Prize(5296, 5, 7),
        Prize(5297, 5, 7), Prize(5323, 20), Prize(5287, 1, 2), Prize(5314, 1, 2), Prize(1359, 1), Prize(1147, 1), Prize(5696, 1),
        Prize(3053, 1), Prize(1183, 1), Prize(440, 200, 200, true), Prize(314, 500, 750), Prize(453, 150, 150, true),
        Prize(447, 20, 20, true), Prize(2359, 15, 15, true), Prize(1779, 50, 75, true), Prize(1751, 10, 20, true),
        Prize(1621, 25, 30, true), Prize(1517, 150, 200, true), Prize(8778, 60, 80, true), Prize(888, 300, 400),
        Prize(377, 125, 150, true), Prize(361, 90, 110, true), Prize(564, 150, 200), Prize(562, 150, 200),
        Prize(225, 10, 15, true), Prize(237, 10, 15, true), Prize(995, 15_000, 20_000))
    val MEDIUM = listOf(Prize(261, 25, 35, true), Prize(263, 25, 35, true), Prize(267, 25, 35, true), Prize(5298, 10, 14),
        Prize(5299, 10, 14), Prize(5303, 10, 14), Prize(5321, 20), Prize(5288, 1, 2), Prize(5315, 1, 2), Prize(1373, 1),
        Prize(1185, 1), Prize(1163, 1), Prize(3054, 1), Prize(987, 1), Prize(985, 1), Prize(314, 1200, 1500),
        Prize(453, 400, 400, true), Prize(449, 40, 40, true), Prize(2361, 25, 25, true), Prize(532, 120, 120, true),
        Prize(1749, 20, 30, true), Prize(1619, 25, 30, true), Prize(1515, 150, 200, true), Prize(8780, 60, 80, true),
        Prize(890, 400, 500), Prize(561, 250, 300), Prize(560, 250, 300), Prize(371, 180, 210, true), Prize(373, 90, 110, true),
        Prize(225, 20, 30, true), Prize(237, 20, 30, true), Prize(995, 30_000, 40_000))
    val HIGH = listOf(Prize(257, 20, 30, true), Prize(3000, 20, 30, true), Prize(269, 20, 30, true), Prize(5295, 3, 4),
        Prize(5300, 3, 4), Prize(5304, 3, 4), Prize(5321, 50), Prize(5289, 1, 2), Prize(5316, 1), Prize(3749, 1), Prize(3751, 1),
        Prize(3753, 1), Prize(3755, 1), Prize(3122, 1), Prize(10589, 1), Prize(1201, 1), Prize(453, 750, 750, true),
        Prize(451, 20, 20, true), Prize(2363, 15, 15, true), Prize(536, 50, 75, true), Prize(1747, 30, 50, true),
        Prize(1617, 25, 30, true), Prize(1513, 50, 100, true), Prize(8782, 60, 80, true), Prize(892, 400, 500),
        Prize(383, 250, 300, true), Prize(385, 75, 125, true), Prize(563, 250, 300), Prize(565, 250, 300),
        Prize(225, 30, 50, true), Prize(237, 30, 50, true), Prize(995, 50_000, 75_000))
    /** dragon med helm, dragon chainbody */
    val DRAGON = intArrayOf(1149, 3140)

    fun roll(tier: Int): Prize {
        if (tier == 2) for (d in DRAGON) if (Random.nextInt(16_000) == 0) return Prize(d, 1)
        return listOf(LOW, MEDIUM, HIGH)[tier].random()
    }

    private fun gamble(p: Player, tier: Int) {
        closeInterface(p)
        val cost = GAMBLE_COST[tier]
        sendDialogueOptions(p, "Which points would you like to spend?", "Attacker Honour Points", "Defender Honour Points", "Collector Honour Points", "Healer Honour Points")
        addDialogueAction(p) { pl, button ->
            val r = arrayOf(Role.ATTACKER, Role.DEFENDER, Role.COLLECTOR, Role.HEALER).getOrNull(button - 2) ?: return@addDialogueAction
            if (BarbAssault.points(pl, r) < cost) { pl.dialogueInterpreter.close(); sendMessage(pl, "You need $cost ${r.title} Honour Points for that gamble."); return@addDialogueAction }
            if (freeSlots(pl) < 1) { pl.dialogueInterpreter.close(); sendMessage(pl, "You need a free inventory space to gamble."); return@addDialogueAction }
            BarbAssault.addPoints(pl, r, -cost)
            BarbAssault.addGamble(pl, tier)
            val prize = roll(tier)
            val n = if (prize.max > prize.min) Random.nextInt(prize.min, prize.max + 1) else prize.min
            val id = if (prize.noted) ItemDefinition.forId(prize.id).noteId.takeIf { it > 0 } ?: prize.id else prize.id
            val lines = listOf(arrayOf("Let's see...", "Got something!", "You've won..."), arrayOf("Okay, here we go...", "I've got my hand on something!", "Hmmm, not bad, it's..."),
                arrayOf("What can I find?", "Ah, found something!", "You've got..."))[Random.nextInt(3)]
            sendNPCDialogueLines(pl, BarbAssault.CONNAD, core.game.dialogue.FacialExpression.HAPPY, false, "Gamble, you say! Let me take something from my big bag of prizes!", lines[0], lines[1], lines[2])
            addDialogueAction(pl) { pl2, _ ->
                addItemOrDrop(pl2, id, n)
                if (prize.id in DRAGON || prize.id == 10589) { content.system.CollectionLog.obtain(pl2, prize.id); announceIfRare(pl2, Item(prize.id)) }
                sendItemDialogue(pl2, prize.id, "${getItemName(prize.id)} (x $n!)<br>${TIER[tier]} level gamble count: <col=ff0000>${BarbAssault.gambles(pl2, tier)}</col>.")
            }
        }
    }
}
