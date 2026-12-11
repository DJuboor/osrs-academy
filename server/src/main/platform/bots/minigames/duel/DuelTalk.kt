package platform.bots.minigames.duel

import core.game.container.impl.EquipmentContainer
import platform.bots.minigames.Gear
import platform.bots.minigames.MinigameBot
import kotlin.random.Random

/**
 * What the Duel Arena crowd says: each bot gets its own handful of lines ([voice]) built from its stake, weapon, combat
 * level and favourite rules, typed its own way (lower case, no apostrophes, the odd capital), and some advertisers dress
 * them in a colour and effect as 2009 spammers did. A bot cycles its own lines without saying the same one twice running.
 */
object DuelTalk {
    /** slang for the weapons a 2009 dueller named in an ad */
    private val SLANG = mapOf(4151 to "whip", 5698 to "dds", 1215 to "dds", 11694 to "ags", 11696 to "bgs", 11698 to "sgs", 11700 to "zgs",
        4587 to "d scim", 1305 to "d long", 1434 to "d mace", 4153 to "gmaul", 11235 to "dbow", 861 to "msb", 4734 to "karils", 4718 to "dh axe",
        4755 to "flail", 4747 to "hammers", 4726 to "spear", 1333 to "rune scim", 1303 to "rune long")

    val WIN = listOf("gf", "gg", "ez", "sit", "ty", "gf m8", "close one", "gf gl", "ty for the cash", "again?", "nice try")
    val LOSE = listOf("gf", "gg", "ffs", "unlucky", "rigged", "wow", "no way", "gf..", "how", "lucky", "ugh", "again", "gl next time me")
    val ACCEPT = listOf("ok", "sure", "k", "go", "gl", "ok gl", "lets go", "accept", "ya", "fine")
    val DECLINE_RULES = listOf("i cant fight with those rules", "change the rules", "no way not those rules", "cant fight like that")
    /** a stake against someone far above its level, with the level put on the end */
    val TOO_HIGH = listOf("ur too high for me", "not staking a", "lol no ur", "no chance vs a")
    /** it has lost too many running to this person */
    val SULK = listOf("nah u cleaned me out", "not again, im done staking u", "no more stakes vs u", "u took enough off me", "friendly only vs u")
    /** nothing left to stake and the budget for the hour is gone */
    val BROKE = listOf("im broke", "got no cash left", "cleaned out, friendly?", "no gp on me", "skint, box instead?")
    val NO_STAKE = listOf("put ur stake in", "where is ur stake", "add ur stake first", "stake?")
    val TOO_RICH = listOf("i dont have that much", "too rich for me", "max i got is", "cant match that")
    val GIVE_UP = listOf("nvm", "too slow", "w/e", "forget it", "bye")
    val WATCH = listOf("ooh", "nice spec", "ko", "rip", "he has no food", "gogo", "lol", "close", "nice hit", "hes dead", "sit")
    private val SOCIAL = listOf("lol", "haha", "brb bank", "this place is packed", "anyone know a good world for stakes", "nice",
        "w/e", "ty", "lol staking", "dont stake ur whip", "rip my bank", "1 more fight then bed", "anyone going pc after",
        "wow", "who wants to fight", "so many noobs here", "imagine losing a whip", "i won 20m earlier")

    /** Coins as an ad wrote them: 500k, 1m, 2.5m. */
    fun gp(n: Int): String = when {
        n >= 1_000_000 -> (n / 100_000).let { if (it % 10 == 0) "${it / 10}m" else "${it / 10}.${it % 10}m" }
        n >= 1000 -> "${n / 1000}k"
        else -> "$n"
    }

    /** The weapon the bot would name in an ad: its spec weapon or the one it fights with. */
    fun weaponWord(bot: MinigameBot): String? {
        val p = bot.player
        val ids = listOfNotNull(p.getAttribute(Gear.SPEC, 0).takeIf { it != 0 }, p.equipment.get(EquipmentContainer.SLOT_WEAPON)?.id)
        return ids.firstNotNullOfOrNull { SLANG[it] }
    }

    /** A bot's own lines: three to six, drawn once, so two bots never sound alike. */
    fun voice(bot: MinigameBot, coins: Int, cb: Int, favourite: Preset): List<String> {
        val amt = gp(stakeFor(coins))
        val rule = favourite.words.random()
        val wep = weaponWord(bot)
        val lines = ArrayList<String>()
        if (coins >= 10_000) {
            lines += listOf(
                "stake $amt $rule", "duel me $amt+ $rule", "$rule $amt+ anyone?", "staking $amt $rule any1", "${cb}s $rule $amt",
                "looking for $rule stake $amt", "my $amt vs ur $amt $rule", "fight me $rule $amt", "stake me $amt", "${amt}+ stakes only",
                "anyone stake $amt? $rule", "${cb} looking for stake",
            ).shuffled().take(Random.nextInt(2, 4))
            if (wep != null) lines += listOf("stake $amt $wep", "duel me $amt+ $wep", "$wep vs $wep $amt").random()
        }
        if (Random.nextInt(3) == 0 || lines.isEmpty())
            lines += listOf("boxing anyone?", "friendly duel anyone?", "fight me $cb", "anyone wanna box", "practice fight anyone?",
                "${cb}s fight me", "box me", "friendly $rule anyone").shuffled().take(Random.nextInt(1, 3))
        if (Random.nextBoolean()) lines += SOCIAL.random()
        return lines.map { type(it) }.distinct()
    }

    /** What the bot would put up: a fifth to a half of its coins, rounded as people rounded. */
    fun stakeFor(coins: Int): Int {
        val raw = coins * Random.nextInt(20, 51) / 100
        val step = when { raw >= 10_000_000 -> 1_000_000; raw >= 1_000_000 -> 500_000; raw >= 100_000 -> 50_000; else -> 10_000 }
        return (raw / step * step).coerceAtLeast(minOf(coins, 10_000))
    }

    /** A line as one particular person types it. */
    private fun type(s: String): String = when (Random.nextInt(12)) {
        0 -> s.uppercase()
        1, 2 -> s.replaceFirstChar { it.uppercase() }
        3 -> "$s!!"
        4 -> "$s ?".replace("? ?", "?")
        else -> s
    }

    /** A colour and effect for an advertiser's lines (the chat packet's colour << 8 | effect), or plain yellow. */
    fun effects(): Int = if (Random.nextInt(10) < 3) (Random.nextInt(1, 12) shl 8) or Random.nextInt(0, 6) else 0
}
