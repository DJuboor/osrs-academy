package content.minigame.troublebrewing

import content.minigame.troublebrewing.TroubleBrewing.Team
import core.api.*
import core.game.container.impl.EquipmentContainer
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.InterfaceListener
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.world.map.Location
import core.game.world.repository.Repository
import core.game.world.update.flag.context.Animation
import kotlin.random.Random

/** Every click in Trouble Brewing: the recruiters and Jimmy, the still's parts, the island's gathering, the exits. */
class TroubleBrewingListeners : InteractionListener, InterfaceListener {
    private val hoppers = (TroubleBrewing.HOPPER_RED until TroubleBrewing.HOPPER_RED + 8).toList() + (TroubleBrewing.HOPPER_BLUE until TroubleBrewing.HOPPER_BLUE + 8)
    private val burnables = ((TroubleBrewing.PIPES_RED until TroubleBrewing.PIPES_RED + 8).toList() + (TroubleBrewing.PIPES_BLUE until TroubleBrewing.PIPES_BLUE + 8) +
        (TroubleBrewing.BRIDGE_RED until TroubleBrewing.BRIDGE_RED + 8) + (TroubleBrewing.BRIDGE_BLUE until TroubleBrewing.BRIDGE_BLUE + 8) +
        (15948..15956) + listOf(TroubleBrewing.SCRAPEY_TREE, TroubleBrewing.SCRAPEY_STUMP)).toIntArray()
    private val trees = ((15948..15956).toList() + TroubleBrewing.SCRAPEY_TREE).toIntArray()
    private val crates = intArrayOf(TroubleBrewing.CRATE_RED, TroubleBrewing.CRATE_BLUE)
    private val monkeyItems = (8942..8948).toList().toIntArray()

    override fun defineListeners() {
        // ---- people ----
        on(intArrayOf(TroubleBrewing.SAN_FAN, TroubleBrewing.FANCY_DAN), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, RecruiterDialogue(team(node.id)), node as NPC); true
        }
        on(intArrayOf(TroubleBrewing.SAN_FAN, TroubleBrewing.FANCY_DAN), IntType.NPC, "join-crew") { player, node ->
            DialogueLabeller.open(player, RecruiterDialogue(team(node.id), quick = true), node as NPC); true
        }
        on(TroubleBrewing.HONEST_JIMMY, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, HonestJimmyDialogue(), node as NPC); true
        }
        on(TroubleBrewing.HONEST_JIMMY, IntType.NPC, "join-team") { player, node ->
            if (TroubleBrewing.refusal(player, null) == null) TroubleBrewing.join(player, TroubleBrewing.smallerTeam())
            else DialogueLabeller.open(player, HonestJimmyDialogue(joinTeam = true), node as NPC)
            true
        }
        on(TroubleBrewing.WILD_MONKEY, IntType.NPC, "catch") { player, node -> TroubleBrewing.catchMonkey(player, node as NPC) }

        // ---- the lobby ----
        on(TroubleBrewing.DEPOSIT_BOX, IntType.SCENERY, "deposit") { player, _ -> openDepositBox(player); true }
        on(TroubleBrewing.WAITING_DOOR, IntType.SCENERY, "open") { player, _ ->
            val team = TroubleBrewing.waitingTeamOf(player)
            if (team == null) sendMessage(player, "Talk to Fancy Dan, San Fan or Honest Jimmy to join a crew.")
            else { TroubleBrewing.leave(player, toLobby = false); teleport(player, team.roomDoorOut); sendMessage(player, "You leave ${team.title}.") }
            true
        }
        on(TroubleBrewing.EXIT_PORTAL, IntType.SCENERY, "exit") { player, _ ->
            if (TroubleBrewing.teamOf(player) != null) { TroubleBrewing.leave(player); sendMessage(player, "You leave the game. Anything you were holding stays behind.") }
            else teleport(player, TroubleBrewing.LOBBY)
            true
        }
        on(TroubleBrewing.LADDERS_UP, IntType.SCENERY, "climb-up") { player, node -> climb(player, node.location, 2); true }
        on(TroubleBrewing.LADDERS_DOWN, IntType.SCENERY, "climb-down") { player, node -> climb(player, node.location, 0); true }
        on(TroubleBrewing.STEPPING_LOG, IntType.SCENERY, "jump-to") { player, node ->
            lock(player, 2)
            player.animate(Animation(769))
            runTask(player, 1) { teleport(player, node.location) }
            true
        }

        // ---- the still ----
        onUseAnyWith(IntType.SCENERY, *hoppers.toIntArray()) { player, used, with -> TroubleBrewing.useOnHopper(player, used.id, with as Scenery) }
        onUseAnyWith(IntType.SCENERY, *TroubleBrewing.BOILERS) { player, used, with -> TroubleBrewing.useOnBoiler(player, used.id, with as Scenery) }
        onUseAnyWith(IntType.SCENERY, *burnables) { player, used, with -> TroubleBrewing.useOnFacility(player, used.id, with as Scenery) }
        onUseAnyWith(IntType.SCENERY, *TroubleBrewing.WATER_PUMPS) { player, used, with -> TroubleBrewing.usePump(player, used.id, with as Scenery) }
        onUseAnyWith(IntType.SCENERY, TroubleBrewing.KETTLE) { player, used, _ -> TroubleBrewing.useOnKettle(player, used.id) }
        on(TroubleBrewing.LOG_STORE, IntType.SCENERY, "take-log") { player, _ -> TroubleBrewing.takeLog(player) }
        onUseAnyWith(IntType.SCENERY, TroubleBrewing.LOG_STORE) { player, used, _ -> TroubleBrewing.useOnLogStore(player, used.id) }
        on(TroubleBrewing.TOOL_BENCH, IntType.SCENERY, "take-tool") { player, _ ->
            if (TroubleBrewing.teamOf(player) == null) sendMessage(player, "You need to be on one of the crews to do that.") else openDialogue(player, ToolBenchDialogue())
            true
        }
        onUseAnyWith(IntType.SCENERY, TroubleBrewing.TOOL_BENCH) { player, used, _ -> TroubleBrewing.useOnToolBench(player, used.id) }
        onUseWith(IntType.SCENERY, TroubleBrewing.LOGS, TroubleBrewing.CRAFT_BENCH) { player, _, _ ->
            if (TroubleBrewing.teamOf(player) == null) sendMessage(player, "You need to be on one of the crews to do that.") else openInterface(player, TroubleBrewing.WORKBENCH)
            true
        }
        on(TroubleBrewing.STEAM_PUMP, IntType.SCENERY, "pump") { player, _ -> TroubleBrewing.pumpSteam(player) }
        on(TroubleBrewing.STEAM_PUMP, IntType.SCENERY, "vent") { player, _ -> TroubleBrewing.vent(player) }
        on(TroubleBrewing.CONVEYOR_RUM, IntType.SCENERY, "take-rum") { player, _ -> TroubleBrewing.takeRum(player) }
        onUseAnyWith(IntType.SCENERY, *crates) { player, used, with -> TroubleBrewing.packRum(player, used.id, with as Scenery) }

        // ---- the island ----
        onUseWith(IntType.SCENERY, TroubleBrewing.BUCKET, TroubleBrewing.WATERING_HOLE) { player, used, _ -> TroubleBrewing.useOnWateringHole(player, used.id) }
        on(trees, IntType.SCENERY, "cut-down") { player, node -> TroubleBrewing.cutTree(player, node as Scenery) }
        onUseWith(IntType.SCENERY, TroubleBrewing.RAT_MEAT, TroubleBrewing.SWEETGRUB_MOUND, TroubleBrewing.SWEETGRUB_MOUND_EMPTY) { player, _, with -> TroubleBrewing.useMeatOnMound(player, with as Scenery) }
        onUseAnyWith(IntType.SCENERY, *(15961..15969).toList().toIntArray()) { player, used, with -> TroubleBrewing.sendMonkeyUp(player, used.id, with as Scenery) }
        onUseWith(IntType.ITEM, TroubleBrewing.KNIFE, TroubleBrewing.SCRAPEY_LOGS) { player, _, _ -> TroubleBrewing.scrape(player) }
        onUseWith(IntType.ITEM, intArrayOf(TroubleBrewing.BOWL_RED_WATER, TroubleBrewing.BOWL_BLUE_WATER), TroubleBrewing.MONKEY) { player, used, _ -> TroubleBrewing.dyeMonkey(player, used.id) }
        on(monkeyItems, IntType.ITEM, "talk-to") { player, node -> openDialogue(player, MonkeyTalkDialogue(node.id)); true }

        // the crew's hat stays on for the game
        onUnequip(intArrayOf(Team.RED.hat, Team.BLUE.hat)) { player, _ ->
            if (TroubleBrewing.teamOf(player) != null || TroubleBrewing.waitingTeamOf(player) != null) { sendMessage(player, "You can't take your crew's hat off during the game."); false } else true
        }
    }

    override fun defineInterfaceListeners() {
        on(TroubleBrewing.WORKBENCH) { player, _, _, buttonID, _, _ ->
            val part = when (buttonID) {
                2, 5, 9, 10 -> TroubleBrewing.BRIDGE_SECTION
                3, 6, 11, 12 -> TroubleBrewing.PIPE_SECTION
                4, 7, 13, 14 -> TroubleBrewing.LUMBER_PATCH
                else -> return@on true
            }
            TroubleBrewing.craft(player, part)
            true
        }
    }

    private fun team(npcId: Int) = if (npcId == TroubleBrewing.FANCY_DAN) Team.RED else Team.BLUE

    private fun climb(player: Player, ladder: Location, z: Int) {
        player.animate(Animation(if (z > ladder.z) 828 else 827))
        lock(player, 2)
        runTask(player, 1) { teleport(player, Location(ladder.x + if (z > ladder.z) 0 else 1, ladder.y, z)) }
    }
}

/** The game clock and the recruiters' calls; a logout or a restart puts a crewman back in the lobby without the game's items. */
class TroubleBrewingHooks : TickListener, LoginListener, LogoutListener {
    private val danCalls = listOf("Anyone lookin' fer work?", "Arr! Looking fer good pirates!", "Come join me crew!", "Don't join them, join us!",
        "Free(ish) rum fer all!", "Join the winnin' team now!", "Need pirates fer brewin'!", "Recruiting!", "Roll up, roll up!", "We have dental!")

    override fun tick() {
        TroubleBrewing.tick()
        val t = getWorldTicks()
        if (t % 50 == 0) {
            for (id in intArrayOf(TroubleBrewing.SAN_FAN, TroubleBrewing.FANCY_DAN)) Repository.findNPC(id)?.let { if (Random.nextBoolean()) sendChat(it, danCalls.random()) }
            Repository.findNPC(TroubleBrewing.HONEST_JIMMY)?.let { jimmy ->
                val minutes = if (TroubleBrewing.startAt > 0) maxOf(1, (TroubleBrewing.startAt - t + 99) / 100) else -1
                when {
                    TroubleBrewing.running -> {}
                    minutes in 1..3 -> sendChat(jimmy, "Get a move on, these two aim to start in $minutes minute${if (minutes > 1) "s" else ""}")
                    else -> sendChat(jimmy, "All ready to go, anyone want to join in?")
                }
            }
        }
    }

    override fun login(player: Player) {
        val hat = player.equipment[EquipmentContainer.SLOT_HAT]?.id
        if (hat != Team.RED.hat && hat != Team.BLUE.hat) return
        val l = player.location
        val inside = TroubleBrewing.GAME_AREA.insideBorder(l) || Team.values().any { it.room.insideBorder(l) }
        if (!inside || TroubleBrewing.teamOf(player) != null || TroubleBrewing.waitingTeamOf(player) != null) return
        TroubleBrewing.leave(player, toLobby = false)
        player.location = TroubleBrewing.LOBBY
    }

    override fun logout(player: Player) {
        if (TroubleBrewing.teamOf(player) == null && TroubleBrewing.waitingTeamOf(player) == null) return
        TroubleBrewing.leave(player, toLobby = false)
        player.location = TroubleBrewing.LOBBY
    }
}
