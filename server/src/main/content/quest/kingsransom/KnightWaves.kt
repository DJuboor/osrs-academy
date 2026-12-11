package content.quest.kingsransom

import content.data.Quests
import core.api.*
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneRestriction
import core.game.world.repository.Repository

/**
 * The Knight Waves Training Grounds (2007), on the top floor of Camelot: after King's Ransom the squire lets a knight
 * in to fight the eight Knights of the Round Table in turn, melee only and without prayer. Each knight's hits drain a
 * combat stat by five. Dying inside is safe; dying or leaving starts the waves again. Beating Sir Lancelot gives
 * 20,000 XP in Attack, Strength, Defence and Hitpoints, the Chivalry and Piety prayers and the Camelot respawn point.
 *
 * Levels, hitpoints and drained stats are the 2009 and OSRS wiki tables'; attack and defence levels are not in any
 * local source and are set from each knight's combat level.
 */
class KnightWaves : InteractionListener {

    /** [drains]: the stats a successful hit lowers by five. */
    class Wave(val npc: Int, val name: String, val level: Int, val hitpoints: Int, vararg val drains: Int)

    companion object {
        const val SQUIRE = 6169
        val DOORS = intArrayOf(25594, 25595)
        /** 1 once the squire has explained the rules. */
        const val VB_RULES = 3908
        /** 8 lets the client light the two prayers (clientscript 50). */
        const val VB_STATE = 3909
        const val ATTR_DONE = "/save:knightwaves:done"
        /** The wave being fought, kept over a logout as the squire promises. */
        const val ATTR_WAVE = "/save:knightwaves:wave"
        const val ATTR_OWNER = "knightwaves:owner"
        const val TIME_LIMIT = 500

        val ROOM = ZoneBorders(2752, 3502, 2764, 3513, 2)
        val INSIDE: Location = Location.create(2753, 3507, 2)
        val OUTSIDE: Location = Location.create(2750, 3507, 2)
        val KNIGHT_SPAWN: Location = Location.create(2758, 3508, 2)
        val CAMELOT: Location = Location.create(2757, 3478, 0)

        val WAVES = listOf(
            Wave(6177, "Sir Bedivere", 110, 90, Skills.STRENGTH),
            Wave(6176, "Sir Pelleas", 112, 99, Skills.DEFENCE),
            Wave(6175, "Sir Tristram", 115, 105, Skills.STRENGTH),
            Wave(1883, "Sir Palomedes", 118, 100, Skills.ATTACK),
            Wave(6173, "Sir Lucan", 120, 105, Skills.DEFENCE),
            Wave(6172, "Sir Gawain", 122, 110, Skills.ATTACK),
            Wave(6171, "Sir Kay", 124, 110, Skills.DEFENCE),
            Wave(6170, "Sir Lancelot", 127, 115, Skills.DEFENCE, Skills.STRENGTH),
        )
        val KNIGHT_IDS = WAVES.map { it.npc }.toIntArray()

        fun done(player: Player) = getAttribute(player, ATTR_DONE, false)
        fun inRoom(entity: Entity) = ROOM.insideBorder(entity.location)

        /**
         * Chivalry and Piety. An account that has beaten the waves has them; everyone else earns them here.
         */
        @JvmStatic fun prayersUnlocked(player: Player, message: Boolean): Boolean {
            if (done(player)) return true
            if (message) sendMessage(player, "You need to complete the Knight Waves Training Grounds to use this prayer.")
            return false
        }

        /** Merlin's spell over the grounds: no prayer inside. */
        @JvmStatic fun blocksPrayer(player: Player): Boolean {
            if (!inRoom(player)) return false
            sendMessage(player, "Merlin's spell prevents the use of Prayer in the training grounds.")
            return true
        }

        fun knightOf(player: Player): NPC? = findLocalNPCs(player, KNIGHT_IDS, 20).firstOrNull { getAttribute(it, ATTR_OWNER, "") == player.name }

        fun spawn(player: Player) {
            if (!inRoom(player) || knightOf(player) != null) return
            val wave = WAVES.getOrNull(getAttribute(player, ATTR_WAVE, 0)) ?: return
            val knight = NPC.create(wave.npc, KNIGHT_SPAWN)
            knight.isRespawn = false
            setAttribute(knight, ATTR_OWNER, player.name)
            setAttribute(knight, "knightwaves:ticks", 0)
            knight.init()
            val combat = wave.level - 20
            for (skill in intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE)) { knight.skills.setStaticLevel(skill, combat); knight.skills.setLevel(skill, combat) }
            knight.skills.setStaticLevel(Skills.HITPOINTS, wave.hitpoints); knight.skills.setLevel(Skills.HITPOINTS, wave.hitpoints)
            knight.skills.setLifepoints(wave.hitpoints)
            sendMessage(player, "${wave.name} steps forward to face you.")
            registerHintIcon(player, knight)
            knight.attack(player)
        }

        /** After [ticks] on the world's clock. Not the player's own action (runTask): any click of theirs in the
         *  meantime (an attack, a step, eating) would replace it, so no knight would come after the first. */
        fun later(ticks: Int, task: () -> Unit) = submitWorldPulse(object : core.game.system.task.Pulse(ticks) {
            override fun pulse(): Boolean { task(); return true }
        })

        fun clear(player: Player) {
            knightOf(player)?.clear()
            clearHintIcon(player)
        }

        fun defeated(player: Player) {
            clearHintIcon(player)
            val next = getAttribute(player, ATTR_WAVE, 0) + 1
            if (next < WAVES.size) {
                setAttribute(player, ATTR_WAVE, next)
                later(5) { spawn(player) }
                return
            }
            removeAttribute(player, ATTR_WAVE)
            setAttribute(player, ATTR_DONE, true)
            setVarbit(player, VB_STATE, 8, true)
            for (skill in intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.HITPOINTS)) rewardXP(player, skill, 20000.0)
            teleport(player, OUTSIDE)
            KingsRansomListeners.play(player, "${KingsRansomListeners.N}/Upon completing the Knight Waves", 213)
        }

        fun enter(player: Player, door: Scenery) {
            when {
                inRoom(player) -> { sendMessage(player, "You leave the training grounds."); teleport(player, OUTSIDE) }
                !isQuestComplete(player, Quests.KINGS_RANSOM) -> sendMessage(player, "The squire stops you: only those who have helped King Arthur may train here.")
                done(player) -> sendMessage(player, "You have already proven yourself against the Knights of the Round Table.")
                getVarbit(player, VB_RULES) != 1 -> sendNPCDialogue(player, SQUIRE, "My lord, I must tell you the rules of the training ground before you enter.")
                player.familiarManager.hasFamiliar() -> sendDialogue(player, Transcript.box("${KingsRansomListeners.N}/Trying to enter the Training Grounds with a follower"))
                else -> { player.prayer.reset(); teleport(player, INSIDE) }
            }
        }
    }

    override fun defineListeners() {
        registerMapZone(KnightWavesZone(), ROOM)
        on(SQUIRE, IntType.NPC, "talk-to") { player, _ ->
            val n = KingsRansomListeners.N
            when {
                !isQuestComplete(player, Quests.KINGS_RANSOM) -> sendNPCDialogue(player, SQUIRE, "Greetings! Only those King Arthur has invited may use the training ground.")
                getVarbit(player, VB_RULES) == 1 -> KingsRansomListeners.play(player, "$n/Talking to Squire again after having granted an access", SQUIRE)
                else -> KingsRansomListeners.play(player, "$n/Talking to Squire", SQUIRE)
            }
            return@on true
        }
        on(DOORS, IntType.SCENERY, "open") { player, node ->
            enter(player, node as Scenery)
            return@on true
        }
    }

    /** Merlin on the respawn point: Camelot, or back to Lumbridge. */
    class RespawnDialogue : DialogueFile() {
        override fun handle(componentID: Int, buttonID: Int) {
            val player = player!!
            when (stage) {
                0 -> { npcl(FacialExpression.NEUTRAL, "You have proven yourself in the training grounds. Where would you have me return you, should misfortune befall you?"); stage = 1 }
                1 -> { options("Camelot.", "Lumbridge.", "Never mind."); stage = 2 }
                2 -> {
                    when (buttonID) {
                        1 -> { setAttribute(player, "/save:spawnLocation", CAMELOT); player.properties.spawnLocation = CAMELOT; npcl(FacialExpression.NEUTRAL, "Very well. You will return to Camelot.") }
                        2 -> { removeAttribute(player, "spawnLocation"); player.properties.spawnLocation = core.ServerConstants.HOME_LOCATION; npcl(FacialExpression.NEUTRAL, "Very well. You will return to Lumbridge.") }
                        else -> return end()
                    }
                    stage = 3
                }
                else -> end()
            }
        }
    }
}

/** The room: one knight per player, melee only, a safe death, and the waves begin again for whoever leaves. */
class KnightWavesZone : MapZone("Knight Waves Training Grounds", true, ZoneRestriction.CANNON, ZoneRestriction.FOLLOWERS, ZoneRestriction.RANDOM_EVENTS) {

    override fun enter(e: Entity): Boolean {
        if (e is Player && !e.isArtificial) {
            e.prayer.reset()
            KnightWaves.later(3) { KnightWaves.spawn(e) }
        }
        return super.enter(e)
    }

    override fun leave(e: Entity, logout: Boolean): Boolean {
        if (e is Player) {
            KnightWaves.clear(e)
            if (!logout) removeAttribute(e, KnightWaves.ATTR_WAVE)
        }
        return super.leave(e, logout)
    }

    override fun continueAttack(e: Entity, target: Node, style: CombatStyle, message: Boolean): Boolean {
        if (e is Player && style != CombatStyle.MELEE) {
            if (message) sendMessage(e, "Merlin's spell prevents the use of Ranged and Magic in the training grounds.")
            return false
        }
        return super.continueAttack(e, target, style, message)
    }

    override fun death(e: Entity, killer: Entity?): Boolean {
        if (e !is Player) return false
        KnightWaves.clear(e)
        removeAttribute(e, KnightWaves.ATTR_WAVE)
        e.properties.teleportLocation = KnightWaves.OUTSIDE
        sendMessage(e, "Merlin teleports you out of the training grounds. You will have to start again with Sir Bedivere.")
        return true
    }
}

/** A knight of the waves: fights only the player he was called for, drains with each hit, and tires after five minutes. */
class WaveKnightBehavior : NPCBehavior(*KnightWaves.KNIGHT_IDS) {
    private fun owner(self: NPC): Player? = getAttribute<String?>(self, KnightWaves.ATTR_OWNER, null)?.let { Repository.getPlayerByName(it) }

    override fun tick(self: NPC): Boolean {
        val name = getAttribute<String?>(self, KnightWaves.ATTR_OWNER, null) ?: return true
        val owner = Repository.getPlayerByName(name)
        val ticks = getAttribute(self, "knightwaves:ticks", 0) + 1
        setAttribute(self, "knightwaves:ticks", ticks)
        if (owner == null || !KnightWaves.inRoom(owner)) { self.clear(); return true }
        if (ticks > KnightWaves.TIME_LIMIT) {
            self.clear()
            removeAttribute(owner, KnightWaves.ATTR_WAVE)
            sendMessage(owner, "The knight tires of waiting and leaves. You will have to start again with Sir Bedivere.")
            teleport(owner, KnightWaves.OUTSIDE)
            return true
        }
        if (!self.inCombat()) self.attack(owner)
        return true
    }

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        val mine = attacker is Player && attacker == owner(self)
        if (!mine && shouldSendMessage && attacker is Player) sendMessage(attacker, "This knight is fighting someone else.")
        return mine
    }

    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        if (victim !is Player || state.estimatedHit <= 0) return
        val wave = KnightWaves.WAVES.firstOrNull { it.npc == self.id } ?: return
        for (skill in wave.drains) victim.skills.updateLevel(skill, -5, 0)
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val owner = owner(self) ?: return
        if (KnightWaves.inRoom(owner)) KnightWaves.defeated(owner)
    }
}
