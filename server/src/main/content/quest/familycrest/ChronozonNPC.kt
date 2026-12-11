package content.quest.familycrest

import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.AbstractNPC
import core.game.node.entity.player.Player
import core.game.world.map.Location
import org.rs09.consts.NPCs
import content.data.Quests


class ChronozonNPC(id: Int, location: Location?) : AbstractNPC(NPCs.CHRONOZON_667, Location(3086, 9936, 0)){

    private lateinit var targetplayer: Player

    private var amountOfFireDamageTaken: Int = 0

    private var amountOfAirDamageTaken: Int = 0

    private var amountOfWaterDamageTaken: Int = 0

    private var amountOfEarthDamageTaken: Int = 0

    override fun construct(id: Int, location: Location?, vararg objects: Any?): AbstractNPC {
        return ChronozonNPC(id, location)
    }

    override fun getIds(): IntArray {
        return intArrayOf(NPCs.CHRONOZON_667)
    }

    override fun checkImpact(state: BattleState?) {
        if (state != null) {
            if(amountOfAirDamageTaken == 0 || amountOfWaterDamageTaken == 0 ||
                amountOfEarthDamageTaken == 0 || amountOfFireDamageTaken == 0) {
                if(state.style != CombatStyle.MAGIC || state.totalDamage >= skills.lifepoints) {
                    state.neutralizeHits()
                }
            }

            if(state.spell != null) {
                if(state.spell.spellId == 24) {
                    if(state.totalDamage > 0 && amountOfAirDamageTaken == 0) {
                        weakened("wind")
                    }
                    amountOfAirDamageTaken += state.totalDamage
                }

                if(state.spell.spellId == 27) {
                    if(state.totalDamage > 0 && amountOfWaterDamageTaken == 0) {
                        weakened("water")
                    }
                    amountOfWaterDamageTaken += state.totalDamage
                }

                if(state.spell.spellId == 33) {
                    if(state.totalDamage > 0 && amountOfEarthDamageTaken == 0) {
                        weakened("earth")
                    }
                    amountOfEarthDamageTaken += state.totalDamage
                }

                if(state.spell.spellId == 38) {
                    if(state.totalDamage > 0 && amountOfFireDamageTaken == 0) {
                        weakened("fire")
                    }
                    amountOfFireDamageTaken += state.totalDamage
                }
            }
        }
    }

    override fun finalizeDeath(killer: Entity?) {
        if(killer == targetplayer) {
            if (targetplayer.questRepository.getStage(Quests.FAMILY_CREST) != 20){
                targetplayer.questRepository.getQuest(Quests.FAMILY_CREST).setStage(targetplayer, 20)
                // Make sure to despawn Chronozon
                this.clear()
            }
        }
        clear()
        super.finalizeDeath(killer)
    }


    companion object {
        /** Prefix of the player's attributes (wind, water, earth, fire) for the blasts that have weakened this Chronozon. */
        const val WEAKENED = "familycrest:chronozon-weakened-"
    }

    fun setPlayer(player: Player){
        targetplayer = player
        // a new Chronozon starts unweakened
        amountOfAirDamageTaken = 0; amountOfWaterDamageTaken = 0; amountOfEarthDamageTaken = 0; amountOfFireDamageTaken = 0
        for (e in listOf("wind", "water", "earth", "fire")) player.removeAttribute(WEAKENED + e)
    }

    /** The first hit of one blast: the message, and the mark quest_helper reads (academy: the guide casts what is left). */
    private fun weakened(element: String) {
        targetplayer.sendMessage("Chronozon weakens...")
        targetplayer.setAttribute(WEAKENED + element, true)
    }

    override fun init() {
        // Make sure to reset damage taken when spawning in
        amountOfFireDamageTaken = 0
        amountOfAirDamageTaken= 0
        amountOfWaterDamageTaken= 0
        amountOfEarthDamageTaken= 0
        super.init()

    }

}

