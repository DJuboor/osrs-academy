package content.area.varrock

import content.data.Quests
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import org.rs09.consts.Items
import org.rs09.consts.Sounds

/**
 * Kudos: the Varrock Museum's measure of how much a player has helped it. Kept in the museum's own varbit (VM_KUDOS)
 * so the client's displays and the kudos interface read the same number. Sources: five Dig Site finds placed in the
 * ground floor's cases (10 each), the fourteen Natural History displays (2 each) and the quest stories told to
 * Historian Minas (5 each, 10 for the Curse of the Empty Lord). Rewards: the information clerk's experience at 51,
 * 101 and 151, Haig Halen's and the clerk's place on the island dig at 100, the Varrock diary at 50 and 153.
 */
object Kudos {
    const val VB_KUDOS = 3637
    const val VB_NECKLACE = 3639
    const val VB_REWARD_50 = 3640
    const val VB_REWARD_100 = 3641
    const val VB_REWARD_150 = 3642
    const val VB_TABLET = 3643
    const val VB_TALISMAN = 3644
    const val VB_SYMBOL_ANCIENT = 3645
    const val VB_SYMBOL_OLD = 3646
    const val VB_COIN_ANCIENT = 3647  // Senntisten
    const val VB_COIN_OLD = 3648      // Saranthium
    const val VB_POTTERY = 3649

    const val DIG = 100
    /** Everything this world offers: five finds, fourteen displays, the quest stories. */
    val MAX get() = 5 * 10 + 14 * 2 + Stories.ALL.sumOf { it.kudos }

    fun total(player: Player) = getVarbit(player, VB_KUDOS)

    fun add(player: Player, amount: Int) {
        setVarbit(player, VB_KUDOS, total(player) + amount, true)
        playAudio(player, Sounds.VM_GAIN_KUDOS_3653)
    }

    /** Lvl-3 Enchant on a ruby necklace: taught by an archaeologist for the clean necklace. */
    @JvmStatic
    fun mayEnchantPendant(player: Player) = getVarbit(player, VB_NECKLACE) == 1

    /** The Dig Site's own tablet and talisman are on display once the quest is done. */
    fun syncDigSite(player: Player) {
        if (!isQuestComplete(player, Quests.THE_DIG_SITE)) return
        if (getVarbit(player, VB_TABLET) == 0) setVarbit(player, VB_TABLET, 1, true)
        if (getVarbit(player, VB_TALISMAN) == 0) setVarbit(player, VB_TALISMAN, 1, true)
    }

    /** Varrock easy diary: Haig Halen at 50 kudos. */
    @JvmStatic
    fun haigDiary(player: Player): Boolean = total(player) >= 50

    /** The information clerk's one-off lessons, by threshold. Null when there is nothing new to teach. */
    fun clerkLesson(player: Player): List<Pair<Int, Double>>? {
        val k = total(player)
        val out = ArrayList<Pair<Int, Double>>()
        if (k > 50 && getVarbit(player, VB_REWARD_50) == 0) out += Skills.MINING to 1000.0
        if (k > 100 && getVarbit(player, VB_REWARD_100) == 0) { out += Skills.MINING to 2500.0; out += Skills.CRAFTING to 2500.0 }
        if (k > 150 && getVarbit(player, VB_REWARD_150) == 0) listOf(Skills.CRAFTING, Skills.HUNTER, Skills.PRAYER, Skills.SLAYER, Skills.SMITHING).forEach { out += it to 4000.0 }
        return out.takeIf { it.isNotEmpty() }
    }

    fun teachClerkLesson(player: Player): String {
        val lesson = clerkLesson(player) ?: return ""
        val k = total(player)
        if (k > 50) setVarbit(player, VB_REWARD_50, 1, true)
        if (k > 100) setVarbit(player, VB_REWARD_100, 1, true)
        if (k > 150) setVarbit(player, VB_REWARD_150, 1, true)
        val merged = LinkedHashMap<Int, Double>()
        lesson.forEach { (skill, xp) -> merged[skill] = (merged[skill] ?: 0.0) + xp }
        merged.forEach { (skill, xp) -> player.skills.addExperienceAsListed(skill, xp) }
        val names = merged.keys.map { Skills.SKILL_NAME[it] }
        return if (names.size == 1) "You feel more knowledgeable in the ${names[0]} skill."
        else "You feel more knowledgeable in the skills ${names.dropLast(1).joinToString(", ")} and ${names.last()}."
    }

    /** The information booth: the kudos interface, with the player's total. */
    @JvmStatic
    fun booth(player: Player) {
        openInterface(player, 532)
        setInterfaceText(player, "You have earned ${total(player)} Kudos.", 532, 1)
    }

    /** The antique lamps the museum hands out (registered in content.data.Lamps). */
    const val LAMP_STORY = Items.ANTIQUE_LAMP_11188        // 1,000 xp, level 20
    const val LAMP_CURSE = Items.ANTIQUE_LAMP_11189        // 10,000 xp, level 50
    const val LAMP_CRATE = Items.ANTIQUE_LAMP_11185        // 500 xp
}
