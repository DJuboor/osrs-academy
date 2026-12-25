package platform.bots.minigames

import core.game.world.GameWorld
import core.game.world.repository.Repository
import kotlin.random.Random

/**
 * Player-looking names for the minigame bots: the shapes 2009 names took (a made-up word, a word and a number, two
 * words, an x-wrapped word), at most 12 characters, never a name an account or another bot already has.
 */
object BotNames {
    private val START = listOf("Ar", "Bel", "Cor", "Dar", "El", "Fen", "Gal", "Hal", "Ik", "Jor", "Kel", "Lor", "Mal", "Nor", "Or", "Pel",
        "Quin", "Ral", "Sar", "Tor", "Ul", "Val", "Wil", "Xan", "Yor", "Zel", "Bra", "Cra", "Dra", "Gri", "Thra", "Kai", "Mor", "Ash", "Ty", "Ry")
    private val END = listOf("ik", "an", "or", "is", "ex", "on", "ia", "us", "en", "yn", "ath", "wyn", "ric", "dor", "mir", "das", "ka", "ro", "vin", "zz")
    private val WORDS = listOf("Iron", "Rune", "Dark", "Swift", "Grim", "Lucky", "Silent", "Mossy", "Red", "Blue", "Frost", "Storm", "Shadow",
        "Wild", "Lost", "Brave", "Old", "Sly", "Fat", "Tiny", "Mad", "Holy", "Rusty", "Sneaky", "Quick")
    private val NOUNS = listOf("Wolf", "Mage", "Pker", "Ranger", "Knight", "Goblin", "Monk", "Fox", "Otter", "Hawk", "Smith", "Miner",
        "Fisher", "Noob", "Bear", "Crab", "Imp", "Rat", "Drake", "Wizard", "Archer", "Pure", "Tank", "Skiller", "Troll")

    private val used = HashSet<String>()

    fun next(): String {
        repeat(50) {
            val name = shape().take(12).trim()
            if (name.length >= 3 && free(name)) { used.add(name.lowercase()); return name }
        }
        // a run of bad luck: a word and four digits is always free soon enough
        while (true) { val n = "${NOUNS.random()}${Random.nextInt(1000, 9999)}".take(12); if (free(n)) { used.add(n.lowercase()); return n } }
    }

    /** [name] is a bot's that came from the server before this one. */
    fun take(name: String) { used.add(name.lowercase()) }

    fun release(name: String) { used.remove(name.lowercase()) }

    private fun shape(): String = when (Random.nextInt(10)) {
        0, 1, 2 -> word()
        3, 4 -> word() + Random.nextInt(1, 999)
        5, 6 -> "${WORDS.random()} ${NOUNS.random()}"
        7 -> WORDS.random() + NOUNS.random() + (if (Random.nextBoolean()) Random.nextInt(1, 99).toString() else "")
        8 -> "x${word()}x"
        else -> "${word()} ${listOf("pk", "lol", "ftw", "123", "jr", "the 1st").random()}"
    }

    private fun word() = START.random() + END.random() + (if (Random.nextInt(4) == 0) END.random() else "")

    private fun free(name: String): Boolean {
        val key = name.lowercase()
        if (key in used) return false
        if (Repository.players.any { it != null && it.username.equals(name, true) }) return false
        return try { !GameWorld.accountStorage.checkUsernameTaken(key.replace(" ", "_")) } catch (e: Exception) { true }
    }
}
