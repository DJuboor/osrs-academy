package content.event.random

import content.event.random.RandomEventNPC
import core.api.*
import core.api.utils.WeightBasedTable
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.item.GroundItemManager
import core.game.node.item.Item
import core.game.system.timer.impl.AntiMacro
import core.tools.RandomFunction
import org.rs09.consts.NPCs

/**
 * Jekyll and Hyde (2004-2009). Dr Jekyll asks for the player's best clean herb and gives a potion for it; ignored, he
 * turns into Mr Hyde (level 14-159 by the player's combat level), who drops that potion, or sometimes an empty vial.
 */
class DrJekyllNPC(override var loot: WeightBasedTable? = null) : RandomEventNPC(NPCs.DR_JEKYLL_2540) {
    override val waits get() = true // academy
    private var talked = false

    override fun init() {
        super.init()
        sendChat("Please help me, ${player.username}!")
    }

    override fun tick() {
        if (!talked) sayLine(this, arrayOf(
            "Please help me, ${player.username}!",
            "I need a herb, ${player.username}!",
            "${player.username}, I must have a herb!",
            "Help... before he comes out!",
            "Too late... he's coming out!"
        ), true, true)
        super.tick()
    }

    override fun talkTo(npc: NPC) {
        talked = true
        pulseManager.clear()
        openDialogue(player, DrJekyllDialogue(), this.asNpc())
    }

    /** Ignored: Dr Jekyll drinks his potion and Mr Hyde comes out. */
    override fun onTimeUp() {
        if (talked) { terminate(); return }
        val hyde = NPC(idForCombatLevel(HYDES, player), location)
        setAttribute(hyde, "spawned-by-ame", true)
        setAttribute(hyde, "hyde:target", player)
        setAttribute(hyde, "hyde:potion", JekyllHerbs.rewardFor(player))
        hyde.isRespawn = false
        hyde.isWalks = true
        terminate()
        hyde.init()
        hyde.sendChat("Raaaargh!")
        hyde.attack(player)
    }

    companion object {
        val HYDES = (NPCs.MR_HYDE_2541..NPCs.MR_HYDE_2546).toList()
    }
}

/** The 2009 herb table (Jekyll and Hyde, 2009 wiki): the best clean herb he can find, Torstol ignored. */
object JekyllHerbs {
    // herb to potion(4); "no herb" gives a Strength potion(2)
    private val TABLE = linkedMapOf(
        267 to (3040 to "dwarf weed"),     // dwarf weed -> magic potion(4)
        2481 to (2442 to "lantadyme"),     // lantadyme -> super defence(4)
        265 to (3024 to "cadantine"),      // cadantine -> super restore(4)
        3000 to (2440 to "snapdragon"),    // snapdragon -> super strength(4)
        263 to (3016 to "kwuarm"),         // kwuarm -> super energy(4)
        261 to (2436 to "avantoe"),        // avantoe -> super attack(4)
        259 to (3032 to "irit leaf"),      // irit -> agility potion(4)
        2998 to (2432 to "toadflax"),      // toadflax -> defence potion(4)
        257 to (3008 to "ranarr weed"),    // ranarr -> energy potion(4)
        255 to (2430 to "harralander"),    // harralander -> restore potion(4)
        253 to (2428 to "tarromin"),       // tarromin -> attack potion(4)
        251 to (2446 to "marrentill"),     // marrentill -> antipoison(4)
        249 to (113 to "guam leaf")        // guam -> strength potion(4)
    )
    const val STRENGTH_POTION_2 = 117
    const val VIAL = 229

    /** The herb he asks for: the best one the player carries, or null (he then asks for guam). */
    fun wanted(player: core.game.node.entity.player.Player): Int? = TABLE.keys.firstOrNull { inInventory(player, it) }

    fun herbName(herb: Int?): String = TABLE[herb]?.second ?: "guam leaf"
    fun potionFor(herb: Int): Int = TABLE[herb]!!.first

    /** What Hyde drops: the potion for the herb Jekyll would have asked for; sometimes an empty vial. */
    fun rewardFor(player: core.game.node.entity.player.Player): Int {
        if (RandomFunction.random(4) == 0) return VIAL
        val herb = wanted(player) ?: return STRENGTH_POTION_2
        return potionFor(herb)
    }
}

class DrJekyllDialogue : DialogueFile() {
    private var herb: Int? = null

    override fun handle(componentID: Int, buttonID: Int) {
        val p = player!!
        when (stage) {
            0 -> {
                herb = JekyllHerbs.wanted(p)
                npcl(FacialExpression.WORRIED, "Have you got any ${JekyllHerbs.herbName(herb)}? I must have a ${JekyllHerbs.herbName(herb)}, or Mr Hyde will come out!")
                stage = if (herb == null) 1 else 10
            }
            1 -> playerl(FacialExpression.NEUTRAL, "I don't have any.").also { stage = 2 }
            2 -> npcl(FacialExpression.WORRIED, "Fair enough. Here, have a spare potion, and thanks for your time.").also { stage = 30 }
            10 -> options("Here you are.", "No, I need it myself.").also { stage = 11 }
            11 -> when (buttonID) {
                1 -> playerl(FacialExpression.HAPPY, "Here you are.").also { stage = 20 }
                else -> playerl(FacialExpression.NEUTRAL, "No, I need it myself.").also { stage = 2 }
            }
            20 -> {
                val h = herb
                if (h != null && removeItem(p, h)) {
                    npcl(FacialExpression.HAPPY, "Thank you so much! Here, take this potion in return.")
                    addItemOrDrop(p, JekyllHerbs.potionFor(h))
                    stage = 31
                } else {
                    npcl(FacialExpression.WORRIED, "Fair enough. Here, have a spare potion, and thanks for your time.")
                    stage = 30
                }
            }
            30 -> {
                addItemOrDrop(p, JekyllHerbs.STRENGTH_POTION_2)
                AntiMacro.terminateEventNpc(p)
                end()
            }
            31 -> {
                AntiMacro.terminateEventNpc(p)
                end()
            }
        }
    }
}

/** Mr Hyde fights only the player Jekyll came for, drops his potion, and leaves if they get away. */
class MrHydeBehavior : NPCBehavior(*DrJekyllNPC.HYDES.toIntArray()) {
    override fun tick(self: NPC): Boolean {
        val target = getAttribute<core.game.node.entity.player.Player?>(self, "hyde:target", null)
        if (target != null && (!target.isActive || !target.location.withinDistance(self.location, 12))) {
            poofClear(self)
        }
        return super.tick(self)
    }

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: core.game.node.entity.combat.CombatStyle, shouldSendMessage: Boolean): Boolean {
        val target = getAttribute<core.game.node.entity.player.Player?>(self, "hyde:target", null)
        if (target != null && attacker != target) {
            if (attacker is core.game.node.entity.player.Player && shouldSendMessage) sendMessage(attacker, "He isn't interested in fighting you.")
            return false
        }
        return super.canBeAttackedBy(self, attacker, style, shouldSendMessage)
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val potion = getAttribute(self, "hyde:potion", JekyllHerbs.VIAL)
        val owner = getAttribute<core.game.node.entity.player.Player?>(self, "hyde:target", null)
        GroundItemManager.create(Item(potion), self.location, owner)
    }

    override fun getXpMultiplier(self: NPC, attacker: Entity): Double = super.getXpMultiplier(self, attacker) / 16.0
}
