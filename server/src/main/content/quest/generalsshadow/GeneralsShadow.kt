package content.quest.generalsshadow

import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import org.rs09.consts.Items

/**
 * The General's Shadow (miniquest, 2009; sequel to Curse of the Empty Lord and Fight Arena). General Khazard's ghost,
 * south-east of Rellekka, only shows to someone wearing the ring of visibility (varbit 393, the Shadow Realm) and only
 * talks to someone in a ghostspeak amulet and all six ghostly robes. He sends the player to the Sin Seer for a verdict,
 * then to his four scouts with a message; the last scout sends a message back, and Khazard's "reward" is a severed leg
 * that opens the crack in the Goblin Cave's east branch, where Bouncer's ghost waits. Throwing the leg at him when he is
 * nearly beaten finishes him: the shadow sword and 2,000 Slayer experience, and a guardian ghost there replaces the sword.
 *
 * Ids: General Khazard 5566 and scouts 5567-5570 are shown through the wrappers 5573-5577 (varbit 393 = 1, the same
 * order as OSRS's 3510-3514 under 6129-6133: jungle, gnomes, Falador, desert); Sin Seer 5571; the guardian ghost 5572;
 * Bouncer's ghost 5564 (level 160); the crack 21800 (Goblin Cave 2617,9827 and the cavern 1759,4712, region 6985).
 * Dialogue is the OSRS transcript, verbatim; the RS transcript gives the guardian ghost's lines.
 */
object GeneralsShadow {
    const val ATTR_STAGE = "/save:miniquest:generals-shadow"
    const val ATTR_SCOUTS = "/save:miniquest:generals-shadow-scouts"

    const val NOT_STARTED = 0
    const val SENT_TO_SEER = 10
    const val SEER_VERDICT = 20
    const val SCOUTING = 30
    const val ALL_SCOUTS = 40
    const val GOT_LEG = 50
    const val COMPLETE = 100

    const val KHAZARD = 5566
    const val KHAZARD_WRAPPER = 5573
    /** The scouts by index: 0 the jungle (Tai Bwo Wannai), 1 the gnomes, 2 where the White Knights rule, 3 the desert. */
    val SCOUTS = intArrayOf(5567, 5568, 5569, 5570)
    val SCOUT_WRAPPERS = intArrayOf(5574, 5575, 5576, 5577)
    const val JUNGLE = 0
    const val GNOMES = 1
    const val FALADOR = 2
    const val DESERT = 3
    const val SIN_SEER = 5571
    const val GUARDIAN_GHOST = 5572
    const val BOUNCER = 5564
    const val CRACK = 21800

    const val SEER_NOTE = 10856
    const val SEVERED_LEG = 10857
    const val SHADOW_SWORD = 10858
    const val SEER_FEE = 40

    /** The six ghostly robes from Curse of the Empty Lord (two ids exist for the boots). */
    private val HOOD = Items.GHOSTLY_HOOD_6109
    private val ROBES = intArrayOf(Items.GHOSTLY_ROBE_6107, Items.GHOSTLY_ROBE_6108, HOOD, Items.GHOSTLY_GLOVES_6110, Items.GHOSTLY_CLOAK_6111)
    private val BOOTS = intArrayOf(Items.GHOSTLY_BOOTS_6106, Items.GHOSTLY_BOOTS_10607)

    fun stage(player: Player): Int = getAttribute(player, ATTR_STAGE, NOT_STARTED)
    fun setStage(player: Player, stage: Int) = setAttribute(player, ATTR_STAGE, stage)

    fun ghostspeak(player: Player) = inEquipment(player, Items.GHOSTSPEAK_AMULET_552) || inEquipment(player, Items.GHOSTSPEAK_AMULET_4250)
    fun robes(player: Player) = ROBES.all { inEquipment(player, it) } && BOOTS.any { inEquipment(player, it) }

    fun found(player: Player, scout: Int) = getAttribute(player, ATTR_SCOUTS, 0) and (1 shl scout) != 0
    fun foundCount(player: Player) = Integer.bitCount(getAttribute(player, ATTR_SCOUTS, 0) and 0xF)

    /** The message is delivered to [scout]; the fourth one moves the quest on. Returns how many have it now. */
    fun deliver(player: Player, scout: Int): Int {
        setAttribute(player, ATTR_SCOUTS, getAttribute(player, ATTR_SCOUTS, 0) or (1 shl scout))
        val n = foundCount(player)
        if (n == 4 && stage(player) == SCOUTING) setStage(player, ALL_SCOUTS)
        return n
    }

    fun hasLeg(player: Player) = inInventory(player, SEVERED_LEG) || inBank(player, SEVERED_LEG)
    fun hasSword(player: Player) = inInventory(player, SHADOW_SWORD) || inEquipment(player, SHADOW_SWORD) || inBank(player, SHADOW_SWORD)

    /** Bouncer is down: the sword, the Slayer experience (at x1, as quest rewards are) and the miniquest done. */
    fun complete(player: Player) {
        if (stage(player) == COMPLETE) return
        setStage(player, COMPLETE)
        addItemOrDrop(player, SHADOW_SWORD)
        rewardXP(player, Skills.SLAYER, 2000.0)
        sendMessage(player, "Congratulations! You have completed The General's Shadow miniquest.")
    }
}
