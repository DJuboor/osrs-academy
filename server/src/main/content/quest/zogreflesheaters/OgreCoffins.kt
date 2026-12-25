package content.quest.zogreflesheaters

import content.clue.ClueLevel
import content.clue.ClueScrollPlugin
import content.clue.TreasureTrailManager
import core.api.*
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.tools.RandomFunction
import org.rs09.consts.Items

/**
 * Jiggig's ogre coffins (the 2009 wiki's Ogre Coffin): a zogre's or skogre's coffin key opens one; so does picking the lock,
 * from level 20 Thieving, for 27 experience. A failed pick numbs the fingers by one to four levels and may snap the
 * lockpick, loose a spore cloud that diseases, or above ground have an ogre guard throw the thief down the chute. The odds
 * are OSRS's (10% at level 20 to 50% at 99, or 15% to 75% with a lockpick). What is inside is the 2009 list; how often each
 * thing is, and how often a failure does worse than numb, is ours.
 */
object OgreCoffins {
    const val KEY = 4850
    /** Each closed coffin and itself open. */
    val OPEN = mapOf(6848 to 6890, 6850 to 6852, 6853 to 6854, 6883 to 6890, 35078 to 35081, 35079 to 35082, 35080 to 35081, 35085 to 35083, 36714 to 6890, 36715 to 6890)
    val BASEMENT: Location = Location.create(2477, 9437, 2)

    private class Find(val id: Int, val few: Int, val many: Int, val weight: Int)
    private val BONES = listOf(Find(Items.ZOGRE_BONES_4812, 1, 1, 50), Find(Items.FAYRG_BONES_4830, 1, 1, 25), Find(Items.RAURG_BONES_4832, 1, 1, 15), Find(Items.OURG_BONES_4834, 1, 1, 10))
    private val THINGS = listOf(Find(995, 20, 300, 20), Find(Items.RUSTY_SWORD_686, 1, 1, 10), Find(Items.DAMAGED_ARMOUR_697, 1, 1, 10),
        Find(Items.BRONZE_NAILS_4819, 5, 20, 5), Find(Items.IRON_NAILS_4820, 5, 20, 5), Find(Items.STEEL_NAILS_1539, 5, 15, 4), Find(Items.BLACK_NAILS_4821, 5, 15, 4),
        Find(Items.LEATHER_BODY_1129, 1, 1, 5), Find(1351, 1, 1, 4), Find(1349, 1, 1, 4), Find(1353, 1, 1, 3), Find(1265, 1, 1, 4), Find(1267, 1, 1, 4), Find(1269, 1, 1, 3),
        Find(1205, 1, 1, 4), Find(1203, 1, 1, 4), Find(1207, 1, 1, 3), Find(Items.UNCUT_OPAL_1625, 1, 1, 5), Find(Items.UNCUT_JADE_1627, 1, 1, 4), Find(Items.TINDERBOX_590, 1, 1, 5),
        Find(Items.BUTTONS_688, 1, 1, 5), Find(Items.GRIMY_LANTADYME_2485, 1, 1, 4))

    private fun roll(l: List<Find>): Find { var n = RandomFunction.random(l.sumOf { it.weight }); return l.first { n -= it.weight; n < 0 } }

    /** The percentage of picks that open the lock at [level]. */
    fun chance(level: Int, pick: Boolean): Int { val k = (level - 20).coerceIn(0, 79) / 79.0; return if (pick) (15 + 60 * k).toInt() else (10 + 40 * k).toInt() }

    /** What [p] takes out: bones, a thing, both, or (a picked lock's) nothing. */
    fun loot(p: Player, picked: Boolean) {
        val finds = ArrayList<Item>()
        if (!picked || RandomFunction.random(4) > 0) roll(BONES).let { finds += Item(it.id, 1) }
        if (!picked || RandomFunction.random(2) == 0) roll(THINGS).let { finds += Item(it.id, RandomFunction.random(it.few, it.many + 1)) }
        if (RandomFunction.random(100) == 0 && !TreasureTrailManager.getInstance(p).hasClue(ClueLevel.EASY)) ClueScrollPlugin.getClue(ClueLevel.EASY)?.let { finds += it } // OSRS's 1 in 100
        if (finds.isEmpty()) { sendDialogue(p, "You find nothing inside."); return }
        for (f in finds) addItemOrDrop(p, f.id, f.amount)
        sendDialogue(p, "You find something: " + finds.joinToString(" and ") { (if (it.amount > 1) "${it.amount} x " else "") + it.name.lowercase() } + ".")
    }

    private fun lift(p: Player, coffin: Scenery, picked: Boolean) {
        replaceScenery(coffin, OPEN[coffin.id]!!, platform.scaling.Scaling.waits(10)) // shuts again after a wait for a person
        loot(p, picked)
    }

    private fun stranger(p: Player): Boolean {
        if (getQuestStage(p, ZogreFleshEaters.questName) > 0) return false
        sendDialogue(p, "An ogre guard shouts: Hey yous creature, leave dem coffins be! Yous go talk to Grish.")
        return true
    }

    fun open(p: Player, coffin: Scenery) {
        if (stranger(p)) return
        if (!removeItem(p, KEY)) { sendDialogue(p, "The lid to the coffin feels very solid, it won't budge. However, you can see a very crude lock mechanism, maybe a key will open it?"); return }
        sendMessage(p, "You unlock the coffin...")
        lift(p, coffin, false)
    }

    fun pick(p: Player, coffin: Scenery) {
        if (stranger(p)) return
        if (p.inCombat()) { sendMessage(p, "You're in mortal danger, thieving is the last thing on your mind."); return }
        if (getDynLevel(p, Skills.THIEVING) < 20) { sendMessage(p, "You need a Thieving level of 20 to pick this lock."); return }
        sendMessage(p, "You attempt to pick the lock on the coffin.")
        animate(p, 537)
        lock(p, 3)
        queueScript(p, 3) {
            picked(p, coffin)
            return@queueScript stopExecuting(p)
        }
    }

    private fun picked(p: Player, coffin: Scenery) {
        val lockpick = inInventory(p, Items.LOCKPICK_1523)
        if (RandomFunction.random(100) < chance(getDynLevel(p, Skills.THIEVING), lockpick)) {
            sendMessage(p, "You unlock the coffin...")
            rewardXP(p, Skills.THIEVING, 27.0)
            lift(p, coffin, true)
            return
        }
        rewardXP(p, Skills.THIEVING, 0.5)
        p.skills.updateLevel(Skills.THIEVING, -RandomFunction.random(1, 5), 0)
        when (RandomFunction.random(8)) {
            0 -> if (lockpick && removeItem(p, Items.LOCKPICK_1523)) { sendMessage(p, "Your lockpick snaps."); return }
            1 -> { sendMessage(p, "Your clumsiness releases a disease ridden spore cloud."); registerTimer(p, spawnTimer("disease", 5)); return }
            2 -> if (coffin.location.y < 6400) {
                sendDialogue(p, "Hey thief! I's gonna teach ya! You're knocked unconscious and dropped down a chute. You slowly wake up in a strange place.")
                teleport(p, BASEMENT)
                return
            }
        }
        sendMessage(p, "You fail to pick the lock - your fingers get numb from fumbling with the lock.")
    }
}

class OgreCoffinListeners : InteractionListener {
    override fun defineListeners() {
        val coffins = OgreCoffins.OPEN.keys.toIntArray()
        on(coffins, IntType.SCENERY, "open") { player, node -> OgreCoffins.open(player, node as Scenery); return@on true }
        on(coffins, IntType.SCENERY, "pick-lock") { player, node -> OgreCoffins.pick(player, node as Scenery); return@on true }
        onUseWith(IntType.SCENERY, OgreCoffins.KEY, *coffins) { player, _, with -> OgreCoffins.open(player, with as Scenery); return@onUseWith true }
    }
}
