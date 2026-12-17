package content.quest.taleofthemuspah

import content.data.skill.SkillingTool
import content.interfaces.ExperienceInterface
import content.quest.taleofthemuspah.TaleOfTheMuspah.Companion as Q
import core.api.*
import core.game.dialogue.ChatAnim
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.MovementPulse
import core.game.node.entity.impl.PulseType
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.map.path.Pathfinder
import core.game.world.map.zone.ZoneBorders
import org.rs09.consts.Items

/**
 * The Tale of the Muspah's clicks: the caves ([MuspahCave]), the desert statue, the canoe and the caverns under the
 * ritual site, where Jhallan follows the player to a resting place.
 *
 * The caverns (575 square 11425) are the world's own, so Jhallan there is one NPC per player who has reached him,
 * spawned on the way in and gone on the way out. Which room he will sleep in is the 2009 wiki's ("the southern end of
 * the furthest-west cave"); the reason each other place is refused (tunnel, warm, light, jellies, streams: the
 * transcript's five refusals) is ours, read off the rooms' shapes, as no source maps them.
 */
class MuspahListeners : InteractionListener, StartupListener {

    override fun startup() {
        addScenery(MuspahIds.SAND_PILE, MuspahIds.SAND_PILE_AT, 1, 10)
        addScenery(MuspahIds.FALLEN_LOG, MuspahIds.FALLEN_LOG_AT, 1, 10)
    }

    override fun defineListeners() {
        // ---- the caves ----
        on(MuspahIds.CAVE_OPENING, IntType.SCENERY, "enter") { player, _ -> MuspahCave.enter(player); true }
        on(MuspahIds.LEAVE_CAVE, IntType.SCENERY, "leave-cave") { player, _ -> MuspahCave.leave(player); true }
        on(intArrayOf(MuspahIds.INNER_OPENING_SOUTH, MuspahIds.INNER_OPENING_NORTH), IntType.SCENERY, "enter") { player, node -> MuspahCave.opening(player, node as Scenery); true }
        on((MuspahIds.FLAT_ROCK_FIRST..MuspahIds.FLAT_ROCK_LAST).toList().toIntArray(), IntType.SCENERY, "jump") { player, node -> MuspahCave.jump(player, node as Scenery); true }
        on(MuspahIds.DRIFTWOOD_PILE, IntType.SCENERY, "take") { player, _ -> MuspahCave.takeDriftwood(player); true }
        on(MuspahIds.DRIFTWOOD, IntType.ITEM, "make-fireraft") { player, _ -> MuspahCave.makeRaft(player); true }
        onUseWith(IntType.ITEM, Items.KNIFE_946, MuspahIds.DRIFTWOOD) { player, _, _ -> MuspahCave.makeRaft(player); true }
        on(MuspahIds.FIRE_RAFT_ITEM, IntType.ITEM, "launch") { player, _ -> MuspahCave.launch(player); true }
        on(intArrayOf(MuspahIds.MOUND_EAST, MuspahIds.MOUND_WEST, MuspahIds.MOUND_SOUTH), IntType.SCENERY, "block-stream") { player, node -> MuspahCave.blockStream(player, node as Scenery); true }
        on(MuspahIds.BLOCKED_STREAM, IntType.SCENERY, "unblock-stream") { player, node -> MuspahCave.unblockStream(player, node as Scenery); true }
        on(MuspahIds.SAPPHIRE_ROCKS, IntType.SCENERY, "mine") { player, node -> MuspahCave.mine(player, node as Scenery); true }
        on(MuspahIds.BRIDGE_A, IntType.SCENERY, "cross") { player, _ -> MuspahCave.crossBridge(player, false); true }
        on(MuspahIds.BRIDGE_B, IntType.SCENERY, "cross") { player, _ -> MuspahCave.crossBridge(player, true); true }
        on(MuspahIds.ICE_BLOCK_LOOK, IntType.SCENERY, "look-at") { player, _ -> MuspahCave.lookAtIce(player); true }
        on(MuspahIds.ICE_BLOCK_BORE, IntType.SCENERY, "bore-sapphires") { player, _ -> MuspahCave.bore(player); true }
        onUseWith(IntType.SCENERY, Items.SAPPHIRE_1607, MuspahIds.ICE_BLOCK_BORE) { player, _, _ -> MuspahCave.bore(player); true }
        on(MuspahIds.ICE_BLOCK_ENCHANT, IntType.SCENERY, "enchant-sapphires") { player, _ -> MuspahCave.enchant(player); true }

        // ---- the people ----
        on(intArrayOf(MuspahIds.ERJOLF, MuspahIds.ERJOLF_COAST), IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, ErjolfDialogue(), node as NPC); true }
        on(MuspahIds.NATURAL_HISTORIAN, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, NaturalHistorianDialogue(), node as NPC); true }
        on(intArrayOf(MuspahIds.ALI_THE_WISE, MuspahIds.ALI_THE_WISE_NARDAH), IntType.NPC, "talk-to") { player, node ->
            val npc = node as NPC
            // The Curse of Arrav and The Temple at Senntisten have their own words for Ali first
            if (content.quest.curseofarrav.CurseOfArrav.talk(player, npc)) return@on true
            if (content.quest.templeatsenntisten.TempleAtSenntisten.talk(player, npc)) return@on true
            DialogueLabeller.open(player, AliTheWiseDialogue(), npc); true
        }
        on(MuspahIds.MUSPAH, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, MuspahDialogue(), node as NPC); true }
        on(MuspahIds.JHALLAN_LARGE, IntType.NPC, "talk-to") { player, node ->
            val npc = node as NPC
            DialogueLabeller.open(player, if (inCaverns(npc.location)) JhallanSiteDialogue() else MuspahDialogue(), npc); true
        }
        on(MuspahIds.JHALLAN, IntType.NPC, "talk-to") { player, node -> DialogueLabeller.open(player, JhallanSiteDialogue(), node as NPC); true }
        on(MuspahIds.JHALLAN_BORE, IntType.NPC, "bore-sapphires") { player, node -> MuspahCave.bore(player, node as NPC); true }
        on(MuspahIds.JHALLAN_ENCHANT, IntType.NPC, "enchant-sapphires") { player, node ->
            if (MuspahCave.payForEnchant(player)) DialogueLabeller.open(player, JhallanTailDialogue(), node as NPC)
            true
        }

        // ---- the desert statue ----
        on(intArrayOf(MuspahIds.SAND_PILE, MuspahIds.SAND_PILE_DIG), IntType.SCENERY, "dig-sand") { player, _ -> digStatue(player); true }
        onUseWith(IntType.SCENERY, Items.SPADE_952, MuspahIds.SAND_PILE, MuspahIds.SAND_PILE_DIG) { player, _, _ -> digStatue(player); true }

        // ---- the canoe and the caverns ----
        on(intArrayOf(MuspahIds.FALLEN_LOG, MuspahIds.FALLEN_LOG_CARVE), IntType.SCENERY, "make-canoe") { player, _ -> makeCanoe(player); true }
        on(intArrayOf(MuspahIds.FALLEN_LOG, MuspahIds.CANOE_THERE), IntType.SCENERY, "travel") { player, _ -> canoe(player, true); true }
        on(MuspahIds.CANOE_BACK, IntType.SCENERY, "travel") { player, _ -> canoe(player, false); true }
        on(MuspahIds.CAVERN, IntType.SCENERY, "enter") { player, _ -> enterCaverns(player); true }
        on(MuspahIds.CAVERN_EXIT, IntType.SCENERY, "exit") { player, _ -> leaveCaverns(player); true }
    }

    companion object {
        val CAVE_MOUTH: Location = Location.create(2737, 3729, 0)
        val RITUAL_COAST: Location = Location.create(2855, 3933, 0)
        val LOG_COAST: Location = Location.create(2693, 3791, 0)
        val CAVERN_MOUTH: Location = Location.create(2865, 3925, 0)
        val CAVERN_ARRIVE: Location = Location.create(2843, 10363, 0)
        val JHALLAN_WAITS: Location = Location.create(2850, 10346, 0)
        val CAVERNS = ZoneBorders(2816, 10304, 2879, 10367)
        const val ATTR_JHALLAN = "muspah:jhallan"
        const val ATTR_FOLLOWING = "muspah:following"
        const val ATTR_REST = "/save:muspah:rest"   // where he lies, packed x shl 16 or y
        private const val LOGOUT = "muspah-jhallan"

        fun inCaverns(at: Location) = CAVERNS.insideBorder(at)

        /** The caverns' rooms, each with why Jhallan will not sleep there; anywhere else is a tunnel. */
        private val ROOMS = listOf(
            ZoneBorders(2817, 10304, 2823, 10312) to "suitable",  // the southern end of the furthest-west cave
            ZoneBorders(2817, 10336, 2823, 10344) to "light",
            ZoneBorders(2839, 10355, 2848, 10366) to "light",     // under the way in
            ZoneBorders(2840, 10343, 2864, 10351) to "warm",      // the centre, under the ritual stone
            ZoneBorders(2824, 10313, 2834, 10327) to "warm",
            ZoneBorders(2823, 10353, 2835, 10360) to "jellies",
            ZoneBorders(2831, 10334, 2843, 10344) to "jellies",
            ZoneBorders(2839, 10313, 2851, 10327) to "jellies",
            ZoneBorders(2872, 10340, 2879, 10351) to "streams",
            ZoneBorders(2859, 10329, 2876, 10340) to "streams",
            ZoneBorders(2857, 10304, 2871, 10312) to "streams",
        )

        fun verdict(at: Location): String = ROOMS.firstOrNull { it.first.insideBorder(at) }?.second ?: "tunnel"

        fun jhallan(player: Player): NPC? = getAttribute<NPC?>(player, ATTR_JHALLAN, null)?.takeIf { it.isActive }
        fun following(player: Player) = getAttribute(player, ATTR_FOLLOWING, false)

        fun spotVerdict(player: Player): String = verdict(jhallan(player)?.location ?: player.location)

        fun follow(player: Player, npc: NPC) {
            setAttribute(player, ATTR_FOLLOWING, true)
            npc.transform(MuspahIds.JHALLAN)
            npc.pulseManager.run(object : MovementPulse(npc, player, Pathfinder.DUMB) {
                override fun pulse(): Boolean { face(npc, player); return false }
            }, PulseType.STANDARD)
        }

        fun unfollow(player: Player, npc: NPC) {
            setAttribute(player, ATTR_FOLLOWING, false)
            npc.pulseManager.clear(PulseType.STANDARD)
            npc.walkingQueue.reset()
            npc.transform(MuspahIds.JHALLAN_LARGE)
        }

        /** He lies down where he stands: the sapphires go in next. */
        fun settle(player: Player, npc: NPC) {
            unfollow(player, npc)
            npc.transform(MuspahIds.JHALLAN_BORE)
            setAttribute(player, ATTR_REST, (npc.location.x shl 16) or npc.location.y)
            Q.setStage(player, Q.RESTING)
        }

        /** The gems are enchanted and the ice closes over him. */
        fun hibernate(player: Player, npc: NPC) {
            visualize(player, 719, 114)
            val at = npc.location
            npc.clear()
            removeAttribute(player, ATTR_JHALLAN)
            clearLogoutListener(player, LOGOUT)
            val ice = addScenery(MuspahIds.ICE_BLOCK_MELT + 1, at, 0, 10)
            runWorldTask(10) { if (ice.isActive) removeScenery(ice) }
            Q.setStage(player, Q.HIBERNATING)
        }

        /** Where Jhallan is led to: the far west cave's south end. */
        private val QUIET = Location.create(2820, 10306, 0)

        /** The quest helper's next move in finding Jhallan his place: ask him along, lead him there, ask whether it will do. */
        fun restMove(player: Player): Map<String, Any>? {
            if (!inCaverns(player.location)) return null
            val jhallan = jhallan(player) ?: return null
            fun tile(name: String, l: Location) = mapOf("name" to name, "x" to l.x, "y" to l.y, "z" to l.z)
            fun talk(answer: String) = mapOf("action" to mapOf("option" to "Talk-to"), "target" to tile("Jhallan", jhallan.location), "dialogue" to listOf(answer))
            return when {
                !following(player) -> talk("Yes, follow me. We'll find somewhere you can rest.")
                spotVerdict(player) == "suitable" -> talk("Is this spot peaceful enough for you?")
                player.location != QUIET -> mapOf("action" to mapOf("travel" to true), "target" to tile("the quiet cave", QUIET) + ("exact" to true))
                else -> mapOf("action" to mapOf("wait" to 5), "target" to tile("the quiet cave", QUIET))
            }
        }

        fun historianLamp(player: Player) {
            setAttribute(player, "caller") { skill: Int, p: Player ->
                when {
                    getAttribute(p, "/save:muspah:lamp", false) -> {}
                    getStatLevel(p, skill) < 10 -> sendMessage(p, "You need at least level 10 in that skill to use this lamp.")
                    else -> {
                        rewardXP(p, skill, 200.0)
                        setAttribute(p, "/save:muspah:lamp", true)
                        sendMessage(p, "The lamp's light fills you with knowledge.")
                    }
                }
            }
            openInterface(player, ExperienceInterface.COMPONENT_ID)
        }

        fun digStatue(player: Player) {
            if (Q.stage(player) != Q.DESCRIBED) { sendMessage(player, "There's nothing of interest in the sand."); return }
            if (!inInventory(player, Items.SPADE_952)) { sendMessage(player, "You need a spade to dig the sand away."); return }
            lock(player, 4)
            animate(player, 830)
            runTask(player, 3) {
                Q.setStage(player, Q.STATUE)
                val ali = findLocalNPC(player, MuspahIds.ALI_THE_WISE)
                if (ali != null) DialogueLabeller.open(player, AliArrivesDialogue(), ali)
            }
        }

        fun makeCanoe(player: Player) {
            if (Q.stage(player) < Q.CANOE_SHOWN) { sendMessage(player, "You have no reason to make a canoe here."); return }
            if (Q.stage(player) >= Q.CANOE_MADE) return
            val axe = SkillingTool.getHatchet(player)
            if (axe == null) { sendMessage(player, "You need a hatchet to carve a canoe."); return }
            DialogueLabeller.open(player, CarveCanoeDialogue(axe.animation.id), findLocalNPC(player, MuspahIds.ERJOLF_COAST) ?: NPC(MuspahIds.ERJOLF_COAST))
        }

        fun canoe(player: Player, toSite: Boolean) {
            if (Q.stage(player) < Q.CANOE_MADE) return
            lock(player, 3)
            if (toSite && Q.stage(player) < Q.UNDER_SITE) Q.setStage(player, Q.UNDER_SITE)
            teleport(player, if (toSite) RITUAL_COAST else LOG_COAST)
            sendMessage(player, "You paddle the canoe along the coast.")
        }

        fun enterCaverns(player: Player) {
            teleport(player, CAVERN_ARRIVE)
            val stage = Q.stage(player)
            if (stage !in Q.UNDER_SITE until Q.HIBERNATING || jhallan(player) != null) return
            val rest = getAttribute(player, ATTR_REST, 0)
            val at = if (stage == Q.RESTING && rest != 0) Location.create(rest shr 16, rest and 0xffff, 0) else JHALLAN_WAITS
            val id = when {
                stage < Q.RESTING -> MuspahIds.JHALLAN_LARGE
                getAttribute(player, "/save:muspah:jhallan-bored", false) -> MuspahIds.JHALLAN_ENCHANT
                else -> MuspahIds.JHALLAN_BORE
            }
            val npc = NPC.create(id, at)
            npc.isRespawn = false
            npc.isWalks = false
            npc.isNeverWalks = true
            npc.init()
            setAttribute(player, ATTR_JHALLAN, npc)
            setAttribute(player, ATTR_FOLLOWING, false)
            registerLogoutListener(player, LOGOUT) { p -> jhallan(p)?.clear(); removeAttribute(p, ATTR_JHALLAN) }
        }

        fun leaveCaverns(player: Player) {
            jhallan(player)?.clear()
            removeAttribute(player, ATTR_JHALLAN)
            setAttribute(player, ATTR_FOLLOWING, false)
            clearLogoutListener(player, LOGOUT)
            teleport(player, CAVERN_MOUTH)
        }
    }
}

/** As the statue comes out of the sand, Ali the Wise appears. */
class AliArrivesDialogue : DialogueLabeller() {
    override fun addConversation() {
        npc("So that's where it is...and to think I've been searching far and wide.")
        player(ChatAnim.ASKING, "Oh, hello. Have you been looking for this statue, too?")
        npc("Come and speak to me when you have a moment and we'll discuss it more.")
    }
}

/** The player carves the fallen log into a canoe. */
class CarveCanoeDialogue(private val axeAnim: Int) : DialogueLabeller() {
    override fun addConversation() {
        player("Here I go again, making boats.")
        player("I better not set fire to this one though.")
        exec { player, _ ->
            lock(player, 4)
            animate(player, axeAnim)
            runTask(player, 4) {
                Q.setStage(player, Q.CANOE_MADE)
                sendMessage(player, "You carve the log into a canoe.")
            }
        }
    }
}

/** The ice melts from the creature; Erjolf comes for his trophy and runs. */
class AwakeningScene : DialogueLabeller() {
    override fun addConversation() {
        npc(ChatAnim.HAPPY, "You've done it! You've really done it! Thank you so much! Wait there, I'm coming across to you.")
        exec { player, _ -> MuspahCave.erjolfCrosses(player) }
        npc(ChatAnim.HAPPY, "Finally I can get my trophy! Just think of the respect I'll get now!")
        exec { player, _ -> MuspahCave.erjolfCuts(player) }
        npc(ChatAnim.SCARED, "It's...it's alive!")
        npc(ChatAnim.SCARED, "Er...I think it's time for my dinner. I really should go.")
        player(ChatAnim.ASKING, "Wait, come back! What about your trophy?")
        exec { player, _ -> MuspahCave.erjolfFlees(player) }
        player("He's young; I suppose I should have expected him to run at the first sign of trouble.")
    }
}
