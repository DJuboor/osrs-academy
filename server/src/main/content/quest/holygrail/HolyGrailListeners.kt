package content.quest.holygrail

import content.data.Quests
import content.quest.holygrail.HolyGrail.Companion.BELL
import content.quest.holygrail.HolyGrail.Companion.EXCALIBUR
import content.quest.holygrail.HolyGrail.Companion.FAILED_TITAN
import content.quest.holygrail.HolyGrail.Companion.FEATHER
import content.quest.holygrail.HolyGrail.Companion.FINDING_PERCIVAL
import content.quest.holygrail.HolyGrail.Companion.GIVEN_WHISTLE
import content.quest.holygrail.HolyGrail.Companion.GRAIL
import content.quest.holygrail.HolyGrail.Companion.NAPKIN
import content.quest.holygrail.HolyGrail.Companion.SACK
import content.quest.holygrail.HolyGrail.Companion.SPOKEN_CRONE
import content.quest.holygrail.HolyGrail.Companion.SPOKEN_MERLIN
import content.quest.holygrail.HolyGrail.Companion.TITAN_TILE
import content.quest.holygrail.HolyGrail.Companion.WHISTLE
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import content.minigame.mta.TelekineticGrabSpell
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.spell.SpellBlocks
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneBuilder
import core.plugin.Initializable
import core.plugin.Plugin
import kotlin.math.abs
import kotlin.math.max

/**
 * Holy Grail's objects and items, translated from the 2004 script: Merlin's workshop door, the whistles' door in
 * Draynor Manor, the magic whistle, the grail bell, the golden feather, Percival's sack and the Grail itself. The
 * talk-to listeners for the quest's people are here too; their lines are in [HolyGrailDialogues.kt].
 */
class HolyGrailListeners : InteractionListener {

    companion object {
        private val SILVER_POTS = intArrayOf(4658, 4660, 4662, 4664, 4666)

        /** The fisherman's bell, outside the broken castle wall, for the player he told about it. */
        fun placeBell(player: Player) {
            if (!hasAnItem(player, BELL).exists()) produceGroundItem(player, BELL, 1, HolyGrail.BELL_SPOT)
        }

        /** Blowing a whistle: under the tower on Karamja it crosses to the realm, in the realm it crosses back. */
        fun blowWhistle(player: Player) {
            when {
                HolyGrail.underTower(player.location) ->
                    teleport(player, if (HolyGrail.stage(player) >= GIVEN_WHISTLE) HolyGrail.HEALED_REALM else HolyGrail.DYING_REALM)
                HolyGrail.inRealm(player.location) -> teleport(player, HolyGrail.UNDER_TOWER)
                else -> sendDialogue(player, "The whistle makes no noise. It will not work in this location.")
            }
        }

        /** Where the golden feather points from [from]: at Percival's sack in the Goblin Village. */
        fun featherPoints(from: Location): String {
            val dx = SACK.x - from.x
            val dy = SACK.y - from.y
            val distance = max(abs(dx), abs(dy))
            if (from.z == SACK.z && distance <= 1) return "The feather points at the sacks."
            if (from.z == SACK.z && distance <= 5) return "The feather points to somewhere nearby."
            val direction = if (abs(dx) > 5 && abs(dy) > 5) {
                (if (dy < 0) "south" else "north") + (if (dx < 0) "west" else "east")
            } else if (abs(dy) > abs(dx)) {
                if (dy < 0) "south" else "north"
            } else {
                if (dx > 0) "east" else "west"
            }
            return "The feather points to the $direction."
        }

        /** Taking the Grail from its table: only once Percival is home, and only one. */
        fun takeGrail(player: Player) {
            when {
                HolyGrail.stage(player) < GIVEN_WHISTLE ->
                    sendDialogue(player, "You feel that the Grail shouldn't be moved. You must complete some task here before you are worthy.")
                hasAnItem(player, GRAIL).exists() ->
                    sendDialogue(player, "You feel that taking more than one Holy Grail might be greedy...")
                !addItem(player, GRAIL) -> sendMessage(player, "You don't have enough inventory space.")
            }
        }

        /** Opening the sack: Percival climbs out for five minutes, and talks. */
        fun openSack(player: Player) {
            if (HolyGrail.stage(player) != FINDING_PERCIVAL) {
                sendMessage(player, "I have no reason to do that.")
                return
            }
            sendMessage(player, "You hear muffled noises from the sack.")
            sendMessage(player, "You open the sack.")
            val percival = findLocalNPC(player, HolyGrail.SIR_PERCIVAL) ?: run {
                val npc = NPC.create(HolyGrail.SIR_PERCIVAL, SACK.transform(-1, -1, 0))
                npc.isWalks = false
                npc.init()
                GameWorld.Pulser.submit(object : Pulse(500) {
                    override fun pulse(): Boolean {
                        npc.clear()
                        return true
                    }
                })
                npc
            }
            DialogueLabeller.open(player, SirPercivalDialogue(), percival)
        }
    }

    override fun defineListeners() {
        // Merlin's workshop, upstairs in Camelot beside the library
        on(HolyGrail.MERLIN_DOOR, IntType.SCENERY, "open") { player, node ->
            if (HolyGrail.stage(player) > 0) handleAutowalkDoor(player, node.asScenery())
            else sendMessage(player, "The door won't open.")
            return@on true
        }

        // The whistles' room on the top floor of Draynor Manor: they are only there for someone carrying the napkin
        on(HolyGrail.WHISTLE_DOOR, IntType.SCENERY, "open") { player, node ->
            if (inInventory(player, NAPKIN) && amountInInventory(player, WHISTLE) < 2) {
                produceGroundItem(player, WHISTLE, 1, HolyGrail.WHISTLE_TABLE)
                produceGroundItem(player, WHISTLE, 1, HolyGrail.WHISTLE_TABLE)
            }
            handleAutowalkDoor(player, node.asScenery())
            return@on true
        }

        on(WHISTLE, IntType.ITEM, "blow") { player, _ ->
            blowWhistle(player)
            return@on true
        }

        on(BELL, IntType.ITEM, "ring") { player, _ ->
            val maiden = findLocalNPCs(player, intArrayOf(HolyGrail.GRAIL_MAIDEN), 6).firstOrNull()
            if (maiden != null && HolyGrail.inDyingRealm(player.location)) {
                openDialogue(player, GrailBellDialogue(), maiden)
            } else {
                sendDialogue(player, "Ting-a-ling-a-ling!")
                sendMessage(player, "Nothing happens.")
            }
            return@on true
        }

        on(FEATHER, IntType.ITEM, "blow-on") { player, _ ->
            if (HolyGrail.stage(player) != FINDING_PERCIVAL) sendMessage(player, "Nothing interesting happens.")
            else sendMessage(player, featherPoints(player.location))
            return@on true
        }

        // Percival's sack in the Goblin Village (the cache places a second copy of the object elsewhere)
        on(HolyGrail.SACKS, IntType.SCENERY, "prod") { player, _ ->
            sendDialogue(player, "You hear a muffled groan. The sack wriggles slightly.")
            return@on true
        }
        on(HolyGrail.SACKS, IntType.SCENERY, "open") { player, node ->
            if (node.location != SACK) sendMessage(player, "I have no reason to do that.")
            else openSack(player)
            return@on true
        }

        // The Grail on its table at the top of the healed castle; it stays there for the next knight
        on(GRAIL, IntType.GROUNDITEM, "take") { player, _ ->
            takeGrail(player)
            return@on true
        }
        SpellBlocks.register(TelekineticGrabSpell.SPELL_ID, Item(GRAIL))

        // People. Anyone with a life outside the quest falls back to their own dialogue.
        on(HolyGrail.KING_ARTHUR, IntType.NPC, "talk-to") { player, node ->
            if (content.quest.kingsransom.KingsRansomListeners.arthur(player, node as NPC)) return@on true // King's Ransom: its end and after
            val quest = player.questRepository.getQuest(Quests.HOLY_GRAIL)
            if (HolyGrail.stage(player) > 0 || quest.hasRequirements(player)) DialogueLabeller.open(player, KingArthurGrailDialogue(), node as NPC)
            else player.dialogueInterpreter.open(node.id, node)
            return@on true
        }
        on(HolyGrail.MERLIN, IntType.NPC, "talk-to") { player, node ->
            if (content.quest.kingsransom.KingsRansomListeners.merlin(player)) return@on true // King's Ransom: after the quest
            DialogueLabeller.open(player, MerlinGrailDialogue(), node as NPC)
            return@on true
        }
        on(KnightGrailDialogue.ALL, IntType.NPC, "talk-to") { player, node ->
            val silent = node.id == KnightGrailDialogue.BEDIVERE || node.id == KnightGrailDialogue.TRISTRAM || node.id == KnightGrailDialogue.PELLEAS
            if (HolyGrail.inProgress(player) || silent) DialogueLabeller.open(player, KnightGrailDialogue(node.id), node as NPC)
            else player.dialogueInterpreter.open(node.id, node)
            return@on true
        }
        on(HolyGrail.HIGH_PRIEST, IntType.NPC, "talk-to") { player, node ->
            val asking = HolyGrail.stage(player) in SPOKEN_MERLIN..FAILED_TITAN && SILVER_POTS.none { inInventory(player, it) }
            if (asking) DialogueLabeller.open(player, HighPriestGrailDialogue(), node as NPC)
            else player.dialogueInterpreter.open(node.id, node)
            return@on true
        }
        on(HolyGrail.GALAHAD, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, GalahadDialogue(), node as NPC)
            return@on true
        }
        on(HolyGrail.FISHERMAN, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, GrailFishermanDialogue(), node as NPC)
            return@on true
        }
        on(HolyGrail.FISHER_KING, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, FisherKingDialogue(), node as NPC)
            return@on true
        }
        on(HolyGrail.SIR_PERCIVAL, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, SirPercivalDialogue(), node as NPC)
            return@on true
        }
        on(HolyGrail.KING_PERCIVAL, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, KingPercivalDialogue(), node as NPC)
            return@on true
        }
        on(HolyGrail.TITAN, IntType.NPC, "talk-to") { player, node ->
            openDialogue(player, TitanDialogue(), node as NPC)
            return@on true
        }
        on(HolyGrail.GRAIL_MAIDEN, IntType.NPC, "talk-to") { player, node ->
            sendNPCDialogue(player, node.id, "Welcome to the Grail castle.", FacialExpression.HAPPY)
            return@on true
        }
        on(HolyGrail.UNHAPPY_PEASANT, IntType.NPC, "talk-to") { player, node ->
            sendNPCDialogue(player, node.id, "Woe is me! Our crops are all failing... how shall I feed myself this winter?", FacialExpression.SAD)
            return@on true
        }
        on(HolyGrail.HAPPY_PEASANT, IntType.NPC, "talk-to") { player, node ->
            sendNPCDialogue(player, node.id, "Oh happy day! Suddenly our crops are growing again! It'll be a bumper harvest this year!", FacialExpression.HAPPY)
            return@on true
        }
    }
}

/** Ringing the bell within earshot of a Grail maiden, in the dying land. */
class GrailBellDialogue : DialogueLabeller() {
    override fun addConversation() {
        line("Ting-a-ling-a-ling!")
        npc(FacialExpression.THINKING, "Welcome to the Grail castle. You should come inside, it's cold out here.")
        exec { player, _ -> teleport(player, HolyGrail.INSIDE_CASTLE) }
        line("Somehow you are now inside the castle.")
    }
}

/**
 * The Black Knight Titan stands on the one-tile bridge into the realm and does not leave it. A blow that would kill
 * him only does so from someone wielding Excalibur; otherwise he is whole again. Beating him puts you on the far
 * side of him, whichever way you were going.
 */
class BlackKnightTitanBehavior : NPCBehavior(HolyGrail.TITAN) {
    private val SOLID_TILE = 0x200000

    override fun onCreation(self: NPC) = pin(self)
    override fun onRespawn(self: NPC) = pin(self)

    private fun pin(self: NPC) {
        self.isWalks = false
        self.isNeverWalks = true
    }

    /**
     * The bridge's middle tile is solid ground in this map (flag 0x200000), and a melee swing needs a clear step onto
     * its target's tile: nobody could hit him. The tile is opened while he stands on it; [TitanBridgeZone] still
     * keeps players off it.
     */
    override fun tick(self: NPC): Boolean {
        if (self.location == TITAN_TILE && RegionManager.getClippingFlag(TITAN_TILE) and SOLID_TILE != 0) {
            RegionManager.removeClippingFlag(TITAN_TILE, false, SOLID_TILE)
        }
        return true
    }

    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        val player = attacker as? Player ?: return
        val damage = max(state.estimatedHit, 0) + max(state.secondaryHit, 0)
        if (damage < self.skills.lifepoints || inEquipment(player, EXCALIBUR)) return
        state.estimatedHit = 0
        if (state.secondaryHit > 0) state.secondaryHit = 0
        self.fullRestore()
        player.properties.combatPulse.stop()
        if (HolyGrail.stage(player) == SPOKEN_CRONE) HolyGrail.setStage(player, FAILED_TITAN)
        sendMessage(player, "Maybe you need something more to beat the titan?")
        runTask(player, 0) { openDialogue(player, TitanInvincibleDialogue(), self) }
    }

    override fun onDeathStarted(self: NPC, killer: Entity) {
        val player = killer as? Player ?: return
        if (!inEquipment(player, EXCALIBUR) || !player.location.withinDistance(TITAN_TILE, 11)) return
        sendMessage(player, "Well done! You have defeated the Black Knight Titan!")
        teleport(player, TITAN_TILE.transform(if (player.location.x > TITAN_TILE.x) -1 else 1, 0, 0))
    }
}

/** Nobody walks through the titan: his tile on the bridge is closed to players, and only beating him crosses it. */
@Initializable
class TitanBridgeZone : MapZone("Fisher Realm bridge", true), Plugin<Any?> {
    override fun newInstance(arg: Any?): Plugin<Any?> {
        ZoneBuilder.configure(this)
        return this
    }

    override fun configure() {
        register(ZoneBorders(2789, 4721, 2793, 4723))
    }

    override fun move(e: Entity, from: Location, to: Location): Boolean = !(e is Player && to == TITAN_TILE)

    override fun fireEvent(identifier: String?, vararg args: Any?): Any? = null
}
