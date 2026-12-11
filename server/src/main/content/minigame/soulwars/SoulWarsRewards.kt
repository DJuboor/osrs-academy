package content.minigame.soulwars

import core.api.*
import core.game.component.Component
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.tools.END_DIALOGUE
import core.tools.RandomFunction
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Nomad's rewards for zeal (the 2010 wiki's "Reward Shop (Soul Wars)"): experience in the combat skills and Slayer,
 * Summoning charms by combat level, the five Slayer pets for a trophy, and Gamble!. Drawn by the client on 809
 * (rt4.AcademyZeal): the components below, the same there.
 */
object SoulWarsRewards {
    // ---- the window's components (rt4.AcademyZeal) ----
    const val CLOSE = 0
    const val ZEAL_TEXT = 1
    /** 10..17: a skill's row, ops Buy-1, Buy-10, Buy-100 */
    const val SKILL = 10
    /** 20..27: its experience a zeal at the player's level */
    const val SKILL_RATE = 20
    /** 30..33: a charm's row, op Buy */
    const val CHARM = 30
    /** 34..37: how many charms it gives */
    const val CHARM_COUNT = 34
    /** 40..44: a pet's row, op Buy */
    const val PET = 40
    const val GAMBLE = 50

    /** The packet opcodes of a component's ops 1-3. */
    private const val OP1 = 155
    private const val OP2 = 196
    private const val OP3 = 124

    val SKILLS = intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.HITPOINTS, Skills.RANGE, Skills.MAGIC, Skills.PRAYER, Skills.SLAYER)
    /** The tables begin at 25: below it a zeal buys nothing. */
    const val MIN_LEVEL = 25

    /** Experience for one zeal at [level] (the wiki's formulas). */
    fun xpPerZeal(skill: Int, level: Int): Int {
        if (level < MIN_LEVEL) return 0
        val band = floor(level * level / 600.0).toInt()
        return when (skill) {
            Skills.RANGE, Skills.MAGIC -> band * 480
            Skills.PRAYER -> band * 270
            Skills.SLAYER -> if (level < 30) (6.7 * 1.1052.pow(level)).roundToInt() else (0.002848 * level * level + 0.14 * ln(level.toDouble())).roundToInt() * 45
            else -> band * 525
        }
    }

    /**
     * Spends [zeal] on [skill]: each zeal at the level the player has reached by then (the 11 January 2010 update),
     * and a tenth more for a hundred at once. Experience bought is as listed (x1): the zeal came at the preset's rate.
     */
    fun buyXp(player: Player, skill: Int, zeal: Int): Boolean {
        if (getStatLevel(player, skill) < MIN_LEVEL) {
            sendMessage(player, "You need level $MIN_LEVEL ${Skills.SKILL_NAME[skill]} to buy its experience.")
            return false
        }
        if (!spend(player, zeal)) return false
        var total = 0.0
        repeat(zeal) {
            val xp = xpPerZeal(skill, getStatLevel(player, skill)) * if (zeal >= 100) 1.1 else 1.0
            player.skills.addExperienceAsListed(skill, xp)
            total += xp
        }
        sendMessage(player, "You receive ${total.toInt()} ${Skills.SKILL_NAME[skill]} experience.")
        return true
    }

    /** The charms: their item, their price in zeal, and how many a purchase gives in each combat band. */
    enum class Charm(val item: Int, val price: Int, val counts: IntArray) {
        GOLD(12158, 4, intArrayOf(14, 23, 34, 41, 47, 52)),
        GREEN(12159, 5, intArrayOf(9, 15, 22, 27, 31, 34)),
        CRIMSON(12160, 12, intArrayOf(9, 15, 22, 26, 30, 34)),
        BLUE(12163, 30, intArrayOf(12, 19, 29, 36, 41, 45));

        fun count(combat: Int) = counts[when { combat <= 82 -> 0; combat <= 100 -> 1; combat <= 110 -> 2; combat <= 124 -> 3; combat <= 135 -> 4; else -> 5 }]
    }

    fun buyCharm(player: Player, charm: Charm): Boolean {
        if (player.properties.currentCombatLevel < 10) {
            sendMessage(player, "You need a combat level of 10 to buy charms.")
            return false
        }
        val n = charm.count(player.properties.currentCombatLevel)
        if (!player.inventory.hasSpaceFor(Item(charm.item, n))) {
            sendMessage(player, "You don't have enough inventory space.")
            return false
        }
        if (!spend(player, charm.price)) return false
        player.inventory.add(Item(charm.item, n))
        sendMessage(player, "Nomad gives you $n ${charm.name.lowercase()} charms.")
        return true
    }

    /** The pets: a Slayer trophy (unstuffed or stuffed) and the zeal of its creature's Slayer level. */
    enum class Pet(val item: Int, val price: Int, val trophies: IntArray, val title: String) {
        CREEPING_HAND(SoulWars.CREEPING_HAND, 5, intArrayOf(7975, 7982), "Creeping hand"),
        MINITRICE(SoulWars.MINITRICE, 25, intArrayOf(7976, 7983), "Minitrice"),
        BABY_BASILISK(SoulWars.BABY_BASILISK, 40, intArrayOf(7977, 7984), "Baby basilisk"),
        BABY_KURASK(SoulWars.BABY_KURASK, 70, intArrayOf(7978, 7985), "Baby kurask"),
        ABYSSAL_MINION(SoulWars.ABYSSAL_MINION, 85, intArrayOf(7979, 7986), "Abyssal minion"),
    }

    fun buyPet(player: Player, pet: Pet): Boolean {
        val trophy = pet.trophies.firstOrNull { inInventory(player, it) }
        if (trophy == null) {
            sendMessage(player, "Bring Nomad the creature's remains: its Slayer trophy, stuffed or not.")
            return false
        }
        if (freeSlots(player) < 1 && amountInInventory(player, trophy) > 1) {
            sendMessage(player, "You don't have enough inventory space.")
            return false
        }
        if (!spend(player, pet.price)) return false
        removeItem(player, Item(trophy, 1))
        player.inventory.add(Item(pet.item))
        sendMessage(player, "Nomad breathes life into the remains: you have a ${pet.title.lowercase()}.")
        return true
    }

    /**
     * Gamble!: two zeal for a random stack from the wiki's list of what it gave (Prayer, Summoning, Hunter and Crafting
     * supplies). The list's coins (20,000-250,000) are left out: points buy no coins here (DESIGN E7).
     */
    val GAMBLE_PRIZES: List<Triple<Int, Int, Int>> = listOf( // item, least, most
        Triple(535, 23, 23),    // babydragon bones (noted)
        Triple(6816, 16, 23),   // wyvern bones (noted)
        Triple(2860, 18, 39),   // wolf bones (noted)
        Triple(6156, 5, 5),     // dagannoth hide (noted)
        Triple(533, 60, 60),    // big bones (noted)
        Triple(6011, 6, 8),     // marigolds (noted)
        Triple(10096, 4, 12),   // larupia fur (noted)
        Triple(527, 209, 290),  // bones (noted)
        Triple(537, 11, 11),    // dragon bones (noted)
        Triple(238, 22, 22),    // unicorn horn (noted)
        Triple(10104, 4, 9),    // kyatt fur (noted)
        Triple(3326, 19, 28),   // vampire dust (noted)
        Triple(12135, 7, 7),    // evil turnip (noted)
        Triple(12154, 7, 7),    // carved evil turnip (noted)
        Triple(3364, 20, 20),   // thin snail (noted)
        Triple(6319, 12, 12),   // proboscis
        Triple(9738, 6, 6),     // desert goat horn (noted)
        Triple(6730, 3, 5),     // dagannoth bones (noted)
        Triple(4851, 42, 42),   // ogre coffin key (noted)
        Triple(8939, 9, 9),     // red flowers (noted)
        Triple(1754, 10, 10),   // green dragonhide (noted)
        Triple(3139, 18, 19),   // potato cactus (noted)
        Triple(8432, 20, 20),   // bagged plant 1 (noted)
        Triple(10100, 5, 21),   // graahk fur (noted)
        Triple(6288, 10, 10),   // snake hide (noted)
    )
    const val GAMBLE_PRICE = 2

    fun gamble(player: Player): Boolean {
        val (id, least, most) = GAMBLE_PRIZES.random()
        val prize = Item(id, RandomFunction.random(least, most + 1))
        if (!player.inventory.hasSpaceFor(prize)) {
            sendMessage(player, "You don't have enough inventory space.")
            return false
        }
        if (!spend(player, GAMBLE_PRICE)) return false
        player.inventory.add(prize)
        sendMessage(player, "Nomad hands you ${prize.amount} x ${prize.name.lowercase()}.")
        return true
    }

    private fun spend(player: Player, zeal: Int): Boolean {
        val have = SoulWarsGame.zeal(player)
        if (have < zeal) {
            sendMessage(player, "You need $zeal zeal for that; you have $have.")
            return false
        }
        setAttribute(player, SoulWarsGame.ZEAL, have - zeal)
        return true
    }

    // ---- the window ----

    fun open(player: Player) {
        player.interfaceManager.open(Component(SoulWars.REWARDS))
        refresh(player)
    }

    fun refresh(player: Player) {
        sendString(player, "Zeal: ${SoulWarsGame.zeal(player)}", SoulWars.REWARDS, ZEAL_TEXT)
        for ((i, skill) in SKILLS.withIndex()) {
            val level = getStatLevel(player, skill)
            sendString(player, if (level < MIN_LEVEL) "<col=a0a0a0>Level $MIN_LEVEL" else "${xpPerZeal(skill, level)} xp", SoulWars.REWARDS, SKILL_RATE + i)
        }
        for ((i, charm) in Charm.values().withIndex()) sendString(player, "${charm.count(player.properties.currentCombatLevel)}", SoulWars.REWARDS, CHARM_COUNT + i)
    }

    fun click(player: Player, opcode: Int, button: Int) {
        when (button) {
            CLOSE -> { player.interfaceManager.close(); return }
            in SKILL until SKILL + SKILLS.size -> buyXp(player, SKILLS[button - SKILL], when (opcode) { OP1 -> 1; OP2 -> 10; OP3 -> 100; else -> return })
            in CHARM until CHARM + Charm.values().size -> buyCharm(player, Charm.values()[button - CHARM])
            in PET until PET + Pet.values().size -> buyPet(player, Pet.values()[button - PET])
            GAMBLE -> gamble(player)
            else -> return
        }
        refresh(player)
    }

    class Window : InterfaceListener {
        override fun defineInterfaceListeners() {
            on(SoulWars.REWARDS) { player, _, opcode, button, _, _ -> click(player, opcode, button); true }
        }
    }
}

/** Nomad and Zimberfizz in the camp, and the Soul Wars guide. */
class SoulWarsPeople : InteractionListener {
    override fun defineListeners() {
        on(SoulWars.NOMAD, IntType.NPC, "talk-to") { player, node -> openDialogue(player, NomadDialogue(), node as NPC); return@on true }
        on(SoulWars.NOMAD, IntType.NPC, "rewards") { player, _ -> SoulWarsRewards.open(player); return@on true }
        on(SoulWars.ZIMBERFIZZ, IntType.NPC, "talk-to") { player, node -> openDialogue(player, ZimberfizzDialogue(), node as NPC); return@on true }
    }
}

class NomadDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> { npcl(FacialExpression.NEUTRAL, "Welcome to my island, warrior. Have you come to fight for the soul obelisk?"); stage = 1 }
            1 -> { options("What is this place?", "How do I play?", "What do I get for it?", "Can I have a guide?", "Goodbye."); stage = 2 }
            2 -> when (buttonID) {
                1 -> { playerl("What is this place?"); stage = 10 }
                2 -> { playerl("How do I play?"); stage = 20 }
                3 -> { playerl("What do I get for it?"); stage = 30 }
                4 -> { playerl("Can I have a guide?"); stage = 40 }
                else -> { playerl("Goodbye."); stage = END_DIALOGUE }
            }
            10 -> { npcl(FacialExpression.NEUTRAL, "Two great creatures, the avatars of Creation and Destruction, fight here for the obelisk at the island's heart. Neither can win alone, so I let adventurers fight for them."); stage = 1 }
            20 -> { npcl(FacialExpression.NEUTRAL, "Pass a barrier into a waiting room, blue or red, or take the balance portal to the side that needs you. No capes and no food. A game lasts twenty minutes."); stage = 21 }
            21 -> { npcl(FacialExpression.NEUTRAL, "The avatars start beyond anyone's Slayer skill. Hold the obelisk, kill the jellies and pyrefiends, and offer their soul fragments: each lowers the enemy avatar's level. Then kill it, as often as you can."); stage = 22 }
            22 -> { npcl(FacialExpression.NEUTRAL, "Bury the bones of the fallen in your base or a graveyard you hold to strengthen your own avatar. Your dead rise at the nearest graveyard your team holds. Stand idle and you will be sent away."); stage = 1 }
            30 -> { npcl(FacialExpression.NEUTRAL, "Zeal: three for a win, two for a draw, one for a loss. Spend it with me on combat and Slayer experience, charms, pets from Slayer trophies, or a gamble."); stage = 1 }
            40 -> {
                if (addItem(player!!, SoulWars.GUIDE)) npcl(FacialExpression.NEUTRAL, "Here. Read it well.") else npcl(FacialExpression.NEUTRAL, "You have no room for it.")
                stage = 1
            }
        }
    }
}

class ZimberfizzDialogue : DialogueFile() {
    override fun handle(componentID: Int, buttonID: Int) {
        when (stage) {
            0 -> { npcl(FacialExpression.OLD_ANGRY1, "Don't talk to me! If he sees me chatting he'll blast me again."); stage = 1 }
            1 -> { playerl("Who will?"); stage = 2 }
            2 -> { npcl(FacialExpression.OLD_ANGRY1, "Nomad! He caught me in a box and I've carried his stones ever since. Go and fight for his obelisk and leave me be."); stage = END_DIALOGUE }
        }
    }
}

/** The Soul wars guide's Read and Game-help: the rules, page by page. */
class SoulWarsGuide : DialogueFile() {
    private val pages = listOf(
        "Soul Wars: two teams, twenty minutes. Kill the enemy's avatar more often than they kill yours.",
        "An avatar starts at Slayer level 100. Each soul fragment offered at the obelisk takes a level off the enemy's; the obelisk takes them only from the team that holds it.",
        "Jellies (Slayer 52) leave two fragments, pyrefiends (Slayer 30) one and their bones. A fallen player leaves bones and their fragments to whoever hurt them most.",
        "Bones buried in your base or a graveyard your team holds may raise your avatar's level. The graveyards and the obelisk go to whichever team has more people in them.",
        "Bandages heal; barricades block (ten a team); explosive potions destroy barricades. Keep busy: an empty activity bar sends you home with nothing.",
    )

    override fun handle(componentID: Int, buttonID: Int) {
        if (stage >= pages.size) { end(); return }
        sendDialogue(player!!, pages[stage])
        stage = if (stage + 1 >= pages.size) END_DIALOGUE else stage + 1
    }
}
