package content.event.random

import content.event.random.RandomEventNPC
import core.api.*
import core.api.utils.WeightBasedTable
import core.game.node.entity.npc.NPC
import org.rs09.consts.NPCs

class RickTurpentineNPC(override var loot: WeightBasedTable? = null) : RandomEventNPC(NPCs.RICK_TURPENTINE_2476) {
    override val waits get() = true // academy
    private var attackDelay = 0

    override fun init() {
        super.init()
        sendChat("Good day to you, " + (if(player.isMale) "milord " else "milady ") + player.username.capitalize() + ".")
    }

    override fun tick() {
        if (ticksLeft <= 10 && !quiet) {
            ticksLeft = 10
            if (attackDelay <= getWorldTicks())
                this.attack(player)
        }
        super.tick()
    }

    override fun talkTo(npc: NPC) {
        attackDelay = getWorldTicks() + 10
        this.pulseManager.clear()
        openDialogue(player, RickTurpentineDialogue(), this.asNpc())
    }
}