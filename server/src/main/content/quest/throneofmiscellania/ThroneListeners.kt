package content.quest.throneofmiscellania

import content.quest.throneofmiscellania.ThroneOfMiscellania.Companion as Q
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.event.ButtonClickEvent
import core.game.event.EventHook
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.emote.Emotes
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.system.task.Pulse
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBuilder
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery as Obj

/**
 * Throne of Miscellania's interactions: who answers on the islands, the throne room doors, the giant pen, gifts and
 * emotes for the heirs, raking the castle's herb and flax garden for Gardener Gunnhild, and the kingdom's days caught
 * up whenever the regent is on the islands. Nothing else registers these (dump.json; q-royal reaches
 * the same people through its own zone and hands back when it has nothing to say).
 */
class ThroneListeners : InteractionListener, LoginListener, StartupListener {
    companion object {
        val ISLANDERS = intArrayOf(NPCs.LUMBERJACK_LEIF_1395, NPCs.MINER_MAGNUS_1396, NPCs.FISHERMAN_FRODI_1397, NPCs.GARDENER_GUNNHILD_1398)
        val HEIRS = intArrayOf(NPCs.PRINCE_BRAND_1371, NPCs.PRINCESS_ASTRID_1372)
        /** The herb garden (varbit 2139) and the flax beside it (2138), multilocs 15084 and 15079 over 15080-15083 and 15075-15078. */
        val GARDEN = intArrayOf(15079, 15084, 15075, 15076, 15077, 15078, 15080, 15081, 15082, 15083)
        const val RAKE_ANIM = 2273
        const val REGROW_TICKS = 100

        fun gardenVarbit(id: Int) = if (id == 15079 || id in 15075..15078) 2138 else 2139
    }

    /** The two islands: the kingdom's days are run while the regent is here, and the 30-day clock starts again. */
    object Islands : MapZone("miscellania kingdom", true) {
        override fun configure() {
            register(Q.MISCELLANIA)
            register(Q.ETCETERIA)
        }

        override fun enter(e: Entity?): Boolean {
            (e as? Player)?.let { MiscKingdom.visited(it) }
            return super.enter(e)
        }
    }

    /** Emotes in the heirs' rooms. */
    object EmoteHook : EventHook<ButtonClickEvent> {
        override fun process(entity: Entity, event: ButtonClickEvent) {
            if (event.iface != 464) return
            val player = entity as? Player ?: return
            val emote = Emotes.forId(event.buttonId) ?: return
            if (Q.stage(player) < Q.STARTED && !Q.CASTLE_UPSTAIRS.insideBorder(player)) return
            Courtship.emoted(player, emote)
        }
    }

    override fun startup() {
        ZoneBuilder.configure(Islands)
    }

    override fun login(player: Player) {
        player.hook(Event.ResourceProduced, MiscKingdom.Gathered)
        player.hook(Event.NPCKilled, MiscKingdom.Killed)
        player.hook(Event.ButtonClicked, EmoteHook)
        if (Q.MISCELLANIA.insideBorder(player) || Q.ETCETERIA.insideBorder(player)) MiscKingdom.visited(player)
    }

    override fun defineListeners() {
        on(NPCs.KING_VARGAS_1373, IntType.NPC, "talk-to") { player, node -> talk(player, node as NPC, VargasDialogue()) }
        on(NPCs.QUEEN_SIGRID_1359, IntType.NPC, "talk-to") { player, node -> talk(player, node as NPC, SigridDialogue()) }
        on(NPCs.ADVISOR_GHRIM_1375, IntType.NPC, "talk-to") { player, node -> talk(player, node as NPC, GhrimDialogue()) }
        on(NPCs.GUARD_1374, IntType.NPC, "talk-to") { player, node -> talk(player, node as NPC, ThroneGuardDialogue()) }
        on(ISLANDERS, IntType.NPC, "talk-to") { player, node -> talk(player, node as NPC, IslanderDialogue()) }
        on(NPCs.DERRIK_1376, IntType.NPC, "talk-to") { player, node ->
            val wantsNib = Q.stage(player) == Q.PEN && !inInventory(player, Items.GIANT_NIB_3897) && !inInventory(player, Items.GIANT_PEN_3898)
            if (wantsNib) talk(player, node as NPC, DerrikNibDialogue())
            else player.dialogueInterpreter.open(NPCs.DERRIK_1376, node)
            return@on true
        }

        // the throne room: the guard lets a hero through once; anyone inside may leave
        on(Obj.THRONE_ROOM_DOOR_4672, IntType.SCENERY, "open") { player, node ->
            val inside = player.location.x < node.location.x
            if (inside || getAttribute(player, Q.ATTR_ENTERED, false) || Q.stage(player) > 0) {
                handleAutowalkDoor(player, node as Scenery)
            } else {
                val guard = findLocalNPC(player, NPCs.GUARD_1374)
                if (guard != null) DialogueLabeller.open(player, ThroneGuardDialogue(), guard)
            }
            return@on true
        }

        onUseWith(IntType.ITEM, Items.GIANT_NIB_3897, *Q.LOGS) { player, used, with ->
            if (removeItem(player, used.asItem()) && removeItem(player, with.asItem())) {
                addItemOrDrop(player, Items.GIANT_PEN_3898)
                sendMessage(player, "You place the nib on the end of the log to make a crude pen.")
            }
            return@onUseWith true
        }

        on(intArrayOf(Items.AWFUL_ANTHEM_3894, Items.GOOD_ANTHEM_3895), IntType.ITEM, "drop") { player, node ->
            if (removeItem(player, node.asItem())) sendMessage(player, "The anthem is caught by a gust of wind and flies out of sight.")
            return@on true
        }

        onUseAnyWith(IntType.NPC, *HEIRS) { player, used, with ->
            Courtship.gift(player, with as NPC, used.id)
            return@onUseAnyWith true
        }

        on(GARDEN, IntType.SCENERY, "rake") { player, node -> rake(player, node as Scenery); return@on true }
        // the 2009 patches have no options in the cache: the rake is used on them
        onUseWith(IntType.SCENERY, Items.RAKE_5341, *GARDEN) { player, _, with -> rake(player, with as Scenery); return@onUseWith true }
    }

    private fun talk(player: Player, npc: NPC, dialogue: DialogueLabeller): Boolean {
        if (content.quest.royaltrouble.RoyalTrouble.answer(player, npc)) return true // Royal Trouble first, for everyone it shares with this quest
        DialogueLabeller.open(player, dialogue, npc)
        return true
    }

    /**
     * Raking the castle garden: before the quest Gunnhild sends the player away; while helping, each weed raked wins a
     * little approval (2009: 1% for 1.285 weeds, so one point of 127 a weed) and the weeds are the player's. The patch
     * is clear after three rakes and weedy again a minute later.
     */
    private fun rake(player: Player, obj: Scenery) {
        if (Q.stage(player) < Q.STARTED) {
            sendNPCDialogue(player, NPCs.GARDENER_GUNNHILD_1398, "Hey! These are the King's patches. You'll need his approval to make use of them.", ChatAnim.ANGRY)
            return
        }
        if (!inInventory(player, Items.RAKE_5341)) {
            sendMessage(player, "You need a rake to weed a farming patch.")
            return
        }
        val varbit = gardenVarbit(obj.id)
        if (getVarbit(player, varbit) >= 3) {
            sendMessage(player, "This patch doesn't need weeding right now.")
            return
        }
        if (MiscKingdom.full(player)) {
            MiscKingdom.dontTrouble(player, NPCs.GARDENER_GUNNHILD_1398)
            return
        }
        submitIndividualPulse(player, object : Pulse(5) {
            override fun pulse(): Boolean {
                animate(player, RAKE_ANIM)
                val state = getVarbit(player, varbit) + 1
                setVarbit(player, varbit, state)
                addItem(player, Items.WEEDS_6055)
                rewardXP(player, Skills.FARMING, 4.0)
                MiscKingdom.thank(player, NPCs.GARDENER_GUNNHILD_1398)
                if (state >= 3) {
                    resetAnimator(player)
                    // academy: on the world's clock, not the player's: their next click must not cancel the regrowth
                    core.game.world.GameWorld.Pulser.submit(object : Pulse(REGROW_TICKS) { override fun pulse(): Boolean { setVarbit(player, varbit, 0); return true } })
                    return true
                }
                if (MiscKingdom.full(player)) {
                    resetAnimator(player)
                    MiscKingdom.dontTrouble(player, NPCs.GARDENER_GUNNHILD_1398)
                    return true
                }
                return false
            }
        })
        animate(player, RAKE_ANIM)
    }
}
